package com.blupie.app.ui.pay

import android.content.Context
import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.common.CoroutineDispatchers
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.domain.repository.CategoryRepository
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.platform.upi.DiscoveredUpiApp
import com.blupie.app.platform.upi.UpiAppDiscovery
import com.blupie.app.platform.workers.BlupieWorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class PayAppsUiState(
    val apps: List<DiscoveredUpiApp> = emptyList(),
    val isLoading: Boolean = true,
    val isLaunching: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface PayAppsEffect {
    data class LaunchApp(
        val intent: Intent,
        val appLabel: String,
        val expenseId: String,
    ) : PayAppsEffect
}

@HiltViewModel
class PayAppsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val upiAppDiscovery: UpiAppDiscovery,
    private val expenseRepository: ExpenseRepository,
    private val categoryRepository: CategoryRepository,
    private val prefsStore: UserPreferencesDataStore,
    private val workScheduler: BlupieWorkScheduler,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val retryExpenseId: String? = savedStateHandle.get<String>("retryId")
        ?.takeIf { it.isNotBlank() }

    private val _uiState = MutableStateFlow(PayAppsUiState())
    val uiState: StateFlow<PayAppsUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<PayAppsEffect>()
    val effects = _effects.asSharedFlow()

    init {
        loadApps()
    }

    fun loadApps() {
        viewModelScope.launch {
            val defaultPkg = runCatching { prefsStore.preferences.first().defaultUpiPkg }.getOrNull()
            val discovered = withContext(dispatchers.io) {
                upiAppDiscovery.discoverInstalledApps().filter { it.hasLaunchIntent }
            }
            val ordered = if (defaultPkg != null) {
                discovered.sortedByDescending { it.packageName == defaultPkg }
            } else {
                discovered
            }
            _uiState.update {
                it.copy(
                    apps = ordered,
                    isLoading = false,
                    errorMessage = null,
                )
            }
        }
    }

    fun onSelectApp(app: DiscoveredUpiApp) {
        if (_uiState.value.isLaunching) return
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
        if (launchIntent == null) {
            _uiState.update { it.copy(errorMessage = "Could not open ${app.label}.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLaunching = true, errorMessage = null) }
            runCatching {
                categoryRepository.ensureDefaultCategories()
                val prefs = prefsStore.preferences.first()
                val reusable = retryExpenseId?.let { id ->
                    expenseRepository.getById(id)?.takeIf {
                        it.state == ExpenseState.DRAFT || it.state == ExpenseState.CONFIRMED_FAILED
                    }
                }
                val targetExpense = reusable ?: expenseRepository.createDraft(
                    reason = "Paid via ${app.label}",
                    categoryId = "other",
                    futureMeNote = null,
                    reflectionDelayDays = prefs.defaultReflectionDays,
                )

                expenseRepository.launchHandoff(
                    expenseId = targetExpense.id,
                    amountPaise = MoneyPaise.ZERO,
                    recipientVpa = null,
                    recipientName = null,
                    handoffMode = HandoffMode.APP_LAUNCH_ONLY,
                    upiPackage = app.packageName,
                )
                prefsStore.setActiveHandoffId(targetExpense.id)
                prefsStore.setDefaultUpiPackage(app.packageName)
                workScheduler.scheduleAbandonedHandoff(targetExpense.id)
                targetExpense.id
            }.onSuccess { expenseId ->
                _uiState.update { it.copy(isLaunching = false) }
                _effects.emit(PayAppsEffect.LaunchApp(launchIntent, app.label, expenseId))
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLaunching = false,
                        errorMessage = err.message ?: "Could not start payment.",
                    )
                }
            }
        }
    }

    fun onLaunchFailed(expenseId: String, appLabel: String) {
        viewModelScope.launch {
            runCatching {
                if (prefsStore.getActiveHandoffId() == expenseId) {
                    prefsStore.setActiveHandoffId(null)
                }
                workScheduler.cancelAbandonedHandoff(expenseId)
                if (retryExpenseId == null) {
                    expenseRepository.deleteExpense(expenseId)
                }
            }
            _uiState.update {
                it.copy(
                    isLaunching = false,
                    errorMessage = "Could not open $appLabel.",
                )
            }
        }
    }
}

