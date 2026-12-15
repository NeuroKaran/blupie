package com.blupie.app.platform.upi

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ParsedUpiQr
import com.blupie.app.core.validation.UpiValidator
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class UpiHandoffLauncherTest {

    @Test
    fun `signed qr conflict triggers when amount differs from qr amount`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launcher = UpiHandoffLauncher(context)

        val signedQr = ParsedUpiQr(
            rawUri = "upi://pay?pa=merchant@okaxis&pn=Shop&am=100.00&sign=abc==",
            payeeVpa = "merchant@okaxis",
            payeeName = "Shop",
            amountPaise = MoneyPaise(10_000L),
            merchantCode = "5411",
            txnRef = "TR1",
            txnNote = null,
            signature = "abc==",
            isLikelyMerchant = true,
        )

        assertThat(launcher.hasSignedQrConflict(signedQr, MoneyPaise(10_000L), "merchant@okaxis")).isFalse()
        assertThat(launcher.hasSignedQrConflict(signedQr, MoneyPaise(20_000L), "merchant@okaxis")).isTrue()
        assertThat(launcher.hasSignedQrConflict(signedQr, MoneyPaise(10_000L), "other@okaxis")).isTrue()
    }

    @Test
    fun `static signed QR with zero chosen amount has no conflict and preserves raw URI`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launcher = UpiHandoffLauncher(context)
        val raw = "upi://pay?pa=merchant@ybl&pn=Shop&mc=5411&mode=02&sign=MEUCIabc+1="
        val staticSignedQr = UpiValidator.parseUpiQr(raw).getOrThrow()

        assertThat(launcher.hasSignedQrConflict(staticSignedQr, MoneyPaise.ZERO, "merchant@ybl")).isFalse()
        assertThat(launcher.hasSignedQrConflict(staticSignedQr, MoneyPaise(5_000L), "merchant@ybl")).isTrue()

        val prepared = launcher.prepareLaunch(
            mode = HandoffMode.UPI_CHOOSER_URI,
            targetPackage = UpiHandoffLauncher.SYSTEM_CHOOSER_PKG,
            payeeVpa = staticSignedQr.payeeVpa,
            payeeName = staticSignedQr.payeeName,
            amountPaise = MoneyPaise.ZERO,
            reason = "Groceries",
            scannedQr = staticSignedQr,
        )

        assertThat(prepared).isInstanceOf(PreparedUpiLaunch.ForResult::class.java)
        val chooser = (prepared as PreparedUpiLaunch.ForResult).intent
        @Suppress("DEPRECATION")
        val targetIntent = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertThat(targetIntent?.data?.toString()).isEqualTo(raw)
    }

    @Test
    fun `prepareLaunch builds system chooser for Mode B2`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launcher = UpiHandoffLauncher(context)

        val prepared = launcher.prepareLaunch(
            mode = HandoffMode.UPI_CHOOSER_URI,
            targetPackage = UpiHandoffLauncher.SYSTEM_CHOOSER_PKG,
            payeeVpa = "chai@okaxis",
            payeeName = "Chaiwala",
            amountPaise = MoneyPaise(2_500L),
            reason = "Evening tea",
            scannedQr = null,
        )

        assertThat(prepared).isInstanceOf(PreparedUpiLaunch.ForResult::class.java)
        val intent = (prepared as PreparedUpiLaunch.ForResult).intent
        assertThat(intent.action).isEqualTo(Intent.ACTION_CHOOSER)
    }

    @Test
    fun `unsigned scanned QR omits merchantCode and static txnRef from built URI`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launcher = UpiHandoffLauncher(context)
        val unsignedMerchantQr = UpiValidator.parseUpiQr(
            "upi://pay?pa=shop@ybl&pn=Tea%20Shop&mc=5411&tr=STATIC999",
        ).getOrThrow()

        val prepared = launcher.prepareLaunch(
            mode = HandoffMode.UPI_CHOOSER_URI,
            targetPackage = UpiHandoffLauncher.SYSTEM_CHOOSER_PKG,
            payeeVpa = unsignedMerchantQr.payeeVpa,
            payeeName = unsignedMerchantQr.payeeName,
            amountPaise = MoneyPaise(5_000L),
            reason = "Morning tea",
            scannedQr = unsignedMerchantQr,
        )

        assertThat(prepared).isInstanceOf(PreparedUpiLaunch.ForResult::class.java)
        val chooser = (prepared as PreparedUpiLaunch.ForResult).intent
        @Suppress("DEPRECATION")
        val targetIntent = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        val dataUri: Uri? = targetIntent?.data
        assertThat(dataUri?.getQueryParameter("pa")).isEqualTo("shop@ybl")
        assertThat(dataUri?.getQueryParameter("am")).isEqualTo("50.00")
        assertThat(dataUri?.getQueryParameter("mc")).isNull()
        assertThat(dataUri?.getQueryParameter("tr")).isNull()
    }

    @Test
    fun `signed static QR falls back to Mode A direct launch when package is provided`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = shadowOf(context.packageManager)
        val pkg = "com.phonepe.app"
        val component = android.content.ComponentName(pkg, "$pkg.MainActivity")
        shadowPm.addActivityIfNotPresent(component)
        val launchFilter = android.content.IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        shadowPm.addIntentFilterForActivity(component, launchFilter)

        val launcher = UpiHandoffLauncher(context)
        val staticSignedQr = UpiValidator.parseUpiQr(
            "upi://pay?pa=Q123@ybl&pn=Shop&mc=5411&sign=MEUCIabc",
        ).getOrThrow()

        val prepared = launcher.prepareLaunch(
            mode = HandoffMode.UPI_CHOOSER_URI,
            targetPackage = pkg,
            payeeVpa = staticSignedQr.payeeVpa,
            payeeName = staticSignedQr.payeeName,
            amountPaise = MoneyPaise(4_500L),
            reason = "Groceries",
            scannedQr = staticSignedQr,
        )

        assertThat(prepared).isInstanceOf(PreparedUpiLaunch.DirectLaunch::class.java)
        val direct = prepared as PreparedUpiLaunch.DirectLaunch
        assertThat(direct.clipboardMessage).contains("Q123@ybl")
        assertThat(direct.clipboardMessage).contains("₹45")

        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertThat(cm.primaryClip?.getItemAt(0)?.text?.toString()).isEqualTo("Q123@ybl")
    }

    @Test
    fun `scanned QR context store persists across instances and clears cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store1 = ScannedQrContextStore(context)
        val qr = UpiValidator.parseUpiQr("upi://pay?pa=shop@okicici&pn=Shop&am=100.00&sign=abc+1=").getOrThrow()

        store1.put("exp-persist-1", qr)

        // New instance simulates process death recovery
        val store2 = ScannedQrContextStore(context)
        val restored = store2.get("exp-persist-1")
        assertThat(restored).isNotNull()
        assertThat(restored?.rawUri).isEqualTo(qr.rawUri)
        assertThat(restored?.signature).isEqualTo("abc+1=")

        store2.clear("exp-persist-1")
        assertThat(ScannedQrContextStore(context).get("exp-persist-1")).isNull()
    }

    @Test
    fun `parseActivityResult handles top-level Status and standard response extras`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launcher = UpiHandoffLauncher(context)

        val resultIntent = Intent().apply {
            putExtra("Status", "SUCCESS")
            putExtra("txnRef", "REF123")
        }
        val parsed = launcher.parseActivityResult(resultIntent)
        assertThat(parsed.status).isEqualTo("SUCCESS")
        assertThat(parsed.txnRef).isEqualTo("REF123")
    }
}

