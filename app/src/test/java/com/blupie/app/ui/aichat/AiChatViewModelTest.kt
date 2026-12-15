package com.blupie.app.ui.aichat

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.blupie.app.core.common.Clock
import com.blupie.app.core.common.CoroutineDispatchers
import com.blupie.app.core.model.AiMessageRole
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.data.local.db.BlupieDatabase
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.data.repository.AiChatRepositoryImpl
import com.blupie.app.data.repository.CategoryRepositoryImpl
import com.blupie.app.data.repository.ExpenseRepositoryImpl
import com.blupie.app.domain.statemachine.ExpenseStateMachine
import com.blupie.app.platform.ai.FakeAiInferenceRuntime
import com.blupie.app.platform.ai.ModelFileInfo
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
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
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class AiChatViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private var currentTime = 1_765_000_000_000L

    private lateinit var db: BlupieDatabase
    private lateinit var expenseRepo: ExpenseRepositoryImpl
    private lateinit var aiChatRepo: AiChatRepositoryImpl
    private lateinit var prefsStore: UserPreferencesDataStore
    private lateinit var fakeRuntime: FakeAiInferenceRuntime
    private lateinit var viewModel: AiChatViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BlupieDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()

        val clock = object : Clock {
            override fun nowMillis(): Long = currentTime
        }
        runBlocking {
            CategoryRepositoryImpl(db.categoryDao()).ensureDefaultCategories()
        }
        expenseRepo = ExpenseRepositoryImpl(
            db = db,
            expenseDao = db.expenseDao(),
            handoffAttemptDao = db.handoffAttemptDao(),
            stateMachine = ExpenseStateMachine(),
            clock = clock,
        )
        aiChatRepo = AiChatRepositoryImpl(
            aiChatDao = db.aiChatDao(),
            clock = clock,
        )
        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(testDispatcher),
            produceFile = { tempFolder.newFile("ai_chat_test_prefs.preferences_pb") },
        )
        prefsStore = UserPreferencesDataStore(dataStore)
        val modelFile = tempFolder.newFile("gemma3-1b-it-int4.litertlm")
        fakeRuntime = FakeAiInferenceRuntime(
            initialModel = ModelFileInfo(
                file = modelFile,
                displayName = "gemma3-1b-it-int4.litertlm",
                sizeBytes = 584_417_280L,
                isManagedInternalCopy = true,
            ),
        )
        val dispatchers = object : CoroutineDispatchers {
            override val io: CoroutineDispatcher = testDispatcher
            override val default: CoroutineDispatcher = testDispatcher
            override val main: CoroutineDispatcher = testDispatcher
        }
        viewModel = AiChatViewModel(
            aiChatRepository = aiChatRepo,
            expenseRepository = expenseRepo,
            prefsStore = prefsStore,
            aiRuntime = fakeRuntime,
            dispatchers = dispatchers,
            clock = clock,
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `sending message auto-loads runtime, streams response, and compacts memory`() = runTest(testDispatcher) {
        val draft = expenseRepo.createDraft("Filter coffee", "food", null, 7)
        expenseRepo.logManualSpend(draft.id, MoneyPaise(25_000L), null, "Cafe")

        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.onInputChanged("How much did I spend on food?")
        viewModel.sendCurrentMessage()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.messages).hasSize(2)
        assertThat(state.messages[0].role).isEqualTo(AiMessageRole.USER)
        assertThat(state.messages[1].role).isEqualTo(AiMessageRole.ASSISTANT)
        assertThat(state.messages[1].content).isEqualTo("You spent ₹250 on Food.")
        assertThat(state.messages[1].groundingSummary).isNotEmpty()
        assertThat(state.activeSession?.rollingMemory).isNotEmpty()
        assertThat(state.activeSession?.activeTopic).contains("Food")
        assertThat(fakeRuntime.recordedPrompts).hasSize(1)
        assertThat(fakeRuntime.recordedPrompts.first().userPrompt).contains("₹250")

        collectJob.cancel()
    }

    @Test
    fun `delete chat requires explicit confirmation and cascades cleanly`() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.sendSuggestedPrompt("Where did my money go?")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.messages).hasSize(2)

        // Request delete -> pending confirmation only, nothing deleted yet
        viewModel.requestDeleteCurrentChat()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.pendingDelete).isInstanceOf(PendingDeleteAction.SingleChat::class.java)
        assertThat(viewModel.uiState.value.messages).hasSize(2)

        // Dismiss -> stays intact
        viewModel.dismissPendingDelete()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.pendingDelete).isNull()
        assertThat(viewModel.uiState.value.messages).hasSize(2)

        // Request + Confirm -> session & messages removed
        viewModel.requestDeleteCurrentChat()
        viewModel.confirmPendingDelete()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.activeSession).isNull()
        assertThat(viewModel.uiState.value.messages).isEmpty()
        assertThat(viewModel.uiState.value.sessionPreviews).isEmpty()

        collectJob.cancel()
    }

    @Test
    fun `reset topic memory clears rolling memory while keeping screen messages`() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.sendSuggestedPrompt("Summarize my food spending")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.activeSession?.rollingMemory).isNotEmpty()

        viewModel.requestResetCurrentContext()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.pendingDelete).isEqualTo(PendingDeleteAction.ResetCurrentContext)

        viewModel.confirmPendingDelete()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.activeSession?.rollingMemory).isEmpty()
        assertThat(viewModel.uiState.value.activeSession?.activeTopic).isNull()
        assertThat(viewModel.uiState.value.messages).hasSize(2)

        collectJob.cancel()
    }
}

