package com.blupie.app.domain.statemachine

import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.core.model.VerificationSource
import java.util.concurrent.TimeUnit

class IllegalStateTransitionException(message: String) : IllegalStateException(message)

/**
 * Pure Kotlin state machine governing all legal lifecycle transitions of an [ExpenseIntent].
 */
class ExpenseStateMachine {

    fun createDraft(
        id: String,
        reason: String,
        categoryId: String,
        futureMeNote: String?,
        reflectionDelayDays: Int,
        nowEpoch: Long,
    ): ExpenseIntent {
        val cleanReason = reason.trim()
        require(cleanReason.isNotEmpty()) { "Spend reason is required before creating a draft" }
        require(reflectionDelayDays == 7 || reflectionDelayDays == 30) {
            "Reflection delay must be 7 or 30 days, got $reflectionDelayDays"
        }
        val cleanNote = futureMeNote?.trim()?.takeIf { it.isNotEmpty() }

        return ExpenseIntent(
            id = id,
            reason = cleanReason,
            futureMeNote = cleanNote,
            categoryId = categoryId,
            amountPaise = MoneyPaise.ZERO,
            recipientName = null,
            recipientVpa = null,
            state = ExpenseState.DRAFT,
            verificationSource = VerificationSource.USER_CONFIRMED,
            handoffMode = HandoffMode.NONE,
            upiAppPackage = null,
            upiTxnRef = null,
            reflectionDelayDays = reflectionDelayDays,
            reflectionDueAt = null,
            reflectionVerdict = null,
            reflectionRespondedAt = null,
            createdAt = nowEpoch,
            updatedAt = nowEpoch,
            resolvedAt = null,
        )
    }

    fun launchHandoff(
        current: ExpenseIntent,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
        handoffMode: HandoffMode,
        upiAppPackage: String?,
        nowEpoch: Long,
    ): ExpenseIntent {
        if (current.state != ExpenseState.DRAFT && current.state != ExpenseState.CONFIRMED_FAILED) {
            throw IllegalStateTransitionException(
                "Cannot launch UPI handoff from state ${current.state}",
            )
        }
        require(handoffMode != HandoffMode.NONE) {
            "Launching UPI handoff requires a non-NONE HandoffMode"
        }

        return current.copy(
            amountPaise = amountPaise,
            recipientVpa = recipientVpa?.trim()?.takeIf { it.isNotEmpty() },
            recipientName = recipientName?.trim()?.takeIf { it.isNotEmpty() },
            state = ExpenseState.HANDOFF_LAUNCHED,
            handoffMode = handoffMode,
            upiAppPackage = upiAppPackage,
            updatedAt = nowEpoch,
        )
    }

    fun logManualSpend(
        current: ExpenseIntent,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
        nowEpoch: Long,
    ): ExpenseIntent {
        if (current.state != ExpenseState.DRAFT) {
            throw IllegalStateTransitionException(
                "Manual spend logging requires DRAFT state, got ${current.state}",
            )
        }
        require(amountPaise.value > 0L) {
            "Confirmed spend amount must be greater than ₹0"
        }

        return current.copy(
            amountPaise = amountPaise,
            recipientVpa = recipientVpa?.trim()?.takeIf { it.isNotEmpty() },
            recipientName = recipientName?.trim()?.takeIf { it.isNotEmpty() },
            state = ExpenseState.CONFIRMED_SUCCESS,
            verificationSource = VerificationSource.MANUAL_NO_HANDOFF,
            handoffMode = HandoffMode.NONE,
            reflectionDueAt = computeReflectionDueAt(current, nowEpoch),
            updatedAt = nowEpoch,
            resolvedAt = nowEpoch,
        )
    }

    fun createAutoCapturedSpend(
        id: String,
        reason: String,
        categoryId: String,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
        upiAppPackage: String?,
        txnRef: String?,
        nowEpoch: Long,
    ): ExpenseIntent {
        val cleanReason = reason.trim().ifEmpty { "UPI Payment" }
        require(amountPaise.value > 0L) {
            "Auto-captured payment amount must be greater than ₹0"
        }

        return ExpenseIntent(
            id = id,
            reason = cleanReason,
            futureMeNote = null,
            categoryId = categoryId,
            amountPaise = amountPaise,
            recipientName = recipientName?.trim()?.takeIf { it.isNotEmpty() },
            recipientVpa = recipientVpa?.trim()?.takeIf { it.isNotEmpty() },
            state = ExpenseState.CONFIRMED_SUCCESS,
            verificationSource = VerificationSource.NOTIFICATION_AUTO_CAPTURED,
            handoffMode = HandoffMode.NONE,
            upiAppPackage = upiAppPackage?.trim()?.takeIf { it.isNotEmpty() },
            upiTxnRef = txnRef?.trim()?.takeIf { it.isNotEmpty() },
            reflectionDelayDays = 7,
            reflectionDueAt = null,
            reflectionVerdict = null,
            reflectionRespondedAt = null,
            createdAt = nowEpoch,
            updatedAt = nowEpoch,
            resolvedAt = nowEpoch,
        )
    }

    fun confirmSuccess(
        current: ExpenseIntent,
        finalAmountPaise: MoneyPaise,
        txnRef: String?,
        verificationSource: VerificationSource,
        nowEpoch: Long,
    ): ExpenseIntent {
        if (current.state != ExpenseState.HANDOFF_LAUNCHED && current.state != ExpenseState.PENDING_BANK) {
            throw IllegalStateTransitionException(
                "Cannot confirm success from state ${current.state}",
            )
        }
        require(finalAmountPaise.value > 0L) {
            "Confirmed payment amount must be greater than ₹0"
        }

        return current.copy(
            amountPaise = finalAmountPaise,
            state = ExpenseState.CONFIRMED_SUCCESS,
            verificationSource = verificationSource,
            upiTxnRef = txnRef?.trim()?.takeIf { it.isNotEmpty() } ?: current.upiTxnRef,
            reflectionDueAt = current.reflectionDueAt ?: computeReflectionDueAt(current, nowEpoch),
            updatedAt = nowEpoch,
            resolvedAt = nowEpoch,
        )
    }

