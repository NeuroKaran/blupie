package com.blupie.app.ui.amountpayee

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.PayeeSuggestion
import com.blupie.app.core.validation.UpiValidator
import com.blupie.app.domain.repository.ExpenseRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AmountPayeeUiState(
    val expense: ExpenseIntent? = null,
    val amountInput: String = "",
    val recipientVpa: String = "",
    val recipientName: String = "",
    val isManualLog: Boolean = false,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
) {
    val parsedPaise: MoneyPaise
        get() = runCatching { MoneyPaise.fromRupeesInput(amountInput) ?: MoneyPaise.ZERO }
            .getOrDefault(MoneyPaise.ZERO)

    val isVpaValidOrEmpty: Boolean
        get() = recipientVpa.trim().isEmpty() || UpiValidator.isValidVpa(recipientVpa)
}

sealed interface AmountPayeeEffect {
    data class OpenQrScanner(val expenseId: String) : AmountPayeeEffect
    data class OpenHandoff(val expenseId: String) : AmountPayeeEffect
    data class ManualSpendLogged(val expenseId: String) : AmountPayeeEffect
    data object CompletedToHome : AmountPayeeEffect
}

@HiltViewModel
class AmountPayeeViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val expenseRepository: ExpenseRepository,
) : ViewModel() {

    val expenseId: String = checkNotNull(savedStateHandle["expenseId"])
    private val isManual: Boolean = savedStateHandle.get<Boolean>("manual") ?: false

    val recentPayees: StateFlow<List<PayeeSuggestion>> = expenseRepository.observeRecentPayees()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _uiState = MutableStateFlow(AmountPayeeUiState(isManualLog = isManual))
    val uiState: StateFlow<AmountPayeeUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<AmountPayeeEffect>()
    val effects = _effects.asSharedFlow()

    init {
        viewModelScope.launch {
            expenseRepository.observeById(expenseId).collect { loaded ->
                if (loaded != null) {
                    _uiState.update { current ->
                        val shouldHydrate = current.expense == null ||
                            (loaded.updatedAt != current.expense.updatedAt)
                        if (shouldHydrate) {
                            val vpaChanged = current.expense != null &&
                                !loaded.recipientVpa.equals(current.expense.recipientVpa, ignoreCase = true)
                            current.copy(
                                expense = loaded,
                                amountInput = if (loaded.amountPaise.value > 0L) {
                                    formatEditableRupees(loaded.amountPaise)
                                } else {
                                    current.amountInput
                                },
                                recipientVpa = loaded.recipientVpa ?: current.recipientVpa,
                                recipientName = if (vpaChanged) {
                                    loaded.recipientName.orEmpty()
                                } else {
                                    loaded.recipientName ?: current.recipientName
                                },
                            )
                        } else {
                            current.copy(expense = loaded)
                        }
                    }
                }
            }
        }
    }

    fun onKeypadDigit(char: Char) {
        _uiState.update { current ->
            val raw = current.amountInput
            val next = when {
                char == '.' -> {
                    if (raw.contains('.')) return@update current
                    if (raw.isEmpty()) "0." else "$raw."
                }
                char.isDigit() -> {
                    val dotIndex = raw.indexOf('.')
                    if (dotIndex >= 0 && raw.length - dotIndex - 1 >= 2) {
                        return@update current
                    }
                    val candidate = if (raw == "0") char.toString() else "$raw$char"
                    val candidatePaise = runCatching { MoneyPaise.fromRupeesInput(candidate) }.getOrNull()
                    if (candidatePaise != null && candidatePaise.value > MoneyPaise.MAX_UPI_PAISE) {
                        return@update current.copy(errorMessage = "Max UPI amount is ₹1,00,000")
                    }
                    candidate
                }
                else -> return@update current
            }
            current.copy(amountInput = next, errorMessage = null)
        }
    }

    fun onBackspace() {
        _uiState.update { current ->
            if (current.amountInput.isEmpty()) current
            else current.copy(amountInput = current.amountInput.dropLast(1), errorMessage = null)
        }
    }

    fun onAddQuickAmount(rupeesToAdd: Long) {
        _uiState.update { current ->
            val currentPaise = current.parsedPaise.value
            val updatedPaise = (currentPaise + rupeesToAdd * 100L).coerceAtMost(MoneyPaise.MAX_UPI_PAISE)
            current.copy(
                amountInput = formatEditableRupees(MoneyPaise(updatedPaise)),
                errorMessage = null,
            )
        }
    }

    fun onVpaChanged(value: String) {
        _uiState.update { it.copy(recipientVpa = value, errorMessage = null) }
    }

    fun onNameChanged(value: String) {
        _uiState.update { it.copy(recipientName = value, errorMessage = null) }
    }

    fun onSelectRecentPayee(payee: PayeeSuggestion) {
        _uiState.update {
            it.copy(
                recipientVpa = payee.vpa,
                recipientName = payee.displayName.orEmpty(),
                errorMessage = null,
            )
        }
    }

    fun onOpenQrScanner() {
        val current = _uiState.value
        viewModelScope.launch {
            runCatching {
                expenseRepository.updateDraftDetails(
                    expenseId = expenseId,
                    amountPaise = current.parsedPaise,
                    recipientVpa = current.recipientVpa,
                    recipientName = current.recipientName,
                )
            }
            _effects.emit(AmountPayeeEffect.OpenQrScanner(expenseId))
        }
    }

    fun onSaveManualSpend() {
        val current = _uiState.value
        val paise = current.parsedPaise
        if (paise.value <= 0L) {
            _uiState.update { it.copy(errorMessage = "Enter an amount greater than ₹0") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            runCatching {
                expenseRepository.logManualSpend(
                    expenseId = expenseId,
                    amountPaise = paise,
                    recipientVpa = current.recipientVpa,
                    recipientName = current.recipientName,
                )
            }.onSuccess {
                _uiState.update { it.copy(isBusy = false) }
                _effects.emit(AmountPayeeEffect.ManualSpendLogged(expenseId))
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorMessage = err.message) }
            }
        }
    }

    fun onProceedToUpi() {
        val current = _uiState.value
        val paise = current.parsedPaise
        val cleanVpa = current.recipientVpa.trim()
        if (paise.value <= 0L && cleanVpa.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter an amount or scan a UPI QR code") }
            return
        }
        if (cleanVpa.isNotEmpty() && !UpiValidator.isValidVpa(cleanVpa)) {
            _uiState.update { it.copy(errorMessage = "Enter a valid UPI ID (e.g. name@okaxis) or leave blank for Guided QR Pay") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            runCatching {
                expenseRepository.updateDraftDetails(
                    expenseId = expenseId,
                    amountPaise = paise,
                    recipientVpa = cleanVpa.ifEmpty { null },
                    recipientName = current.recipientName,
                )
            }.onSuccess {
                _uiState.update { it.copy(isBusy = false) }
                _effects.emit(AmountPayeeEffect.OpenHandoff(expenseId))
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorMessage = err.message) }
            }
        }
    }

    fun onPauseAndSkip() {
        val current = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            runCatching {
                expenseRepository.pauseAndSkip(
                    expenseId = expenseId,
                    amountPaise = current.parsedPaise,
                )
            }.onSuccess {
                _uiState.update { it.copy(isBusy = false) }
                _effects.emit(AmountPayeeEffect.ManualSpendLogged(expenseId))
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorMessage = err.message) }
            }
        }
    }

    private fun formatEditableRupees(paise: MoneyPaise): String {
        val rupees = paise.value / 100
        val rem = paise.value % 100
        return if (rem == 0L) rupees.toString() else "$rupees.${rem.toString().padStart(2, '0')}"
    }
}

