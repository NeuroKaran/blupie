package com.blupie.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.blupie.app.core.common.Clock
import com.blupie.app.core.model.AiMessageRole
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.core.model.VerificationSource
import com.blupie.app.data.di.AppModule
import com.blupie.app.data.local.db.BlupieDatabase
import com.blupie.app.data.local.db.SystemCategoriesSeed
import com.blupie.app.data.repository.AiChatRepositoryImpl
import com.blupie.app.data.repository.CategoryRepositoryImpl
import com.blupie.app.data.repository.ExpenseRepositoryImpl
import com.blupie.app.domain.statemachine.ExpenseStateMachine
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

private class MutableFakeClock(var currentMillis: Long) : Clock {
    override fun nowMillis(): Long = currentMillis
}

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BlupieDatabaseTest {

    private lateinit var db: BlupieDatabase
    private lateinit var clock: MutableFakeClock
    private lateinit var categoryRepo: CategoryRepositoryImpl
    private lateinit var expenseRepo: ExpenseRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BlupieDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        clock = MutableFakeClock(1_700_000_000_000L)
        categoryRepo = CategoryRepositoryImpl(db.categoryDao())
        runBlocking { categoryRepo.ensureDefaultCategories() }
        expenseRepo = ExpenseRepositoryImpl(
            db = db,
            expenseDao = db.expenseDao(),
            handoffAttemptDao = db.handoffAttemptDao(),
            stateMachine = ExpenseStateMachine(),
            clock = clock,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `confirmed totals exclude draft pending failed and paused expenses`() = runTest {
        val start = clock.currentMillis - 10_000L
        val end = clock.currentMillis + 100_000L

        // 1. Confirmed via UPI handoff (₹250)
        val d1 = expenseRepo.createDraft("Lunch", "food", "Food budget", 7)
        expenseRepo.launchHandoff(d1.id, MoneyPaise(25_000L), "chai@okaxis", "Zomato", HandoffMode.UPI_CHOOSER_URI, "system_chooser")
        expenseRepo.confirmSuccess(d1.id, MoneyPaise(25_000L), "TXN1", VerificationSource.USER_CONFIRMED)

        // 2. Pending bank (₹640) - must NOT count toward confirmed spend
        val d2 = expenseRepo.createDraft("Books", "shopping", null, 7)
        expenseRepo.launchHandoff(d2.id, MoneyPaise(64_000L), "books@ybl", "Bookstore", HandoffMode.UPI_TARGETED_URI, "com.phonepe.app")
        expenseRepo.markPendingBank(d2.id, MoneyPaise(64_000L))

        // 3. Paused & skipped (₹2,999) - counted in paused savings only
        val d3 = expenseRepo.createDraft("Late-night sneakers", "shopping", "Impulse", 7)
        expenseRepo.pauseAndSkip(d3.id, MoneyPaise(299_900L))

        // 4. Draft (₹0) - excluded
        expenseRepo.createDraft("Unfinished", "other", null, 7)

        expenseRepo.observeConfirmedTotal(start, end).test {
            assertThat(awaitItem()).isEqualTo(MoneyPaise(25_000L))
        }

        expenseRepo.observePausedSavings(start, end).test {
            val paused = awaitItem()
            assertThat(paused.count).isEqualTo(1)
            assertThat(paused.totalPaise).isEqualTo(MoneyPaise(299_900L))
        }

        expenseRepo.observePendingReconciliations().test {
            val pending = awaitItem()
            assertThat(pending.map { it.id }).containsExactly(d2.id)
        }
    }

    @Test
    fun `recent payees deduplicates by VPA and deleting expense cascades handoff attempts`() = runTest {
        val d1 = expenseRepo.createDraft("Chai 1", "food", null, 7)
        expenseRepo.launchHandoff(d1.id, MoneyPaise(2_000L), "chai@okaxis", "Chaiwala", HandoffMode.UPI_CHOOSER_URI, "system_chooser")

        clock.currentMillis += 5_000L
        val d2 = expenseRepo.createDraft("Chai 2", "food", null, 7)
        expenseRepo.launchHandoff(d2.id, MoneyPaise(3_000L), "chai@okaxis", "Chaiwala", HandoffMode.UPI_CHOOSER_URI, "system_chooser")

        assertThat(expenseRepo.getHandoffAttempts(d1.id)).hasSize(1)

        expenseRepo.observeRecentPayees().test {
            val payees = awaitItem()
            assertThat(payees).hasSize(1)
            assertThat(payees.first().vpa).isEqualTo("chai@okaxis")
            assertThat(payees.first().lastUsedAt).isEqualTo(clock.currentMillis)
        }

        // Foreign key ON DELETE CASCADE removes child handoff_attempts
        db.expenseDao().deleteById(d1.id)
        assertThat(expenseRepo.getHandoffAttempts(d1.id)).isEmpty()
    }

    @Test
    fun `due reflections query returns only due unreflected confirmed notes`() = runTest {
        val d1 = expenseRepo.createDraft("Lunch", "food", "Worth it?", 7)
        expenseRepo.logManualSpend(d1.id, MoneyPaise(25_000L), null, "Canteen")

        // Not due yet at t0
        assertThat(expenseRepo.getDueReflections(clock.currentMillis)).isEmpty()

        // Advance 7 days
        clock.currentMillis += TimeUnit.DAYS.toMillis(7)
        val due = expenseRepo.getDueReflections(clock.currentMillis)
        assertThat(due.map { it.id }).containsExactly(d1.id)

        // Record verdict -> no longer due
        expenseRepo.recordReflectionVerdict(d1.id, ReflectionVerdict.WORTH_IT)
        assertThat(expenseRepo.getDueReflections(clock.currentMillis)).isEmpty()
    }

    @Test
    fun `default system categories are seeded`() = runTest {
        categoryRepo.observeCategories().test {
            val cats = awaitItem()
            assertThat(cats).hasSize(SystemCategoriesSeed.defaultCategories.size)
            assertThat(cats.first().id).isEqualTo("food")
        }
    }

    @Test
    fun `updateDraftDetails and recordHandoffCallback persist cleanly`() = runTest {
        val draft = expenseRepo.createDraft("Coffee", "food", "Morning boost", 7)
        val updated = expenseRepo.updateDraftDetails(
            expenseId = draft.id,
            amountPaise = MoneyPaise(15_000L),
            recipientVpa = "cafe@okaxis",
            recipientName = "Blue Tokai",
        )
        assertThat(updated.amountPaise).isEqualTo(MoneyPaise(15_000L))
        assertThat(updated.recipientVpa).isEqualTo("cafe@okaxis")

        expenseRepo.launchHandoff(
            expenseId = draft.id,
            amountPaise = MoneyPaise(15_000L),
            recipientVpa = "cafe@okaxis",
            recipientName = "Blue Tokai",
            handoffMode = HandoffMode.UPI_CHOOSER_URI,
            upiPackage = "system_chooser",
        )
        expenseRepo.recordHandoffCallback(
            expenseId = draft.id,
            rawCallbackResponse = "Status=SUCCESS&txnRef=UTR999",
            parsedCallbackStatus = "SUCCESS",
        )
        val attempts = expenseRepo.getHandoffAttempts(draft.id)
        assertThat(attempts).hasSize(1)
        assertThat(attempts.first().parsedCallbackStatus).isEqualTo("SUCCESS")
        assertThat(attempts.first().returnedAt).isNotNull()

        // Subsequent NO_CALLBACK on resume must not overwrite real callback
        expenseRepo.recordHandoffCallback(
            expenseId = draft.id,
            rawCallbackResponse = null,
            parsedCallbackStatus = "NO_CALLBACK",
        )
        assertThat(expenseRepo.getHandoffAttempts(draft.id).first().parsedCallbackStatus).isEqualTo("SUCCESS")
    }

    @Test
    fun `ai chat sessions cascade delete messages and migration 2 to 3 SQL executes cleanly`() = runTest {
        val aiChatRepo = AiChatRepositoryImpl(db.aiChatDao(), clock)
        val session = aiChatRepo.createSession("Food review")
        aiChatRepo.appendMessage(session.id, AiMessageRole.USER, "How much on food?")
        aiChatRepo.appendMessage(session.id, AiMessageRole.ASSISTANT, "You spent ₹250.", "Dec 2026", 310L)

        aiChatRepo.observeMessages(session.id).test {
            assertThat(awaitItem()).hasSize(2)
        }

        // Delete session cascades to ai_chat_messages
        aiChatRepo.deleteSession(session.id)
        assertThat(aiChatRepo.getSession(session.id)).isNull()
        assertThat(aiChatRepo.getRecentMessages(session.id, 10)).isEmpty()

        // Verify MIGRATION_2_3 SQL against a raw SQLite v2 table
        val sqliteDb = db.openHelper.writableDatabase
        sqliteDb.execSQL("DROP TABLE ai_chat_messages")
        sqliteDb.execSQL("DROP TABLE ai_chat_sessions")
        AppModule.MIGRATION_2_3.migrate(sqliteDb)

        val migratedSession = aiChatRepo.createSession("After migration")
        assertThat(aiChatRepo.getSession(migratedSession.id)?.title).isEqualTo("After migration")
    }
}

