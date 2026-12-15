package com.blupie.app.core.validation

import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ParsedUpiCallback
import com.blupie.app.core.model.ParsedUpiQr
import java.net.URLDecoder
import java.net.URLEncoder

object UpiValidator {
    val VPA_REGEX = Regex("^[a-zA-Z0-9.\\-_]{2,256}@[a-zA-Z0-9.\\-]{2,64}$")

    fun isValidVpa(vpa: String): Boolean = VPA_REGEX.matches(vpa.trim())

    fun parseUpiQr(raw: String): Result<ParsedUpiQr> = runCatching {
        val trimmed = raw.trim().replace("\r", "").replace("\n", "")
        require(trimmed.isNotEmpty()) { "QR payload is empty" }

        val schemeSep = trimmed.indexOf("://")
        require(schemeSep > 0) { "QR payload is not a valid UPI link" }
        val scheme = trimmed.substring(0, schemeSep)
        require(scheme.equals("upi", ignoreCase = true)) {
            "Unsupported URI scheme '$scheme'; expected 'upi'"
        }

        val afterScheme = trimmed.substring(schemeSep + 3)
        val querySep = afterScheme.indexOf('?')
        val authorityPart = if (querySep >= 0) afterScheme.substring(0, querySep) else afterScheme
        val host = authorityPart.trimEnd('/')
        require(host.equals("pay", ignoreCase = true)) {
            "Unsupported URI host '$host'; expected 'pay'"
        }

        val rawQuery = if (querySep >= 0) afterScheme.substring(querySep + 1) else ""
        val params = parseQueryParams(rawQuery).mapKeys { it.key.lowercase() }
        val pa = params["pa"]?.trim().orEmpty()
        require(isValidVpa(pa)) { "Invalid or missing payee VPA ('pa'): '$pa'" }

        val rawAm = params["am"]?.trim()
        val parsedAmount = if (
            rawAm.isNullOrEmpty() ||
            rawAm.equals("null", ignoreCase = true) ||
            rawAm.equals("na", ignoreCase = true)
        ) {
            null
        } else {
            val money = MoneyPaise.fromRupeesInput(rawAm)
            when {
                money == null || money.value == 0L -> null
                money.value > MoneyPaise.MAX_UPI_PAISE -> throw IllegalArgumentException(
                    "Amount exceeds ₹1,00,000 NPCI transaction ceiling",
                )
                else -> money
            }
        }

        val mc = params["mc"]?.trim()?.takeIf { it.isNotEmpty() }
        val sign = params["sign"]?.trim()?.takeIf { it.isNotEmpty() }

        ParsedUpiQr(
            rawUri = trimmed,
            payeeVpa = pa,
            payeeName = params["pn"]?.trim()?.takeIf { it.isNotEmpty() },
            amountPaise = parsedAmount,
            merchantCode = mc,
            txnRef = params["tr"]?.trim()?.takeIf { it.isNotEmpty() },
            txnNote = params["tn"]?.trim()?.takeIf { it.isNotEmpty() },
            signature = sign,
            isLikelyMerchant = mc != null && mc != "0000",
        )
    }

    /**
     * Builds an unsigned `upi://pay` URI using `%20` for spaces.
     * Never call this to alter a QR that carries a cryptographic `sign` parameter.
     */
    fun buildUnsignedUpiUri(
        payeeVpa: String,
        payeeName: String? = null,
        amountPaise: MoneyPaise? = null,
        txnNote: String? = null,
        merchantCode: String? = null,
        txnRef: String? = null,
    ): String {
        val cleanVpa = payeeVpa.trim()
        require(isValidVpa(cleanVpa)) { "Invalid VPA: '$cleanVpa'" }

        val cleanName = payeeName?.trim()?.replace(Regex("\\s+"), " ")?.take(50)?.takeIf { it.isNotEmpty() }
        val cleanNote = txnNote?.trim()?.replace(Regex("\\s+"), " ")?.take(50)?.takeIf { it.isNotEmpty() }

        val pairs = buildList {
            add("pa" to cleanVpa)
            cleanName?.let { add("pn" to it) }
            amountPaise?.takeIf { it.value > 0L }?.let { add("am" to it.toUpiAmountParam()) }
            add("cu" to "INR")
            cleanNote?.let { add("tn" to it) }
            merchantCode?.trim()?.takeIf { it.isNotEmpty() }?.let { add("mc" to it) }
            txnRef?.trim()?.takeIf { it.isNotEmpty() }?.let { add("tr" to it) }
        }

        val query = pairs.joinToString("&") { (k, v) ->
            val encoded = if (k == "pa") {
                // Keep '@' literal in `pa` per NPCI UPI Linking Spec; some PSPs reject '%40' in `pa`.
                v
            } else {
                URLEncoder.encode(v, "UTF-8").replace("+", "%20")
            }
            "$k=$encoded"
        }
        return "upi://pay?$query"
    }

    /**
     * Parses both the standard `response` query-string extra and top-level Intent extras
     * (per Phase 0 observation where PSPs like super.money emit top-level `Status`).
     */
    fun parseCallbackExtras(
        responseExtra: String?,
        topLevelExtras: Map<String, String> = emptyMap(),
    ): ParsedUpiCallback {
        val normalizedTop = topLevelExtras.mapKeys { it.key.lowercase() }
        val responseMap = if (!responseExtra.isNullOrBlank()) {
            parseQueryParams(responseExtra, preservePlus = true).mapKeys { it.key.lowercase() }
        } else {
            emptyMap()
        }

        val merged = normalizedTop + responseMap
        val rawStatus = merged["status"]?.trim()?.uppercase().orEmpty()

        val hasAnyCallbackData = !responseExtra.isNullOrBlank() || merged.isNotEmpty()
        val status = when {
            !hasAnyCallbackData -> "NO_CALLBACK"
            rawStatus == "SUCCESS" -> "SUCCESS"
            rawStatus == "FAILURE" || rawStatus == "FAILED" -> "FAILURE"
            rawStatus == "SUBMITTED" || rawStatus == "PENDING" -> "SUBMITTED"
            rawStatus.isNotBlank() -> rawStatus
            else -> "UNKNOWN"
        }

        val rawSummary = when {
            !responseExtra.isNullOrBlank() -> responseExtra.take(512)
            topLevelExtras.isNotEmpty() -> topLevelExtras.entries
                .joinToString("&") { "${it.key}=${it.value}" }
                .take(512)
            else -> null
        }

        return ParsedUpiCallback(
            status = status,
            txnRef = merged["txnref"]?.takeIf { it.isNotBlank() },
            approvalRefNo = merged["approvalrefno"]?.takeIf { it.isNotBlank() },
            responseCode = merged["responsecode"]?.takeIf { it.isNotBlank() },
            rawTruncated = rawSummary,
        )
    }

    private fun parseQueryParams(
        rawQuery: String,
        preservePlus: Boolean = false,
    ): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
            val key = decodeParam(rawKey, preservePlus = true)
            val shouldKeepPlus = preservePlus || key.equals("sign", ignoreCase = true)
            val value = decodeParam(rawVal, preservePlus = shouldKeepPlus)
            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun decodeParam(raw: String, preservePlus: Boolean): String {
        val safe = if (preservePlus) raw.replace("+", "%2B") else raw
        return runCatching { URLDecoder.decode(safe, "UTF-8") }.getOrDefault(raw)
    }
}

