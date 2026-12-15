package com.blupie.app.platform.ai

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.net.Uri
import android.util.Log
import com.blupie.app.core.ai.BuiltGroundedPrompt
import com.blupie.app.core.ai.ContextCompactor
import com.blupie.app.core.common.Clock
import com.blupie.app.core.common.CoroutineDispatchers
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.RepetitionPenaltyConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AiEngineStatus {
    data object ModelMissing : AiEngineStatus
    data class Unloaded(val modelName: String, val modelSizeBytes: Long) : AiEngineStatus
    data class Loading(val modelName: String) : AiEngineStatus
    data class Ready(
        val modelName: String,
        val idleSecondsRemaining: Int,
        val availableRamMb: Long,
    ) : AiEngineStatus
    data class Generating(val modelName: String) : AiEngineStatus
    data object Unloading : AiEngineStatus
    data class Error(val message: String, val canRetry: Boolean = true) : AiEngineStatus
}

sealed interface AiGenerationEvent {
    data class TokenDelta(val accumulatedText: String) : AiGenerationEvent
    data class Completed(val finalText: String, val durationMs: Long) : AiGenerationEvent
    data class Failed(val message: String) : AiGenerationEvent
}

interface AiInferenceRuntime {
    val status: StateFlow<AiEngineStatus>
    val modelInfo: StateFlow<ModelFileInfo?>
    val importProgress: StateFlow<Float?>

    suspend fun refreshModelAvailability()
    suspend fun importModel(uri: Uri): Result<ModelFileInfo>
    suspend fun deleteLocalModelCopy()
    fun generateStream(prompt: BuiltGroundedPrompt): Flow<AiGenerationEvent>
    fun cancelActiveGeneration()
    suspend fun unloadNow(reason: String = "Manual unload")
    fun touchActivity()
    fun onTrimMemory(level: Int)
}

