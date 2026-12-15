package com.blupie.app.platform.upi

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ParsedUpiCallback
import com.blupie.app.core.model.ParsedUpiQr
import com.blupie.app.core.validation.UpiValidator
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists scanned QR metadata (specifically raw signed URIs) keyed by expenseId across
 * process death so Blupie never mutates or re-signs cryptographic `sign` parameters (PRD Section 5.6).
 */
@Singleton
class ScannedQrContextStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val map = ConcurrentHashMap<String, ParsedUpiQr>()
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun put(expenseId: String, qr: ParsedUpiQr) {
        map[expenseId] = qr
        prefs.edit().putString(expenseId, qr.rawUri).apply()
    }

    fun get(expenseId: String): ParsedUpiQr? {
        map[expenseId]?.let { return it }
        val rawUri = prefs.getString(expenseId, null) ?: return null
        val parsed = UpiValidator.parseUpiQr(rawUri).getOrNull() ?: return null
        map[expenseId] = parsed
        return parsed
    }

    fun clear(expenseId: String) {
        map.remove(expenseId)
        prefs.edit().remove(expenseId).apply()
    }

    private companion object {
        const val PREFS_NAME = "blupie_scanned_qr_context"
    }
}

sealed interface PreparedUpiLaunch {
    data class ForResult(val intent: Intent) : PreparedUpiLaunch
    data class DirectLaunch(val intent: Intent, val clipboardMessage: String) : PreparedUpiLaunch
    data class Unavailable(val reason: String) : PreparedUpiLaunch
}

