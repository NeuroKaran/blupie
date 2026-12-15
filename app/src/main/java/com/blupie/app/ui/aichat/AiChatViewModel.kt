package com.blupie.app.ui.aichat

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.ai.ContextCompactor
import com.blupie.app.core.ai.GroundedFinancialContextBuilder
import com.blupie.app.core.common.Clock
import com.blupie.app.core.common.CoroutineDispatchers
import com.blupie.app.core.model.AiChatMessage
import com.blupie.app.core.model.AiChatSession
import com.blupie.app.core.model.AiChatSessionPreview
import com.blupie.app.core.model.AiMessageRole
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.domain.repository.AiChatRepository
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.platform.ai.AiEngineStatus
import com.blupie.app.platform.ai.AiGenerationEvent
import com.blupie.app.platform.ai.AiInferenceRuntime
import com.blupie.app.platform.ai.ModelFileInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface PendingDeleteAction {
    data class SingleChat(val sessionId: String, val title: String) : PendingDeleteAction
    data object AllChats : PendingDeleteAction
    data object ResetCurrentContext : PendingDeleteAction
}

data class AiChatUiState(
    val activeSession: AiChatSession? = null,
    val messages: List<AiChatMessage> = emptyList(),
    val sessionPreviews: List<AiChatSessionPreview> = emptyList(),
    val inputText: String = "",
    val streamingText: String? = null,
    val streamingSessionId: String? = null,
    val isGenerating: Boolean = false,
    val engineStatus: AiEngineStatus = AiEngineStatus.ModelMissing,
    val modelInfo: ModelFileInfo? = null,
    val importProgress: Float? = null,
    val errorMessage: String? = null,
    val pendingDelete: PendingDeleteAction? = null,
    val isHistorySheetVisible: Boolean = false,
)

private data class ChatInputTransientState(
    val inputText: String,
    val streamingText: String?,
    val streamingSessionId: String?,
    val isGenerating: Boolean,
    val errorMessage: String?,
    val pendingDelete: PendingDeleteAction?,
    val isHistorySheetVisible: Boolean,
)

