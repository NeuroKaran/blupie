package com.blupie.app.ui.insights

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.blupie.app.core.common.Clock
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.VerificationSource
import com.blupie.app.data.local.db.BlupieDatabase
import com.blupie.app.data.local.entity.CategoryEntity
import com.blupie.app.data.local.entity.ExpenseIntentEntity
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.data.repository.ExpenseRepositoryImpl
import com.blupie.app.domain.statemachine.ExpenseStateMachine
import com.blupie.app.platform.ai.FakeAiInferenceRuntime
import com.blupie.app.platform.export.CsvVaultExporter
import com.blupie.app.platform.upi.UpiAppDiscovery
import com.blupie.app.ui.vault.LedgerVaultViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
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
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class InsightsViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val zone = ZoneId.systemDefault()
    private val fixedDate = LocalDate.of(2026, 12, 9)
    private val fixedMillis = fixedDate.atTime(14, 0).atZone(zone).toInstant().toEpochMilli()

    private lateinit var db: BlupieDatabase
    private lateinit var expenseRepo: ExpenseRepositoryImpl
    private lateinit var prefsStore: UserPreferencesDataStore
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BlupieDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(testDispatcher),
            produceFile = { tempFolder.newFile("insights_test_prefs.preferences_pb") },
        )
        prefsStore = UserPreferencesDataStore(dataStore)
        expenseRepo = ExpenseRepositoryImpl(
            db = db,
            expenseDao = db.expenseDao(),
            handoffAttemptDao = db.handoffAttemptDao(),
            stateMachine = ExpenseStateMachine(),
            clock = object : Clock {
                override fun nowMillis(): Long = fixedMillis
            },
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `current month shows bars from 1st to today with today selected`() = runTest(testDispatcher) {
        val viewModel = InsightsViewModel(
            expenseRepository = expenseRepo,
            clock = object : Clock {
                override fun nowMillis(): Long = fixedMillis
            },
        )
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.selectedMonth).isEqualTo(YearMonth.of(2026, 12))
        assertThat(state.isCurrentMonth).isTrue()
        assertThat(state.weeklyBars).hasSize(9)
        assertThat(state.weeklyBars.first().date).isEqualTo(LocalDate.of(2026, 12, 1))
        assertThat(state.weeklyBars.last().date).isEqualTo(fixedDate)
        assertThat(state.selectedDayIndex).isEqualTo(8)

        collectJob.cancel()
    }

    @Test
    fun `navigating to past month shows full month and resets selection to 1st`() = runTest(testDispatcher) {
        val viewModel = InsightsViewModel(
            expenseRepository = expenseRepo,
            clock = object : Clock {
                override fun nowMillis(): Long = fixedMillis
            },
        )
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.onPreviousMonth()
        advanceUntilIdle()

        val novState = viewModel.uiState.value
        assertThat(novState.selectedMonth).isEqualTo(YearMonth.of(2026, 11))
        assertThat(novState.isCurrentMonth).isFalse()
        assertThat(novState.weeklyBars).hasSize(30)
        assertThat(novState.weeklyBars.first().date).isEqualTo(LocalDate.of(2026, 11, 1))
        assertThat(novState.weeklyBars.last().date).isEqualTo(LocalDate.of(2026, 11, 30))
        assertThat(novState.selectedDayIndex).isEqualTo(0)

        viewModel.onSelectDayBar(14)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.selectedDayIndex).isEqualTo(14)

        viewModel.onPreviousMonth()
        advanceUntilIdle()
        val octState = viewModel.uiState.value
        assertThat(octState.selectedMonth).isEqualTo(YearMonth.of(2026, 10))
        assertThat(octState.weeklyBars).hasSize(31)
        assertThat(octState.selectedDayIndex).isEqualTo(0)

        viewModel.onNextMonth()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.selectedMonth).isEqualTo(YearMonth.of(2026, 11))
        assertThat(viewModel.uiState.value.selectedDayIndex).isEqualTo(0)

        viewModel.onNextMonth()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.selectedMonth).isEqualTo(YearMonth.of(2026, 12))
        assertThat(viewModel.uiState.value.isCurrentMonth).isTrue()
        assertThat(viewModel.uiState.value.selectedDayIndex).isEqualTo(8)

        collectJob.cancel()
    }

    @Test
    fun `selecting a date filters history items to that date`() = runTest(testDispatcher) {
        db.categoryDao().insertAllIgnore(
            listOf(
                CategoryEntity(
                    id = "food",
                    name = "Food",
                    iconKey = "food",
                    isSystem = true,
                    sortOrder = 0,
                ),
            ),
        )
        val dec8 = LocalDate.of(2026, 12, 8).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val dec9 = LocalDate.of(2026, 12, 9).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        db.expenseDao().upsert(
            ExpenseIntentEntity(
                id = "e1",
                reason = "Dec 8 Dinner",
                futureMeNote = null,
                categoryId = "food",
                amountPaise = MoneyPaise(250_00L).value,
                recipientName = null,
                recipientVpa = null,
                state = ExpenseState.CONFIRMED_SUCCESS,
                verificationSource = VerificationSource.MANUAL_NO_HANDOFF,
                handoffMode = HandoffMode.NONE,
                upiAppPackage = null,
                upiTxnRef = null,
                reflectionDelayDays = 3,
                reflectionDueAt = null,
                reflectionVerdict = null,
                reflectionRespondedAt = null,
                createdAt = dec8,
                updatedAt = dec8,
                resolvedAt = dec8,
            ),
        )
        db.expenseDao().upsert(
            ExpenseIntentEntity(
                id = "e2",
                reason = "Dec 9 Fuel",
                futureMeNote = null,
                categoryId = "food",
                amountPaise = MoneyPaise(50_00L).value,
                recipientName = null,
                recipientVpa = null,
                state = ExpenseState.CONFIRMED_SUCCESS,
                verificationSource = VerificationSource.MANUAL_NO_HANDOFF,
                handoffMode = HandoffMode.NONE,
                upiAppPackage = null,
                upiTxnRef = null,
                reflectionDelayDays = 3,
                reflectionDueAt = null,
                reflectionVerdict = null,
                reflectionRespondedAt = null,
                createdAt = dec9,
                updatedAt = dec9,
                resolvedAt = dec9,
            ),
        )

        val ledgerVm = LedgerVaultViewModel(
            expenseRepository = expenseRepo,
            prefsStore = prefsStore,
            csvExporter = CsvVaultExporter(context),
            upiAppDiscovery = UpiAppDiscovery(context),
            aiInferenceRuntime = FakeAiInferenceRuntime(),
        )
        val collectJob = backgroundScope.launch { ledgerVm.historyState.collect() }
        advanceUntilIdle()

        assertThat(ledgerVm.historyState.value.items.map { it.expense.id })
            .containsExactly("e2", "e1")

        ledgerVm.onDateSelected(LocalDate.of(2026, 12, 8))
        advanceUntilIdle()
        assertThat(ledgerVm.historyState.value.items.map { it.expense.id })
            .containsExactly("e1")

        ledgerVm.onDateSelected(LocalDate.of(2026, 12, 9))
        advanceUntilIdle()
        assertThat(ledgerVm.historyState.value.items.map { it.expense.id })
            .containsExactly("e2")

        collectJob.cancel()
    }
}
