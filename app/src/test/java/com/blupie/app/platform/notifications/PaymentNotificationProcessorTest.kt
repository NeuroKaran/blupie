package com.blupie.app.platform.notifications

import android.content.Context
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.blupie.app.core.common.Clock
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.VerificationSource
import com.blupie.app.data.local.db.BlupieDatabase
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.data.repository.CategoryRepositoryImpl
import com.blupie.app.data.repository.ExpenseRepositoryImpl
import com.blupie.app.domain.statemachine.ExpenseStateMachine
import com.blupie.app.platform.upi.ScannedQrContextStore
import com.blupie.app.platform.workers.BlupieWorkScheduler
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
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

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PaymentNotificationProcessorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: BlupieDatabase
    private lateinit var prefsStore: UserPreferencesDataStore
    private lateinit var expenseRepo: ExpenseRepositoryImpl
    private lateinit var categoryRepo: CategoryRepositoryImpl
    private lateinit var qrStore: ScannedQrContextStore
    private lateinit var processor: PaymentNotificationProcessor
    private lateinit var queryExecutor: ExecutorService
    private lateinit var txExecutor: ExecutorService
    private var nowEpoch = 1_700_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("blupie_notification_cache", Context.MODE_PRIVATE).edit().clear().apply()
        runCatching {
            androidx.work.WorkManager.initialize(
                context,
                androidx.work.Configuration.Builder().build(),
            )
        }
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
            produceFile = { tempFolder.newFile("notif_processor_prefs.preferences_pb") },
        )
        prefsStore = UserPreferencesDataStore(dataStore)
        val clock = object : Clock {
            override fun nowMillis(): Long = nowEpoch
        }
        expenseRepo = ExpenseRepositoryImpl(
            db = db,
            expenseDao = db.expenseDao(),
            handoffAttemptDao = db.handoffAttemptDao(),
            stateMachine = ExpenseStateMachine(),
            clock = clock,
        )
        qrStore = ScannedQrContextStore(context)
        processor = PaymentNotificationProcessor(
            context = context,
            expenseRepository = expenseRepo,
            categoryRepository = categoryRepo,
            prefsStore = prefsStore,
            scannedQrContextStore = qrStore,
            workScheduler = BlupieWorkScheduler(context),
            clock = clock,
        )
    }

    @After
    fun tearDown() {
        shadowOf(Looper.getMainLooper()).idle()
        db.close()
        queryExecutor.shutdown()
        txExecutor.shutdown()
    }

    @Test
    fun `open-amount pending handoff is automatically confirmed when UPI notification arrives`() = runTest(testDispatcher) {
        val draft = expenseRepo.createDraft(
            reason = "Afternoon coffee",
            categoryId = "food",
            futureMeNote = null,
            reflectionDelayDays = 7,
        )
        expenseRepo.launchHandoff(
            expenseId = draft.id,
            amountPaise = MoneyPaise.ZERO,
            recipientVpa = "cafe@okaxis",
            recipientName = null,
            handoffMode = HandoffMode.UPI_CHOOSER_URI,
            upiPackage = "CHOOSER",
        )
        prefsStore.setActiveHandoffId(draft.id)

        val outcome = processor.processNotification(
            packageName = "com.google.android.apps.nbu.paisa.user",
            notificationKey = "gpay|1",
            title = "Paid ₹180",
            text = "You paid ₹180.00 to Blue Tokai via HDFC Bank. UTR: 500112233445",
        )

        assertThat(outcome).isInstanceOf(NotificationProcessOutcome.ReconciledHandoff::class.java)
        val updated = expenseRepo.getById(draft.id)!!
        assertThat(updated.state).isEqualTo(ExpenseState.CONFIRMED_SUCCESS)
        assertThat(updated.amountPaise).isEqualTo(MoneyPaise(18_000L))
        assertThat(updated.recipientName).isEqualTo("Blue Tokai")
        assertThat(updated.upiTxnRef).isEqualTo("500112233445")
        assertThat(updated.verificationSource).isEqualTo(VerificationSource.NOTIFICATION_AUTO_CAPTURED)
        assertThat(prefsStore.getActiveHandoffId()).isNull()
    }

    @Test
    fun `standalone payment outside Blupie is auto-logged and duplicate bank notification is suppressed`() = runTest(testDispatcher) {
        val first = processor.processNotification(
            packageName = "money.super.payments",
            notificationKey = "super|10",
            title = "Paid ₹340 to Swiggy",
            text = "UPI Ref 411122223333",
        )
        assertThat(first).isInstanceOf(NotificationProcessOutcome.AutoLogged::class.java)
        val logged = (first as NotificationProcessOutcome.AutoLogged).expense
        assertThat(logged.amountPaise).isEqualTo(MoneyPaise(34_000L))
        assertThat(logged.categoryId).isEqualTo("food")
        assertThat(logged.verificationSource).isEqualTo(VerificationSource.NOTIFICATION_AUTO_CAPTURED)

        // Bank app posts debit alert 5 seconds later for the same ₹340 transaction
        nowEpoch += 5_000L
        val second = processor.processNotification(
            packageName = "com.snapwork.hdfc",
            notificationKey = "hdfc|99",
            title = "HDFC Bank",
            text = "Debited Rs. 340.00 from A/C XX4321 for UPI",
        )
        assertThat(second).isEqualTo(NotificationProcessOutcome.Duplicate)

        val all = expenseRepo.observeLedger("", null).first()
        assertThat(all).hasSize(1)
    }

    @Test
    fun `respects user disable toggle for notification auto-capture`() = runTest(testDispatcher) {
        prefsStore.setNotificationAutoCaptureEnabled(false)

        val outcome = processor.processNotification(
            packageName = "com.phonepe.app",
            notificationKey = "phonepe|1",
            title = "Paid ₹250 to Zomato",
            text = "Payment Successful",
        )
        assertThat(outcome).isEqualTo(NotificationProcessOutcome.Ignored)
        assertThat(expenseRepo.observeLedger("", null).first()).isEmpty()
    }
}