private data class ChatRuntimeSnapshot(
    val engineStatus: AiEngineStatus,
    val modelInfo: ModelFileInfo?,
    val importProgress: Float?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AiChatViewModel @Inject constructor(
    private val aiChatRepository: AiChatRepository,
    private val expenseRepository: ExpenseRepository,
    private val prefsStore: UserPreferencesDataStore,
    private val aiRuntime: AiInferenceRuntime,
    private val dispatchers: CoroutineDispatchers,
    private val clock: Clock,
) : ViewModel() {

    private val activeSessionId = MutableStateFlow<String?>(null)
    private val inputText = MutableStateFlow("")
    private val streamingText = MutableStateFlow<String?>(null)
    private val streamingSessionId = MutableStateFlow<String?>(null)
    private val isGenerating = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val pendingDelete = MutableStateFlow<PendingDeleteAction?>(null)
    private val isHistorySheetVisible = MutableStateFlow(false)

    private var generationJob: Job? = null

    init {
        viewModelScope.launch {
            aiRuntime.refreshModelAvailability()
            val savedSessionId = prefsStore.preferences.first().activeAiSessionId
            if (!savedSessionId.isNullOrBlank()) {
                val existing = aiChatRepository.getSession(savedSessionId)
                if (existing != null) {
                    activeSessionId.value = existing.id
                }
            }
        }
    }

    private val activeSessionFlow = activeSessionId.flatMapLatest { id ->
        if (id == null) flowOf(null) else aiChatRepository.observeSession(id)
    }

    private val messagesFlow = activeSessionId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else aiChatRepository.observeMessages(id)
    }

    private val transientFlow = combine(
        combine(inputText, streamingText, streamingSessionId, isGenerating) { text, stream, streamSid, gen ->
            Quad(text, stream, streamSid, gen)
        },
        combine(errorMessage, pendingDelete, isHistorySheetVisible) { err, del, sheet ->
            Triple(err, del, sheet)
        },
    ) { left, right ->
        ChatInputTransientState(
            inputText = left.first,
            streamingText = left.second,
            streamingSessionId = left.third,
            isGenerating = left.fourth,
            errorMessage = right.first,
            pendingDelete = right.second,
            isHistorySheetVisible = right.third,
        )
    }

    private val runtimeFlow = combine(
        aiRuntime.status,
        aiRuntime.modelInfo,
        aiRuntime.importProgress,
    ) { status, info, progress ->
        ChatRuntimeSnapshot(status, info, progress)
    }

    val uiState: StateFlow<AiChatUiState> = combine(
        activeSessionFlow,
        messagesFlow,
        aiChatRepository.observeSessionPreviews(),
        transientFlow,
        runtimeFlow,
    ) { session, messages, previews, transient, runtime ->
        val showStreamingForThisSession =
            transient.isGenerating && transient.streamingSessionId == session?.id
        AiChatUiState(
            activeSession = session,
            messages = messages,
            sessionPreviews = previews.filter { it.messageCount > 0 },
            inputText = transient.inputText,
            streamingText = if (showStreamingForThisSession) transient.streamingText else null,
            streamingSessionId = transient.streamingSessionId,
            isGenerating = transient.isGenerating,
            engineStatus = runtime.engineStatus,
            modelInfo = runtime.modelInfo,
            importProgress = runtime.importProgress,
            errorMessage = transient.errorMessage,
            pendingDelete = transient.pendingDelete,
            isHistorySheetVisible = transient.isHistorySheetVisible,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AiChatUiState(),
    )

    fun onScreenResumed() {
        viewModelScope.launch {
            aiRuntime.refreshModelAvailability()
            aiRuntime.touchActivity()
        }
    }

    fun onInputChanged(value: String) {
        inputText.value = value
        if (errorMessage.value != null) {
            errorMessage.value = null
        }
        aiRuntime.touchActivity()
    }

    fun sendSuggestedPrompt(prompt: String) {
        if (isGenerating.value) return
        inputText.value = prompt
        sendCurrentMessage()
    }

    fun sendCurrentMessage() {
        val rawPrompt = inputText.value.trim()
        if (rawPrompt.isEmpty() || isGenerating.value) return

        aiRuntime.touchActivity()
        inputText.value = ""
        errorMessage.value = null

        generationJob = viewModelScope.launch {
            isGenerating.value = true
            var targetSessionId: String? = null
            var latestPartial = ""
            var latestGroundingSummary = ""

            try {
                val existingSession = activeSessionId.value?.let { aiChatRepository.getSession(it) }
                val session = existingSession ?: aiChatRepository.createSession(
                    title = ContextCompactor.deriveSessionTitle("New chat", rawPrompt),
                ).also { created ->
                    activeSessionId.value = created.id
                    prefsStore.setActiveAiSessionId(created.id)
                }
                targetSessionId = session.id
                streamingSessionId.value = session.id
                streamingText.value = ""

                // Fetch prior history BEFORE appending current user prompt
                val priorRecent = aiChatRepository.getRecentMessages(session.id, limit = 2)

                aiChatRepository.appendMessage(
                    sessionId = session.id,
                    role = AiMessageRole.USER,
                    content = rawPrompt,
                )

                val allExpenses = withContext(dispatchers.default) {
                    expenseRepository.getAllForExport()
                }
                val instantReply = GroundedFinancialContextBuilder.tryBuildInstantSmallTalkReply(
                    userQuestion = rawPrompt,
                    allExpenses = allExpenses,
                    nowMillis = clock.nowMillis(),
                )
                if (instantReply != null) {
                    aiChatRepository.appendMessage(
                        sessionId = session.id,
                        role = AiMessageRole.ASSISTANT,
                        content = instantReply,
                        groundingSummary = "Instant · Ledger summary",
                        generationMs = 1L,
                    )
                    return@launch
                }

                val builtPrompt = withContext(dispatchers.default) {
                    GroundedFinancialContextBuilder.build(
                        userQuestion = rawPrompt,
                        allExpenses = allExpenses,
                        nowMillis = clock.nowMillis(),
                        session = session,
                        recentMessages = priorRecent,
                    )
                }
                latestGroundingSummary = builtPrompt.groundingSummary

                aiRuntime.generateStream(builtPrompt).collect { event ->
                    when (event) {
                        is AiGenerationEvent.TokenDelta -> {
                            latestPartial = event.accumulatedText
                            streamingText.value = event.accumulatedText
                        }
                        is AiGenerationEvent.Completed -> {
                            aiChatRepository.appendMessage(
                                sessionId = session.id,
                                role = AiMessageRole.ASSISTANT,
                                content = event.finalText,
                                groundingSummary = builtPrompt.groundingSummary,
                                generationMs = event.durationMs,
                            )
                            val updatedMemory = ContextCompactor.compactMemory(
                                previousTopic = session.activeTopic,
                                newTopic = builtPrompt.topicTag,
                                userQuestion = rawPrompt,
                                assistantResponse = event.finalText,
                                rollingFactLine = builtPrompt.rollingFactLine,
                            )
                            val updatedTitle = ContextCompactor.deriveSessionTitle(
                                currentTitle = session.title,
                                firstUserQuestion = rawPrompt,
                            )
                            aiChatRepository.updateSessionMemory(
                                sessionId = session.id,
                                title = updatedTitle,
                                rollingMemory = updatedMemory,
                                activeTopic = builtPrompt.topicTag,
                            )
                        }
                        is AiGenerationEvent.Failed -> {
                            if (event.message == "Generation stopped." && latestPartial.isNotBlank()) {
                                aiChatRepository.appendMessage(
                                    sessionId = session.id,
                                    role = AiMessageRole.ASSISTANT,
                                    content = latestPartial.trimEnd() + "\n\n_(Stopped)_",
                                    groundingSummary = latestGroundingSummary.ifBlank { null },
                                )
                            } else {
                                errorMessage.value = event.message
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                if (latestPartial.isNotBlank() && targetSessionId != null) {
                    aiChatRepository.appendMessage(
                        sessionId = targetSessionId,
                        role = AiMessageRole.ASSISTANT,
                        content = latestPartial.trimEnd(),
                        groundingSummary = latestGroundingSummary.ifBlank { null },
                    )
                } else {
                    errorMessage.value = t.message ?: "Unable to complete response."
                }
            } finally {
                streamingText.value = null
                streamingSessionId.value = null
                isGenerating.value = false
            }
        }
    }

    fun stopGenerating() {
        aiRuntime.cancelActiveGeneration()
    }

    fun unloadModelNow() {
        viewModelScope.launch {
            aiRuntime.unloadNow("User manual unload")
        }
    }

    fun importModelFromUri(uri: Uri) {
        viewModelScope.launch {
            errorMessage.value = null
            aiRuntime.importModel(uri).onFailure { err ->
                errorMessage.value = err.message ?: "Model import failed."
            }
        }
    }

    fun startNewChat() {
        if (isGenerating.value) stopGenerating()
        generationJob?.cancel()
        viewModelScope.launch {
            activeSessionId.value = null
            prefsStore.setActiveAiSessionId(null)
            isHistorySheetVisible.value = false
            errorMessage.value = null
            aiRuntime.touchActivity()
        }
    }

    fun selectSession(sessionId: String) {
        if (isGenerating.value) stopGenerating()
        generationJob?.cancel()
        viewModelScope.launch {
            activeSessionId.value = sessionId
            prefsStore.setActiveAiSessionId(sessionId)
            isHistorySheetVisible.value = false
            errorMessage.value = null
            aiRuntime.touchActivity()
        }
    }

    fun setHistorySheetVisible(visible: Boolean) {
        isHistorySheetVisible.value = visible
        if (visible) aiRuntime.touchActivity()
    }

    fun requestDeleteCurrentChat() {
        val current = uiState.value.activeSession ?: return
        pendingDelete.value = PendingDeleteAction.SingleChat(current.id, current.title)
    }

    fun requestDeleteSession(sessionId: String, title: String) {
        pendingDelete.value = PendingDeleteAction.SingleChat(sessionId, title)
    }

    fun requestDeleteAllChats() {
        pendingDelete.value = PendingDeleteAction.AllChats
    }

    fun requestResetCurrentContext() {
        val current = uiState.value.activeSession ?: return
        if (current.rollingMemory.isBlank() && current.activeTopic.isNullOrBlank()) return
        pendingDelete.value = PendingDeleteAction.ResetCurrentContext
    }

    fun dismissPendingDelete() {
        pendingDelete.value = null
    }

    fun confirmPendingDelete() {
        val action = pendingDelete.value ?: return
        pendingDelete.value = null

        viewModelScope.launch {
            when (action) {
                is PendingDeleteAction.SingleChat -> {
                    if (isGenerating.value && streamingSessionId.value == action.sessionId) {
                        stopGenerating()
                        generationJob?.cancel()
                    }
                    aiChatRepository.deleteSession(action.sessionId)
                    if (activeSessionId.value == action.sessionId) {
                        activeSessionId.value = null
                        prefsStore.setActiveAiSessionId(null)
                    }
                }
                PendingDeleteAction.AllChats -> {
                    if (isGenerating.value) {
                        stopGenerating()
                        generationJob?.cancel()
                    }
                    aiChatRepository.deleteAllSessions()
                    activeSessionId.value = null
                    prefsStore.setActiveAiSessionId(null)
                    isHistorySheetVisible.value = false
                }
                PendingDeleteAction.ResetCurrentContext -> {
                    val current = uiState.value.activeSession ?: return@launch
                    aiChatRepository.updateSessionMemory(
                        sessionId = current.id,
                        title = current.title,
                        rollingMemory = "",
                        activeTopic = null,
                    )
                }
            }
        }
    }

    fun dismissError() {
        errorMessage.value = null
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)

