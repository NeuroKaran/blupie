package com.blupie.app.core.validation

import com.blupie.app.core.model.MoneyPaise
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class UpiValidatorTest {

    @Test
    fun `validates standard and numeric PSP VPAs`() {
        assertThat(UpiValidator.isValidVpa("karanpras321@okaxis")).isTrue()
        assertThat(UpiValidator.isValidVpa("9876543210@ybl")).isTrue()
        assertThat(UpiValidator.isValidVpa("paytmqr281005050101@paytm")).isTrue()
        assertThat(UpiValidator.isValidVpa("shop.1@icici-2")).isTrue()

        assertThat(UpiValidator.isValidVpa("notavpa")).isFalse()
        assertThat(UpiValidator.isValidVpa("a@ok")).isFalse()
        assertThat(UpiValidator.isValidVpa("@okaxis")).isFalse()
    }

    @Test
    fun `parses signed merchant QR without corrupting plus in signature`() {
        val qr = "upi://pay?pa=merchant@okicici&pn=Chai%20Point&am=250.50&mc=5814&tr=REF1&tn=Morning%20Chai&sign=abc+def/ghi="
        val parsed = UpiValidator.parseUpiQr(qr).getOrThrow()

        assertThat(parsed.payeeVpa).isEqualTo("merchant@okicici")
        assertThat(parsed.payeeName).isEqualTo("Chai Point")
        assertThat(parsed.amountPaise).isEqualTo(MoneyPaise(25_050L))
        assertThat(parsed.merchantCode).isEqualTo("5814")
        assertThat(parsed.isLikelyMerchant).isTrue()
        assertThat(parsed.signature).isEqualTo("abc+def/ghi=")
    }

    @Test
    fun `treats zero amount in static QR as null and enforces NPCI ceiling`() {
        val staticQr = UpiValidator.parseUpiQr("upi://pay?pa=shop@ybl&am=0.00&mc=0000").getOrThrow()
        assertThat(staticQr.amountPaise).isNull()
        assertThat(staticQr.isLikelyMerchant).isFalse()

        val overLimit = UpiValidator.parseUpiQr("upi://pay?pa=shop@ybl&am=100000.01")
        assertThat(overLimit.isFailure).isTrue()
    }

    @Test
    fun `parses real-world QRs with unencoded spaces, special chars, uppercase keys, and null amount`() {
        val spacedQr = "upi://pay/?PA=9876543210@ybl&PN=Sri Sai Traders&tn=Chai | Snacks&am=null&mc=5411"
        val parsed = UpiValidator.parseUpiQr(spacedQr).getOrThrow()

        assertThat(parsed.payeeVpa).isEqualTo("9876543210@ybl")
        assertThat(parsed.payeeName).isEqualTo("Sri Sai Traders")
        assertThat(parsed.txnNote).isEqualTo("Chai | Snacks")
        assertThat(parsed.amountPaise).isNull()
        assertThat(parsed.merchantCode).isEqualTo("5411")
        assertThat(parsed.isLikelyMerchant).isTrue()
    }

    @Test
    fun `builds unsigned URI with literal at-sign in VPA and percent-20 spacing`() {
        val uri = UpiValidator.buildUnsignedUpiUri(
            payeeVpa = "karanpras321@okaxis",
            payeeName = "Chai Corner",
            amountPaise = MoneyPaise(25_000L),
            txnNote = "Lunch with friends",
        )
        assertThat(uri).isEqualTo(
            "upi://pay?pa=karanpras321@okaxis&pn=Chai%20Corner&am=250.00&cu=INR&tn=Lunch%20with%20friends",
        )
    }

    @Test
    fun `parses both response query extra and Phase 0 top-level extras`() {
        val fromResponse = UpiValidator.parseCallbackExtras(
            responseExtra = "txnId=123&responseCode=00&Status=success&txnRef=REF9",
        )
        assertThat(fromResponse.status).isEqualTo("SUCCESS")
        assertThat(fromResponse.txnRef).isEqualTo("REF9")
        assertThat(fromResponse.responseCode).isEqualTo("00")

        // Phase 0 super.money behavior: no `response` extra, top-level `Status=FAILURE`
        val fromTopLevel = UpiValidator.parseCallbackExtras(
            responseExtra = null,
            topLevelExtras = mapOf("Status" to "FAILURE"),
        )
        assertThat(fromTopLevel.status).isEqualTo("FAILURE")
        assertThat(fromTopLevel.rawTruncated).isEqualTo("Status=FAILURE")

        val empty = UpiValidator.parseCallbackExtras(null)
        assertThat(empty.status).isEqualTo("NO_CALLBACK")
    }
}

