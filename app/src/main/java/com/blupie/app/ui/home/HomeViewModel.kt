package com.blupie.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.common.Clock
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ExpenseWithCategory
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.PausedSavingsSummary
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.ui.common.monthBoundsEpoch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

data class HomeUiState(
    val currentMonthLabel: String = "",
    val monthlyTotalPaise: MoneyPaise = MoneyPaise.ZERO,
    val pausedSavings: PausedSavingsSummary = PausedSavingsSummary(0, MoneyPaise.ZERO),
    val pendingReconciliations: List<ExpenseIntent> = emptyList(),
    val recentSpends: List<ExpenseWithCategory> = emptyList(),
    val notificationPromptDismissed: Boolean = false,
)

private data class HomeMetricsTuple(
    val total: MoneyPaise,
    val paused: PausedSavingsSummary,
    val pending: List<ExpenseIntent>,
    val ledger: List<ExpenseWithCategory>,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val expenseRepository: ExpenseRepository,
    private val prefsStore: UserPreferencesDataStore,
    clock: Clock,
) : ViewModel() {
    private val now = clock.nowMillis()
    private val currentMonth = YearMonth.from(
        Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()),
    )
    private val monthBounds = monthBoundsEpoch(currentMonth)

    val uiState: StateFlow<HomeUiState> = combine(
        combine(
            expenseRepository.observeConfirmedTotal(monthBounds.first, monthBounds.second),
            expenseRepository.observePausedSavings(monthBounds.first, monthBounds.second),
            expenseRepository.observePendingReconciliations(),
            expenseRepository.observeLedger(query = "", stateFilter = null),
        ) { total, paused, pending, ledger ->
            HomeMetricsTuple(total, paused, pending, ledger)
        },
        prefsStore.preferences,
    ) { metrics, prefs ->
        HomeUiState(
            currentMonthLabel = "${currentMonth.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${currentMonth.year}",
            monthlyTotalPaise = metrics.total,
            pausedSavings = metrics.paused,
            pendingReconciliations = metrics.pending,
            recentSpends = metrics.ledger.take(15),
            notificationPromptDismissed = prefs.notificationPromptDismissed,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    fun dismissNotificationPrompt() {
        viewModelScope.launch {
            prefsStore.setNotificationPromptDismissed(true)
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
}

