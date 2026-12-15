package com.blupie.app.core.model

enum class ExpenseState {
    DRAFT,
    HANDOFF_LAUNCHED,
    CONFIRMED_SUCCESS,
    CONFIRMED_FAILED,
    PENDING_BANK,
    PAUSED_SKIPPED,
}

enum class VerificationSource {
    USER_CONFIRMED,
    CALLBACK_PREFILLED_USER_CONFIRMED,
    MANUAL_NO_HANDOFF,
    NOTIFICATION_AUTO_CAPTURED,
}

enum class HandoffMode {
    UPI_CHOOSER_URI,   // Mode B2: System chooser (Phase 0 primary default)
    UPI_TARGETED_URI,  // Mode B1: Targeted upi://pay to pinned app
    APP_LAUNCH_ONLY,   // Mode A: Native app launch fallback (signed QR / PSP block)
    NONE,
}

enum class ReflectionVerdict {
    WORTH_IT,
    NEUTRAL,
    COULD_SKIP,
}

data class Category(
    val id: String,
    val name: String,
    val iconKey: String,
    val isSystem: Boolean,
    val sortOrder: Int,
)

data class ExpenseIntent(
    val id: String,
    val reason: String,
    val futureMeNote: String?,
    val categoryId: String,
    val amountPaise: MoneyPaise,
    val recipientName: String?,
    val recipientVpa: String?,
    val state: ExpenseState,
    val verificationSource: VerificationSource,
    val handoffMode: HandoffMode,
    val upiAppPackage: String?,
    val upiTxnRef: String?,
    val spentOn: String? = null,
    val savingAlternative: String? = null,
    val reflectionDelayDays: Int,
    val reflectionDueAt: Long?,
    val reflectionVerdict: ReflectionVerdict?,
    val reflectionRespondedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val resolvedAt: Long?,
)

data class ExpenseWithCategory(
    val expense: ExpenseIntent,
    val category: Category,
)

data class HandoffAttempt(
    val id: String,
    val expenseId: String,
    val upiPackage: String,
    val handoffMode: HandoffMode,
    val rawCallbackResponse: String?,
    val parsedCallbackStatus: String?,
    val launchedAt: Long,
    val returnedAt: Long?,
)

data class PausedSavingsSummary(
    val count: Int,
    val totalPaise: MoneyPaise,
)

data class CategoryTotal(
    val category: Category,
    val totalPaise: MoneyPaise,
)

data class DailySpend(
    val dayEpochStart: Long,
    val totalPaise: MoneyPaise,
)

data class PayeeSuggestion(
    val vpa: String,
    val displayName: String?,
    val lastUsedAt: Long,
)

data class ParsedUpiQr(
    val rawUri: String,
    val payeeVpa: String,
    val payeeName: String?,
    val amountPaise: MoneyPaise?,
    val merchantCode: String?,
    val txnRef: String?,
    val txnNote: String?,
    val signature: String?,
    val isLikelyMerchant: Boolean,
)

data class ParsedUpiCallback(
    val status: String, // SUCCESS, FAILURE, SUBMITTED, NO_CALLBACK, UNKNOWN
    val txnRef: String?,
    val approvalRefNo: String?,
    val responseCode: String?,
    val rawTruncated: String?,
)

