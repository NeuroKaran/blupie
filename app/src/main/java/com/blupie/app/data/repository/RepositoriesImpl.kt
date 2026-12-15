package com.blupie.app.data.repository

import androidx.room.withTransaction
import com.blupie.app.core.common.Clock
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
import com.blupie.app.data.local.dao.AiChatDao
import com.blupie.app.data.local.dao.CategoryDao
import com.blupie.app.data.local.dao.ExpenseDao
import com.blupie.app.data.local.dao.HandoffAttemptDao
import com.blupie.app.data.local.db.BlupieDatabase
import com.blupie.app.data.local.db.SystemCategoriesSeed
import com.blupie.app.data.local.entity.AiChatMessageEntity
import com.blupie.app.data.local.entity.AiChatSessionEntity
import com.blupie.app.data.local.entity.HandoffAttemptEntity
import com.blupie.app.data.local.entity.toDomain
import com.blupie.app.data.local.entity.toEntity
import com.blupie.app.domain.repository.AiChatRepository
import com.blupie.app.domain.repository.CategoryRepository
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.domain.statemachine.ExpenseStateMachine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CategoryRepositoryImpl @Inject constructor(
    private val categoryDao: CategoryDao,
) : CategoryRepository {
    override fun observeCategories(): Flow<List<Category>> =
        categoryDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun ensureDefaultCategories() {
        categoryDao.insertAllIgnore(SystemCategoriesSeed.defaultCategories)
    }
}

