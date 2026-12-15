package com.blupie.app.platform.notifications

import com.blupie.app.core.model.MoneyPaise
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PaymentNotificationParserTest {

    @Test
    fun `parses Google Pay merchant payment with rupee symbol and infers food category`() {
        val parsed = PaymentNotificationParser.parse(
            packageName = "com.google.android.apps.nbu.paisa.user",
            title = "Paid ₹240.50",
            text = "You paid ₹240.50 to Swiggy via HDFC Bank ****1234. UTR: 432198765432",
        )

        assertThat(parsed).isNotNull()
        assertThat(parsed!!.amountPaise).isEqualTo(MoneyPaise(24_050L))
        assertThat(parsed.payeeName).isEqualTo("Swiggy")
        assertThat(parsed.txnRef).isEqualTo("432198765432")
        assertThat(parsed.suggestedCategoryId).isEqualTo("food")
    }

    @Test
    fun `parses PhonePe and slice and super_money debit notifications`() {
        val phonePe = PaymentNotificationParser.parse(
            packageName = "com.phonepe.app",
            title = "Payment Successful",
            text = "₹1,250 paid to Uber India",
        )
        assertThat(phonePe).isNotNull()
        assertThat(phonePe!!.amountPaise).isEqualTo(MoneyPaise(125_000L))
        assertThat(phonePe.payeeName).isEqualTo("Uber India")
        assertThat(phonePe.suggestedCategoryId).isEqualTo("travel")

        val slice = PaymentNotificationParser.parse(
            packageName = "indwin.c3.shareapp",
            title = "Paid ₹180 to Blue Tokai Coffee",
            text = "Payment completed",
        )
        assertThat(slice).isNotNull()
        assertThat(slice!!.amountPaise).isEqualTo(MoneyPaise(18_000L))
        assertThat(slice.payeeName).isEqualTo("Blue Tokai Coffee")
        assertThat(slice.suggestedCategoryId).isEqualTo("food")

        val superMoney = PaymentNotificationParser.parse(
            packageName = "money.super.payments",
            title = "Paid ₹95 to tea@okaxis",
            text = "UPI Ref 512345678901",
        )
        assertThat(superMoney).isNotNull()
        assertThat(superMoney!!.amountPaise).isEqualTo(MoneyPaise(9_500L))
        assertThat(superMoney.payeeVpa).isEqualTo("tea@okaxis")
        assertThat(superMoney.txnRef).isEqualTo("512345678901")
    }

    @Test
    fun `ignores remaining balance amount and extracts actual debit amount`() {
        val bankAlert = PaymentNotificationParser.parse(
            packageName = "com.snapwork.hdfc",
            title = "Account Alert",
            text = "Avl Bal: Rs. 45,000.00. Debited INR 320.00 from A/C XX1234 at Apollo Pharmacy",
        )

        assertThat(bankAlert).isNotNull()
        assertThat(bankAlert!!.amountPaise).isEqualTo(MoneyPaise(32_000L))
        assertThat(bankAlert.payeeName).isEqualTo("Apollo Pharmacy")
        assertThat(bankAlert.suggestedCategoryId).isEqualTo("health")
    }

    @Test
    fun `ignores incoming credits, payment requests, cashback promos, failed alerts, and delivery messages`() {
        val credit = PaymentNotificationParser.parse(
            packageName = "com.google.android.apps.nbu.paisa.user",
            title = "Rahul Sharma paid you ₹500",
            text = "Money received in your bank account",
        )
        assertThat(credit).isNull()

        val collectRequest = PaymentNotificationParser.parse(
            packageName = "com.phonepe.app",
            title = "Chai Point requested ₹150",
            text = "Tap to pay request",
        )
        assertThat(collectRequest).isNull()

        val cashbackPromo = PaymentNotificationParser.parse(
            packageName = "com.dreamplug.androidapp",
            title = "Win up to ₹1,000 cashback!",
            text = "Pay ₹500 to unlock reward spin",
        )
        assertThat(cashbackPromo).isNull()

        val failed = PaymentNotificationParser.parse(
            packageName = "net.one97.paytm",
            title = "Payment failed",
            text = "Rs. 450 payment to Zomato declined",
        )
        assertThat(failed).isNull()

        val amazonShipping = PaymentNotificationParser.parse(
            packageName = "in.amazon.mShop.android.shopping",
            title = "Order shipped",
            text = "Your item worth ₹999 will be delivered tomorrow",
        )
        assertThat(amazonShipping).isNull()
    }

    @Test
    fun `ignores SMS apps, Email apps, and WhatsApp chat messages`() {
        val sms = PaymentNotificationParser.parse(
            packageName = "com.google.android.apps.messaging",
            title = "HDFC Bank",
            text = "Paid ₹500 to Swiggy",
        )
        assertThat(sms).isNull()

        val email = PaymentNotificationParser.parse(
            packageName = "com.google.android.gm",
            title = "Bank Debit Alert",
            text = "You paid ₹500 to Swiggy",
        )
        assertThat(email).isNull()

        val waChat = PaymentNotificationParser.parse(
            packageName = "com.whatsapp",
            title = "Rahul",
            text = "I paid ₹500 for dinner",
            notificationCategory = "msg",
        )
        assertThat(waChat).isNull()

        val waPay = PaymentNotificationParser.parse(
            packageName = "com.whatsapp",
            title = "WhatsApp Pay",
            text = "You paid ₹500 to rahul@okicici via UPI",
            notificationCategory = "status",
        )
        assertThat(waPay).isNotNull()
        assertThat(waPay!!.amountPaise).isEqualTo(MoneyPaise(50_000L))
        assertThat(waPay.payeeVpa).isEqualTo("rahul@okicici")
    }
}

