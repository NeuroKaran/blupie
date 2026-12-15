package com.blupie.app.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.data.local.entity.AiChatMessageEntity
import com.blupie.app.data.local.entity.AiChatSessionEntity
import com.blupie.app.data.local.entity.CategoryEntity
import com.blupie.app.data.local.entity.ExpenseIntentEntity
import com.blupie.app.data.local.entity.HandoffAttemptEntity
import kotlinx.coroutines.flow.Flow

data class ExpenseWithCategoryRow(
    @Embedded val expense: ExpenseIntentEntity,
    @Relation(
        parentColumn = "category_id",
        entityColumn = "id",
    )
    val category: CategoryEntity,
)

data class PausedSavingsRow(
    @ColumnInfo(name = "paused_count") val pausedCount: Int,
    @ColumnInfo(name = "total_paise") val totalPaise: Long,
)

data class CategoryTotalRow(
    @Embedded val category: CategoryEntity,
    @ColumnInfo(name = "total_paise") val totalPaise: Long,
)

data class PayeeSuggestionRow(
    @ColumnInfo(name = "recipient_vpa") val recipientVpa: String,
    @ColumnInfo(name = "recipient_name") val recipientName: String?,
    @ColumnInfo(name = "last_used_at") val lastUsedAt: Long,
)

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sort_order ASC, name ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(categories: List<CategoryEntity>)

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int
}

@Dao
interface ExpenseDao {
    @Upsert
    suspend fun upsert(entity: ExpenseIntentEntity)

    @Query("SELECT * FROM expense_intents WHERE id = :id")
    suspend fun getById(id: String): ExpenseIntentEntity?

    @Query("SELECT * FROM expense_intents WHERE id = :id")
    fun observeById(id: String): Flow<ExpenseIntentEntity?>

    @Transaction
    @Query("SELECT * FROM expense_intents ORDER BY created_at DESC")
    suspend fun getAllForExport(): List<ExpenseWithCategoryRow>

    @Query("DELETE FROM expense_intents WHERE id = :id")
    suspend fun deleteById(id: String)

    @Transaction
    @Query(
        """
        SELECT * FROM expense_intents
        WHERE state = 'CONFIRMED_SUCCESS'
          AND COALESCE(resolved_at, created_at) BETWEEN :startEpoch AND :endEpoch
        ORDER BY COALESCE(resolved_at, created_at) DESC
        """,
    )
    fun observeConfirmedExpenses(startEpoch: Long, endEpoch: Long): Flow<List<ExpenseWithCategoryRow>>

    @Query(
        """
        SELECT COALESCE(SUM(amount_paise), 0) FROM expense_intents
        WHERE state = 'CONFIRMED_SUCCESS'
          AND COALESCE(resolved_at, created_at) BETWEEN :startEpoch AND :endEpoch
        """,
    )
    fun observeConfirmedTotal(startEpoch: Long, endEpoch: Long): Flow<Long>

    @Query(
        """
        SELECT COUNT(*) AS paused_count, COALESCE(SUM(amount_paise), 0) AS total_paise
        FROM expense_intents
        WHERE state = 'PAUSED_SKIPPED'
          AND updated_at BETWEEN :startEpoch AND :endEpoch
        """,
    )
    fun observePausedSavings(startEpoch: Long, endEpoch: Long): Flow<PausedSavingsRow>

    @Query(
        """
        SELECT * FROM expense_intents
        WHERE state IN ('HANDOFF_LAUNCHED', 'PENDING_BANK')
        ORDER BY updated_at DESC
        """,
    )
    fun observePendingReconciliations(): Flow<List<ExpenseIntentEntity>>

    @Query(
        """
        SELECT * FROM expense_intents
        WHERE state IN ('HANDOFF_LAUNCHED', 'PENDING_BANK')
        ORDER BY updated_at DESC
        """,
    )
    suspend fun getPendingReconciliationsOnce(): List<ExpenseIntentEntity>

    @Query(
        """
        SELECT * FROM expense_intents
        WHERE state = 'CONFIRMED_SUCCESS'
          AND amount_paise = :amountPaise
          AND COALESCE(resolved_at, created_at) >= :sinceEpoch
        ORDER BY COALESCE(resolved_at, created_at) DESC
        """,
    )
    suspend fun findRecentConfirmedByAmount(amountPaise: Long, sinceEpoch: Long): List<ExpenseIntentEntity>

    @Query(
        """
        SELECT c.*, COALESCE(SUM(e.amount_paise), 0) AS total_paise
        FROM categories c
        INNER JOIN expense_intents e ON e.category_id = c.id
        WHERE e.state = 'CONFIRMED_SUCCESS'
          AND COALESCE(e.resolved_at, e.created_at) BETWEEN :startEpoch AND :endEpoch
        GROUP BY c.id
        ORDER BY total_paise DESC
        """,
    )
    fun observeCategorySpendTotals(startEpoch: Long, endEpoch: Long): Flow<List<CategoryTotalRow>>