@Singleton
class ExpenseRepositoryImpl @Inject constructor(
    private val db: BlupieDatabase,
    private val expenseDao: ExpenseDao,
    private val handoffAttemptDao: HandoffAttemptDao,
    private val stateMachine: ExpenseStateMachine,
    private val clock: Clock,
) : ExpenseRepository {

    override fun observeConfirmedExpenses(startEpoch: Long, endEpoch: Long): Flow<List<ExpenseWithCategory>> =
        expenseDao.observeConfirmedExpenses(startEpoch, endEpoch).map { rows ->
            rows.map { ExpenseWithCategory(it.expense.toDomain(), it.category.toDomain()) }
        }

    override fun observeConfirmedTotal(startEpoch: Long, endEpoch: Long): Flow<MoneyPaise> =
        expenseDao.observeConfirmedTotal(startEpoch, endEpoch).map(::MoneyPaise)

    override fun observePausedSavings(startEpoch: Long, endEpoch: Long): Flow<PausedSavingsSummary> =
        expenseDao.observePausedSavings(startEpoch, endEpoch).map {
            PausedSavingsSummary(count = it.pausedCount, totalPaise = MoneyPaise(it.totalPaise))
        }

    override fun observePendingReconciliations(): Flow<List<ExpenseIntent>> =
        expenseDao.observePendingReconciliations().map { rows -> rows.map { it.toDomain() } }

    override fun observeCategorySpendTotals(startEpoch: Long, endEpoch: Long): Flow<List<CategoryTotal>> =
        expenseDao.observeCategorySpendTotals(startEpoch, endEpoch).map { rows ->
            rows.map { CategoryTotal(it.category.toDomain(), MoneyPaise(it.totalPaise)) }
        }

    override fun observeWeeklyDailyTotals(weekStartEpoch: Long, weekEndEpoch: Long): Flow<List<DailySpend>> {
        val zone = ZoneId.systemDefault()
        return expenseDao.observeConfirmedExpenses(weekStartEpoch, weekEndEpoch).map { rows ->
            val grouped = rows.groupBy { row ->
                val ts = row.expense.resolvedAt ?: row.expense.createdAt
                Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
                    .atStartOfDay(zone).toInstant().toEpochMilli()
            }
            grouped.entries
                .sortedBy { it.key }
                .map { (dayStart, dayRows) ->
                    DailySpend(
                        dayEpochStart = dayStart,
                        totalPaise = MoneyPaise(dayRows.sumOf { it.expense.amountPaise }),
                    )
                }
        }
    }

    override fun observeLedger(query: String, stateFilter: ExpenseState?): Flow<List<ExpenseWithCategory>> =
        expenseDao.observeLedger(query.trim(), stateFilter).map { rows ->
            rows.map { ExpenseWithCategory(it.expense.toDomain(), it.category.toDomain()) }
        }

    override fun observeRecentPayees(limit: Int): Flow<List<PayeeSuggestion>> =
        expenseDao.observeRecentPayees(limit).map { rows ->
            rows.map { PayeeSuggestion(it.recipientVpa, it.recipientName, it.lastUsedAt) }
        }

    override fun observeDueReflectionsCount(nowEpoch: Long): Flow<Int> =
        expenseDao.observeDueReflectionsCount(nowEpoch)

    override fun observeById(id: String): Flow<ExpenseIntent?> =
        expenseDao.observeById(id).map { it?.toDomain() }

    override suspend fun getById(id: String): ExpenseIntent? =
        expenseDao.getById(id)?.toDomain()

    override suspend fun getDueReflections(nowEpoch: Long): List<ExpenseIntent> =
        expenseDao.getDueReflections(nowEpoch).map { it.toDomain() }

    override suspend fun getPendingReconciliationsOnce(): List<ExpenseIntent> =
        expenseDao.getPendingReconciliationsOnce().map { it.toDomain() }

    override suspend fun findRecentConfirmedByAmount(amountPaise: MoneyPaise, sinceEpoch: Long): List<ExpenseIntent> =
        expenseDao.findRecentConfirmedByAmount(amountPaise.value, sinceEpoch).map { it.toDomain() }

    override suspend fun getHandoffAttempts(expenseId: String): List<HandoffAttempt> =
        handoffAttemptDao.getForExpense(expenseId).map { it.toDomain() }

    override suspend fun getAllForExport(): List<ExpenseWithCategory> =
        expenseDao.getAllForExport().map { ExpenseWithCategory(it.expense.toDomain(), it.category.toDomain()) }

    override suspend fun createDraft(
        reason: String,
        categoryId: String,
        futureMeNote: String?,
        reflectionDelayDays: Int,
    ): ExpenseIntent {
        val draft = stateMachine.createDraft(
            id = UUID.randomUUID().toString(),
            reason = reason,
            categoryId = categoryId,
            futureMeNote = futureMeNote,
            reflectionDelayDays = reflectionDelayDays,
            nowEpoch = clock.nowMillis(),
        )
        expenseDao.upsert(draft.toEntity())
        return draft
    }

    override suspend fun updateDraftDetails(
        expenseId: String,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
    ): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        require(current.state == ExpenseState.DRAFT || current.state == ExpenseState.CONFIRMED_FAILED) {
            "Can only edit details in DRAFT or CONFIRMED_FAILED state, got ${current.state}"
        }
        val updated = current.copy(
            amountPaise = amountPaise,
            recipientVpa = recipientVpa?.trim()?.takeIf { it.isNotEmpty() },
            recipientName = recipientName?.trim()?.takeIf { it.isNotEmpty() },
            updatedAt = clock.nowMillis(),
        )
        expenseDao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun recordHandoffCallback(
        expenseId: String,
        rawCallbackResponse: String?,
        parsedCallbackStatus: String,
    ) {
        val latest = handoffAttemptDao.getLatestForExpense(expenseId) ?: return
        if (latest.returnedAt != null && parsedCallbackStatus == "NO_CALLBACK") return
        handoffAttemptDao.updateCallbackResult(
            attemptId = latest.id,
            rawCallbackResponse = rawCallbackResponse?.take(512),
            parsedCallbackStatus = parsedCallbackStatus,
            returnedAt = clock.nowMillis(),
        )
    }

    override suspend fun launchHandoff(
        expenseId: String,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
        handoffMode: HandoffMode,
        upiPackage: String,
    ): ExpenseIntent = db.withTransaction {
        val now = clock.nowMillis()
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()

        val updated = stateMachine.launchHandoff(
            current = current,
            amountPaise = amountPaise,
            recipientVpa = recipientVpa,
            recipientName = recipientName,
            handoffMode = handoffMode,
            upiAppPackage = upiPackage,
            nowEpoch = now,
        )
        expenseDao.upsert(updated.toEntity())
        handoffAttemptDao.insert(
            HandoffAttemptEntity(
                id = UUID.randomUUID().toString(),
                expenseId = expenseId,
                upiPackage = upiPackage,
                handoffMode = handoffMode,
                rawCallbackResponse = null,
                parsedCallbackStatus = null,
                launchedAt = now,
                returnedAt = null,
            ),
        )
        updated
    }

    override suspend fun logManualSpend(
        expenseId: String,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
    ): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        val updated = stateMachine.logManualSpend(
            current = current,
            amountPaise = amountPaise,
            recipientVpa = recipientVpa,
            recipientName = recipientName,
            nowEpoch = clock.nowMillis(),
        )
        expenseDao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun confirmSuccess(
        expenseId: String,
        finalAmountPaise: MoneyPaise,
        txnRef: String?,
        verificationSource: VerificationSource,
        recipientNameOverride: String?,
        recipientVpaOverride: String?,
    ): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        val confirmed = stateMachine.confirmSuccess(
            current = current,
            finalAmountPaise = finalAmountPaise,
            txnRef = txnRef,
            verificationSource = verificationSource,
            nowEpoch = clock.nowMillis(),
        )
        val cleanName = recipientNameOverride?.trim()?.takeIf { it.isNotEmpty() }
        val cleanVpa = recipientVpaOverride?.trim()?.takeIf { it.isNotEmpty() }
        val enriched = confirmed.copy(
            recipientName = confirmed.recipientName ?: cleanName,
            recipientVpa = confirmed.recipientVpa ?: cleanVpa,
        )
        expenseDao.upsert(enriched.toEntity())
        return enriched
    }

    override suspend fun recordAutoCapturedSpend(
        reason: String,
        categoryId: String,
        amountPaise: MoneyPaise,
        recipientVpa: String?,
        recipientName: String?,
        upiAppPackage: String?,
        txnRef: String?,
        dedupWindowMs: Long,
    ): ExpenseIntent? = db.withTransaction {
        val now = clock.nowMillis()
        val since = (now - dedupWindowMs).coerceAtLeast(0L)
        val recentSameAmount = expenseDao.findRecentConfirmedByAmount(amountPaise.value, since)
            .map { it.toDomain() }

        val cleanTxnRef = txnRef?.trim()?.takeIf { it.isNotEmpty() }
        val isDuplicate = recentSameAmount.any { existing ->
            when {
                // Exact same transaction reference -> guaranteed duplicate
                cleanTxnRef != null && !existing.upiTxnRef.isNullOrBlank() ->
                    existing.upiTxnRef.equals(cleanTxnRef, ignoreCase = true)
                // Otherwise cross-app / re-posted notification for same amount within dedup window:
                // allow distinct transactions from the SAME package if one has a different txnRef,
                // otherwise suppress TPAP + Bank double-notification for the same payment.
                else -> isLikelySameAutoPayment(existing, recipientName, recipientVpa, upiAppPackage, cleanTxnRef)
            }
        }
        if (isDuplicate) return@withTransaction null

        val captured = stateMachine.createAutoCapturedSpend(
            id = UUID.randomUUID().toString(),
            reason = reason,
            categoryId = categoryId,
            amountPaise = amountPaise,
            recipientVpa = recipientVpa,
            recipientName = recipientName,
            upiAppPackage = upiAppPackage,
            txnRef = cleanTxnRef,
            nowEpoch = now,
        )
        expenseDao.upsert(captured.toEntity())
        captured
    }

    private fun isLikelySameAutoPayment(
        existing: ExpenseIntent,
        newRecipientName: String?,
        newRecipientVpa: String?,
        newPkg: String?,
        newTxnRef: String?,
    ): Boolean {
        if (!newPkg.isNullOrBlank() && existing.upiAppPackage == newPkg) {
            // Two notifications from the same package within window:
            // If both carry different txnRefs we already handled that above; if one lacks txnRef or names match -> duplicate.
            if (newTxnRef == null || existing.upiTxnRef == null) return true
        }
        if (!newRecipientVpa.isNullOrBlank() && !existing.recipientVpa.isNullOrBlank()) {
            return newRecipientVpa.equals(existing.recipientVpa, ignoreCase = true)
        }
        if (!newRecipientName.isNullOrBlank() && !existing.recipientName.isNullOrBlank()) {
            val a = newRecipientName.lowercase().trim()
            val b = existing.recipientName.lowercase().trim()
            return a == b || a.contains(b) || b.contains(a)
        }
        // One of them is a generic bank alert ("Debited ₹240 via UPI") missing merchant name while TPAP logged ₹240 (or vice versa)
        return existing.upiAppPackage != newPkg
    }

    override suspend fun updateFutureMeNote(
        expenseId: String,
        futureMeNote: String?,
        reflectionDelayDays: Int,
    ): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        val updated = stateMachine.updateFutureMeNote(
            current = current,
            futureMeNote = futureMeNote,
            reflectionDelayDays = reflectionDelayDays,
            nowEpoch = clock.nowMillis(),
        )
        expenseDao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun saveSpendContext(
        expenseId: String,
        reason: String,
        spentOn: String?,
        savingAlternative: String?,
    ): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        val updated = stateMachine.saveSpendContext(
            current = current,
            reason = reason,
            spentOn = spentOn,
            savingAlternative = savingAlternative,
            nowEpoch = clock.nowMillis(),
        )
        expenseDao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun updateReason(
        expenseId: String,
        reason: String,
    ): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        val updated = stateMachine.updateReason(
            current = current,
            reason = reason,
            nowEpoch = clock.nowMillis(),
        )
        expenseDao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun markPendingBank(
        expenseId: String,
        finalAmountPaise: MoneyPaise,
    ): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        val updated = stateMachine.markPendingBank(
            current = current,
            finalAmountPaise = finalAmountPaise,
            nowEpoch = clock.nowMillis(),
        )
        expenseDao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun markFailed(expenseId: String): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        val updated = stateMachine.markFailed(current = current, nowEpoch = clock.nowMillis())
        expenseDao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun pauseAndSkip(
        expenseId: String,
        amountPaise: MoneyPaise,
    ): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        val updated = stateMachine.pauseAndSkip(
            current = current,
            amountPaise = amountPaise,
            nowEpoch = clock.nowMillis(),
        )
        expenseDao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun recordReflectionVerdict(
        expenseId: String,
        verdict: ReflectionVerdict,
    ): ExpenseIntent {
        val current = requireNotNull(expenseDao.getById(expenseId)) {
            "Expense $expenseId not found"
        }.toDomain()
        val updated = stateMachine.recordReflectionVerdict(
            current = current,
            verdict = verdict,
            nowEpoch = clock.nowMillis(),
        )
        expenseDao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun deleteExpense(expenseId: String) {
        expenseDao.deleteById(expenseId)
    }
}