@Singleton
class UpiHandoffLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /**
     * Checks if a scanned QR has a cryptographic `sign` parameter that would be invalidated
     * by changing the amount or payee note.
     */
    fun hasSignedQrConflict(
        scannedQr: ParsedUpiQr?,
        chosenAmount: MoneyPaise,
        chosenVpa: String?,
    ): Boolean {
        if (scannedQr?.signature == null) return false
        if (!scannedQr.payeeVpa.equals(chosenVpa?.trim(), ignoreCase = true)) return true
        val qrAmount = scannedQr.amountPaise ?: return chosenAmount.value > 0L
        return qrAmount.value != chosenAmount.value
    }

    fun prepareLaunch(
        mode: HandoffMode,
        targetPackage: String?,
        payeeVpa: String?,
        payeeName: String?,
        amountPaise: MoneyPaise,
        reason: String,
        scannedQr: ParsedUpiQr?,
    ): PreparedUpiLaunch {
        val cleanVpa = payeeVpa?.trim()?.takeIf { it.isNotEmpty() }
        val signedConflict = hasSignedQrConflict(scannedQr, amountPaise, cleanVpa)
        val effectiveMode = if (signedConflict && mode != HandoffMode.APP_LAUNCH_ONLY) {
            HandoffMode.APP_LAUNCH_ONLY
        } else {
            mode
        }

        return when (effectiveMode) {
            HandoffMode.APP_LAUNCH_ONLY -> {
                val pkg = targetPackage?.takeIf { it.isNotBlank() && it != SYSTEM_CHOOSER_PKG }
                    ?: return PreparedUpiLaunch.Unavailable("Select a UPI app for Mode A native launch.")
                val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
                    ?: return PreparedUpiLaunch.Unavailable("Selected UPI app cannot be launched directly.")
                copyVpaAndAmountToClipboard(cleanVpa, amountPaise)
                val msg = buildString {
                    if (cleanVpa != null) append("Copied $cleanVpa") else append("Ready")
                    if (amountPaise.value > 0L) append(" · Pay ${amountPaise.toRupeesFormatted()}")
                }
                PreparedUpiLaunch.DirectLaunch(launchIntent, msg)
            }

            HandoffMode.UPI_TARGETED_URI -> {
                val pkg = targetPackage?.takeIf { it.isNotBlank() && it != SYSTEM_CHOOSER_PKG }
                    ?: return PreparedUpiLaunch.Unavailable("Select a UPI app to launch directly.")
                val uriString = buildSafeUriString(cleanVpa, payeeName, amountPaise, reason, scannedQr)
                    ?: return PreparedUpiLaunch.Unavailable("Enter a valid UPI ID or scan a QR code.")
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
                    setPackage(pkg)
                }
                if (intent.resolveActivity(context.packageManager) == null) {
                    return PreparedUpiLaunch.Unavailable("Selected app cannot handle upi://pay links. Try Mode A.")
                }
                PreparedUpiLaunch.ForResult(intent)
            }

            HandoffMode.UPI_CHOOSER_URI -> {
                val uriString = buildSafeUriString(cleanVpa, payeeName, amountPaise, reason, scannedQr)
                    ?: return PreparedUpiLaunch.Unavailable("Enter a valid UPI ID or scan a QR code.")
                val base = Intent(Intent.ACTION_VIEW, Uri.parse(uriString))
                val chooser = Intent.createChooser(base, "Pay with UPI")
                PreparedUpiLaunch.ForResult(chooser)
            }

            HandoffMode.NONE -> PreparedUpiLaunch.Unavailable("No UPI handoff mode selected.")
        }
    }

    fun resolveQrPayloadForDisplay(
        payeeVpa: String?,
        payeeName: String?,
        amountPaise: MoneyPaise,
        reason: String,
        scannedQr: ParsedUpiQr?,
    ): String? {
        if (scannedQr != null) return scannedQr.rawUri
        val vpa = payeeVpa?.trim()?.takeIf(UpiValidator::isValidVpa) ?: return null
        val safeNote = reason.trim().replace(Regex("\\s+"), " ").take(50).takeIf { it.isNotEmpty() }
        return UpiValidator.buildUnsignedUpiUri(
            payeeVpa = vpa,
            payeeName = payeeName,
            amountPaise = amountPaise.takeIf { it.value > 0L },
            txnNote = safeNote,
        )
    }

    private fun buildSafeUriString(
        cleanVpa: String?,
        payeeName: String?,
        amountPaise: MoneyPaise,
        reason: String,
        scannedQr: ParsedUpiQr?,
    ): String? {
        if (scannedQr?.signature != null) {
            return scannedQr.rawUri
        }
        if (
            scannedQr != null &&
            amountPaise.value == 0L &&
            scannedQr.amountPaise == null &&
            scannedQr.payeeVpa.equals(cleanVpa, ignoreCase = true)
        ) {
            return scannedQr.rawUri
        }
        val vpa = cleanVpa?.takeIf(UpiValidator::isValidVpa) ?: return null
        val safeNote = reason.trim().take(50).takeIf { it.isNotEmpty() }
        // Omit QR merchantCode (mc) and static txnRef (tr) from unsigned intents:
        // under NPCI Signed Intent rules, sending mc/tr without a matching `sign` causes PSP rejection.
        return UpiValidator.buildUnsignedUpiUri(
            payeeVpa = vpa,
            payeeName = payeeName,
            amountPaise = amountPaise.takeIf { it.value > 0L },
            txnNote = safeNote,
            merchantCode = null,
            txnRef = null,
        )
    }

    fun copyVpaAndAmountToClipboard(vpa: String?, amountPaise: MoneyPaise) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val text = when {
            !vpa.isNullOrBlank() -> vpa.trim()
            amountPaise.value > 0L -> amountPaise.toUpiAmountParam()
            else -> return
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("UPI Payee", text))
    }

    fun copyTextToClipboard(label: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, clean))
    }

    fun parseActivityResult(data: Intent?): ParsedUpiCallback {
        val responseExtra = data?.getStringExtra("response")
        val topLevel = linkedMapOf<String, String>()
        val extras = data?.extras
        if (extras != null) {
            for (key in extras.keySet()) {
                if (key == "response") continue
                @Suppress("DEPRECATION")
                val value = extras.get(key)?.toString()?.take(240)
                if (!value.isNullOrBlank()) {
                    topLevel[key] = value
                }
            }
        }
        return UpiValidator.parseCallbackExtras(
            responseExtra = responseExtra,
            topLevelExtras = topLevel,
        )
    }

    companion object {
        const val SYSTEM_CHOOSER_PKG = "system_chooser"
        val STRICT_INTENT_BLOCKER_PACKAGES = setOf(
            "com.google.android.apps.nbu.paisa.user",
            "com.phonepe.app",
            "net.one97.paytm",
        )
    }
}

