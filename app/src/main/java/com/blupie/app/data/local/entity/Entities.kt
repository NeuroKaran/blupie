package com.blupie.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.blupie.app.core.model.AiChatMessage
import com.blupie.app.core.model.AiChatSession
import com.blupie.app.core.model.AiMessageRole
import com.blupie.app.core.model.Category
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffAttempt
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.core.model.VerificationSource

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "icon_key")
    val iconKey: String,
    @ColumnInfo(name = "is_system", defaultValue = "1")
    val isSystem: Boolean = true,
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "expense_intents",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["state", "updated_at"], name = "idx_expense_state_updated"),
        Index(value = ["category_id", "created_at"], name = "idx_expense_category_created"),
        Index(value = ["reflection_due_at"], name = "idx_expense_reflection_due"),
    ],
)
data class ExpenseIntentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "future_me_note")
    val futureMeNote: String?,
    @ColumnInfo(name = "category_id")
    val categoryId: String,
    @ColumnInfo(name = "amount_paise")
    val amountPaise: Long,
    @ColumnInfo(name = "recipient_name")
    val recipientName: String?,
    @ColumnInfo(name = "recipient_vpa")
    val recipientVpa: String?,
    @ColumnInfo(name = "state")
    val state: ExpenseState,
    @ColumnInfo(name = "verification_source")
    val verificationSource: VerificationSource,
    @ColumnInfo(name = "handoff_mode")
    val handoffMode: HandoffMode,
    @ColumnInfo(name = "upi_app_package")
    val upiAppPackage: String?,
    @ColumnInfo(name = "upi_txn_ref")
    val upiTxnRef: String?,
    @ColumnInfo(name = "spent_on")
    val spentOn: String? = null,
    @ColumnInfo(name = "saving_alternative")
    val savingAlternative: String? = null,
    @ColumnInfo(name = "reflection_delay_days", defaultValue = "7")
    val reflectionDelayDays: Int = 7,
    @ColumnInfo(name = "reflection_due_at")
    val reflectionDueAt: Long?,
    @ColumnInfo(name = "reflection_verdict")
    val reflectionVerdict: ReflectionVerdict?,
    @ColumnInfo(name = "reflection_responded_at")
    val reflectionRespondedAt: Long?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "resolved_at")
    val resolvedAt: Long?,
)

@Entity(
    tableName = "handoff_attempts",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseIntentEntity::class,
            parentColumns = ["id"],
            childColumns = ["expense_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["expense_id", "launched_at"], name = "idx_handoff_expense_launched"),
    ],
)
data class HandoffAttemptEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "expense_id")
    val expenseId: String,
    @ColumnInfo(name = "upi_package")
    val upiPackage: String,
    @ColumnInfo(name = "handoff_mode")
    val handoffMode: HandoffMode,
    @ColumnInfo(name = "raw_callback_response")
    val rawCallbackResponse: String?,
    @ColumnInfo(name = "parsed_callback_status")
    val parsedCallbackStatus: String?,
    @ColumnInfo(name = "launched_at")
    val launchedAt: Long,
    @ColumnInfo(name = "returned_at")
    val returnedAt: Long?,
)

fun CategoryEntity.toDomain(): Category = Category(
    id = id,
    name = name,
    iconKey = iconKey,
    isSystem = isSystem,
    sortOrder = sortOrder,
)

fun ExpenseIntentEntity.toDomain(): ExpenseIntent = ExpenseIntent(
    id = id,
    reason = reason,
    futureMeNote = futureMeNote,
    categoryId = categoryId,
    amountPaise = MoneyPaise(amountPaise),
    recipientName = recipientName,
    recipientVpa = recipientVpa,
    state = state,
    verificationSource = verificationSource,
    handoffMode = handoffMode,
    upiAppPackage = upiAppPackage,
    upiTxnRef = upiTxnRef,
    spentOn = spentOn,
    savingAlternative = savingAlternative,
    reflectionDelayDays = reflectionDelayDays,
    reflectionDueAt = reflectionDueAt,
    reflectionVerdict = reflectionVerdict,
    reflectionRespondedAt = reflectionRespondedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    resolvedAt = resolvedAt,
)

fun ExpenseIntent.toEntity(): ExpenseIntentEntity = ExpenseIntentEntity(
    id = id,
    reason = reason,
    futureMeNote = futureMeNote,
    categoryId = categoryId,
    amountPaise = amountPaise.value,
    recipientName = recipientName,
    recipientVpa = recipientVpa,
    state = state,
    verificationSource = verificationSource,
    handoffMode = handoffMode,
    upiAppPackage = upiAppPackage,
    upiTxnRef = upiTxnRef,
    spentOn = spentOn,
    savingAlternative = savingAlternative,
    reflectionDelayDays = reflectionDelayDays,
    reflectionDueAt = reflectionDueAt,
    reflectionVerdict = reflectionVerdict,
    reflectionRespondedAt = reflectionRespondedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    resolvedAt = resolvedAt,
)

fun HandoffAttemptEntity.toDomain(): HandoffAttempt = HandoffAttempt(
    id = id,
    expenseId = expenseId,
    upiPackage = upiPackage,
    handoffMode = handoffMode,
    rawCallbackResponse = rawCallbackResponse,
    parsedCallbackStatus = parsedCallbackStatus,
    launchedAt = launchedAt,
    returnedAt = returnedAt,
)

@Entity(
    tableName = "ai_chat_sessions",
    indices = [
        Index(value = ["updated_at"], name = "idx_ai_session_updated"),
    ],
)
data class AiChatSessionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "rolling_memory", defaultValue = "")
    val rollingMemory: String = "",
    @ColumnInfo(name = "active_topic")
    val activeTopic: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(
    tableName = "ai_chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = AiChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["session_id", "created_at"], name = "idx_ai_msg_session_created"),
    ],
)
data class AiChatMessageEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "role")
    val role: AiMessageRole,
    @ColumnInfo(name = "content")
    val content: String,
    @ColumnInfo(name = "grounding_summary")
    val groundingSummary: String? = null,
    @ColumnInfo(name = "generation_ms")
    val generationMs: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)

fun AiChatSessionEntity.toDomain(): AiChatSession = AiChatSession(
    id = id,
    title = title,
    rollingMemory = rollingMemory,
    activeTopic = activeTopic,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun AiChatSession.toEntity(): AiChatSessionEntity = AiChatSessionEntity(
    id = id,
    title = title,
    rollingMemory = rollingMemory,
    activeTopic = activeTopic,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun AiChatMessageEntity.toDomain(): AiChatMessage = AiChatMessage(
    id = id,
    sessionId = sessionId,
    role = role,
    content = content,
    groundingSummary = groundingSummary,
    generationMs = generationMs,
    createdAt = createdAt,
)

fun AiChatMessage.toEntity(): AiChatMessageEntity = AiChatMessageEntity(
    id = id,
    sessionId = sessionId,
    role = role,
    content = content,
    groundingSummary = groundingSummary,
    generationMs = generationMs,
    createdAt = createdAt,
)