@Singleton
class AiChatRepositoryImpl @Inject constructor(
    private val aiChatDao: AiChatDao,
    private val clock: Clock,
) : AiChatRepository {

    override fun observeSessionPreviews(): Flow<List<AiChatSessionPreview>> =
        aiChatDao.observeSessionPreviews().map { rows ->
            rows.map { row ->
                AiChatSessionPreview(
                    session = row.session.toDomain(),
                    messageCount = row.messageCount,
                    lastMessagePreview = row.lastMessagePreview,
                )
            }
        }

    override fun observeSession(sessionId: String): Flow<AiChatSession?> =
        aiChatDao.observeSession(sessionId).map { it?.toDomain() }

    override fun observeMessages(sessionId: String): Flow<List<AiChatMessage>> =
        aiChatDao.observeMessages(sessionId).map { rows -> rows.map { it.toDomain() } }

    override suspend fun getSession(sessionId: String): AiChatSession? =
        aiChatDao.getSession(sessionId)?.toDomain()

    override suspend fun getRecentMessages(sessionId: String, limit: Int): List<AiChatMessage> =
        aiChatDao.getRecentMessagesDesc(sessionId, limit).reversed().map { it.toDomain() }

    override suspend fun createSession(title: String): AiChatSession {
        val now = clock.nowMillis()
        val session = AiChatSession(
            id = UUID.randomUUID().toString(),
            title = title.ifBlank { "New chat" },
            rollingMemory = "",
            activeTopic = null,
            createdAt = now,
            updatedAt = now,
        )
        aiChatDao.upsertSession(session.toEntity())
        return session
    }

    override suspend fun appendMessage(
        sessionId: String,
        role: AiMessageRole,
        content: String,
        groundingSummary: String?,
        generationMs: Long?,
    ): AiChatMessage {
        val now = clock.nowMillis()
        val msg = AiChatMessage(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = role,
            content = content,
            groundingSummary = groundingSummary,
            generationMs = generationMs,
            createdAt = now,
        )
        aiChatDao.upsertMessage(msg.toEntity())
        val existing = aiChatDao.getSession(sessionId)
        if (existing != null) {
            aiChatDao.upsertSession(existing.copy(updatedAt = now))
        }
        return msg
    }

    override suspend fun updateMessage(
        messageId: String,
        sessionId: String,
        role: AiMessageRole,
        content: String,
        groundingSummary: String?,
        generationMs: Long?,
        createdAt: Long,
    ) {
        aiChatDao.upsertMessage(
            AiChatMessageEntity(
                id = messageId,
                sessionId = sessionId,
                role = role,
                content = content,
                groundingSummary = groundingSummary,
                generationMs = generationMs,
                createdAt = createdAt,
            ),
        )
    }

    override suspend fun updateSessionMemory(
        sessionId: String,
        title: String,
        rollingMemory: String,
        activeTopic: String?,
    ) {
        aiChatDao.updateSessionMemory(
            sessionId = sessionId,
            title = title,
            rollingMemory = rollingMemory,
            activeTopic = activeTopic,
            updatedAt = clock.nowMillis(),
        )
    }

    override suspend fun clearSessionMessagesAndMemory(sessionId: String) {
        aiChatDao.clearMessagesForSession(sessionId)
        aiChatDao.updateSessionMemory(
            sessionId = sessionId,
            title = "New chat",
            rollingMemory = "",
            activeTopic = null,
            updatedAt = clock.nowMillis(),
        )
    }

    override suspend fun deleteSession(sessionId: String) {
        aiChatDao.deleteSessionById(sessionId)
    }

    override suspend fun deleteAllSessions() {
        aiChatDao.deleteAllSessions()
    }
}

