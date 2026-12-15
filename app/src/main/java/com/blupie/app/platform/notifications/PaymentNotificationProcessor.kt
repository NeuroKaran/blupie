package com.blupie.app.platform.notifications

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.blupie.app.core.common.Clock
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.VerificationSource
import com.blupie.app.data.prefs.UserPreferencesDataStore
import com.blupie.app.domain.repository.CategoryRepository
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.platform.upi.ScannedQrContextStore
import com.blupie.app.platform.workers.BlupieNotifications
import com.blupie.app.platform.workers.BlupieWorkScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

sealed interface NotificationProcessOutcome {
    data object Ignored : NotificationProcessOutcome
    data object Duplicate : NotificationProcessOutcome
    data class ReconciledHandoff(val expense: ExpenseIntent) : NotificationProcessOutcome
    data class AutoLogged(val expense: ExpenseIntent) : NotificationProcessOutcome
}

@Singleton
class PaymentNotificationProcessor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val expenseRepository: ExpenseRepository,
    private val categoryRepository: CategoryRepository,
    private val prefsStore: UserPreferencesDataStore,
    private val scannedQrContextStore: ScannedQrContextStore,
    private val workScheduler: BlupieWorkScheduler,
    private val clock: Clock,
) {
    private val mutex = Mutex()
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var cachedUpiHandlerPackages: Pair<Long, Set<String>>? = null

    suspend fun processNotification(
        packageName: String,
        notificationKey: String,
        title: String?,
        text: String?,
        bigText: String? = null,
        notificationCategory: String? = null,
    ): NotificationProcessOutcome {
        val userPrefs = prefsStore.preferences.first()
        if (!userPrefs.notificationAutoCaptureEnabled) return NotificationProcessOutcome.Ignored

        val dynamicHandlers = resolveUpiHandlersCached()
        val parsed = PaymentNotificationParser.parse(
            packageName = packageName,
            title = title,
            text = text,
            bigText = bigText,
            notificationCategory = notificationCategory,
            dynamicUpiHandlers = dynamicHandlers,
        ) ?: return NotificationProcessOutcome.Ignored

        categoryRepository.ensureDefaultCategories()

        return mutex.withLock {
            val now = clock.nowMillis()
            val cacheSignature = "$notificationKey|${parsed.amountPaise.value}|${parsed.fingerprintText}"
            if (isRecentlyProcessed(cacheSignature, now)) {
                return@withLock NotificationProcessOutcome.Duplicate
            }

            val pending = expenseRepository.getPendingReconciliationsOnce()
            val matchedPending = findMatchingPendingHandoff(
                pending = pending,
                activeHandoffId = userPrefs.activeHandoffId,
                parsed = parsed,
                nowEpoch = now,
            )

            if (matchedPending != null) {
                val confirmed = expenseRepository.confirmSuccess(
                    expenseId = matchedPending.id,
                    finalAmountPaise = parsed.amountPaise,
                    txnRef = parsed.txnRef,
                    verificationSource = VerificationSource.NOTIFICATION_AUTO_CAPTURED,
                    recipientNameOverride = parsed.payeeName,
                    recipientVpaOverride = parsed.payeeVpa,
                )
                if (userPrefs.activeHandoffId == matchedPending.id) {
                    prefsStore.setActiveHandoffId(null)
                }
                scannedQrContextStore.clear(matchedPending.id)
                runCatching { workScheduler.cancelAbandonedHandoff(matchedPending.id) }
                BlupieNotifications.cancelPayAssistNotification(context)
                BlupieNotifications.postAutoCapturedNotification(
                    context = context,
                    expenseId = confirmed.id,
                    titleLabel = confirmed.reason,
                    amountFormatted = parsed.amountPaise.toRupeesFormatted(),
                    wasHandoffReconciled = true,
                )
                markProcessed(cacheSignature, now)
                return@withLock NotificationProcessOutcome.ReconciledHandoff(confirmed)
            }

            val reason = parsed.payeeName
                ?: parsed.payeeVpa
                ?: "${parsed.sourceAppLabel} UPI spend"

            val captured = expenseRepository.recordAutoCapturedSpend(
                reason = reason,
                categoryId = parsed.suggestedCategoryId,
                amountPaise = parsed.amountPaise,
                recipientVpa = parsed.payeeVpa,
                recipientName = parsed.payeeName,
                upiAppPackage = parsed.sourcePackage,
                txnRef = parsed.txnRef,
            ) ?: run {
                markProcessed(cacheSignature, now)
                return@withLock NotificationProcessOutcome.Duplicate
            }

            BlupieNotifications.postAutoCapturedNotification(
                context = context,
                expenseId = captured.id,
                titleLabel = captured.reason,
                amountFormatted = parsed.amountPaise.toRupeesFormatted(),
                wasHandoffReconciled = false,
            )
            markProcessed(cacheSignature, now)
            NotificationProcessOutcome.AutoLogged(captured)
        }
    }

    private fun findMatchingPendingHandoff(
        pending: List<ExpenseIntent>,
        activeHandoffId: String?,
        parsed: ParsedPaymentNotification,
        nowEpoch: Long,
    ): ExpenseIntent? {
        val recentPending = pending.filter { (nowEpoch - it.updatedAt) <= PENDING_MATCH_WINDOW_MS }
        if (recentPending.isEmpty()) return null

        val prioritized = recentPending.sortedWith(
            compareByDescending<ExpenseIntent> { it.id == activeHandoffId }
                .thenByDescending { it.updatedAt },
        )

        return prioritized.firstOrNull { item ->
            val amountCompatible = item.amountPaise.value == 0L || item.amountPaise == parsed.amountPaise
            if (!amountCompatible) return@firstOrNull false

            val isActive = item.id == activeHandoffId
            val samePackage = item.upiAppPackage == parsed.sourcePackage
            val viaChooser = item.upiAppPackage == "CHOOSER"
            val vpaMatches = !item.recipientVpa.isNullOrBlank() &&
                !parsed.payeeVpa.isNullOrBlank() &&
                item.recipientVpa.equals(parsed.payeeVpa, ignoreCase = true)
            val nameMatches = !item.recipientName.isNullOrBlank() &&
                !parsed.payeeName.isNullOrBlank() && (
                    item.recipientName.contains(parsed.payeeName, ignoreCase = true) ||
                        parsed.payeeName.contains(item.recipientName, ignoreCase = true)
                    )
            val exactNonZeroAmount = item.amountPaise.value > 0L && item.amountPaise == parsed.amountPaise

            isActive || samePackage || viaChooser || vpaMatches || nameMatches || exactNonZeroAmount
        }
    }

    private fun resolveUpiHandlersCached(): Set<String> {
        val now = clock.nowMillis()
        cachedUpiHandlerPackages?.let { (cachedAt, set) ->
            if ((now - cachedAt) < HANDLER_CACHE_TTL_MS) return set
        }
        val discovered = runCatching {
            val pm = context.packageManager
            val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay"))
            val flags = PackageManager.MATCH_DEFAULT_ONLY
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(probeIntent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(probeIntent, flags)
            }
            resolved.mapNotNull { it.activityInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())
        cachedUpiHandlerPackages = now to discovered
        return discovered
    }

    private fun isRecentlyProcessed(signature: String, nowEpoch: Long): Boolean {
        val prev = prefs.getLong(signatureKey(signature), -1L)
        return prev > 0L && (nowEpoch - prev) < NOTIFICATION_CACHE_WINDOW_MS
    }

    private fun markProcessed(signature: String, nowEpoch: Long) {
        val key = signatureKey(signature)
        val editor = prefs.edit().putLong(key, nowEpoch)
        // Prune expired cache entries if SharedPreferences grows beyond 60 entries
        val allEntries = prefs.all
        if (allEntries.size > 60) {
            for ((existingKey, existingVal) in allEntries) {
                val ts = existingVal as? Long ?: continue
                if ((nowEpoch - ts) > NOTIFICATION_CACHE_WINDOW_MS) {
                    editor.remove(existingKey)
                }
            }
        }
        editor.apply()
    }

    private fun signatureKey(signature: String): String = "sig_${signature.hashCode()}"

    companion object {
        private const val PREFS_NAME = "blupie_notification_cache"
        private const val PENDING_MATCH_WINDOW_MS = 20 * 60 * 1000L
        private const val NOTIFICATION_CACHE_WINDOW_MS = 5 * 60 * 1000L
        private const val HANDLER_CACHE_TTL_MS = 5 * 60 * 1000L
    }
}

