package com.blupie.app.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.common.Clock
import com.blupie.app.core.model.CategoryTotal
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.ui.common.monthBoundsEpoch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject

data class DayBarEntry(
    val date: LocalDate,
    val shortDayLabel: String,
    val totalPaise: MoneyPaise,
)

data class InsightsUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val isCurrentMonth: Boolean = true,
    val monthLabel: String = "",
    val confirmedTotal: MoneyPaise = MoneyPaise.ZERO,
    val weeklyBars: List<DayBarEntry> = emptyList(),
    val selectedDayIndex: Int? = null,
    val categoryBreakdowns: List<CategoryTotal> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InsightsViewModel @Inject constructor(
    private val expenseRepository: ExpenseRepository,
    clock: Clock,
) : ViewModel() {

    private val zone = ZoneId.systemDefault()
    private val today: LocalDate = Instant.ofEpochMilli(clock.nowMillis()).atZone(zone).toLocalDate()
    private val currentMonth: YearMonth = YearMonth.from(today)

    private val selectedMonth = MutableStateFlow(currentMonth)
    private val selectedDayIndex = MutableStateFlow<Int?>(today.dayOfMonth - 1)

    val uiState: StateFlow<InsightsUiState> = combine(
        selectedMonth,
        selectedDayIndex,
    ) { ym, dayIdx -> ym to dayIdx }
        .flatMapLatest { (ym, dayIdx) ->
            val (monthStart, monthEnd) = monthBoundsEpoch(ym)
            val startDay = ym.atDay(1)
            val endDay = if (ym == currentMonth) today else ym.atEndOfMonth()
            val totalDays = ChronoUnit.DAYS.between(startDay, endDay).toInt().coerceAtLeast(0)
            val rangeStartEpoch = startDay.atStartOfDay(zone).toInstant().toEpochMilli()
            val rangeEndEpoch = endDay.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L

            combine(
                expenseRepository.observeConfirmedTotal(monthStart, monthEnd),
                expenseRepository.observeCategorySpendTotals(monthStart, monthEnd),
                expenseRepository.observeWeeklyDailyTotals(rangeStartEpoch, rangeEndEpoch),
            ) { confirmedTotal, categoryTotals, dailySpends ->
                val spendByDay = dailySpends.associate { spend ->
                    val d = Instant.ofEpochMilli(spend.dayEpochStart).atZone(zone).toLocalDate()
                    d to spend.totalPaise
                }
                val bars = (0..totalDays).map { offset ->
                    val d = startDay.plusDays(offset.toLong())
                    DayBarEntry(
                        date = d,
                        shortDayLabel = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3),
                        totalPaise = spendByDay[d] ?: MoneyPaise.ZERO,
                    )
                }
                InsightsUiState(
                    selectedMonth = ym,
                    isCurrentMonth = ym == currentMonth,
                    monthLabel = "${ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${ym.year}",
                    confirmedTotal = confirmedTotal,
                    weeklyBars = bars,
                    selectedDayIndex = dayIdx?.coerceIn(0, (bars.size - 1).coerceAtLeast(0)),
                    categoryBreakdowns = categoryTotals,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = InsightsUiState(selectedMonth = currentMonth),
        )

    fun onPreviousMonth() {
        selectedMonth.update { it.minusMonths(1) }
        selectedDayIndex.value = 0
    }

    fun onNextMonth() {
        val current = selectedMonth.value
        if (current < currentMonth) {
            val next = current.plusMonths(1)
            selectedMonth.value = next
            selectedDayIndex.value = if (next == currentMonth) {
                today.dayOfMonth - 1
            } else {
                0
            }
        }
    }

    fun onSelectDayBar(index: Int) {
        selectedDayIndex.value = index
    }
}

