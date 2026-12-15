package com.blupie.app.platform.workers

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.domain.repository.ExpenseRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class AbandonedHandoffWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val expenseRepository: ExpenseRepository,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val expenseId = inputData.getString(KEY_EXPENSE_ID) ?: return Result.success()
        val expense = expenseRepository.getById(expenseId) ?: return Result.success()
        if (expense.state == ExpenseState.HANDOFF_LAUNCHED) {
            val amountLabel = expense.amountPaise
                .takeIf { it.value > 0L }
                ?.toRupeesFormatted(alwaysShowPaise = false)
            BlupieNotifications.postAbandonedHandoffNotification(
                context = applicationContext,
                expenseId = expense.id,
                reason = expense.reason,
                amountFormatted = amountLabel,
            )
        }
        return Result.success()
    }

    companion object {
        const val KEY_EXPENSE_ID = "expense_id"
    }
}

