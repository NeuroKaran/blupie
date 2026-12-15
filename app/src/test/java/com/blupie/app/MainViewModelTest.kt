package com.blupie.app

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.blupie.app.core.common.Clock
import com.blupie.app.data.local.db.BlupieDatabase
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.data.repository.ExpenseRepositoryImpl
import com.blupie.app.domain.statemachine.ExpenseStateMachine
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class MainViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var db: BlupieDatabase
    private lateinit var prefsStore: UserPreferencesDataStore
    private lateinit var expenseRepo: ExpenseRepositoryImpl

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BlupieDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(testDispatcher),
            produceFile = { tempFolder.newFile("test_prefs.preferences_pb") },
        )
        prefsStore = UserPreferencesDataStore(dataStore)
        expenseRepo = ExpenseRepositoryImpl(
            db = db,
            expenseDao = db.expenseDao(),
            handoffAttemptDao = db.handoffAttemptDao(),
            stateMachine = ExpenseStateMachine(),
            clock = object : Clock {
                override fun nowMillis(): Long = 1_700_000_000_000L
            },
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `cold start stays unlocked when app lock is disabled`() = runTest(testDispatcher) {
        val viewModel = MainViewModel(prefsStore, expenseRepo)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.isReady).isTrue()
        assertThat(state.biometricLockEnabled).isFalse()
        assertThat(state.isUnlocked).isTrue()
    }

    @Test
    fun `cold start is locked when app lock is enabled`() = runTest(testDispatcher) {
        prefsStore.setBiometricLockEnabled(true)
        advanceUntilIdle()

        val viewModel = MainViewModel(prefsStore, expenseRepo)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.isReady).isTrue()
        assertThat(state.biometricLockEnabled).isTrue()
        assertThat(state.isUnlocked).isFalse()
        assertThat(state.hasPromptedForCurrentLock).isFalse()
    }

    @Test
    fun `enabling app lock keeps current session unlocked and locks on background unless handoff active`() = runTest(testDispatcher) {
        val viewModel = MainViewModel(prefsStore, expenseRepo)
        advanceUntilIdle()

        // Enabling app lock in Settings must not immediately lock the user out
        prefsStore.setBiometricLockEnabled(true)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.biometricLockEnabled).isTrue()
        assertThat(viewModel.uiState.value.isUnlocked).isTrue()

        // Active UPI handoff should suppress background lock so payment return flow is uninterrupted
        prefsStore.setActiveHandoffId("exp-123")
        viewModel.lockOnBackgroundIfEnabled()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isUnlocked).isTrue()

        // Without an active handoff, backgrounding locks the app and resets prompt state
        prefsStore.setActiveHandoffId(null)
        viewModel.lockOnBackgroundIfEnabled()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isUnlocked).isFalse()
        assertThat(viewModel.uiState.value.hasPromptedForCurrentLock).isFalse()

        viewModel.markPromptedForCurrentLock()
        assertThat(viewModel.uiState.value.hasPromptedForCurrentLock).isTrue()

        viewModel.onUnlocked()
        assertThat(viewModel.uiState.value.isUnlocked).isTrue()
        assertThat(viewModel.uiState.value.hasPromptedForCurrentLock).isFalse()
    }
}
