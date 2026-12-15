package com.blupie.app.core.ai

import com.blupie.app.core.model.AiChatMessage
import com.blupie.app.core.model.AiChatSession
import com.blupie.app.core.model.AiMessageRole
import com.blupie.app.core.model.Category
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.ExpenseWithCategory
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.core.model.VerificationSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class AntiRotGroundingTest {

    private val zone = ZoneId.systemDefault()
    private val dec14 = LocalDate.of(2026, 12, 14)
    private val nowMillis = dec14.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()

    private val foodCat = Category("food", "Food", "utensils", true, 0)
    private val travelCat = Category("travel", "Travel", "car", true, 1)
    private val shopCat = Category("shopping", "Shopping", "shopping_bag", true, 2)

    @Test
    fun `query analyzer detects category synonyms, months, and follow-up focus`() {
        val q1 = LedgerQueryAnalyzer.analyze(
            prompt = "How much did I spend on chai and Zomato in November?",
            nowMillis = nowMillis,
            zone = zone,
        )
        assertThat(q1.categoryFocusIds).contains("food")
        assertThat(q1.timeScope.kind).isEqualTo(QueryTimeScopeKind.SPECIFIC_MONTH)
        assertThat(q1.timeScope.label).isEqualTo("Nov 2026")
        assertThat(q1.topicTag).contains("Food")
        assertThat(q1.topicTag).contains("Nov 2026")

        // Follow-up preserves prior month & category focus cleanly
        val q2 = LedgerQueryAnalyzer.analyze(
            prompt = "Why did I spend so much?",
            nowMillis = nowMillis,
            activeTopic = q1.topicTag,
            zone = zone,
        )
        assertThat(q2.isFollowUp).isTrue()
        assertThat(q2.categoryFocusIds).contains("food")
        assertThat(q2.timeScope.label).isEqualTo("Nov 2026")

        // Explicit topic pivot drops prior month/category
        val q3 = LedgerQueryAnalyzer.analyze(
            prompt = "Show my Uber cab rides this month",
            nowMillis = nowMillis,
            activeTopic = q1.topicTag,
            zone = zone,
        )
        assertThat(q3.categoryFocusIds).containsExactly("travel")
        assertThat(q3.timeScope.label).isEqualTo("Dec 2026")
    }

    @Test
    fun `grounded context builder precomputes exact math and bounds tokens under rot ceiling`() {
        val items = buildList {
            // 40 noisy expenses in December + November to verify token budget never blows up
            repeat(30) { idx ->
                val day = ((idx % 14) + 1)
                val ts = LocalDate.of(2026, 12, day).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
                val isFood = idx % 2 == 0
                add(
                    ExpenseWithCategory(
                        expense = makeExpense(
                            id = "dec_$idx",
                            reason = if (isFood) "Filter coffee #$idx" else "Metro ride #$idx",
                            categoryId = if (isFood) "food" else "travel",
                            amountPaise = if (isFood) 12_000L else 5_000L,
                            state = ExpenseState.CONFIRMED_SUCCESS,
                            ts = ts,
                            savingAlt = if (idx == 0) "Brew coffee at home" else null,
                        ),
                        category = if (isFood) foodCat else travelCat,
                    ),
                )
            }
            // Paused impulse spend
            val pausedTs = LocalDate.of(2026, 12, 11).atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
            add(
                ExpenseWithCategory(
                    expense = makeExpense(
                        id = "paused_1",
                        reason = "Late-night sneakers",
                        categoryId = "shopping",
                        amountPaise = 299_900L,
                        state = ExpenseState.PAUSED_SKIPPED,
                        ts = pausedTs,
                    ),
                    category = shopCat,
                ),
            )
            // November spend for month-over-month delta
            val novTs = LocalDate.of(2026, 11, 20).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            add(
                ExpenseWithCategory(
                    expense = makeExpense(
                        id = "nov_1",
                        reason = "November groceries",
                        categoryId = "food",
                        amountPaise = 100_000L,
                        state = ExpenseState.CONFIRMED_SUCCESS,
                        ts = novTs,
                    ),
                    category = foodCat,
                ),
            )
        }

        // Dec confirmed = 15 * ₹120 (₹1,800) + 15 * ₹50 (₹750) = ₹2,550
        val session = AiChatSession(
            id = "s1",
            title = "Coffee check",
            rollingMemory = "Topic: Food · Dec 2026; Prior takeaway: Cut café visits.",
            activeTopic = "Food · Dec 2026",
            createdAt = nowMillis - 10_000L,
            updatedAt = nowMillis - 5_000L,
        )
        val recent = listOf(
            AiChatMessage("m1", "s1", AiMessageRole.USER, "How much on coffee?", createdAt = nowMillis - 4000L),
            AiChatMessage("m2", "s1", AiMessageRole.ASSISTANT, "You spent ₹1,800 on coffee.", createdAt = nowMillis - 3000L),
        )

        val built = GroundedFinancialContextBuilder.build(
            userQuestion = "How much did I spend on coffee and how does Dec compare to Nov?",
            allExpenses = items,
            nowMillis = nowMillis,
            session = session,
            recentMessages = recent,
            zone = zone,
        )

        assertThat(built.userPrompt).contains("₹2,550")
        assertThat(built.userPrompt).contains("₹1,000")
        assertThat(built.userPrompt).contains("₹2,999 saved")
        assertThat(built.userPrompt).contains("Brew coffee at home")
        assertThat(built.matchedRecordsCount).isAtMost(8)
        // Crucial anti-context-rot guarantee for 1B INT4 model
        assertThat(built.estimatedInputTokens).isLessThan(560)
    }

    @Test
    fun `instant small talk reply handles greetings without invoking LLM`() {
        val decExpense = ExpenseWithCategory(
            expense = makeExpense(
                id = "e1",
                reason = "Chai",
                categoryId = "food",
                amountPaise = 4_000L,
                state = ExpenseState.CONFIRMED_SUCCESS,
                ts = nowMillis - 1_000L,
            ),
            category = foodCat,
        )
        val greetingReply = GroundedFinancialContextBuilder.tryBuildInstantSmallTalkReply(
            userQuestion = "Hi!",
            allExpenses = listOf(decExpense),
            nowMillis = nowMillis,
            zone = zone,
        )
        assertThat(greetingReply).contains("₹40")
        assertThat(greetingReply).contains("Dec 2026")

        val realQuestion = GroundedFinancialContextBuilder.tryBuildInstantSmallTalkReply(
            userQuestion = "How much did I spend on chai?",
            allExpenses = listOf(decExpense),
            nowMillis = nowMillis,
            zone = zone,
        )
        assertThat(realQuestion).isNull()
    }

    @Test
    fun `empty ledger produces honest empty fact without fabricated rows`() {
        val built = GroundedFinancialContextBuilder.build(
            userQuestion = "Where did my money go?",
            allExpenses = emptyList(),
            nowMillis = nowMillis,
            session = null,
            recentMessages = emptyList(),
            zone = zone,
        )
        assertThat(built.userPrompt).contains("No spends recorded in Blupie yet.")
        assertThat(built.matchedRecordsCount).isEqualTo(0)
    }

    @Test
    fun `context compactor keeps memory bounded and strips special model tokens`() {
        val sanitized = ContextCompactor.sanitizeAssistantOutput(
            "\n\nYou spent ₹450 on chai.<end_of_turn>",
        )
        assertThat(sanitized).isEqualTo("You spent ₹450 on chai.")

        val longAnswer = "A".repeat(400)
        val compacted = ContextCompactor.compactMemory(
            previousTopic = "Food · Nov 2026",
            newTopic = "Travel · Dec 2026",
            userQuestion = "How much did I spend on Uber and metro rides in December?",
            assistantResponse = longAnswer,
            rollingFactLine = "Dec 2026: ₹750 (15), Paused: ₹0",
        )
        assertThat(compacted.length).isAtMost(260)
        assertThat(compacted).contains("Travel · Dec 2026")
        assertThat(compacted).doesNotContain("Nov 2026")
    }

    private fun makeExpense(
        id: String,
        reason: String,
        categoryId: String,
        amountPaise: Long,
        state: ExpenseState,
        ts: Long,
        savingAlt: String? = null,
    ): ExpenseIntent = ExpenseIntent(
        id = id,
        reason = reason,
        futureMeNote = null,
        categoryId = categoryId,
        amountPaise = MoneyPaise(amountPaise),
        recipientName = null,
        recipientVpa = null,
        state = state,
        verificationSource = VerificationSource.MANUAL_NO_HANDOFF,
        handoffMode = HandoffMode.NONE,
        upiAppPackage = null,
        upiTxnRef = null,
        spentOn = null,
        savingAlternative = savingAlt,
        reflectionDelayDays = 7,
        reflectionDueAt = null,
        reflectionVerdict = if (state == ExpenseState.CONFIRMED_SUCCESS) ReflectionVerdict.NEUTRAL else null,
        reflectionRespondedAt = null,
        createdAt = ts,
        updatedAt = ts,
        resolvedAt = ts,
    )
}

