package com.blupie.app.ui.qrscanner

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.validation.UpiValidator
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.platform.qr.QrPayloadDecoder
import com.blupie.app.platform.upi.ScannedQrContextStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class QrScannerUiState(
    val expense: ExpenseIntent? = null,
    val torchEnabled: Boolean = false,
    val scanError: String? = null,
    val isProcessing: Boolean = false,
)

sealed interface QrScannerEffect {
    data class QrSaved(val expenseId: String) : QrScannerEffect
}

@HiltViewModel
class QrScannerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val expenseRepository: ExpenseRepository,
    private val scannedQrContextStore: ScannedQrContextStore,
) : ViewModel() {

    val expenseId: String = checkNotNull(savedStateHandle["expenseId"])

    private val _uiState = MutableStateFlow(QrScannerUiState())
    val uiState: StateFlow<QrScannerUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<QrScannerEffect>()
    val effects = _effects.asSharedFlow()

    @Volatile
    private var hasCompletedScan = false
    private var lastInvalidPayload: String? = null
    private var lastInvalidAtMs: Long = 0L

    init {
        viewModelScope.launch {
            expenseRepository.observeById(expenseId).collect { loaded ->
                _uiState.update { it.copy(expense = loaded) }
            }
        }
    }

    fun onToggleTorch() {
        _uiState.update { it.copy(torchEnabled = !it.torchEnabled) }
    }

    fun onRawQrDetected(rawPayload: String) {
        if (hasCompletedScan || _uiState.value.isProcessing) return
        val now = System.currentTimeMillis()
        if (rawPayload == lastInvalidPayload && now - lastInvalidAtMs < 1_500L) return
        processRawPayload(rawPayload, isCameraFrame = true)
    }

    fun onManualQrPayloadSubmitted(rawPayload: String) {
        if (hasCompletedScan || _uiState.value.isProcessing) return
        processRawPayload(rawPayload, isCameraFrame = false)
    }

    fun onGalleryImagePicked(context: Context, uri: Uri) {
        if (hasCompletedScan || _uiState.value.isProcessing) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, scanError = null) }
            val result = QrPayloadDecoder.decodeFromUri(appContext, uri)
            result.onSuccess { parsed ->
                persistParsedQr(parsed)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        scanError = err.message ?: "Could not read a valid UPI QR from image.",
                    )
                }
            }
        }
    }

    private fun processRawPayload(rawPayload: String, isCameraFrame: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = !isCameraFrame, scanError = null) }
            val result = UpiValidator.parseUpiQr(rawPayload)
            result.onSuccess { parsed ->
                lastInvalidPayload = null
                _uiState.update { it.copy(isProcessing = true, scanError = null) }
                persistParsedQr(parsed)
            }.onFailure { err ->
                if (isCameraFrame) {
                    lastInvalidPayload = rawPayload
                    lastInvalidAtMs = System.currentTimeMillis()
                }
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        scanError = err.message ?: "Not a valid UPI QR code.",
                    )
                }
            }
        }
    }

    private suspend fun persistParsedQr(parsed: com.blupie.app.core.model.ParsedUpiQr) {
        val existingAmount = _uiState.value.expense?.amountPaise ?: MoneyPaise.ZERO
        val resolvedAmount = parsed.amountPaise ?: existingAmount

        runCatching {
            scannedQrContextStore.put(expenseId, parsed)
            expenseRepository.updateDraftDetails(
                expenseId = expenseId,
                amountPaise = resolvedAmount,
                recipientVpa = parsed.payeeVpa,
                recipientName = parsed.payeeName,
            )
        }.onSuccess {
            hasCompletedScan = true
            _uiState.update { it.copy(isProcessing = false, scanError = null) }
            _effects.emit(QrScannerEffect.QrSaved(expenseId))
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    scanError = err.message ?: "Unable to save scanned QR details.",
                )
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(scanError = null) }
    }
}

