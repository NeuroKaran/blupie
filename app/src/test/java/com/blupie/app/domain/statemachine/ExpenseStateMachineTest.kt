package com.blupie.app.domain.statemachine

import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.core.model.VerificationSource
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class ExpenseStateMachineTest {

    private val sm = ExpenseStateMachine()
    private val t0 = 1_700_000_000_000L

    @Test
    fun `happy path draft to handoff to confirmed success schedules reflection`() {
        val draft = sm.createDraft(
            id = "exp-1",
            reason = "Lunch with friends",
            categoryId = "food",
            futureMeNote = "Part of food budget",
            reflectionDelayDays = 7,
            nowEpoch = t0,
        )
        assertThat(draft.state).isEqualTo(ExpenseState.DRAFT)

        val launched = sm.launchHandoff(
            current = draft,
            amountPaise = MoneyPaise(25_000L),
            recipientVpa = "chaiwala@okaxis",
            recipientName = "Chaiwala",
            handoffMode = HandoffMode.UPI_CHOOSER_URI,
            upiAppPackage = "system_chooser",
            nowEpoch = t0 + 1_000L,
        )
        assertThat(launched.state).isEqualTo(ExpenseState.HANDOFF_LAUNCHED)

        val confirmed = sm.confirmSuccess(
            current = launched,
            finalAmountPaise = MoneyPaise(26_000L),
            txnRef = "UTR123",
            verificationSource = VerificationSource.USER_CONFIRMED,
            nowEpoch = t0 + 5_000L,
        )
        assertThat(confirmed.state).isEqualTo(ExpenseState.CONFIRMED_SUCCESS)
        assertThat(confirmed.amountPaise).isEqualTo(MoneyPaise(26_000L))
        assertThat(confirmed.upiTxnRef).isEqualTo("UTR123")
        assertThat(confirmed.reflectionDueAt).isEqualTo(t0 + 5_000L + TimeUnit.DAYS.toMillis(7))
    }

    @Test
    fun `blank future me note does not schedule reflection`() {
        val draft = sm.createDraft("exp-2", "Metro", "travel", "   ", 30, t0)
        val confirmed = sm.logManualSpend(draft, MoneyPaise(12_000L), null, "Metro Card", t0 + 500L)

        assertThat(confirmed.state).isEqualTo(ExpenseState.CONFIRMED_SUCCESS)
        assertThat(confirmed.verificationSource).isEqualTo(VerificationSource.MANUAL_NO_HANDOFF)
        assertThat(confirmed.reflectionDueAt).isNull()
    }

    @Test
    fun `pending bank can resolve to confirmed or failed and failed can retry`() {
        val draft = sm.createDraft("exp-3", "Books", "shopping", "Planned read", 7, t0)
        val launched = sm.launchHandoff(draft, MoneyPaise(64_000L), "shop@ybl", null, HandoffMode.UPI_TARGETED_URI, "com.phonepe.app", t0 + 100L)
        val pending = sm.markPendingBank(launched, MoneyPaise(64_000L), t0 + 200L)
        assertThat(pending.state).isEqualTo(ExpenseState.PENDING_BANK)

        val failed = sm.markFailed(pending, t0 + 300L)
        assertThat(failed.state).isEqualTo(ExpenseState.CONFIRMED_FAILED)

        val retried = sm.launchHandoff(failed, MoneyPaise(64_000L), "shop@ybl", null, HandoffMode.UPI_CHOOSER_URI, "system_chooser", t0 + 400L)
        assertThat(retried.state).isEqualTo(ExpenseState.HANDOFF_LAUNCHED)
    }

    @Test
    fun `pause and skip clears reflection schedule`() {
        val draft = sm.createDraft("exp-4", "Late-night sneakers", "shopping", "Impulse?", 7, t0)
        val paused = sm.pauseAndSkip(draft, MoneyPaise(299_900L), t0 + 100L)
        assertThat(paused.state).isEqualTo(ExpenseState.PAUSED_SKIPPED)
        assertThat(paused.amountPaise).isEqualTo(MoneyPaise(299_900L))
        assertThat(paused.reflectionDueAt).isNull()
    }

    @Test
    fun `rejects illegal state transitions and zero amount confirmation`() {
        val draft = sm.createDraft("exp-5", "Coffee", "food", "Note", 7, t0)

        assertThrows(IllegalStateTransitionException::class.java) {
            sm.confirmSuccess(draft, MoneyPaise(10_000L), null, VerificationSource.USER_CONFIRMED, t0 + 10L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            sm.logManualSpend(draft, MoneyPaise.ZERO, null, null, t0 + 10L)
        }

        val launched = sm.launchHandoff(draft, MoneyPaise(10_000L), null, null, HandoffMode.APP_LAUNCH_ONLY, "pkg", t0 + 20L)
        assertThrows(IllegalArgumentException::class.java) {
            sm.confirmSuccess(launched, MoneyPaise.ZERO, null, VerificationSource.USER_CONFIRMED, t0 + 30L)
        }

        val confirmed = sm.confirmSuccess(launched, MoneyPaise(10_000L), null, VerificationSource.USER_CONFIRMED, t0 + 40L)
        assertThrows(IllegalStateTransitionException::class.java) {
            sm.pauseAndSkip(confirmed, MoneyPaise(10_000L), t0 + 50L)
        }

        val reflected = sm.recordReflectionVerdict(confirmed, ReflectionVerdict.WORTH_IT, t0 + 60L)
        assertThrows(IllegalStateTransitionException::class.java) {
            sm.recordReflectionVerdict(reflected, ReflectionVerdict.COULD_SKIP, t0 + 70L)
        }
    }

    @Test
    fun `future me note can be added or cleared after confirmation`() {
        val draft = sm.createDraft("exp-6", "Dinner", "food", null, 7, t0)
        assertThrows(IllegalStateTransitionException::class.java) {
            sm.updateFutureMeNote(draft, "Get split from X", 7, t0 + 10L)
        }

        val confirmed = sm.logManualSpend(draft, MoneyPaise(120_000L), null, null, t0 + 100L)
        assertThat(confirmed.futureMeNote).isNull()
        assertThat(confirmed.reflectionDueAt).isNull()

        val withNote = sm.updateFutureMeNote(confirmed, "  Get the split amount from X  ", 30, t0 + 200L)
        assertThat(withNote.futureMeNote).isEqualTo("Get the split amount from X")
        assertThat(withNote.reflectionDelayDays).isEqualTo(30)
        assertThat(withNote.reflectionDueAt).isEqualTo(t0 + 100L + TimeUnit.DAYS.toMillis(30))

        val cleared = sm.updateFutureMeNote(withNote, "   ", 7, t0 + 300L)
        assertThat(cleared.futureMeNote).isNull()
        assertThat(cleared.reflectionDueAt).isNull()
    }

    @Test
    fun `saveSpendContext stores reason spentOn and savingAlternative after confirmation`() {
        val draft = sm.createDraft("exp-7", "Paid via GPay", "other", null, 7, t0)
        val launched = sm.launchHandoff(draft, MoneyPaise.ZERO, null, null, HandoffMode.APP_LAUNCH_ONLY, "com.google.android.apps.nbu.paisa.user", t0 + 50L)
        val confirmed = sm.confirmSuccess(launched, MoneyPaise(4_000L), null, VerificationSource.USER_CONFIRMED, t0 + 100L)

        val updated = sm.saveSpendContext(
            current = confirmed,
            reason = "  Bought 2 bananas because I'm hungry  ",
            spentOn = "  Myself  ",
            savingAlternative = "  Could have eaten lunch on time  ",
            nowEpoch = t0 + 200L,
        )
        assertThat(updated.reason).isEqualTo("Bought 2 bananas because I'm hungry")
        assertThat(updated.spentOn).isEqualTo("Myself")
        assertThat(updated.savingAlternative).isEqualTo("Could have eaten lunch on time")
        assertThat(updated.futureMeNote).isNull()
        assertThat(updated.reflectionDueAt).isNull()
    }

    @Test
    fun `updateReason trims title and preserves reflection and state`() {
        val draft = sm.createDraft(
            id = "e1",
            reason = "hurry title",
            categoryId = "cat_food",
            futureMeNote = "Check if needed",
            reflectionDelayDays = 7,
            nowEpoch = 1_000L,
        )
        val paused = sm.pauseAndSkip(draft, MoneyPaise(10_000L), nowEpoch = 2_000L)

        val updated = sm.updateReason(
            current = paused,
            reason = "  Proper lunch title  ",
            nowEpoch = 3_000L,
        )

        assertThat(updated.reason).isEqualTo("Proper lunch title")
        assertThat(updated.updatedAt).isEqualTo(3_000L)
        assertThat(updated.state).isEqualTo(ExpenseState.PAUSED_SKIPPED)
        assertThat(updated.futureMeNote).isEqualTo("Check if needed")
    }

    @Test
    fun `updateReason rejects blank title`() {
        val draft = sm.createDraft(
            id = "e1",
            reason = "Coffee",
            categoryId = "cat_food",
            futureMeNote = null,
            reflectionDelayDays = 7,
            nowEpoch = 1_000L,
        )

        assertThrows(IllegalArgumentException::class.java) {
            sm.updateReason(draft, "   ", nowEpoch = 2_000L)
        }
    }
}

