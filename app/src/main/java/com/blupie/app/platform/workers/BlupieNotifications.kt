package com.blupie.app.platform.workers

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.blupie.app.MainActivity

object BlupieNotifications {
    const val CHANNEL_HANDOFF_RECONCILIATION = "handoff_reconciliation"
    const val CHANNEL_FUTURE_ME_REFLECTIONS = "future_me_reflections"
    const val CHANNEL_PAY_ASSIST = "pay_assist"
    const val CHANNEL_AUTO_CAPTURED = "auto_captured_spends"

    const val EXTRA_EXPENSE_ID = "extra_reconcile_expense_id"
    const val EXTRA_OPEN_REFLECTIONS = "extra_open_reflections"

    private const val NOTIFY_ID_PAY_ASSIST = 8001

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val handoffChannel = NotificationChannel(
            CHANNEL_HANDOFF_RECONCILIATION,
            "Payment Confirmations",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Reminds you to confirm pending UPI handoffs."
        }
        val reflectionChannel = NotificationChannel(
            CHANNEL_FUTURE_ME_REFLECTIONS,
            "Future Me Reflections",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Surfaces past notes to your future self after 7 or 30 days."
        }
        val payAssistChannel = NotificationChannel(
            CHANNEL_PAY_ASSIST,
            "Guided UPI Payment Helper",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Quickly copy UPI ID and amount while paying in another UPI app."
        }
        val autoCapturedChannel = NotificationChannel(
            CHANNEL_AUTO_CAPTURED,
            "Auto-Tracked Payments",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Silent confirmation when Blupie auto-logs a payment from a UPI notification."
        }
        manager.createNotificationChannel(handoffChannel)
        manager.createNotificationChannel(reflectionChannel)
        manager.createNotificationChannel(payAssistChannel)
        manager.createNotificationChannel(autoCapturedChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun postAbandonedHandoffNotification(
        context: Context,
        expenseId: String,
        reason: String,
        amountFormatted: String?,
    ) {
        if (!hasNotificationPermission(context)) return
        createChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_EXPENSE_ID, expenseId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            expenseId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = if (!amountFormatted.isNullOrBlank()) {
            "Did your $amountFormatted payment for \"$reason\" go through?"
        } else {
            "Did your payment for \"$reason\" go through?"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_HANDOFF_RECONCILIATION)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Confirm your UPI spend")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(expenseId.hashCode(), notification)
        }
    }

    fun postDueReflectionsNotification(
        context: Context,
        dueCount: Int,
        previewNote: String,
    ) {
        if (!hasNotificationPermission(context)) return
        createChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_REFLECTIONS, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            9001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (dueCount == 1) {
            "A note from your past self"
        } else {
            "$dueCount Future Me reflections ready"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_FUTURE_ME_REFLECTIONS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText("\"$previewNote\"")
            .setStyle(NotificationCompat.BigTextStyle().bigText("\"$previewNote\""))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(9001, notification)
        }
    }

    fun postPayAssistNotification(
        context: Context,
        expenseId: String,
        payeeDisplay: String,
        payeeVpa: String?,
        amountParam: String?,
        amountFormatted: String?,
        qrSavedToGallery: Boolean,
    ) {
        if (!hasNotificationPermission(context)) return
        createChannels(context)

        val confirmIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_EXPENSE_ID, expenseId)
        }
        val confirmPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFY_ID_PAY_ASSIST,
            confirmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (!amountFormatted.isNullOrBlank()) {
            "Pay $amountFormatted · $payeeDisplay"
        } else {
            "Pay $payeeDisplay"
        }
        val body = buildString {
            if (qrSavedToGallery) {
                append("QR saved to Gallery (use Upload from gallery). ")
            }
            if (!payeeVpa.isNullOrBlank()) {
                append("UPI ID: $payeeVpa")
            }
        }.trim().ifEmpty { "Tap Confirm after paying in your UPI app." }

        val builder = NotificationCompat.Builder(context, CHANNEL_PAY_ASSIST)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(confirmPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(false)

        if (!payeeVpa.isNullOrBlank()) {
            val copyVpaIntent = Intent(context, PayAssistActionReceiver::class.java).apply {
                action = PayAssistActionReceiver.ACTION_COPY_VALUE
                putExtra(PayAssistActionReceiver.EXTRA_CLIP_LABEL, "UPI Payee")
                putExtra(PayAssistActionReceiver.EXTRA_CLIP_VALUE, payeeVpa)
            }
            val copyVpaPi = PendingIntent.getBroadcast(
                context,
                8002,
                copyVpaIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Copy UPI ID", copyVpaPi)
        }

        if (!amountParam.isNullOrBlank() && !amountFormatted.isNullOrBlank()) {
            val copyAmountIntent = Intent(context, PayAssistActionReceiver::class.java).apply {
                action = PayAssistActionReceiver.ACTION_COPY_VALUE
                putExtra(PayAssistActionReceiver.EXTRA_CLIP_LABEL, "Amount")
                putExtra(PayAssistActionReceiver.EXTRA_CLIP_VALUE, amountParam)
            }
            val copyAmountPi = PendingIntent.getBroadcast(
                context,
                8003,
                copyAmountIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Copy $amountFormatted", copyAmountPi)
        }

        builder.addAction(0, "Confirm", confirmPendingIntent)

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFY_ID_PAY_ASSIST, builder.build())
        }
    }

    fun cancelPayAssistNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFY_ID_PAY_ASSIST)
        }
    }

    fun postAutoCapturedNotification(
        context: Context,
        expenseId: String,
        titleLabel: String,
        amountFormatted: String,
        wasHandoffReconciled: Boolean,
    ) {
        if (!hasNotificationPermission(context)) return
        createChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            expenseId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (wasHandoffReconciled) {
            "Confirmed $amountFormatted automatically"
        } else {
            "Auto-tracked $amountFormatted"
        }
        val body = titleLabel.ifBlank { "Saved offline in Blupie" }

        val notification = NotificationCompat.Builder(context, CHANNEL_AUTO_CAPTURED)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(expenseId.hashCode(), notification)
        }
    }
}

