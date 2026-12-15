package com.blupie.app.platform.ai

import android.net.Uri
import com.blupie.app.core.ai.BuiltGroundedPrompt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow

class FakeAiInferenceRuntime(
    initialModel: ModelFileInfo? = null,
) : AiInferenceRuntime {

    private val _modelInfo = MutableStateFlow(initialModel)
    override val modelInfo: StateFlow<ModelFileInfo?> = _modelInfo.asStateFlow()

    private val _importProgress = MutableStateFlow<Float?>(null)
    override val importProgress: StateFlow<Float?> = _importProgress.asStateFlow()

    private val _status = MutableStateFlow<AiEngineStatus>(
        if (initialModel != null) {
            AiEngineStatus.Unloaded(initialModel.displayName, initialModel.sizeBytes)
        } else {
            AiEngineStatus.ModelMissing
        },
    )
    override val status: StateFlow<AiEngineStatus> = _status.asStateFlow()

    var recordedPrompts: MutableList<BuiltGroundedPrompt> = mutableListOf()
    var scriptedChunks: List<String> = listOf("You spent ", "₹250 on Food.")
    var scriptedFailure: String? = null
    var unloadCount: Int = 0
    var touchCount: Int = 0
    var cancelCount: Int = 0

    override suspend fun refreshModelAvailability() = Unit

    override suspend fun importModel(uri: Uri): Result<ModelFileInfo> =
        Result.failure(UnsupportedOperationException("Not used in fake"))

    override suspend fun deleteLocalModelCopy() {
        _modelInfo.value = null
        _status.value = AiEngineStatus.ModelMissing
    }

    override fun generateStream(prompt: BuiltGroundedPrompt): Flow<AiGenerationEvent> = flow {
        recordedPrompts.add(prompt)
        val info = _modelInfo.value
        if (info == null) {
            emit(AiGenerationEvent.Failed("No model connected"))
            return@flow
        }
        _status.value = AiEngineStatus.Loading(info.displayName)
        _status.value = AiEngineStatus.Generating(info.displayName)

        val failure = scriptedFailure
        if (failure != null) {
            emit(AiGenerationEvent.Failed(failure))
            _status.value = AiEngineStatus.Ready(info.displayName, 150, 800L)
            return@flow
        }

        val sb = StringBuilder()
        for (chunk in scriptedChunks) {
            sb.append(chunk)
            emit(AiGenerationEvent.TokenDelta(sb.toString()))
        }
        emit(AiGenerationEvent.Completed(sb.toString(), durationMs = 420L))
        _status.value = AiEngineStatus.Ready(info.displayName, 150, 800L)
    }

    override fun cancelActiveGeneration() {
        cancelCount += 1
    }

    override suspend fun unloadNow(reason: String) {
        unloadCount += 1
        val info = _modelInfo.value
        _status.value = if (info != null) {
            AiEngineStatus.Unloaded(info.displayName, info.sizeBytes)
        } else {
            AiEngineStatus.ModelMissing
        }
    }

    override fun touchActivity() {
        touchCount += 1
    }

    override fun onTrimMemory(level: Int) = Unit
}

