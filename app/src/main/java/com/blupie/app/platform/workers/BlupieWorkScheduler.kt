package com.blupie.app.platform.workers

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BlupieWorkScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    fun scheduleAbandonedHandoff(expenseId: String) {
        val request = OneTimeWorkRequestBuilder<AbandonedHandoffWorker>()
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setInputData(workDataOf(AbandonedHandoffWorker.KEY_EXPENSE_ID to expenseId))
            .build()

        workManager.enqueueUniqueWork(
            uniqueHandoffWorkName(expenseId),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancelAbandonedHandoff(expenseId: String) {
        workManager.cancelUniqueWork(uniqueHandoffWorkName(expenseId))
    }

    fun scheduleDailyReflectionCheck() {
        val now = ZonedDateTime.now()
        var target = now.withHour(20).withMinute(0).withSecond(0).withNano(0)
        if (!target.isAfter(now)) {
            target = target.plusDays(1)
        }
        val initialDelayMinutes = Duration.between(now, target).toMinutes().coerceAtLeast(1L)

        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<FutureMeReflectionWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_REFLECTION_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    companion object {
        private const val UNIQUE_REFLECTION_WORK = "blupie_daily_future_me_reflections"
        fun uniqueHandoffWorkName(expenseId: String): String = "handoff_$expenseId"
    }
}

