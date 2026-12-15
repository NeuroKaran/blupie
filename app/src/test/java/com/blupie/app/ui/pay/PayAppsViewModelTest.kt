package com.blupie.app.ui.pay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.blupie.app.core.common.Clock
import com.blupie.app.core.common.CoroutineDispatchers
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.data.local.db.BlupieDatabase
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.data.repository.CategoryRepositoryImpl
import com.blupie.app.data.repository.ExpenseRepositoryImpl
import com.blupie.app.domain.statemachine.ExpenseStateMachine
import com.blupie.app.platform.upi.DiscoveredUpiApp
import com.blupie.app.platform.upi.UpiAppDiscovery
import com.blupie.app.platform.workers.BlupieWorkScheduler
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PayAppsViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: BlupieDatabase
    private lateinit var prefsStore: UserPreferencesDataStore
    private lateinit var categoryRepo: CategoryRepositoryImpl
    private lateinit var expenseRepo: ExpenseRepositoryImpl
    private lateinit var discovery: UpiAppDiscovery
    private lateinit var workScheduler: BlupieWorkScheduler
    private lateinit var queryExecutor: ExecutorService
    private lateinit var txExecutor: ExecutorService
    private val testDispatchers = object : CoroutineDispatchers {
        override val io = testDispatcher
        override val default = testDispatcher
        override val main = testDispatcher
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        runCatching {
            androidx.work.WorkManager.initialize(
                context,
                androidx.work.Configuration.Builder().build(),
            )
        }
        installFakeUpiApp("com.google.android.apps.nbu.paisa.user", "Google Pay")
        installFakeUpiApp("com.phonepe.app", "PhonePe")

        queryExecutor = Executors.newSingleThreadExecutor()
        txExecutor = Executors.newSingleThreadExecutor()
        db = Room.inMemoryDatabaseBuilder(context, BlupieDatabase::class.java)
            .allowMainThreadQueries()
            .setTransactionExecutor(txExecutor)
            .setQueryExecutor(queryExecutor)
            .build()
        categoryRepo = CategoryRepositoryImpl(db.categoryDao())
        runBlocking { categoryRepo.ensureDefaultCategories() }

        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(testDispatcher),
            produceFile = { tempFolder.newFile("pay_apps_prefs.preferences_pb") },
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
        discovery = UpiAppDiscovery(context)
        workScheduler = BlupieWorkScheduler(context)
    }

    @After
    fun tearDown() {
        shadowOf(Looper.getMainLooper()).idle()
        db.close()
        queryExecutor.shutdown()
        txExecutor.shutdown()
        Dispatchers.resetMain()
    }

    @Test
    fun `loads installed launchable UPI apps with default app prioritized first`() = runTest(testDispatcher) {
        prefsStore.setDefaultUpiPackage("com.phonepe.app")
        advanceUntilIdle()

        val vm = createViewModel()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.apps.map { it.packageName }).containsExactly(
            "com.phonepe.app",
            "com.google.android.apps.nbu.paisa.user",
        ).inOrder()
    }

    @Test
    fun `selecting app creates HANDOFF_LAUNCHED expense sets activeHandoffId and emits LaunchApp`() = runTest(testDispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()

        val target = vm.uiState.value.apps.first { it.packageName == "com.phonepe.app" }
        vm.effects.test {
            vm.onSelectApp(target)
            advanceUntilIdle()
            val effect = awaitItem() as PayAppsEffect.LaunchApp
            assertThat(effect.appLabel).isEqualTo("PhonePe")
            assertThat(effect.intent.`package` ?: effect.intent.component?.packageName).isEqualTo("com.phonepe.app")

            val saved = expenseRepo.getById(effect.expenseId)
            assertThat(saved).isNotNull()
            assertThat(saved?.state).isEqualTo(ExpenseState.HANDOFF_LAUNCHED)
            assertThat(saved?.amountPaise).isEqualTo(MoneyPaise.ZERO)
            assertThat(saved?.handoffMode).isEqualTo(HandoffMode.APP_LAUNCH_ONLY)
            assertThat(saved?.upiAppPackage).isEqualTo("com.phonepe.app")
            assertThat(prefsStore.getActiveHandoffId()).isEqualTo(effect.expenseId)
        }
        assertThat(prefsStore.preferences.first().defaultUpiPkg).isEqualTo("com.phonepe.app")
    }

    @Test
    fun `retryId reuses failed expense for new handoff`() = runTest(testDispatcher) {
        val draft = expenseRepo.createDraft("Paid via PhonePe", "other", null, 7)
        expenseRepo.launchHandoff(draft.id, MoneyPaise.ZERO, null, null, HandoffMode.APP_LAUNCH_ONLY, "com.phonepe.app")
        expenseRepo.markFailed(draft.id)

        val vm = createViewModel(retryId = draft.id)
        advanceUntilIdle()

        val target = vm.uiState.value.apps.first { it.packageName == "com.google.android.apps.nbu.paisa.user" }
        vm.effects.test {
            vm.onSelectApp(target)
            advanceUntilIdle()
            val effect = awaitItem() as PayAppsEffect.LaunchApp
            assertThat(effect.expenseId).isEqualTo(draft.id)

            val reloaded = expenseRepo.getById(draft.id)
            assertThat(reloaded?.state).isEqualTo(ExpenseState.HANDOFF_LAUNCHED)
            assertThat(reloaded?.upiAppPackage).isEqualTo("com.google.android.apps.nbu.paisa.user")
        }
    }

    @Test
    fun `onLaunchFailed clears activeHandoffId removes fresh draft and shows error`() = runTest(testDispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()

        val target = vm.uiState.value.apps.first { it.packageName == "com.phonepe.app" }
        var createdId = ""
        vm.effects.test {
            vm.onSelectApp(target)
            advanceUntilIdle()
            createdId = (awaitItem() as PayAppsEffect.LaunchApp).expenseId
        }

        vm.onLaunchFailed(createdId, "PhonePe")
        advanceUntilIdle()

        assertThat(prefsStore.getActiveHandoffId()).isNull()
        assertThat(expenseRepo.getById(createdId)).isNull()
        assertThat(vm.uiState.value.errorMessage).isEqualTo("Could not open PhonePe.")
    }

    @Test
    fun `selecting unlaunchable app sets concise error`() = runTest(testDispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()

        vm.onSelectApp(
            DiscoveredUpiApp(
                packageName = "com.missing.upi",
                label = "MissingPay",
                icon = null,
                handlesUpiPayUri = false,
                hasLaunchIntent = true,
            ),
        )
        assertThat(vm.uiState.value.errorMessage).isEqualTo("Could not open MissingPay.")
    }

    private fun createViewModel(retryId: String = ""): PayAppsViewModel =
        PayAppsViewModel(
            savedStateHandle = SavedStateHandle(mapOf("retryId" to retryId)),
            context = context,
            upiAppDiscovery = discovery,
            expenseRepository = expenseRepo,
            categoryRepository = categoryRepo,
            prefsStore = prefsStore,
            workScheduler = workScheduler,
            dispatchers = testDispatchers,
        )

    private fun installFakeUpiApp(pkg: String, label: String) {
        val shadowPm = shadowOf(context.packageManager)
        val component = ComponentName(pkg, "$pkg.MainActivity")
        shadowPm.addActivityIfNotPresent(component)
        shadowPm.getInternalMutablePackageInfo(pkg)?.applicationInfo?.nonLocalizedLabel = label
        shadowPm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }
}