/**
 * Manages the on-device LiteRT-LM Gemma 1B runtime strictly on CPU with aggressive memory
 * and main-thread hygiene for 4GB RAM devices (~800MB available RAM):
 * - Runs all native Engine/Conversation init, inference, and teardown off the Main thread (`aiDispatcher`).
 * - Auto-loads on demand only when the user sends a message.
 * - Never initializes GPU (strictly `Backend.CPU(threadCount)` leaving cores free for Android UI).
 * - Uses compact `maxNumTokens = 768` KV cache + fresh per-turn `Conversation` to prevent context rot.
 * - Automatically unloads native weights after 2.5 minutes (150s) of inactivity, 15s in background, or on OS memory pressure.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class LiteRtAiRuntimeManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelLocator: AiModelLocator,
    private val dispatchers: CoroutineDispatchers,
    private val clock: Clock,
) : AiInferenceRuntime {

    private val aiDispatcher = dispatchers.io.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + aiDispatcher)
    private val cancelScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val engineMutex = Mutex()
    private val conversationLock = Any()

    private var engine: Engine? = null
    @Volatile
    private var activeConversation: Conversation? = null
    @Volatile
    private var cancelRequested: Boolean = false
    private var idleTimerJob: Job? = null
    private var backgroundUnloadJob: Job? = null

    private val _modelInfo = MutableStateFlow<ModelFileInfo?>(null)
    override val modelInfo: StateFlow<ModelFileInfo?> = _modelInfo.asStateFlow()

    private val _importProgress = MutableStateFlow<Float?>(null)
    override val importProgress: StateFlow<Float?> = _importProgress.asStateFlow()

    private val _status = MutableStateFlow<AiEngineStatus>(AiEngineStatus.ModelMissing)
    override val status: StateFlow<AiEngineStatus> = _status.asStateFlow()

    override suspend fun refreshModelAvailability() {
        val resolved = modelLocator.resolveAvailableModel()
        _modelInfo.value = resolved
        if (engine == null) {
            _status.value = if (resolved != null) {
                AiEngineStatus.Unloaded(resolved.displayName, resolved.sizeBytes)
            } else {
                AiEngineStatus.ModelMissing
            }
        }
    }

    override suspend fun importModel(uri: Uri): Result<ModelFileInfo> {
        unloadNow(reason = "Replacing model")
        _importProgress.value = 0f
        val result = modelLocator.importModelFromUri(uri) { progress ->
            _importProgress.value = progress
        }
        _importProgress.value = null
        result.onSuccess { info ->
            _modelInfo.value = info
            _status.value = AiEngineStatus.Unloaded(info.displayName, info.sizeBytes)
        }.onFailure { err ->
            _status.value = AiEngineStatus.Error(
                message = err.message ?: "Failed to import model file.",
                canRetry = true,
            )
        }
        return result
    }

    override suspend fun deleteLocalModelCopy() {
        unloadNow(reason = "Model removed")
        modelLocator.deleteManagedInternalModel()
        refreshModelAvailability()
    }

    override fun generateStream(prompt: BuiltGroundedPrompt): Flow<AiGenerationEvent> = channelFlow {
        cancelIdleAndBackgroundTimers()
        cancelRequested = false

        val startMs = clock.nowMillis()
        var conversation: Conversation? = null
        val accumulated = StringBuilder()
        try {
            val loadedEngine = ensureEngineLoadedLocked()
            if (cancelRequested) {
                send(AiGenerationEvent.Failed("Generation stopped."))
                return@channelFlow
            }
            val info = _modelInfo.value
                ?: throw IllegalStateException("No .litertlm model file found.")

            _status.value = AiEngineStatus.Generating(info.displayName)

            val isCompactModel = info.displayName.contains("270m", ignoreCase = true) ||
                info.sizeBytes < COMPACT_MODEL_THRESHOLD_BYTES

            val conversationConfig = ConversationConfig(
                systemInstruction = Contents.of(prompt.systemInstruction),
                samplerConfig = if (isCompactModel) {
                    SamplerConfig(
                        topK = 1,
                        topP = 1.0,
                        temperature = 0.0,
                        seed = 0,
                    )
                } else {
                    SamplerConfig(
                        topK = 8,
                        topP = 0.85,
                        temperature = 0.15,
                        seed = 0,
                    )
                },
                maxOutputToken = if (isCompactModel) MAX_OUTPUT_TOKENS_COMPACT else MAX_OUTPUT_TOKENS,
                thinkingConfig = ThinkingConfig(enableThinking = false),
            )

            var lastEmitMs = 0L
            engineMutex.withLock {
                if (cancelRequested) {
                    send(AiGenerationEvent.Failed("Generation stopped."))
                    return@channelFlow
                }
                val conv = loadedEngine.createConversation(conversationConfig)
                synchronized(conversationLock) {
                    conversation = conv
                    activeConversation = conv
                }
                if (cancelRequested) {
                    send(AiGenerationEvent.Failed("Generation stopped."))
                    return@channelFlow
                }
                conv.sendMessageAsync(
                    message = Message.user(prompt.userPrompt),
                    repetitionPenaltyConfig = if (isCompactModel) {
                        RepetitionPenaltyConfig(
                            repetitionPenalty = 1.12f,
                            windowSize = 32,
                        )
                    } else {
                        null
                    },
                )
                    .collect { chunk ->
                        if (cancelRequested) {
                            synchronized(conversationLock) {
                                runCatching {
                                    if (conv.isAlive) conv.cancelProcess()
                                }
                            }
                            return@collect
                        }
                        val chunkText = chunk.contents.contents
                            .filterIsInstance<Content.Text>()
                            .joinToString("") { it.text }
                        if (chunkText.isNotEmpty()) {
                            accumulated.append(chunkText)
                            val now = clock.nowMillis()
                            if (now - lastEmitMs >= STREAM_EMIT_INTERVAL_MS) {
                                lastEmitMs = now
                                val clean = ContextCompactor.sanitizeAssistantOutput(accumulated.toString())
                                send(AiGenerationEvent.TokenDelta(clean))
                            }
                        }
                    }
            }

            val finalClean = ContextCompactor.sanitizeAssistantOutput(accumulated.toString()).trim()
            val durationMs = (clock.nowMillis() - startMs).coerceAtLeast(1L)
            when {
                cancelRequested -> {
                    if (finalClean.isNotEmpty()) {
                        send(AiGenerationEvent.TokenDelta(finalClean))
                    }
                    send(AiGenerationEvent.Failed("Generation stopped."))
                }
                finalClean.isEmpty() -> {
                    send(
                        AiGenerationEvent.Failed(
                            "The model returned an empty response. Try asking a shorter or clearer question.",
                        ),
                    )
                }
                else -> {
                    send(AiGenerationEvent.Completed(finalClean, durationMs))
                }
            }
        } catch (ce: CancellationException) {
            cancelActiveGeneration()
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "LiteRT-LM generation error", t)
            val isCancelled = cancelRequested || t.message?.contains("cancel", ignoreCase = true) == true
            if (isCancelled && accumulated.isNotEmpty()) {
                val partialClean = ContextCompactor.sanitizeAssistantOutput(accumulated.toString()).trim()
                if (partialClean.isNotEmpty()) {
                    runCatching { send(AiGenerationEvent.TokenDelta(partialClean)) }
                }
            }
            val msg = when {
                t is OutOfMemoryError -> "Device RAM ran out while running AI. Unloading model to keep Blupie stable."
                isCancelled -> "Generation stopped."
                else -> t.message ?: "Unable to run on-device AI."
            }
            if (t is OutOfMemoryError) {
                runCatching { unloadNow("OOM recovery") }
            }
            send(AiGenerationEvent.Failed(msg))
        } finally {
            val toClose = synchronized(conversationLock) {
                val c = activeConversation ?: conversation
                activeConversation = null
                c
            }
            runCatching {
                if (toClose != null && toClose.isAlive) {
                    toClose.close()
                }
            }
            if (engine != null) {
                val info = _modelInfo.value
                if (info != null) {
                    _status.value = AiEngineStatus.Ready(
                        modelName = info.displayName,
                        idleSecondsRemaining = (IDLE_UNLOAD_TIMEOUT_MS / 1000L).toInt(),
                        availableRamMb = readAvailableRamMb(),
                    )
                    scheduleIdleUnload()
                }
            }
        }
    }.flowOn(aiDispatcher)

    override fun cancelActiveGeneration() {
        cancelRequested = true
        cancelScope.launch {
            synchronized(conversationLock) {
                val conv = activeConversation
                if (conv != null && conv.isAlive) {
                    runCatching { conv.cancelProcess() }
                }
            }
        }
    }

    override suspend fun unloadNow(reason: String) {
        cancelIdleAndBackgroundTimers()
        if (engine == null) {
            refreshModelAvailability()
            return
        }
        _status.value = AiEngineStatus.Unloading
        cancelActiveGeneration()
        withContext(aiDispatcher) {
            engineMutex.withLock {
                val toClose = synchronized(conversationLock) {
                    val c = activeConversation
                    activeConversation = null
                    c
                }
                runCatching {
                    if (toClose != null && toClose.isAlive) {
                        toClose.cancelProcess()
                        toClose.close()
                    }
                }
                runCatching { engine?.close() }
                engine = null
            }
        }
        Log.d(TAG, "Unloaded LiteRT-LM engine ($reason)")
        refreshModelAvailability()
    }

    override fun touchActivity() {
        if (engine != null && _status.value is AiEngineStatus.Ready) {
            backgroundUnloadJob?.cancel()
            scheduleIdleUnload()
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        if (engine == null) return
        when {
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                if (_status.value !is AiEngineStatus.Generating) {
                    scheduleBackgroundUnload()
                }
            }
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                if (_status.value !is AiEngineStatus.Generating) {
                    scope.launch { unloadNow("OS memory pressure ($level)") }
                }
            }
        }
    }

    private suspend fun ensureEngineLoadedLocked(): Engine = engineMutex.withLock {
        engine?.let { return@withLock it }

        val resolved = _modelInfo.value ?: modelLocator.resolveAvailableModel()
        _modelInfo.value = resolved
        val model = resolved ?: throw IllegalStateException(
            "Connect gemma3-1b-it-int4.litertlm before chatting.",
        )

        val memInfo = readMemoryInfo()
        val availMb = memInfo.availMem / (1024L * 1024L)
        if (memInfo.lowMemory) {
            throw IllegalStateException(
                "System RAM is critically low (${availMb}MB free). Close background apps and try again.",
            )
        }

        _status.value = AiEngineStatus.Loading(model.displayName)
        Log.d(TAG, "Loading ${model.displayName} strictly on CPU (${optimalCpuThreads()} threads), availRAM=${availMb}MB")

        runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }

        val config = EngineConfig(
            modelPath = model.file.absolutePath,
            backend = Backend.CPU(threadCount = optimalCpuThreads()),
            maxNumTokens = MAX_CONTEXT_TOKENS,
            cacheDir = context.cacheDir.absolutePath,
        )

        val newEngine = Engine(config)
        try {
            newEngine.initialize()
        } catch (t: Throwable) {
            runCatching { newEngine.close() }
            throw t
        }
        engine = newEngine
        newEngine
    }

    private fun scheduleIdleUnload() {
        idleTimerJob?.cancel()
        idleTimerJob = scope.launch {
            val totalSeconds = (IDLE_UNLOAD_TIMEOUT_MS / 1000L).toInt()
            var cachedAvailRamMb = readAvailableRamMb()
            for (remaining in totalSeconds downTo 1) {
                val info = _modelInfo.value
                if (engine == null || info == null) return@launch
                if (remaining % RAM_POLL_INTERVAL_SECONDS == 0) {
                    cachedAvailRamMb = readAvailableRamMb()
                }
                if (_status.value is AiEngineStatus.Ready) {
                    _status.value = AiEngineStatus.Ready(
                        modelName = info.displayName,
                        idleSecondsRemaining = remaining,
                        availableRamMb = cachedAvailRamMb,
                    )
                }
                delay(1_000L)
            }
            unloadNow("Idle timeout (${IDLE_UNLOAD_TIMEOUT_MS / 1000L}s)")
        }
    }

    private fun scheduleBackgroundUnload() {
        backgroundUnloadJob?.cancel()
        backgroundUnloadJob = scope.launch {
            delay(BACKGROUND_UNLOAD_DELAY_MS)
            if (engine != null && _status.value !is AiEngineStatus.Generating) {
                unloadNow("App backgrounded")
            }
        }
    }

    private fun cancelIdleAndBackgroundTimers() {
        idleTimerJob?.cancel()
        idleTimerJob = null
        backgroundUnloadJob?.cancel()
        backgroundUnloadJob = null
    }

    /**
     * Leaves CPU headroom for Android's UI/RenderThread and avoids scheduling XNNPACK barriers
     * onto slow LITTLE cores on heterogeneous 4GB RAM SoCs.
     */
    private fun optimalCpuThreads(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        return when {
            cores <= 6 -> 2
            else -> 3
        }
    }

    private fun readMemoryInfo(): ActivityManager.MemoryInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }

    private fun readAvailableRamMb(): Long =
        readMemoryInfo().availMem / (1024L * 1024L)

    companion object {
        private const val TAG = "BlupieAiRuntime"
        const val IDLE_UNLOAD_TIMEOUT_MS = 150_000L // 2.5 minutes idle auto-unload
        private const val BACKGROUND_UNLOAD_DELAY_MS = 15_000L // 15s grace when app leaves foreground
        private const val MAX_CONTEXT_TOKENS = 768 // Lean KV-cache for 800MB free RAM devices
        private const val MAX_OUTPUT_TOKENS = 180
        private const val MAX_OUTPUT_TOKENS_COMPACT = 120
        private const val COMPACT_MODEL_THRESHOLD_BYTES = 400_000_000L
        private const val STREAM_EMIT_INTERVAL_MS = 80L
        private const val RAM_POLL_INTERVAL_SECONDS = 15
    }
}
