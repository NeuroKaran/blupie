package com.blupie.app.core.model

import java.math.BigDecimal

/**
 * 64-bit integer paise wrapper (e.g., ₹250.50 = 25050L) to prevent floating-point drift.
 */
@JvmInline
value class MoneyPaise(val value: Long) {
    init {
        require(value >= 0L) { "Amount cannot be negative: $value" }
    }

    operator fun plus(other: MoneyPaise): MoneyPaise = MoneyPaise(value + other.value)

    fun toRupeesFormatted(alwaysShowPaise: Boolean = false): String {
        val rupees = value / 100
        val paise = value % 100
        val grouped = formatIndianGrouping(rupees)
        return if (!alwaysShowPaise && paise == 0L) {
            "₹$grouped"
        } else {
            "₹$grouped.${paise.toString().padStart(2, '0')}"
        }
    }

    fun toUpiAmountParam(): String {
        val rupees = value / 100
        val paise = value % 100
        return "$rupees.${paise.toString().padStart(2, '0')}"
    }

    companion object {
        val ZERO = MoneyPaise(0L)
        const val MAX_UPI_PAISE: Long = 10_000_000L // ₹1,00,000.00 NPCI per-txn ceiling

        fun fromRupeesInput(raw: String): MoneyPaise? {
            val cleaned = raw.replace(",", "").trim()
            if (cleaned.isEmpty()) return null
            val bd = cleaned.toBigDecimalOrNull()
                ?: throw IllegalArgumentException("Invalid monetary amount: '$raw'")
            if (bd < BigDecimal.ZERO) {
                throw IllegalArgumentException("Amount cannot be negative: '$raw'")
            }
            val paise = try {
                bd.movePointRight(2).longValueExact()
            } catch (_: ArithmeticException) {
                throw IllegalArgumentException("Amount cannot exceed 2 decimal places: '$raw'")
            }
            return MoneyPaise(paise)
        }

        internal fun formatIndianGrouping(rupees: Long): String {
            val digits = rupees.toString()
            if (digits.length <= 3) return digits
            val lastThree = digits.takeLast(3)
            val rest = digits.dropLast(3)
            val groupedRest = rest.reversed().chunked(2).joinToString(",").reversed()
            return "$groupedRest,$lastThree"
        }
    }
}

