package com.blupie.app.ui.handoff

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
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.validation.UpiValidator
import com.blupie.app.data.local.db.BlupieDatabase
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.data.repository.CategoryRepositoryImpl
import com.blupie.app.data.repository.ExpenseRepositoryImpl
import com.blupie.app.domain.statemachine.ExpenseStateMachine
import com.blupie.app.platform.qr.QrCodeExporter
import com.blupie.app.platform.qr.QrPayloadDecoder
import com.blupie.app.platform.upi.ScannedQrContextStore
import com.blupie.app.platform.upi.UpiAppDiscovery
import com.blupie.app.platform.upi.UpiHandoffLauncher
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
class HandoffViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: BlupieDatabase
    private lateinit var prefsStore: UserPreferencesDataStore
    private lateinit var expenseRepo: ExpenseRepositoryImpl
    private lateinit var qrStore: ScannedQrContextStore
    private lateinit var launcher: UpiHandoffLauncher
    private lateinit var discovery: UpiAppDiscovery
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
        installFakeUpiApp("com.phonepe.app", "PhonePe")

        queryExecutor = Executors.newSingleThreadExecutor()
        txExecutor = Executors.newSingleThreadExecutor()
        db = Room.inMemoryDatabaseBuilder(context, BlupieDatabase::class.java)
            .allowMainThreadQueries()
            .setTransactionExecutor(txExecutor)
            .setQueryExecutor(queryExecutor)
            .build()
        runBlocking { CategoryRepositoryImpl(db.categoryDao()).ensureDefaultCategories() }
        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(testDispatcher),
            produceFile = { tempFolder.newFile("handoff_prefs.preferences_pb") },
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
        qrStore = ScannedQrContextStore(context)
        launcher = UpiHandoffLauncher(context)
        discovery = UpiAppDiscovery(context)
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
    fun `static signed QR without preset amount defaults to UPI Link and launches raw URI unmodified`() = runTest(testDispatcher) {
        val draft = expenseRepo.createDraft("Chai", "food", null, 7)
        val raw = "upi://pay?pa=Q123@ybl&pn=Tea%20Shop&mc=5411&mode=02&sign=MEUCIabc"
        val staticSignedQr = UpiValidator.parseUpiQr(raw).getOrThrow()
        qrStore.put(draft.id, staticSignedQr)
        expenseRepo.updateDraftDetails(draft.id, MoneyPaise.ZERO, staticSignedQr.payeeVpa, staticSignedQr.payeeName)

        val vm = HandoffViewModel(
            savedStateHandle = SavedStateHandle(mapOf("expenseId" to draft.id)),
            expenseRepository = expenseRepo,
            prefsStore = prefsStore,
            upiAppDiscovery = discovery,
            upiHandoffLauncher = launcher,
            scannedQrContextStore = qrStore,
            workScheduler = BlupieWorkScheduler(context),
            dispatchers = testDispatchers,
        )

        val state = awaitLoaded(vm)
        assertThat(state.hasSignedQrConflict).isFalse()
        assertThat(state.selectedMode).isEqualTo(HandoffMode.UPI_CHOOSER_URI)

        vm.effects.test {
            vm.onLaunchUpi()
            advanceUntilIdle()
            val effect = awaitItem() as HandoffEffect.LaunchForResult
            @Suppress("DEPRECATION")
            val targetIntent = effect.intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            assertThat(targetIntent?.data?.toString()).isEqualTo(raw)
        }
    }

    @Test
    fun `signed static QR automatically selects Mode A with installed UPI app and launches cleanly`() = runTest(testDispatcher) {
        val draft = expenseRepo.createDraft("Tea", "food", null, 7)
        val staticSignedQr = UpiValidator.parseUpiQr(
            "upi://pay?pa=Q123@ybl&pn=Tea%20Shop&mc=5411&sign=MEUCIabc",
        ).getOrThrow()
        qrStore.put(draft.id, staticSignedQr)
        expenseRepo.updateDraftDetails(draft.id, MoneyPaise(2_000L), staticSignedQr.payeeVpa, staticSignedQr.payeeName)

        val vm = HandoffViewModel(
            savedStateHandle = SavedStateHandle(mapOf("expenseId" to draft.id)),
            expenseRepository = expenseRepo,
            prefsStore = prefsStore,
            upiAppDiscovery = discovery,
            upiHandoffLauncher = launcher,
            scannedQrContextStore = qrStore,
            workScheduler = BlupieWorkScheduler(context),
            dispatchers = testDispatchers,
        )

        val state = awaitLoaded(vm)
        assertThat(state.hasSignedQrConflict).isTrue()
        assertThat(state.selectedMode).isEqualTo(HandoffMode.APP_LAUNCH_ONLY)
        assertThat(state.selectedPackage).isEqualTo("com.phonepe.app")

        vm.effects.test {
            vm.onLaunchUpi()
            advanceUntilIdle()
            val effect = awaitItem()
            assertThat(effect).isInstanceOf(HandoffEffect.LaunchDirect::class.java)
            val direct = effect as HandoffEffect.LaunchDirect
            assertThat(direct.qrPayload).isEqualTo(staticSignedQr.rawUri)
            assertThat(direct.payeeVpa).isEqualTo("Q123@ybl")
            assertThat(direct.amountFormatted).isEqualTo("₹20")
            assertThat(vm.uiState.value.errorMessage).isNull()
        }
    }

    @Test
    fun `failed Mode B attempt defaults retry to Mode A while keeping QR context`() = runTest(testDispatcher) {
        val draft = expenseRepo.createDraft("Groceries", "shopping", null, 7)
        val unsignedQr = UpiValidator.parseUpiQr("upi://pay?pa=store@okaxis&pn=Store").getOrThrow()
        qrStore.put(draft.id, unsignedQr)
        expenseRepo.launchHandoff(
            expenseId = draft.id,
            amountPaise = MoneyPaise(10_000L),
            recipientVpa = "store@okaxis",
            recipientName = "Store",
            handoffMode = HandoffMode.UPI_CHOOSER_URI,
            upiPackage = UpiHandoffLauncher.SYSTEM_CHOOSER_PKG,
        )
        expenseRepo.markFailed(draft.id)

        val vm = HandoffViewModel(
            savedStateHandle = SavedStateHandle(mapOf("expenseId" to draft.id)),
            expenseRepository = expenseRepo,
            prefsStore = prefsStore,
            upiAppDiscovery = discovery,
            upiHandoffLauncher = launcher,
            scannedQrContextStore = qrStore,
            workScheduler = BlupieWorkScheduler(context),
            dispatchers = testDispatchers,
        )

        val state = awaitLoaded(vm)
        assertThat(state.isRetryAfterFailure).isTrue()
        assertThat(state.selectedMode).isEqualTo(HandoffMode.APP_LAUNCH_ONLY)
        assertThat(state.selectedPackage).isEqualTo("com.phonepe.app")
    }

    @Test
    fun `unsigned merchant QR defaults to Guided QR Pay and still supports switching to UPI Link without mc or tr`() = runTest(testDispatcher) {
        val draft = expenseRepo.createDraft("Coffee", "food", null, 7)
        val unsignedQr = UpiValidator.parseUpiQr("upi://pay?pa=cafe@ybl&pn=Cafe&mc=5814&tr=TR999").getOrThrow()
        qrStore.put(draft.id, unsignedQr)
        expenseRepo.updateDraftDetails(draft.id, MoneyPaise(15_000L), unsignedQr.payeeVpa, unsignedQr.payeeName)

        val vm = HandoffViewModel(
            savedStateHandle = SavedStateHandle(mapOf("expenseId" to draft.id)),
            expenseRepository = expenseRepo,
            prefsStore = prefsStore,
            upiAppDiscovery = discovery,
            upiHandoffLauncher = launcher,
            scannedQrContextStore = qrStore,
            workScheduler = BlupieWorkScheduler(context),
            dispatchers = testDispatchers,
        )

        val state = awaitLoaded(vm)
        assertThat(state.hasSignedQrConflict).isFalse()
        assertThat(state.isLikelyMerchantQr).isTrue()
        assertThat(state.selectedMode).isEqualTo(HandoffMode.APP_LAUNCH_ONLY)
        assertThat(state.qrPayloadForDisplay).isEqualTo(unsignedQr.rawUri)

        vm.onSelectMode(HandoffMode.UPI_CHOOSER_URI)
        assertThat(vm.uiState.value.selectedMode).isEqualTo(HandoffMode.UPI_CHOOSER_URI)

        vm.effects.test {
            vm.onLaunchUpi()
            advanceUntilIdle()
            val effect = awaitItem() as HandoffEffect.LaunchForResult
            @Suppress("DEPRECATION")
            val targetIntent = effect.intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            assertThat(targetIntent?.data?.getQueryParameter("pa")).isEqualTo("cafe@ybl")
            assertThat(targetIntent?.data?.getQueryParameter("mc")).isNull()
            assertThat(targetIntent?.data?.getQueryParameter("tr")).isNull()
        }
    }

    @Test
    fun `qr code exporter renders scannable bitmap and shareable card`() {
        val raw = "upi://pay?pa=shop@okaxis&pn=Shop&am=50.00&sign=abc"
        val qr = QrCodeExporter.generateQrBitmap(raw, sizePx = 256)
        val card = QrCodeExporter.renderShareableQrCard(raw, "Shop", "₹50")

        assertThat(qr).isNotNull()
        assertThat(qr?.width).isEqualTo(256)
        assertThat(card).isNotNull()
        assertThat(card?.width).isEqualTo(860)
        qr?.recycle()
        card?.recycle()
    }

    private suspend fun TestScope.awaitLoaded(vm: HandoffViewModel): HandoffUiState {
        advanceUntilIdle()
        return vm.uiState.first { it.expense != null }
    }

    @Test
    fun `pickPreferredPayload prioritizes upi URI over non-UPI barcodes`() {
        val picked = QrPayloadDecoder.pickPreferredPayload(
            listOf("https://example.com", "  upi://pay?pa=chai@okaxis  "),
        )
        assertThat(picked).isEqualTo("upi://pay?pa=chai@okaxis")
    }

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