package com.blupie.app.ui.intentcapture

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.model.Category
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.domain.repository.CategoryRepository
import com.blupie.app.domain.repository.ExpenseRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class IntentCaptureUiState(
    val reason: String = "",
    val selectedCategoryId: String = "food",
    val reflectionDelayDays: Int = 7,
    val isManualLog: Boolean = false,
    val scanAfter: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
) {
    val canProceed: Boolean get() = reason.trim().isNotEmpty() && !isSubmitting
}

sealed interface IntentCaptureEffect {
    data class DraftCreated(
        val expenseId: String,
        val isManualLog: Boolean,
        val scanAfter: Boolean,
    ) : IntentCaptureEffect
}

@HiltViewModel
class IntentCaptureViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    categoryRepository: CategoryRepository,
    private val expenseRepository: ExpenseRepository,
    private val prefsStore: UserPreferencesDataStore,
) : ViewModel() {

    private val initialManual: Boolean = savedStateHandle.get<Boolean>("manual") ?: false
    private val initialScanAfter: Boolean = savedStateHandle.get<Boolean>("scanAfter") ?: false

    val categories: StateFlow<List<Category>> = categoryRepository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _uiState = MutableStateFlow(
        IntentCaptureUiState(
            isManualLog = initialManual,
            scanAfter = initialScanAfter,
        ),
    )
    val uiState: StateFlow<IntentCaptureUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<IntentCaptureEffect>()
    val effects = _effects.asSharedFlow()

    init {
        viewModelScope.launch {
            val defaultDays = prefsStore.preferences.first().defaultReflectionDays
            _uiState.update { it.copy(reflectionDelayDays = defaultDays) }
        }
    }

    fun onReasonChanged(value: String) {
        _uiState.update { it.copy(reason = value, errorMessage = null) }
    }

    fun onCategorySelected(categoryId: String) {
        _uiState.update { it.copy(selectedCategoryId = categoryId) }
    }

    fun onSubmit() {
        val current = _uiState.value
        if (!current.canProceed) {
            _uiState.update { it.copy(errorMessage = "Write a brief reason before continuing.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            runCatching {
                expenseRepository.createDraft(
                    reason = current.reason,
                    categoryId = current.selectedCategoryId,
                    futureMeNote = null,
                    reflectionDelayDays = current.reflectionDelayDays,
                )
            }.onSuccess { draft ->
                _uiState.update { it.copy(isSubmitting = false) }
                _effects.emit(
                    IntentCaptureEffect.DraftCreated(
                        expenseId = draft.id,
                        isManualLog = current.isManualLog,
                        scanAfter = current.scanAfter,
                    ),
                )
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = err.message ?: "Unable to create draft.",
                    )
                }
            }
        }
    }
}

