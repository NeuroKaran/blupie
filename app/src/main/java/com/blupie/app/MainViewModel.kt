package com.blupie.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.ui.navigation.BlupieRoutes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MainAppUiState(
    val isReady: Boolean = false,
    val startDestination: String = BlupieRoutes.ONBOARDING,
    val biometricLockEnabled: Boolean = false,
    val isUnlocked: Boolean = true,
    val hasPromptedForCurrentLock: Boolean = false,
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val prefsStore: UserPreferencesDataStore,
    private val expenseRepository: ExpenseRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainAppUiState())
    val uiState: StateFlow<MainAppUiState> = _uiState.asStateFlow()

    private val _pendingRoute = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val pendingRoute = _pendingRoute.asSharedFlow()

    init {
        viewModelScope.launch {
            val prefs = prefsStore.preferences.first()
            _uiState.value = MainAppUiState(
                isReady = true,
                startDestination = if (prefs.hasCompletedOnboarding) {
                    BlupieRoutes.HOME
                } else {
                    BlupieRoutes.ONBOARDING
                },
                biometricLockEnabled = prefs.biometricLockEnabled,
                isUnlocked = !prefs.biometricLockEnabled,
            )
        }
        viewModelScope.launch {
            prefsStore.preferences.collect { prefs ->
                _uiState.update { current ->
                    if (!current.isReady) current
                    else current.copy(biometricLockEnabled = prefs.biometricLockEnabled)
                }
            }
        }
    }

    fun markOnboardingCompleted() {
        viewModelScope.launch {
            prefsStore.setOnboardingCompleted(true)
        }
    }

    fun onUnlocked() {
        _uiState.update { it.copy(isUnlocked = true, hasPromptedForCurrentLock = false) }
    }

    fun markPromptedForCurrentLock() {
        _uiState.update { it.copy(hasPromptedForCurrentLock = true) }
    }

    fun lockOnBackgroundIfEnabled() {
        viewModelScope.launch {
            val current = _uiState.value
            if (!current.isReady || !current.biometricLockEnabled || !current.isUnlocked) {
                return@launch
            }
            if (prefsStore.getActiveHandoffId() != null) {
                return@launch
            }
            _uiState.update { it.copy(isUnlocked = false, hasPromptedForCurrentLock = false) }
        }
    }

    fun checkActiveHandoffOnResume() {
        viewModelScope.launch {
            val activeId = prefsStore.getActiveHandoffId() ?: return@launch
            val expense = expenseRepository.getById(activeId)
            if (expense != null && expense.state == ExpenseState.HANDOFF_LAUNCHED) {
                expenseRepository.recordHandoffCallback(
                    expenseId = activeId,
                    rawCallbackResponse = null,
                    parsedCallbackStatus = "NO_CALLBACK",
                )
                _pendingRoute.emit(BlupieRoutes.confirm(activeId))
            } else {
                prefsStore.setActiveHandoffId(null)
            }
        }
    }

    fun enqueueDeepLinkRoute(route: String) {
        _pendingRoute.tryEmit(route)
    }
}

