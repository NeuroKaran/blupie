package com.blupie.app.domain.repository

import com.blupie.app.core.model.AiChatMessage
import com.blupie.app.core.model.AiChatSession
import com.blupie.app.core.model.AiChatSessionPreview
import com.blupie.app.core.model.AiMessageRole
import com.blupie.app.core.model.Category
import com.blupie.app.core.model.CategoryTotal
import com.blupie.app.core.model.DailySpend
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.ExpenseWithCategory
import com.blupie.app.core.model.HandoffAttempt
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.PausedSavingsSummary
import com.blupie.app.core.model.PayeeSuggestion
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.core.model.VerificationSource
import kotlinx.coroutines.flow.Flow

interface CategoryRepository {
    fun observeCategories(): Flow<List<Category>>
    suspend fun ensureDefaultCategories()
}

interface ExpenseRepository {
    fun observeConfirmedExpenses(startEpoch: Long, endEpoch: Long): Flow<List<ExpenseWithCategory>>
    fun observeConfirmedTotal(startEpoch: Long, endEpoch: Long): Flow<MoneyPaise>
    fun observePausedSavings(startEpoch: Long, endEpoch: Long): Flow<PausedSavingsSummary>
    fun observePendingReconciliations(): Flow<List<ExpenseIntent>>
    fun observeCategorySpendTotals(startEpoch: Long, endEpoch: Long): Flow<List<CategoryTotal>>
    fun observeWeeklyDailyTotals(weekStartEpoch: Long, weekEndEpoch: Long): Flow<List<DailySpend>>
    fun observeLedger(query: String, stateFilter: ExpenseState?): Flow<List<ExpenseWithCategory>>
    fun observeRecentPayees(limit: Int = 8): Flow<List<PayeeSuggestion>>
    fun observeDueReflectionsCount(nowEpoch: Long): Flow<Int>

    fun observeById(id: String): Flow<ExpenseIntent?>
    suspend fun getById(id: String): ExpenseIntent?
    suspend fun getDueReflections(nowEpoch: Long): List<ExpenseIntent>
    suspend fun getPendingReconciliationsOnce(): List<ExpenseIntent>
    suspend fun findRecentConfirmedByAmount(amountPaise: MoneyPaise, sinceEpoch: Long): List<ExpenseIntent>
    suspend fun getHandoffAttempts(expenseId: String): List<HandoffAttempt>
    suspend fun getAllForExport(): List<ExpenseWithCategory>

    suspend fun createDraft(
        reason: String,
        categoryId: String,
        futureMeNote: String?,
        reflectionDelayDays: Int,
    ): ExpenseIntent

    suspend fun updateDraftDetails(
        expenseId: String,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
    ): ExpenseIntent

    suspend fun recordHandoffCallback(
        expenseId: String,
        rawCallbackResponse: String?,
        parsedCallbackStatus: String,
    )

    suspend fun launchHandoff(
        expenseId: String,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
        handoffMode: HandoffMode,
        upiPackage: String,
    ): ExpenseIntent

    suspend fun logManualSpend(
        expenseId: String,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
    ): ExpenseIntent

    suspend fun confirmSuccess(
        expenseId: String,
        finalAmountPaise: MoneyPaise,
        txnRef: String?,
        verificationSource: VerificationSource,
        recipientNameOverride: String? = null,
        recipientVpaOverride: String? = null,
    ): ExpenseIntent

    suspend fun recordAutoCapturedSpend(
        reason: String,
        categoryId: String,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
        upiAppPackage: String?,
        txnRef: String?,
        dedupWindowMs: Long = 90_000L,
    ): ExpenseIntent?

    suspend fun markPendingBank(
        expenseId: String,
        finalAmountPaise: MoneyPaise,
    ): ExpenseIntent

    suspend fun markFailed(expenseId: String): ExpenseIntent

    suspend fun pauseAndSkip(
        expenseId: String,
        amountPaise: MoneyPaise,
    ): ExpenseIntent

    suspend fun recordReflectionVerdict(
        expenseId: String,
        verdict: ReflectionVerdict,
    ): ExpenseIntent

    suspend fun updateFutureMeNote(
        expenseId: String,
        futureMeNote: String?,
        reflectionDelayDays: Int,
    ): ExpenseIntent

    suspend fun saveSpendContext(
        expenseId: String,
        reason: String,
        spentOn: String?,
        savingAlternative: String?,
    ): ExpenseIntent

    suspend fun updateReason(
        expenseId: String,
        reason: String,
    ): ExpenseIntent

    suspend fun deleteExpense(expenseId: String)
}

interface AiChatRepository {
    fun observeSessionPreviews(): Flow<List<AiChatSessionPreview>>
    fun observeSession(sessionId: String): Flow<AiChatSession?>
    fun observeMessages(sessionId: String): Flow<List<AiChatMessage>>
    suspend fun getSession(sessionId: String): AiChatSession?
    suspend fun getRecentMessages(sessionId: String, limit: Int): List<AiChatMessage>
    suspend fun createSession(title: String = "New chat"): AiChatSession
    suspend fun appendMessage(
        sessionId: String,
        role: AiMessageRole,
        content: String,
        groundingSummary: String? = null,
        generationMs: Long? = null,
    ): AiChatMessage
    suspend fun updateMessage(
        messageId: String,
        sessionId: String,
        role: AiMessageRole,
        content: String,
        groundingSummary: String? = null,
        generationMs: Long? = null,
        createdAt: Long,
    )
    suspend fun updateSessionMemory(
        sessionId: String,
        title: String,
        rollingMemory: String,
        activeTopic: String?,
    )
    suspend fun clearSessionMessagesAndMemory(sessionId: String)
    suspend fun deleteSession(sessionId: String)
    suspend fun deleteAllSessions()
}

