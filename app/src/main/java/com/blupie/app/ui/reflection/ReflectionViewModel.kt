package com.blupie.app.ui.reflection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blupie.app.core.common.Clock
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.domain.repository.CategoryRepository
import com.blupie.app.domain.repository.ExpenseRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

data class ReflectionCardItem(
    val expense: ExpenseIntent,
    val categoryName: String,
    val daysAgo: Long,
)

data class ReflectionUiState(
    val isLoading: Boolean = true,
    val queue: List<ReflectionCardItem> = emptyList(),
    val currentIndex: Int = 0,
    val completedCount: Int = 0,
) {
    val currentCard: ReflectionCardItem? get() = queue.getOrNull(currentIndex)
}

@HiltViewModel
class ReflectionViewModel @Inject constructor(
    private val expenseRepository: ExpenseRepository,
    private val categoryRepository: CategoryRepository,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReflectionUiState())
    val uiState: StateFlow<ReflectionUiState> = _uiState.asStateFlow()

    init {
        loadQueue()
    }

    private fun loadQueue() {
        viewModelScope.launch {
            val now = clock.nowMillis()
            val categories = categoryRepository.observeCategories().first().associateBy { it.id }
            val due = expenseRepository.getDueReflections(now)
            val cards = due.map { expense ->
                val daysAgo = TimeUnit.MILLISECONDS.toDays((now - expense.createdAt).coerceAtLeast(0L))
                ReflectionCardItem(
                    expense = expense,
                    categoryName = categories[expense.categoryId]?.name ?: "Other",
                    daysAgo = daysAgo,
                )
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    queue = cards,
                    currentIndex = 0,
                )
            }
        }
    }

    fun onSubmitVerdict(verdict: ReflectionVerdict) {
        val card = _uiState.value.currentCard ?: return
        viewModelScope.launch {
            runCatching {
                expenseRepository.recordReflectionVerdict(card.expense.id, verdict)
            }.onSuccess {
                _uiState.update { current ->
                    current.copy(
                        currentIndex = current.currentIndex + 1,
                        completedCount = current.completedCount + 1,
                    )
                }
            }
        }
    }
}

