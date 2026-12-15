package com.blupie.app.core.ai

import com.blupie.app.core.model.AiChatMessage
import com.blupie.app.core.model.AiChatSession
import com.blupie.app.core.model.AiMessageRole
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.ExpenseWithCategory
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ReflectionVerdict
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.roundToInt

data class BuiltGroundedPrompt(
    val systemInstruction: String,
    val userPrompt: String,
    val groundingSummary: String,
    val topicTag: String,
    val rollingFactLine: String,
    val estimatedInputTokens: Int,
    val matchedRecordsCount: Int,
)

/**
 * Anti-context-rot prompt & ledger grounding engine tailored for small 1B INT4 models.
 *
 * Strategy:
 * 1. Perform ALL arithmetic and aggregations deterministically in Kotlin (`MoneyPaise`) before inference.
 * 2. Inject ONLY a tight, query-scoped ledger slice (~200-300 tokens max) instead of dumping raw tables.
 * 3. Replace unbounded chat history with compacted session memory + at most the last 1 exchange.
 * 4. Keep total input comfortably below ~420 tokens so `gemma3-1b-it-int4` prefills fast on CPU.
 */
object GroundedFinancialContextBuilder {

    private const val MAX_FACTS_CHARS = 860
    private const val MAX_MEMORY_CHARS = 180
    private const val MAX_TURN_SNIPPET_CHARS = 110
    private const val MAX_TRANSACTION_ROWS = 5

    private val rowDateFormatter = DateTimeFormatter.ofPattern("dd MMM")

    val SYSTEM_INSTRUCTION: String = """
        You are Blupie, a concise offline spending assistant.
        Answer the user's question directly in 1-3 short sentences using only the ₹ numbers in the provided data. Never invent transactions or totals.
    """.trimIndent()

    private val greetingPhrases = setOf(
        "hi", "hii", "hiii", "hello", "hey", "heyy", "hiya", "yo",
        "good morning", "good afternoon", "good evening", "gm",
        "thanks", "thank you", "thx", "ty", "ok", "okay",
    )

