package com.blupie.app.ui.vault

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.ExpenseWithCategory
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.PausedSavingsSummary
import com.blupie.app.data.prefs.UserPreferences
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.platform.ai.AiEngineStatus
import com.blupie.app.platform.ai.AiInferenceRuntime
import com.blupie.app.platform.ai.ModelFileInfo
import com.blupie.app.platform.export.CsvVaultExporter
import com.blupie.app.platform.upi.DiscoveredUpiApp
import com.blupie.app.platform.upi.UpiAppDiscovery
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class LedgerFilter(val label: String) {
    ALL("All"),
    CONFIRMED("Confirmed"),
    PENDING("Pending"),
    PAUSED("Paused"),
    FAILED("Failed"),
}

data class HistoryUiState(
    val searchQuery: String = "",
    val activeFilter: LedgerFilter = LedgerFilter.ALL,
    val selectedDate: LocalDate? = null,
    val items: List<ExpenseWithCategory> = emptyList(),
)

data class VaultUiState(
    val lifetimePausedSavings: PausedSavingsSummary = PausedSavingsSummary(0, MoneyPaise.ZERO),
    val prefs: UserPreferences = UserPreferences(),
    val installedUpiApps: List<DiscoveredUpiApp> = emptyList(),
    val aiStatus: AiEngineStatus = AiEngineStatus.ModelMissing,
    val aiModelInfo: ModelFileInfo? = null,
    val aiImportProgress: Float? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LedgerVaultViewModel @Inject constructor(
    private val expenseRepository: ExpenseRepository,
    private val prefsStore: UserPreferencesDataStore,
    private val csvExporter: CsvVaultExporter,
    private val upiAppDiscovery: UpiAppDiscovery,
    private val aiInferenceRuntime: AiInferenceRuntime,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(LedgerFilter.ALL)
    private val selectedDate = MutableStateFlow<LocalDate?>(null)

    private val _messages = MutableSharedFlow<String>()
    val messages = _messages.asSharedFlow()

    val historyState: StateFlow<HistoryUiState> = combine(
        searchQuery,
        activeFilter,
        selectedDate,
    ) { q, f, date ->
        Triple(q, f, date)
    }.flatMapLatest { (q, f, date) ->
        val dbStateFilter = when (f) {
            LedgerFilter.ALL -> null
            LedgerFilter.CONFIRMED -> ExpenseState.CONFIRMED_SUCCESS
            LedgerFilter.PENDING -> null // handled below so both HANDOFF_LAUNCHED & PENDING_BANK appear
            LedgerFilter.PAUSED -> ExpenseState.PAUSED_SKIPPED
            LedgerFilter.FAILED -> ExpenseState.CONFIRMED_FAILED
        }
        val zone = ZoneId.systemDefault()
        expenseRepository.observeLedger(q, dbStateFilter).map { rows ->
            val stateFiltered = if (f == LedgerFilter.PENDING) {
                rows.filter {
                    it.expense.state == ExpenseState.PENDING_BANK ||
                        it.expense.state == ExpenseState.HANDOFF_LAUNCHED
                }
            } else {
                rows
            }
            val dateFiltered = if (date != null) {
                stateFiltered.filter { item ->
                    val ts = item.expense.resolvedAt ?: item.expense.updatedAt
                    Instant.ofEpochMilli(ts).atZone(zone).toLocalDate() == date
                }
            } else {
                stateFiltered
            }
            HistoryUiState(
                searchQuery = q,
                activeFilter = f,
                selectedDate = date,
                items = dateFiltered,
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HistoryUiState(),
    )

    private val installedAppsFlow = MutableStateFlow<List<DiscoveredUpiApp>>(emptyList())

    init {
        refreshUpiApps()
        viewModelScope.launch {
            aiInferenceRuntime.refreshModelAvailability()
        }
    }

    val vaultState: StateFlow<VaultUiState> = combine(
        combine(
            expenseRepository.observePausedSavings(0L, Long.MAX_VALUE),
            prefsStore.preferences,
            installedAppsFlow,
        ) { paused, prefs, apps ->
            Triple(paused, prefs, apps)
        },
        combine(
            aiInferenceRuntime.status,
            aiInferenceRuntime.modelInfo,
            aiInferenceRuntime.importProgress,
        ) { aiStatus, aiInfo, progress ->
            Triple(aiStatus, aiInfo, progress)
        },
    ) { left, right ->
        VaultUiState(
            lifetimePausedSavings = left.first,
            prefs = left.second,
            installedUpiApps = left.third,
            aiStatus = right.first,
            aiModelInfo = right.second,
            aiImportProgress = right.third,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = VaultUiState(),
    )

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun onFilterSelected(filter: LedgerFilter) {
        activeFilter.value = filter
    }

    fun onDateSelected(date: LocalDate?) {
        selectedDate.value = date
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setBiometricLockEnabled(enabled)
        }
    }

    fun setNotificationAutoCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setNotificationAutoCaptureEnabled(enabled)
        }
    }

    fun setDefaultUpiPackage(pkg: String?) {
        viewModelScope.launch {
            prefsStore.setDefaultUpiPackage(pkg)
        }
    }

    fun setPreferredHandoffMode(mode: HandoffMode) {
        viewModelScope.launch {
            prefsStore.setPreferredHandoffMode(mode)
        }
    }

    fun setDefaultReflectionDays(days: Int) {
        viewModelScope.launch {
            prefsStore.setDefaultReflectionDays(days)
        }
    }

    fun deleteExpense(expenseId: String) {
        viewModelScope.launch {
            expenseRepository.deleteExpense(expenseId)
        }
    }

    fun updateExpenseTitle(expenseId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            expenseRepository.updateReason(expenseId, trimmed)
        }
    }

    fun refreshUpiApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                upiAppDiscovery.discoverInstalledApps()
            }
            installedAppsFlow.value = apps
        }
    }

    fun refreshAiModel() {
        viewModelScope.launch {
            aiInferenceRuntime.refreshModelAvailability()
        }
    }

    fun importAiModel(uri: Uri) {
        viewModelScope.launch {
            aiInferenceRuntime.importModel(uri)
                .onSuccess { info ->
                    _messages.emit("Connected ${info.displayName} for offline CPU AI")
                }
                .onFailure { err ->
                    _messages.emit(err.message ?: "Model import failed")
                }
        }
    }

    fun unloadAiModelNow() {
        viewModelScope.launch {
            aiInferenceRuntime.unloadNow("Unloaded from Settings")
            _messages.emit("AI model unloaded from CPU memory")
        }
    }

    fun removeLocalAiModelCopy() {
        viewModelScope.launch {
            aiInferenceRuntime.deleteLocalModelCopy()
            _messages.emit("Local AI model copy removed")
        }
    }

    fun exportCsvToUri(uri: Uri) {
        viewModelScope.launch {
            val allItems = expenseRepository.getAllForExport()
            csvExporter.writeCsvToUri(uri, allItems)
                .onSuccess { count ->
                    _messages.emit("Exported $count ledger records to CSV")
                }
                .onFailure { err ->
                    _messages.emit(err.message ?: "CSV export failed")
                }
        }
    }
}

