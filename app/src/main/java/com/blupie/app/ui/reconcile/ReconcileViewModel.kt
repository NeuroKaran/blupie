package com.blupie.app.ui.reconcile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.VerificationSource
import com.blupie.app.data.prefs.DEFAULT_SPENT_ON_PRESETS
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.platform.upi.ScannedQrContextStore
import com.blupie.app.platform.workers.BlupieWorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ReconcileUiState(
    val expense: ExpenseIntent? = null,
    val editableAmountInput: String = "",
    val txnRefInput: String = "",
    val whyInput: String = "",
    val spentOnInput: String = "Myself",
    val customSpentOnInput: String = "",
    val spentOnPresets: List<String> = DEFAULT_SPENT_ON_PRESETS,
    val savingAlternativeInput: String = "",
    val prefilledStatus: String? = null,
    val isSubmitting: Boolean = false,
    val showRetryChoice: Boolean = false,
    val showPostConfirmQuestions: Boolean = false,
    val errorMessage: String? = null,
) {
    val parsedAmount: MoneyPaise
        get() = runCatching { MoneyPaise.fromRupeesInput(editableAmountInput) ?: MoneyPaise.ZERO }
            .getOrDefault(MoneyPaise.ZERO)

    val canConfirmSuccess: Boolean
        get() = parsedAmount.value > 0L && !isSubmitting

    val canSaveSpendContext: Boolean
        get() = whyInput.trim().length >= 3 &&
            savingAlternativeInput.trim().length >= 3 &&
            !isSubmitting
}

sealed interface ReconcileEffect {
    data object DoneToHome : ReconcileEffect
    data class RetryHandoff(val expenseId: String) : ReconcileEffect
}

