package com.blupie.app.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class MoneyPaiseTest {

    @Test
    fun `rejects negative paise`() {
        assertThrows(IllegalArgumentException::class.java) {
            MoneyPaise(-1L)
        }
    }

    @Test
    fun `formats Indian numbering system with optional paise`() {
        assertThat(MoneyPaise(0L).toRupeesFormatted()).isEqualTo("₹0")
        assertThat(MoneyPaise(0L).toRupeesFormatted(alwaysShowPaise = true)).isEqualTo("₹0.00")
        assertThat(MoneyPaise(99_900L).toRupeesFormatted()).isEqualTo("₹999")
        assertThat(MoneyPaise(145_000L).toRupeesFormatted()).isEqualTo("₹1,450")
        assertThat(MoneyPaise(1_428_000L).toRupeesFormatted(alwaysShowPaise = true)).isEqualTo("₹14,280.00")
        assertThat(MoneyPaise(10_000_000L).toRupeesFormatted()).isEqualTo("₹1,00,000")
        assertThat(MoneyPaise(1_234_567_850L).toRupeesFormatted()).isEqualTo("₹1,23,45,678.50")
    }

    @Test
    fun `formats UPI amount param with 2 decimal places`() {
        assertThat(MoneyPaise(25_000L).toUpiAmountParam()).isEqualTo("250.00")
        assertThat(MoneyPaise(25_005L).toUpiAmountParam()).isEqualTo("250.05")
    }

    @Test
    fun `parses valid rupee strings and rejects invalid precision`() {
        assertThat(MoneyPaise.fromRupeesInput("")).isNull()
        assertThat(MoneyPaise.fromRupeesInput("1,450.50")).isEqualTo(MoneyPaise(145_050L))
        assertThat(MoneyPaise.fromRupeesInput("250")).isEqualTo(MoneyPaise(25_000L))

        assertThrows(IllegalArgumentException::class.java) {
            MoneyPaise.fromRupeesInput("10.123")
        }
        assertThrows(IllegalArgumentException::class.java) {
            MoneyPaise.fromRupeesInput("-5.00")
        }
    }
}