    fun markPendingBank(
        current: ExpenseIntent,
        finalAmountPaise: MoneyPaise,
        nowEpoch: Long,
    ): ExpenseIntent {
        if (current.state != ExpenseState.HANDOFF_LAUNCHED) {
            throw IllegalStateTransitionException(
                "Cannot mark PENDING_BANK from state ${current.state}",
            )
        }

        return current.copy(
            amountPaise = finalAmountPaise,
            state = ExpenseState.PENDING_BANK,
            updatedAt = nowEpoch,
        )
    }

    fun markFailed(
        current: ExpenseIntent,
        nowEpoch: Long,
    ): ExpenseIntent {
        if (current.state != ExpenseState.HANDOFF_LAUNCHED && current.state != ExpenseState.PENDING_BANK) {
            throw IllegalStateTransitionException(
                "Cannot mark CONFIRMED_FAILED from state ${current.state}",
            )
        }

        return current.copy(
            state = ExpenseState.CONFIRMED_FAILED,
            updatedAt = nowEpoch,
            resolvedAt = nowEpoch,
        )
    }

    fun pauseAndSkip(
        current: ExpenseIntent,
        amountPaise: MoneyPaise,
        nowEpoch: Long,
    ): ExpenseIntent {
        if (current.state != ExpenseState.DRAFT && current.state != ExpenseState.HANDOFF_LAUNCHED) {
            throw IllegalStateTransitionException(
                "Cannot mark PAUSED_SKIPPED from state ${current.state}",
            )
        }

        return current.copy(
            amountPaise = amountPaise,
            state = ExpenseState.PAUSED_SKIPPED,
            reflectionDueAt = null,
            updatedAt = nowEpoch,
            resolvedAt = nowEpoch,
        )
    }

    fun recordReflectionVerdict(
        current: ExpenseIntent,
        verdict: ReflectionVerdict,
        nowEpoch: Long,
    ): ExpenseIntent {
        if (current.state != ExpenseState.CONFIRMED_SUCCESS) {
            throw IllegalStateTransitionException(
                "Reflections are only valid for CONFIRMED_SUCCESS expenses, got ${current.state}",
            )
        }
        if (current.reflectionVerdict != null) {
            throw IllegalStateTransitionException(
                "Reflection verdict already recorded for expense ${current.id}",
            )
        }

        return current.copy(
            reflectionVerdict = verdict,
            reflectionRespondedAt = nowEpoch,
            updatedAt = nowEpoch,
        )
    }

    fun updateFutureMeNote(
        current: ExpenseIntent,
        futureMeNote: String?,
        reflectionDelayDays: Int,
        nowEpoch: Long,
    ): ExpenseIntent {
        if (current.state != ExpenseState.CONFIRMED_SUCCESS) {
            throw IllegalStateTransitionException(
                "Future Me note can only be set after confirmation (CONFIRMED_SUCCESS), got ${current.state}",
            )
        }
        require(reflectionDelayDays == 7 || reflectionDelayDays == 30) {
            "Reflection delay must be 7 or 30 days, got $reflectionDelayDays"
        }
        val cleanNote = futureMeNote?.trim()?.takeIf { it.isNotEmpty() }
        val baseEpoch = current.resolvedAt ?: nowEpoch
        val dueAt = if (cleanNote != null) {
            baseEpoch + TimeUnit.DAYS.toMillis(reflectionDelayDays.toLong())
        } else {
            null
        }

        return current.copy(
            futureMeNote = cleanNote,
            reflectionDelayDays = reflectionDelayDays,
            reflectionDueAt = dueAt,
            updatedAt = nowEpoch,
        )
    }

    fun saveSpendContext(
        current: ExpenseIntent,
        reason: String,
        spentOn: String?,
        savingAlternative: String?,
        nowEpoch: Long,
    ): ExpenseIntent {
        if (current.state != ExpenseState.CONFIRMED_SUCCESS) {
            throw IllegalStateTransitionException(
                "Spend reflection can only be saved after confirmation (CONFIRMED_SUCCESS), got ${current.state}",
            )
        }
        val cleanReason = reason.trim()
        require(cleanReason.isNotEmpty()) { "Reason cannot be empty" }
        val cleanSpentOn = spentOn?.trim()?.takeIf { it.isNotEmpty() }
        val cleanAlt = savingAlternative?.trim()?.takeIf { it.isNotEmpty() }

        return current.copy(
            reason = cleanReason,
            spentOn = cleanSpentOn,
            savingAlternative = cleanAlt,
            futureMeNote = null,
            reflectionDueAt = null,
            updatedAt = nowEpoch,
        )
    }

    fun updateReason(
        current: ExpenseIntent,
        reason: String,
        nowEpoch: Long,
    ): ExpenseIntent {
        val cleanReason = reason.trim()
        require(cleanReason.isNotEmpty()) { "Reason cannot be empty" }
        return current.copy(
            reason = cleanReason,
            updatedAt = nowEpoch,
        )
    }

    private fun computeReflectionDueAt(intent: ExpenseIntent, resolvedEpoch: Long): Long? {
        if (intent.futureMeNote.isNullOrBlank()) return null
        return resolvedEpoch + TimeUnit.DAYS.toMillis(intent.reflectionDelayDays.toLong())
    }
}

