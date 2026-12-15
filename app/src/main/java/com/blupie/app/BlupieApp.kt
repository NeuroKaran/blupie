package com.blupie.app

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.blupie.app.domain.repository.CategoryRepository
import com.blupie.app.platform.ai.AiInferenceRuntime
import com.blupie.app.platform.workers.BlupieNotifications
import com.blupie.app.platform.workers.BlupieWorkScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class BlupieApp : Application(), Configuration.Provider {
    @Inject lateinit var categoryRepository: CategoryRepository
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var workScheduler: BlupieWorkScheduler
    @Inject lateinit var aiInferenceRuntime: AiInferenceRuntime

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        BlupieNotifications.createChannels(this)
        appScope.launch {
            categoryRepository.ensureDefaultCategories()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::aiInferenceRuntime.isInitialized) {
            aiInferenceRuntime.onTrimMemory(level)
        }
    }
}
