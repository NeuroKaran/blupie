package com.blupie.app.ui.handoff

import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.common.CoroutineDispatchers
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.platform.upi.DiscoveredUpiApp
import com.blupie.app.platform.upi.PreparedUpiLaunch
import com.blupie.app.platform.upi.ScannedQrContextStore
import com.blupie.app.platform.upi.UpiAppDiscovery
import com.blupie.app.platform.upi.UpiHandoffLauncher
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
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class HandoffUiState(
    val expense: ExpenseIntent? = null,
    val installedApps: List<DiscoveredUpiApp> = emptyList(),
    val defaultUpiPkg: String? = null,
    val selectedPackage: String? = null,
    val selectedMode: HandoffMode = HandoffMode.UPI_CHOOSER_URI,
    val hasSignedQrConflict: Boolean = false,
    val hasScannedQr: Boolean = false,
    val isLikelyMerchantQr: Boolean = false,
    val isRetryAfterFailure: Boolean = false,
    val qrPayloadForDisplay: String? = null,
    val isLaunching: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface HandoffEffect {
    data class LaunchForResult(val intent: Intent) : HandoffEffect
    data class LaunchDirect(
        val intent: Intent,
        val toastMessage: String,
        val targetAppLabel: String,
        val saveQrToGallery: Boolean,
        val qrPayload: String?,
        val payeeDisplay: String,
        val payeeVpa: String?,
        val amountParam: String?,
        val amountFormatted: String?,
    ) : HandoffEffect
    data class CallbackRecordedToConfirm(val expenseId: String) : HandoffEffect
    data object PausedToHome : HandoffEffect
}

@HiltViewModel
class HandoffViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val expenseRepository: ExpenseRepository,
    private val prefsStore: UserPreferencesDataStore,
    private val upiAppDiscovery: UpiAppDiscovery,
    private val upiHandoffLauncher: UpiHandoffLauncher,
    private val scannedQrContextStore: ScannedQrContextStore,
    private val workScheduler: BlupieWorkScheduler,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    val expenseId: String = checkNotNull(savedStateHandle["expenseId"])

    private val _uiState = MutableStateFlow(HandoffUiState())
    val uiState: StateFlow<HandoffUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<HandoffEffect>()
    val effects = _effects.asSharedFlow()

    private val discoveredAppsState = MutableStateFlow<List<DiscoveredUpiApp>?>(null)
    private var hasInitializedSelection = false

    init {
        refreshInstalledApps()
        viewModelScope.launch {
            val previousAttempts = runCatching {
                expenseRepository.getHandoffAttempts(expenseId)
            }.getOrDefault(emptyList())

            combine(
                expenseRepository.observeById(expenseId),
                prefsStore.preferences,
                discoveredAppsState,
            ) { loaded, prefs, discoveredApps ->
                Triple(loaded, prefs, discoveredApps)
            }.collect { (loaded, prefs, discoveredApps) ->
                if (loaded == null || discoveredApps == null) return@collect

                val scannedQr = scannedQrContextStore.get(expenseId)
                val signedConflict = upiHandoffLauncher.hasSignedQrConflict(
                    scannedQr = scannedQr,
                    chosenAmount = loaded.amountPaise,
                    chosenVpa = loaded.recipientVpa,
                )
                val qrPayload = upiHandoffLauncher.resolveQrPayloadForDisplay(
                    payeeVpa = loaded.recipientVpa,
                    payeeName = loaded.recipientName,
                    amountPaise = loaded.amountPaise,
                    reason = loaded.reason,
                    scannedQr = scannedQr,
                )
                val isMerchantQr = scannedQr?.isLikelyMerchant == true
                val isRetry = loaded.state == ExpenseState.CONFIRMED_FAILED
                val lastAttemptWasUri = previousAttempts.firstOrNull()?.handoffMode in setOf(
                    HandoffMode.UPI_CHOOSER_URI,
                    HandoffMode.UPI_TARGETED_URI,
                )

                val launchableApps = discoveredApps.filter { it.hasLaunchIntent }
                val upiUriApps = discoveredApps.filter { it.handlesUpiPayUri }
                val installedDefault = prefs.defaultUpiPkg?.takeIf { pkg ->
                    discoveredApps.any { it.packageName == pkg }
                }

                _uiState.update { current ->
                    val needsAmountInjectionIntoUnsignedMerchantQr =
                        isMerchantQr && scannedQr?.signature == null && loaded.amountPaise.value > 0L
                    val (resolvedMode, resolvedPkg) = if (!hasInitializedSelection) {
                        hasInitializedSelection = true
                        when {
                            signedConflict ||
                                (needsAmountInjectionIntoUnsignedMerchantQr && launchableApps.isNotEmpty()) ||
                                (isRetry && lastAttemptWasUri && launchableApps.isNotEmpty()) -> {
                                val pkg = installedDefault?.takeIf { p ->
                                    launchableApps.any { it.packageName == p }
                                } ?: launchableApps.firstOrNull()?.packageName
                                HandoffMode.APP_LAUNCH_ONLY to pkg
                            }
                            prefs.preferredHandoffMode == HandoffMode.APP_LAUNCH_ONLY && launchableApps.isNotEmpty() -> {
                                val pkg = installedDefault?.takeIf { p ->
                                    launchableApps.any { it.packageName == p }
                                } ?: launchableApps.firstOrNull()?.packageName
                                HandoffMode.APP_LAUNCH_ONLY to pkg
                            }
                            prefs.preferredHandoffMode == HandoffMode.UPI_TARGETED_URI &&
                                installedDefault != null &&
                                upiUriApps.any { it.packageName == installedDefault } -> {
                                HandoffMode.UPI_TARGETED_URI to installedDefault
                            }
                            else -> {
                                HandoffMode.UPI_CHOOSER_URI to UpiHandoffLauncher.SYSTEM_CHOOSER_PKG
                            }
                        }
                    } else if (signedConflict && current.selectedMode != HandoffMode.APP_LAUNCH_ONLY) {
                        val pkg = current.selectedPackage?.takeIf { p ->
                            launchableApps.any { it.packageName == p }
                        } ?: installedDefault?.takeIf { p ->
                            launchableApps.any { it.packageName == p }
                        } ?: launchableApps.firstOrNull()?.packageName
                        HandoffMode.APP_LAUNCH_ONLY to pkg
                    } else {
                        current.selectedMode to current.selectedPackage
                    }

                    current.copy(
                        expense = loaded,
                        installedApps = discoveredApps,
                        defaultUpiPkg = installedDefault,
                        selectedMode = resolvedMode,
                        selectedPackage = resolvedPkg,
                        hasSignedQrConflict = signedConflict,
                        hasScannedQr = scannedQr != null,
                        isLikelyMerchantQr = isMerchantQr,
                        isRetryAfterFailure = isRetry,
                        qrPayloadForDisplay = qrPayload,
                    )
                }
            }
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            val apps = withContext(dispatchers.io) {
                upiAppDiscovery.discoverInstalledApps()
            }
            discoveredAppsState.value = apps
        }
    }

    fun onSelectMode(mode: HandoffMode) {
        val current = _uiState.value
        if (current.hasSignedQrConflict && mode != HandoffMode.APP_LAUNCH_ONLY) {
            _uiState.update {
                it.copy(
                    errorMessage = "Signed QR links cannot change amount. Use Open App & Copy VPA below.",
                )
            }
            return
        }

        val launchableApps = current.installedApps.filter { it.hasLaunchIntent }
        val upiUriApps = current.installedApps.filter { it.handlesUpiPayUri }

        when (mode) {
            HandoffMode.APP_LAUNCH_ONLY -> {
                val pkg = current.selectedPackage?.takeIf { p ->
                    launchableApps.any { it.packageName == p }
                } ?: current.defaultUpiPkg?.takeIf { p ->
                    launchableApps.any { it.packageName == p }
                } ?: launchableApps.firstOrNull()?.packageName
                _uiState.update {
                    it.copy(
                        selectedMode = HandoffMode.APP_LAUNCH_ONLY,
                        selectedPackage = pkg,
                        errorMessage = null,
                    )
                }
            }
            HandoffMode.UPI_TARGETED_URI -> {
                val pkg = current.selectedPackage?.takeIf { p ->
                    upiUriApps.any { it.packageName == p }
                } ?: current.defaultUpiPkg?.takeIf { p ->
                    upiUriApps.any { it.packageName == p }
                }
                if (pkg != null) {
                    _uiState.update {
                        it.copy(
                            selectedMode = HandoffMode.UPI_TARGETED_URI,
                            selectedPackage = pkg,
                            errorMessage = null,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            selectedMode = HandoffMode.UPI_CHOOSER_URI,
                            selectedPackage = UpiHandoffLauncher.SYSTEM_CHOOSER_PKG,
                            errorMessage = null,
                        )
                    }
                }
            }
            HandoffMode.UPI_CHOOSER_URI -> {
                _uiState.update {
                    it.copy(
                        selectedMode = HandoffMode.UPI_CHOOSER_URI,
                        selectedPackage = UpiHandoffLauncher.SYSTEM_CHOOSER_PKG,
                        errorMessage = null,
                    )
                }
            }
            HandoffMode.NONE -> Unit
        }
    }

    fun onSelectApp(packageName: String) {
        val current = _uiState.value
        if (current.selectedMode == HandoffMode.APP_LAUNCH_ONLY) {
            _uiState.update { it.copy(selectedPackage = packageName, errorMessage = null) }
        } else if (packageName == UpiHandoffLauncher.SYSTEM_CHOOSER_PKG) {
            _uiState.update {
                it.copy(
                    selectedMode = HandoffMode.UPI_CHOOSER_URI,
                    selectedPackage = UpiHandoffLauncher.SYSTEM_CHOOSER_PKG,
                    errorMessage = null,
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    selectedMode = HandoffMode.UPI_TARGETED_URI,
                    selectedPackage = packageName,
                    errorMessage = null,
                )
            }
        }
    }

    fun onSetDefaultApp(packageName: String) {
        viewModelScope.launch {
            val current = _uiState.value
            val nextDefault = if (current.defaultUpiPkg == packageName) null else packageName
            prefsStore.setDefaultUpiPackage(nextDefault)
            val app = current.installedApps.firstOrNull { it.packageName == packageName }
            if (nextDefault != null) {
                val preferredMode = if (current.selectedMode == HandoffMode.APP_LAUNCH_ONLY || app?.handlesUpiPayUri != true) {
                    HandoffMode.APP_LAUNCH_ONLY
                } else {
                    HandoffMode.UPI_TARGETED_URI
                }
                prefsStore.setPreferredHandoffMode(preferredMode)
                _uiState.update {
                    it.copy(
                        defaultUpiPkg = nextDefault,
                        selectedPackage = nextDefault,
                        selectedMode = if (it.hasSignedQrConflict) HandoffMode.APP_LAUNCH_ONLY else preferredMode,
                        errorMessage = null,
                    )
                }
            } else {
                prefsStore.setPreferredHandoffMode(HandoffMode.UPI_CHOOSER_URI)
                _uiState.update { it.copy(defaultUpiPkg = null) }
            }
        }
    }

    fun onCopyVpa(): Boolean {
        val vpa = _uiState.value.expense?.recipientVpa?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        upiHandoffLauncher.copyTextToClipboard("UPI Payee", vpa)
        return true
    }

    fun onCopyAmount(): Boolean {
        val amount = _uiState.value.expense?.amountPaise?.takeIf { it.value > 0L } ?: return false
        upiHandoffLauncher.copyTextToClipboard("Amount", amount.toUpiAmountParam())
        return true
    }

    fun onLaunchUpi(saveQrToGallery: Boolean = true) {
        val current = _uiState.value
        val expense = current.expense ?: return
        val scannedQr = scannedQrContextStore.get(expenseId)

        val effectiveMode = if (current.hasSignedQrConflict) {
            HandoffMode.APP_LAUNCH_ONLY
        } else {
            current.selectedMode
        }

        val targetPkg = when (effectiveMode) {
            HandoffMode.APP_LAUNCH_ONLY -> {
                current.selectedPackage?.takeIf { it.isNotBlank() && it != UpiHandoffLauncher.SYSTEM_CHOOSER_PKG }
                    ?: current.defaultUpiPkg?.takeIf { pkg ->
                        current.installedApps.any { it.packageName == pkg && it.hasLaunchIntent }
                    }
                    ?: current.installedApps.firstOrNull { it.hasLaunchIntent }?.packageName
            }
            HandoffMode.UPI_TARGETED_URI -> {
                current.selectedPackage?.takeIf { it.isNotBlank() && it != UpiHandoffLauncher.SYSTEM_CHOOSER_PKG }
            }
            HandoffMode.UPI_CHOOSER_URI -> UpiHandoffLauncher.SYSTEM_CHOOSER_PKG
            HandoffMode.NONE -> null
        }

        if (effectiveMode == HandoffMode.APP_LAUNCH_ONLY && targetPkg == null) {
            _uiState.update {
                it.copy(
                    errorMessage = "No UPI app found on this device. Install Google Pay, PhonePe, Paytm, or another UPI app.",
                )
            }
            return
        }

        val prepared = upiHandoffLauncher.prepareLaunch(
            mode = effectiveMode,
            targetPackage = targetPkg,
            payeeVpa = expense.recipientVpa,
            payeeName = expense.recipientName,
            amountPaise = expense.amountPaise,
            reason = expense.reason,
            scannedQr = scannedQr,
        )

        when (prepared) {
            is PreparedUpiLaunch.Unavailable -> {
                _uiState.update { it.copy(errorMessage = prepared.reason) }
            }
            is PreparedUpiLaunch.ForResult -> {
                persistAndDispatch(expense, effectiveMode, targetPkg ?: UpiHandoffLauncher.SYSTEM_CHOOSER_PKG) {
                    _effects.emit(HandoffEffect.LaunchForResult(prepared.intent))
                }
            }
            is PreparedUpiLaunch.DirectLaunch -> {
                val appLabel = current.installedApps.firstOrNull { it.packageName == targetPkg }?.label ?: "UPI app"
                val payeeDisplay = expense.recipientName?.takeIf { it.isNotBlank() }
                    ?: expense.recipientVpa
                    ?: expense.reason
                val amountFormatted = expense.amountPaise.takeIf { it.value > 0L }?.toRupeesFormatted()
                val amountParam = expense.amountPaise.takeIf { it.value > 0L }?.toUpiAmountParam()
                persistAndDispatch(expense, HandoffMode.APP_LAUNCH_ONLY, targetPkg.orEmpty()) {
                    _effects.emit(
                        HandoffEffect.LaunchDirect(
                            intent = prepared.intent,
                            toastMessage = prepared.clipboardMessage,
                            targetAppLabel = appLabel,
                            saveQrToGallery = saveQrToGallery,
                            qrPayload = current.qrPayloadForDisplay,
                            payeeDisplay = payeeDisplay,
                            payeeVpa = expense.recipientVpa,
                            amountParam = amountParam,
                            amountFormatted = amountFormatted,
                        ),
                    )
                }
            }
        }
    }

    fun onLaunchDispatchFailed(reason: String) {
        viewModelScope.launch {
            runCatching { prefsStore.setActiveHandoffId(null) }
            _uiState.update { it.copy(errorMessage = reason) }
        }
    }

    private fun persistAndDispatch(
        expense: ExpenseIntent,
        mode: HandoffMode,
        pkg: String,
        onReady: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLaunching = true, errorMessage = null) }
            runCatching {
                expenseRepository.launchHandoff(
                    expenseId = expense.id,
                    amountPaise = expense.amountPaise,
                    recipientVpa = expense.recipientVpa,
                    recipientName = expense.recipientName,
                    handoffMode = mode,
                    upiPackage = pkg,
                )
                prefsStore.setActiveHandoffId(expense.id)
                workScheduler.scheduleAbandonedHandoff(expense.id)
            }.onSuccess {
                _uiState.update { it.copy(isLaunching = false) }
                onReady()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLaunching = false,
                        errorMessage = err.message ?: "Failed to record UPI handoff.",
                    )
                }
            }
        }
    }

    fun onActivityResultReturned(data: Intent?) {
        viewModelScope.launch {
            val parsed = upiHandoffLauncher.parseActivityResult(data)
            expenseRepository.recordHandoffCallback(
                expenseId = expenseId,
                rawCallbackResponse = parsed.rawTruncated,
                parsedCallbackStatus = parsed.status,
            )
            _effects.emit(HandoffEffect.CallbackRecordedToConfirm(expenseId))
        }
    }

    fun onPauseAndSkip() {
        val amount = _uiState.value.expense?.amountPaise ?: return
        viewModelScope.launch {
            runCatching {
                expenseRepository.pauseAndSkip(expenseId, amount)
                scannedQrContextStore.clear(expenseId)
            }.onSuccess {
                _effects.emit(HandoffEffect.PausedToHome)
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message) }
            }
        }
    }
}