    fun tryBuildInstantSmallTalkReply(
        userQuestion: String,
        allExpenses: List<ExpenseWithCategory>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String? {
        val normalized = userQuestion
            .lowercase()
            .replace(Regex("[^a-z\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized !in greetingPhrases) return null

        if (normalized in setOf("thanks", "thank you", "thx", "ty", "ok", "okay")) {
            return "Anytime! Ask whenever you want to check a category, merchant, or your paused savings."
        }

        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val monthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val monthEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        val monthLabel = "${today.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${today.year}"

        val monthConfirmed = allExpenses.filter {
            it.expense.state == ExpenseState.CONFIRMED_SUCCESS &&
                (it.expense.resolvedAt ?: it.expense.createdAt) in monthStart..monthEnd
        }
        val monthPaused = allExpenses.filter {
            it.expense.state == ExpenseState.PAUSED_SKIPPED &&
                (it.expense.resolvedAt ?: it.expense.createdAt) in monthStart..monthEnd
        }

        if (monthConfirmed.isEmpty() && monthPaused.isEmpty()) {
            return "Hi! I'm Blupie AI. No spends are logged for $monthLabel yet—log a spend or ask me anything once you do."
        }

        val confirmedSum = MoneyPaise(monthConfirmed.sumOf { it.expense.amountPaise.value }).toRupeesFormatted()
        val pausedPart = if (monthPaused.isNotEmpty()) {
            val pausedSum = MoneyPaise(monthPaused.sumOf { it.expense.amountPaise.value }).toRupeesFormatted()
            ", and paused $pausedSum"
        } else {
            ""
        }
        return "Hi! In $monthLabel you've spent $confirmedSum across ${monthConfirmed.size} spend(s)$pausedPart. Ask me about a category, merchant, or where to cut back."
    }

    fun build(
        userQuestion: String,
        allExpenses: List<ExpenseWithCategory>,
        nowMillis: Long,
        session: AiChatSession?,
        recentMessages: List<AiChatMessage>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): BuiltGroundedPrompt {
        val analyzed = LedgerQueryAnalyzer.analyze(
            prompt = userQuestion,
            nowMillis = nowMillis,
            activeTopic = session?.activeTopic,
            zone = zone,
        )
        val scope = analyzed.timeScope

        fun effectiveTs(item: ExpenseWithCategory): Long =
            item.expense.resolvedAt ?: item.expense.createdAt

        fun inScope(item: ExpenseWithCategory): Boolean {
            val ts = effectiveTs(item)
            return ts in scope.startEpoch..scope.endEpoch
        }

        val scopedItems = allExpenses.filter(::inScope)
        val scopedConfirmed = scopedItems.filter { it.expense.state == ExpenseState.CONFIRMED_SUCCESS }
        val scopedPaused = scopedItems.filter { it.expense.state == ExpenseState.PAUSED_SKIPPED }
        val lifetimePaused = allExpenses.filter { it.expense.state == ExpenseState.PAUSED_SKIPPED }
        val pendingItems = allExpenses.filter {
            it.expense.state == ExpenseState.HANDOFF_LAUNCHED || it.expense.state == ExpenseState.PENDING_BANK
        }

        val confirmedSumPaise = scopedConfirmed.sumOf { it.expense.amountPaise.value }
        val confirmedTotal = MoneyPaise(confirmedSumPaise)
        val confirmedCount = scopedConfirmed.size
        val avgPaise = if (confirmedCount > 0) MoneyPaise(confirmedSumPaise / confirmedCount) else MoneyPaise.ZERO

        // Comparison month total (e.g., Nov vs Dec)
        val comparisonLine = scope.comparisonMonth?.let { prevYm ->
            val prevStart = prevYm.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val prevEnd = prevYm.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
            val prevConfirmed = allExpenses.filter {
                it.expense.state == ExpenseState.CONFIRMED_SUCCESS &&
                    effectiveTs(it) in prevStart..prevEnd
            }
            val prevSum = prevConfirmed.sumOf { it.expense.amountPaise.value }
            val prevLabel = "${prevYm.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${prevYm.year}"
            if (prevSum == 0L && confirmedSumPaise == 0L) {
                null
            } else {
                val delta = confirmedSumPaise - prevSum
                val deltaStr = when {
                    delta > 0L -> "+${MoneyPaise(delta).toRupeesFormatted()} higher"
                    delta < 0L -> "-${MoneyPaise(-delta).toRupeesFormatted()} lower"
                    else -> "same"
                }
                val pctStr = if (prevSum > 0L) {
                    val pct = ((delta.toDouble() / prevSum.toDouble()) * 100.0).roundToInt()
                    val sign = if (pct > 0) "+" else ""
                    " ($sign$pct%)"
                } else {
                    ""
                }
                "Prev period ($prevLabel): ${MoneyPaise(prevSum).toRupeesFormatted()} (${prevConfirmed.size} spends) · Diff: $deltaStr$pctStr"
            }
        }

        // Category breakdown in scope
        val categoryBreakdown = scopedConfirmed
            .groupBy { it.category }
            .map { (cat, rows) ->
                val sum = rows.sumOf { it.expense.amountPaise.value }
                Triple(cat, MoneyPaise(sum), rows.size)
            }
            .sortedByDescending { it.second.value }

        val categoryLine = if (categoryBreakdown.isEmpty()) {
            "Categories (${scope.label}): none"
        } else {
            val parts = categoryBreakdown.take(4).joinToString(", ") { (cat, total, count) ->
                val pct = if (confirmedSumPaise > 0L) {
                    ((total.value.toDouble() / confirmedSumPaise.toDouble()) * 100.0).roundToInt()
                } else {
                    0
                }
                "${cat.name} ${total.toRupeesFormatted()} ($pct%, $count)"
            }
            "Categories (${scope.label}): $parts"
        }

        // Focused category line if user asked about specific category
        val focusedCategoryLine = if (analyzed.categoryFocusIds.isNotEmpty()) {
            val focusedRows = scopedConfirmed.filter { it.category.id in analyzed.categoryFocusIds }
            val focusedSum = MoneyPaise(focusedRows.sumOf { it.expense.amountPaise.value })
            val focusNames = analyzed.categoryFocusIds.joinToString("/") { it.replaceFirstChar { c -> c.uppercase() } }
            "Focused [$focusNames in ${scope.label}]: ${focusedSum.toRupeesFormatted()} across ${focusedRows.size} spend(s)"
        } else {
            null
        }

        // Keyword match summary (if user searched for merchant/item like "chai" or "zomato")
        val keywordMatches = if (analyzed.searchKeywords.isNotEmpty()) {
            scopedItems.filter { item ->
                val haystack = buildString {
                    append(item.expense.reason).append(' ')
                    append(item.expense.recipientName.orEmpty()).append(' ')
                    append(item.expense.recipientVpa.orEmpty()).append(' ')
                    append(item.expense.spentOn.orEmpty()).append(' ')
                    append(item.expense.savingAlternative.orEmpty()).append(' ')
                    append(item.category.name)
                }.lowercase()
                analyzed.searchKeywords.any { kw -> haystack.contains(kw) }
            }
        } else {
            emptyList()
        }

        val keywordSummaryLine = if (analyzed.searchKeywords.isNotEmpty()) {
            val confirmedMatches = keywordMatches.filter { it.expense.state == ExpenseState.CONFIRMED_SUCCESS }
            val matchSum = MoneyPaise(confirmedMatches.sumOf { it.expense.amountPaise.value })
            val kwDisplay = analyzed.searchKeywords.joinToString(", ")
            "Keyword match [$kwDisplay]: ${confirmedMatches.size} confirmed (${matchSum.toRupeesFormatted()}), ${keywordMatches.size} total entries"
        } else {
            null
        }

        // Paused savings
        val scopedPausedSum = MoneyPaise(scopedPaused.sumOf { it.expense.amountPaise.value })
        val lifetimePausedSum = MoneyPaise(lifetimePaused.sumOf { it.expense.amountPaise.value })
        val pausedLine = "Paused: ${scopedPausedSum.toRupeesFormatted()} saved in ${scope.label} (${scopedPaused.size}) · ${lifetimePausedSum.toRupeesFormatted()} lifetime (${lifetimePaused.size})"

        // Reflections & alternatives
        val reflected = allExpenses.filter { it.expense.reflectionVerdict != null }
        val worthCount = reflected.count { it.expense.reflectionVerdict == ReflectionVerdict.WORTH_IT }
        val neutralCount = reflected.count { it.expense.reflectionVerdict == ReflectionVerdict.NEUTRAL }
        val skipCount = reflected.count { it.expense.reflectionVerdict == ReflectionVerdict.COULD_SKIP }
        val alternatives = scopedItems
            .mapNotNull { it.expense.savingAlternative?.trim()?.takeIf(String::isNotEmpty) }
            .ifEmpty {
                allExpenses.mapNotNull { it.expense.savingAlternative?.trim()?.takeIf(String::isNotEmpty) }
            }
            .distinct()
            .take(2)

        val reflectionLine = if (reflected.isNotEmpty() || alternatives.isNotEmpty() || analyzed.includeReflectionFocus) {
            val verdictPart = if (analyzed.includeReflectionFocus && reflected.isNotEmpty()) {
                "Reflections: $worthCount Worth, $neutralCount Neutral, $skipCount Skip"
            } else {
                ""
            }
            val altPart = if (alternatives.isNotEmpty()) {
                val prefix = if (verdictPart.isNotEmpty()) " | " else ""
                "${prefix}Alternatives: ${alternatives.joinToString("; ") { "\"$it\"" }}"
            } else {
                ""
            }
            (verdictPart + altPart).takeIf { it.isNotBlank() }
        } else {
            null
        }

        // Top spentOn targets (if populated)
        val spentOnGroups = scopedConfirmed
            .filter { !it.expense.spentOn.isNullOrBlank() }
            .groupBy { it.expense.spentOn!!.trim() }
            .map { (who, rows) -> who to MoneyPaise(rows.sumOf { it.expense.amountPaise.value }) }
            .sortedByDescending { it.second.value }
            .take(3)
        val spentOnLine = if (spentOnGroups.isNotEmpty()) {
            "Spent on: " + spentOnGroups.joinToString(", ") { (who, amt) -> "$who ${amt.toRupeesFormatted()}" }
        } else {
            null
        }

        val pendingLine = if (pendingItems.isNotEmpty() || analyzed.includePendingFocus) {
            val pSum = MoneyPaise(pendingItems.sumOf { it.expense.amountPaise.value })
            "Pending reconciliation: ${pendingItems.size} (${pSum.toRupeesFormatted()})"
        } else {
            null
        }

        // Highest-signal transaction rows
        val rankedRows = selectTopTransactions(
            scopedItems = scopedItems,
            allExpenses = allExpenses,
            analyzed = analyzed,
            effectiveTs = ::effectiveTs,
        )

        val factsSb = StringBuilder()
        factsSb.appendLine("Period: ${scope.label}")
        if (confirmedCount == 0 && scopedPaused.isEmpty() && allExpenses.isEmpty()) {
            factsSb.appendLine("Ledger status: No spends recorded in Blupie yet.")
        } else {
            factsSb.appendLine("Confirmed spend: ${confirmedTotal.toRupeesFormatted()} ($confirmedCount spends, avg ${avgPaise.toRupeesFormatted()})")
            comparisonLine?.let { factsSb.appendLine(it) }
            focusedCategoryLine?.let { factsSb.appendLine(it) }
            keywordSummaryLine?.let { factsSb.appendLine(it) }
            factsSb.appendLine(categoryLine)
            factsSb.appendLine(pausedLine)
            spentOnLine?.let { factsSb.appendLine(it) }
            pendingLine?.let { factsSb.appendLine(it) }
            reflectionLine?.let { factsSb.appendLine(it) }
        }

        if (rankedRows.isNotEmpty()) {
            factsSb.appendLine("Relevant entries (${rankedRows.size}):")
            rankedRows.forEach { item ->
                val dateStr = Instant.ofEpochMilli(effectiveTs(item))
                    .atZone(zone)
                    .toLocalDate()
                    .format(rowDateFormatter)
                val stateTag = when (item.expense.state) {
                    ExpenseState.PAUSED_SKIPPED -> " [PAUSED]"
                    ExpenseState.PENDING_BANK, ExpenseState.HANDOFF_LAUNCHED -> " [PENDING]"
                    ExpenseState.CONFIRMED_FAILED -> " [FAILED]"
                    else -> ""
                }
                val extra = buildList {
                    item.expense.spentOn?.takeIf { it.isNotBlank() }?.let { add("for:$it") }
                    item.expense.recipientName?.takeIf { it.isNotBlank() }?.let { add("to:$it") }
                    item.expense.savingAlternative?.takeIf { it.isNotBlank() }?.let { add("alt:${it.take(28)}") }
                }.joinToString(", ")
                val extraSuffix = if (extra.isNotBlank()) " ($extra)" else ""
                val line = "- $dateStr | ${item.category.name}$stateTag | ${item.expense.amountPaise.toRupeesFormatted()} | ${item.expense.reason.take(36)}$extraSuffix"
                if (factsSb.length + line.length + 2 <= MAX_FACTS_CHARS) {
                    factsSb.appendLine(line)
                }
            }
        }

        val factsBlock = factsSb.toString().trim().take(MAX_FACTS_CHARS)

        // Anti-rot conversation context: only compact memory + last 1 prior turn (never raw old ledger dumps)
        val promptSb = StringBuilder()
        val rollingMem = session?.rollingMemory?.trim().orEmpty()
        if (rollingMem.isNotBlank() && analyzed.isFollowUp) {
            promptSb.appendLine("Context: ${rollingMem.take(MAX_MEMORY_CHARS)}")
        }

        val recentExchange = selectLastExchange(recentMessages)
        if (recentExchange.isNotEmpty() && analyzed.isFollowUp) {
            recentExchange.forEach { msg ->
                val roleLabel = if (msg.role == AiMessageRole.USER) "Prior Q" else "Prior A"
                promptSb.appendLine("$roleLabel: ${msg.content.replace('\n', ' ').trim().take(MAX_TURN_SNIPPET_CHARS)}")
            }
            promptSb.appendLine()
        }

        promptSb.appendLine("My spending data:")
        promptSb.appendLine(factsBlock)
        promptSb.appendLine()
        promptSb.append(userQuestion.trim())

        val finalPrompt = promptSb.toString()
        val estimatedTokens = estimateTokenCount(SYSTEM_INSTRUCTION) + estimateTokenCount(finalPrompt)

        val groundingSummary = "${scope.label} · $confirmedCount spends · ~${estimatedTokens} tok"
        val rollingFactLine = "${scope.label}: ${confirmedTotal.toRupeesFormatted()} ($confirmedCount), Paused: ${scopedPausedSum.toRupeesFormatted()}"

        return BuiltGroundedPrompt(
            systemInstruction = SYSTEM_INSTRUCTION,
            userPrompt = finalPrompt,
            groundingSummary = groundingSummary,
            topicTag = analyzed.topicTag,
            rollingFactLine = rollingFactLine,
            estimatedInputTokens = estimatedTokens,
            matchedRecordsCount = rankedRows.size,
        )
    }

    private fun selectLastExchange(recentMessages: List<AiChatMessage>): List<AiChatMessage> {
        if (recentMessages.isEmpty()) return emptyList()
        val nonBlank = recentMessages.filter { it.content.isNotBlank() }
        return nonBlank.takeLast(2)
    }

    private fun selectTopTransactions(
        scopedItems: List<ExpenseWithCategory>,
        allExpenses: List<ExpenseWithCategory>,
        analyzed: AnalyzedLedgerQuery,
        effectiveTs: (ExpenseWithCategory) -> Long,
    ): List<ExpenseWithCategory> {
        val pool = if (scopedItems.isNotEmpty()) scopedItems else allExpenses
        if (pool.isEmpty()) return emptyList()

        return pool
            .asSequence()
            .filter { it.expense.state != ExpenseState.DRAFT }
            .sortedWith(
                compareByDescending<ExpenseWithCategory> { item ->
                    var score = 0
                    val text = "${item.expense.reason} ${item.expense.recipientName.orEmpty()} ${item.expense.spentOn.orEmpty()}".lowercase()
                    if (analyzed.searchKeywords.any { text.contains(it) }) score += 100
                    if (item.category.id in analyzed.categoryFocusIds) score += 40
                    if (analyzed.includePausedFocus && item.expense.state == ExpenseState.PAUSED_SKIPPED) score += 50
                    if (analyzed.includeReflectionFocus && !item.expense.savingAlternative.isNullOrBlank()) score += 25
                    if (item.expense.state == ExpenseState.CONFIRMED_SUCCESS) score += 10
                    score
                }.thenByDescending { effectiveTs(it) },
            )
            .take(MAX_TRANSACTION_ROWS)
            .toList()
    }

    fun estimateTokenCount(text: String): Int {
        if (text.isEmpty()) return 0
        return ceil(text.length / 3.6).toInt()
    }
}