@HiltViewModel
class ReconcileViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val expenseRepository: ExpenseRepository,
    private val prefsStore: UserPreferencesDataStore,
    private val workScheduler: BlupieWorkScheduler,
    private val scannedQrContextStore: ScannedQrContextStore,
) : ViewModel() {

    val expenseId: String = checkNotNull(savedStateHandle["expenseId"])

    private val _uiState = MutableStateFlow(ReconcileUiState())
    val uiState: StateFlow<ReconcileUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<ReconcileEffect>()
    val effects = _effects.asSharedFlow()

    init {
        viewModelScope.launch {
            if (prefsStore.getActiveHandoffId() == expenseId) {
                prefsStore.setActiveHandoffId(null)
            }
            val latestAttempt = expenseRepository.getHandoffAttempts(expenseId).firstOrNull()
            combine(
                expenseRepository.observeById(expenseId),
                prefsStore.preferences,
            ) { loaded, prefs -> loaded to prefs }.collect { (loaded, prefs) ->
                if (loaded != null) {
                    _uiState.update { current ->
                        val firstLoad = current.expense == null
                        val defaultWhy = if (loaded.reason.startsWith("Paid via ")) "" else loaded.reason
                        current.copy(
                            expense = loaded,
                            editableAmountInput = if (firstLoad) {
                                formatEditableRupees(loaded.amountPaise)
                            } else {
                                current.editableAmountInput
                            },
                            txnRefInput = if (firstLoad) {
                                loaded.upiTxnRef ?: extractTxnRefFromRaw(latestAttempt?.rawCallbackResponse).orEmpty()
                            } else {
                                current.txnRefInput
                            },
                            whyInput = if (firstLoad) defaultWhy else current.whyInput,
                            spentOnInput = if (firstLoad) {
                                loaded.spentOn ?: prefs.spentOnPresets.firstOrNull() ?: "Myself"
                            } else {
                                current.spentOnInput
                            },
                            spentOnPresets = prefs.spentOnPresets,
                            savingAlternativeInput = if (firstLoad) {
                                loaded.savingAlternative.orEmpty()
                            } else {
                                current.savingAlternativeInput
                            },
                            prefilledStatus = latestAttempt?.parsedCallbackStatus ?: current.prefilledStatus,
                            showRetryChoice = loaded.state == ExpenseState.CONFIRMED_FAILED,
                            showPostConfirmQuestions = loaded.state == ExpenseState.CONFIRMED_SUCCESS,
                        )
                    }
                }
            }
        }
    }

    fun onAmountChanged(raw: String) {
        val sanitized = raw.filter { it.isDigit() || it == '.' }
        val dotCount = sanitized.count { it == '.' }
        if (dotCount > 1) return
        val dotIdx = sanitized.indexOf('.')
        if (dotIdx >= 0 && sanitized.length - dotIdx - 1 > 2) return
        val parsed = runCatching { MoneyPaise.fromRupeesInput(sanitized) }.getOrNull()
        if (parsed != null && parsed.value > MoneyPaise.MAX_UPI_PAISE) {
            _uiState.update { it.copy(errorMessage = "Amount cannot exceed ₹1,00,000") }
            return
        }
        _uiState.update { it.copy(editableAmountInput = sanitized, errorMessage = null) }
    }

    fun onTxnRefChanged(value: String) {
        _uiState.update { it.copy(txnRefInput = value) }
    }

    fun onWhyChanged(value: String) {
        _uiState.update { it.copy(whyInput = value, errorMessage = null) }
    }

    fun onSpentOnSelected(person: String) {
        _uiState.update { it.copy(spentOnInput = person, errorMessage = null) }
    }

    fun onCustomSpentOnChanged(value: String) {
        _uiState.update { it.copy(customSpentOnInput = value, errorMessage = null) }
    }

    fun onSubmitCustomSpentOn() {
        val clean = _uiState.value.customSpentOnInput.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            prefsStore.addSpentOnPreset(clean)
            _uiState.update {
                it.copy(
                    spentOnInput = clean,
                    customSpentOnInput = "",
                    errorMessage = null,
                )
            }
        }
    }

    fun onRemoveSpentOnPreset(person: String) {
        viewModelScope.launch {
            prefsStore.removeSpentOnPreset(person)
            _uiState.update { current ->
                if (current.spentOnInput.equals(person, ignoreCase = true)) {
                    val fallback = current.spentOnPresets.firstOrNull { !it.equals(person, ignoreCase = true) } ?: "Myself"
                    current.copy(spentOnInput = fallback)
                } else {
                    current
                }
            }
        }
    }

    fun onSavingAlternativeChanged(value: String) {
        _uiState.update { it.copy(savingAlternativeInput = value, errorMessage = null) }
    }

    fun onConfirmSuccess() {
        val current = _uiState.value
        val paise = current.parsedAmount
        if (paise.value <= 0L) {
            _uiState.update { it.copy(errorMessage = "Enter an amount above ₹0.") }
            return
        }
        val source = if (current.prefilledStatus == "SUCCESS") {
            VerificationSource.CALLBACK_PREFILLED_USER_CONFIRMED
        } else {
            VerificationSource.USER_CONFIRMED
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            runCatching {
                expenseRepository.confirmSuccess(
                    expenseId = expenseId,
                    finalAmountPaise = paise,
                    txnRef = current.txnRefInput.takeIf { it.isNotBlank() },
                    verificationSource = source,
                )
                cleanupHandoffTracking()
            }.onSuccess {
                _uiState.update { it.copy(isSubmitting = false, showPostConfirmQuestions = true) }
            }.onFailure { err ->
                _uiState.update { it.copy(isSubmitting = false, errorMessage = err.message) }
            }
        }
    }

    fun onSaveSpendContext() {
        val current = _uiState.value
        if (!current.canSaveSpendContext) {
            _uiState.update {
                it.copy(errorMessage = "Answer both questions with a real thought first.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            runCatching {
                val typedCustom = current.customSpentOnInput.trim()
                val effectiveSpentOn = if (typedCustom.isNotEmpty()) {
                    prefsStore.addSpentOnPreset(typedCustom)
                    typedCustom
                } else {
                    current.spentOnInput
                }
                expenseRepository.saveSpendContext(
                    expenseId = expenseId,
                    reason = current.whyInput,
                    spentOn = effectiveSpentOn,
                    savingAlternative = current.savingAlternativeInput,
                )
            }.onSuccess {
                _uiState.update { it.copy(isSubmitting = false) }
                _effects.emit(ReconcileEffect.DoneToHome)
            }.onFailure { err ->
                _uiState.update { it.copy(isSubmitting = false, errorMessage = err.message) }
            }
        }
    }

    fun onMarkPendingBank() {
        val current = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            runCatching {
                expenseRepository.markPendingBank(
                    expenseId = expenseId,
                    finalAmountPaise = current.parsedAmount,
                )
                cleanupHandoffTracking(clearQrContext = false)
            }.onSuccess {
                _uiState.update { it.copy(isSubmitting = false) }
                _effects.emit(ReconcileEffect.DoneToHome)
            }.onFailure { err ->
                _uiState.update { it.copy(isSubmitting = false, errorMessage = err.message) }
            }
        }
    }

    fun onMarkFailed() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            runCatching {
                expenseRepository.markFailed(expenseId)
                cleanupHandoffTracking(clearQrContext = false)
            }.onSuccess {
                _uiState.update { it.copy(isSubmitting = false, showRetryChoice = true) }
            }.onFailure { err ->
                _uiState.update { it.copy(isSubmitting = false, errorMessage = err.message) }
            }
        }
    }

    fun onPauseAndSkip() {
        val current = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
            runCatching {
                expenseRepository.pauseAndSkip(
                    expenseId = expenseId,
                    amountPaise = current.parsedAmount,
                )
                cleanupHandoffTracking(clearQrContext = true)
            }.onSuccess {
                _uiState.update { it.copy(isSubmitting = false) }
                _effects.emit(ReconcileEffect.DoneToHome)
            }.onFailure { err ->
                _uiState.update { it.copy(isSubmitting = false, errorMessage = err.message) }
            }
        }
    }

    fun onRetryPayment() {
        viewModelScope.launch {
            _effects.emit(ReconcileEffect.RetryHandoff(expenseId))
        }
    }

    fun onDone() {
        viewModelScope.launch {
            _effects.emit(ReconcileEffect.DoneToHome)
        }
    }

    private suspend fun cleanupHandoffTracking(clearQrContext: Boolean = true) {
        prefsStore.setActiveHandoffId(null)
        workScheduler.cancelAbandonedHandoff(expenseId)
        if (clearQrContext) {
            scannedQrContextStore.clear(expenseId)
        }
    }

    private fun formatEditableRupees(paise: MoneyPaise): String {
        if (paise.value == 0L) return ""
        val rupees = paise.value / 100
        val rem = paise.value % 100
        return if (rem == 0L) rupees.toString() else "$rupees.${rem.toString().padStart(2, '0')}"
    }

    private fun extractTxnRefFromRaw(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val match = Regex("(?:txnRef|ApprovalRefNo)=([^&|\\s]+)", RegexOption.IGNORE_CASE)
            .find(raw)
        return match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() && it != "null" }
    }
}