    @Transaction
    @Query(
        """
        SELECT * FROM expense_intents
        WHERE (:stateFilter IS NULL OR state = :stateFilter)
          AND (
            :query = '' OR
            reason LIKE '%' || :query || '%' OR
            COALESCE(future_me_note, '') LIKE '%' || :query || '%' OR
            COALESCE(spent_on, '') LIKE '%' || :query || '%' OR
            COALESCE(saving_alternative, '') LIKE '%' || :query || '%' OR
            COALESCE(recipient_name, '') LIKE '%' || :query || '%' OR
            COALESCE(recipient_vpa, '') LIKE '%' || :query || '%'
          )
        ORDER BY updated_at DESC
        """,
    )
    fun observeLedger(query: String, stateFilter: ExpenseState?): Flow<List<ExpenseWithCategoryRow>>

    @Query(
        """
        SELECT recipient_vpa, MAX(recipient_name) AS recipient_name, MAX(updated_at) AS last_used_at
        FROM expense_intents
        WHERE recipient_vpa IS NOT NULL AND TRIM(recipient_vpa) != ''
        GROUP BY recipient_vpa
        ORDER BY last_used_at DESC
        LIMIT :limit
        """,
    )
    fun observeRecentPayees(limit: Int): Flow<List<PayeeSuggestionRow>>

    @Query(
        """
        SELECT * FROM expense_intents
        WHERE state = 'CONFIRMED_SUCCESS'
          AND future_me_note IS NOT NULL
          AND TRIM(future_me_note) != ''
          AND reflection_verdict IS NULL
          AND reflection_due_at IS NOT NULL
          AND reflection_due_at <= :nowEpoch
        ORDER BY reflection_due_at ASC
        """,
    )
    suspend fun getDueReflections(nowEpoch: Long): List<ExpenseIntentEntity>

    @Query(
        """
        SELECT COUNT(*) FROM expense_intents
        WHERE state = 'CONFIRMED_SUCCESS'
          AND future_me_note IS NOT NULL
          AND TRIM(future_me_note) != ''
          AND reflection_verdict IS NULL
          AND reflection_due_at IS NOT NULL
          AND reflection_due_at <= :nowEpoch
        """,
    )
    fun observeDueReflectionsCount(nowEpoch: Long): Flow<Int>
}

@Dao
interface HandoffAttemptDao {
    @Insert
    suspend fun insert(attempt: HandoffAttemptEntity)

    @Query("SELECT * FROM handoff_attempts WHERE expense_id = :expenseId ORDER BY launched_at DESC")
    suspend fun getForExpense(expenseId: String): List<HandoffAttemptEntity>

    @Query("SELECT * FROM handoff_attempts WHERE expense_id = :expenseId ORDER BY launched_at DESC LIMIT 1")
    suspend fun getLatestForExpense(expenseId: String): HandoffAttemptEntity?

    @Query(
        """
        UPDATE handoff_attempts
        SET raw_callback_response = :rawCallbackResponse,
            parsed_callback_status = :parsedCallbackStatus,
            returned_at = :returnedAt
        WHERE id = :attemptId
        """,
    )
    suspend fun updateCallbackResult(
        attemptId: String,
        rawCallbackResponse: String?,
        parsedCallbackStatus: String,
        returnedAt: Long,
    )
}

data class AiChatSessionPreviewRow(
    @Embedded val session: AiChatSessionEntity,
    @ColumnInfo(name = "message_count") val messageCount: Int,
    @ColumnInfo(name = "last_message_preview") val lastMessagePreview: String?,
)

@Dao
interface AiChatDao {
    @Query(
        """
        SELECT s.*,
               (SELECT COUNT(*) FROM ai_chat_messages m WHERE m.session_id = s.id) AS message_count,
               (SELECT m.content FROM ai_chat_messages m WHERE m.session_id = s.id ORDER BY m.created_at DESC LIMIT 1) AS last_message_preview
        FROM ai_chat_sessions s
        ORDER BY s.updated_at DESC
        """,
    )
    fun observeSessionPreviews(): Flow<List<AiChatSessionPreviewRow>>

    @Query("SELECT * FROM ai_chat_sessions WHERE id = :sessionId")
    fun observeSession(sessionId: String): Flow<AiChatSessionEntity?>

    @Query("SELECT * FROM ai_chat_sessions WHERE id = :sessionId")
    suspend fun getSession(sessionId: String): AiChatSessionEntity?

    @Query("SELECT * FROM ai_chat_messages WHERE session_id = :sessionId ORDER BY created_at ASC")
    fun observeMessages(sessionId: String): Flow<List<AiChatMessageEntity>>

    @Query("SELECT * FROM ai_chat_messages WHERE session_id = :sessionId ORDER BY created_at DESC LIMIT :limit")
    suspend fun getRecentMessagesDesc(sessionId: String, limit: Int): List<AiChatMessageEntity>

    @Upsert
    suspend fun upsertSession(session: AiChatSessionEntity)

    @Upsert
    suspend fun upsertMessage(message: AiChatMessageEntity)

    @Query(
        """
        UPDATE ai_chat_sessions
        SET title = :title,
            rolling_memory = :rollingMemory,
            active_topic = :activeTopic,
            updated_at = :updatedAt
        WHERE id = :sessionId
        """,
    )
    suspend fun updateSessionMemory(
        sessionId: String,
        title: String,
        rollingMemory: String,
        activeTopic: String?,
        updatedAt: Long,
    )

    @Query("DELETE FROM ai_chat_messages WHERE session_id = :sessionId")
    suspend fun clearMessagesForSession(sessionId: String)

    @Query("DELETE FROM ai_chat_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: String)

    @Query("DELETE FROM ai_chat_sessions")
    suspend fun deleteAllSessions()
}

