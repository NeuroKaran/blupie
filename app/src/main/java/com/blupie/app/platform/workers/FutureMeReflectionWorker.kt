package com.blupie.app.platform.workers

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.blupie.app.core.common.Clock
import com.blupie.app.domain.repository.ExpenseRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class FutureMeReflectionWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val expenseRepository: ExpenseRepository,
    private val clock: Clock,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val due = expenseRepository.getDueReflections(clock.nowMillis())
        if (due.isNotEmpty()) {
            val firstNote = due.first().futureMeNote.orEmpty().ifBlank { due.first().reason }
            BlupieNotifications.postDueReflectionsNotification(
                context = applicationContext,
                dueCount = due.size,
                previewNote = firstNote,
            )
        }
        return Result.success()
    }
}

