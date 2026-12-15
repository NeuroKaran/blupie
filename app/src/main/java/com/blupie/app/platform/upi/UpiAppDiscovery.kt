package com.blupie.app.platform.upi

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class DiscoveredUpiApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val handlesUpiPayUri: Boolean,
    val hasLaunchIntent: Boolean,
)

@Singleton
class UpiAppDiscovery @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val knownPackages = linkedMapOf(
        "com.google.android.apps.nbu.paisa.user" to "Google Pay",
        "com.phonepe.app" to "PhonePe",
        "net.one97.paytm" to "Paytm",
        "in.org.npci.upiapp" to "BHIM",
        "in.amazon.mShop.android.shopping" to "Amazon Pay",
        "com.dreamplug.androidapp" to "CRED",
        "com.whatsapp" to "WhatsApp",
        "com.mobikwik_new" to "MobiKwik",
        "com.freecharge.android" to "Freecharge",
        "com.naviapp" to "Navi",
        "indwin.c3.shareapp" to "Slice",
        "money.super.payments" to "super.money",
    )

    fun discoverInstalledApps(): List<DiscoveredUpiApp> {
        val pm = context.packageManager
        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay"))
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                probeIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(probeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }

        val upiHandlers = resolved.mapNotNull { it.activityInfo?.packageName }.toSet()
        val candidates = linkedSetOf<String>().apply {
            addAll(upiHandlers)
            addAll(knownPackages.keys)
        }

        return candidates.mapNotNull { pkg ->
            val appInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(pkg, 0)
                }
            }.getOrNull() ?: return@mapNotNull null

            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(knownPackages[pkg] ?: pkg)
            val icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
            val hasLaunch = pm.getLaunchIntentForPackage(pkg) != null

            DiscoveredUpiApp(
                packageName = pkg,
                label = label,
                icon = icon,
                handlesUpiPayUri = pkg in upiHandlers,
                hasLaunchIntent = hasLaunch,
            )
        }.sortedWith(
            compareByDescending<DiscoveredUpiApp> { it.handlesUpiPayUri }
                .thenBy {
                    val idx = knownPackages.keys.indexOf(it.packageName)
                    if (idx < 0) Int.MAX_VALUE else idx
                }
                .thenBy { it.label.lowercase() },
        )
    }
}

