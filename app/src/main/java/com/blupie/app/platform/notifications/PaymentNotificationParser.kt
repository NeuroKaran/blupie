package com.blupie.app.platform.notifications

import com.blupie.app.core.model.MoneyPaise
import java.math.BigDecimal

data class ParsedPaymentNotification(
    val sourcePackage: String,
    val sourceAppLabel: String,
    val amountPaise: MoneyPaise,
    val payeeName: String?,
    val payeeVpa: String?,
    val txnRef: String?,
    val suggestedCategoryId: String,
    val fingerprintText: String,
)

/**
 * Pure Kotlin parser that extracts completed UPI / bank / card debit payments
 * from Android app push notifications (zero SMS, zero Email, zero network).
 */
object PaymentNotificationParser {

    val KNOWN_PAYMENT_PACKAGES: Map<String, String> = mapOf(
        // UPI TPAPs & Wallets
        "com.google.android.apps.nbu.paisa.user" to "Google Pay",
        "com.phonepe.app" to "PhonePe",
        "net.one97.paytm" to "Paytm",
        "in.org.npci.upiapp" to "BHIM",
        "in.amazon.mShop.android.shopping" to "Amazon Pay",
        "com.dreamplug.androidapp" to "CRED",
        "com.whatsapp" to "WhatsApp Pay",
        "com.mobikwik_new" to "MobiKwik",
        "com.freecharge.android" to "Freecharge",
        "com.naviapp" to "Navi",
        "indwin.c3.shareapp" to "slice",
        "money.super.payments" to "super.money",
        "com.fampay.in" to "FamPay",
        "com.popclub.app" to "POP",
        "com.tatadigital.tcp" to "Tata Neu",
        "com.bharatpe.app" to "BharatPe",
        "com.payzapp" to "PayZapp",
        "com.hdfcbank.payzapp" to "PayZapp",
        "com.samsung.android.spay" to "Samsung Wallet",
        "com.samsung.android.spaymini" to "Samsung Pay Mini",
        // Bank Mobile Apps
        "com.snapwork.hdfc" to "HDFC Bank",
        "com.csam.icici.bank.imobile" to "iMobile Pay",
        "com.sbi.lotusintouch" to "YONO SBI",
        "com.sbi.SBIFreedomPlus" to "YONO Lite SBI",
        "com.axis.mobile" to "Axis Mobile",
        "com.msf.kbank.mobile" to "Kotak Bank",
        "com.kotak811mobilebankingapp.instep" to "Kotak811",
        "com.bob.bobworld" to "bob World",
        "com.fedmobile" to "FedMobile",
        "com.idfcfirstbank.optimus" to "IDFC FIRST",
        "com.rblbank.mobank" to "RBL MoBank",
        "com.yesbank.yesmobile" to "YES Bank",
        "com.indusind.indie" to "INDIE",
        "com.jupiter" to "Jupiter",
        "money.jupiter" to "Jupiter",
        "in.epifi.app" to "Fi Money",
        "com.fi.money" to "Fi Money",
    )

    private val EXCLUDED_PACKAGES: Set<String> = setOf(
        "com.blupie.app",
        "com.android.systemui",
        // Explicitly never read SMS / MMS / Email clients
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.android.messaging",
        "com.samsung.android.messaging",
        "com.xiaomi.mms",
        "com.microsoft.office.outlook",
        "com.google.android.gm",
        "com.yahoo.mobile.client.android.mail",
        "com.fsck.k9",
        "org.mozilla.thunderbird",
    )

    private val BANK_PACKAGE_HINTS = listOf(
        "upi", "bank", "payzapp", "paisa", "phonepe", "paytm", "super.payments",
        "bharatpe", "jupiter", "epifi", "hdfc", "icici", "sbi", "axis", "kotak",
        "indusind", "idfc", "yesbank", "rblbank", "fedmobile",
    )

    private val CURRENCY_AMOUNT_REGEX = Regex(
        """(?:₹|rs\.?|inr)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )

    private val DEBIT_SIGNAL_REGEX = Regex(
        """\b(?:paid|sent|debited|spent|transferred|charged|purchased?|payment\s+(?:of|to|successful|completed|done)|transfer\s+(?:of|to))\b""",
        RegexOption.IGNORE_CASE,
    )

    private val EXCLUSION_SIGNAL_REGEX = Regex(
        """\b(?:paid\s+you|sent\s+you|received|credited|credit(?:ed)?\s+to|refund(?:ed)?|cashback|reward(?:ed)?|won\b|earn(?:ed)?|requested|request(?:ing)?\s+(?:money|payment|₹|rs|inr)|collect\s+request|failed|declined|unsuccessful|reversed|pending|processing|expir(?:ed|es|ing)|shipped|delivered|out\s+for\s+delivery|dispatch(?:ed)?|offer|discount|up\s+to\s+(?:₹|rs|inr)|upto\s+(?:₹|rs|inr)|voucher|coupon|promo|otp|added\s+to\s+wallet|wallet\s+load|autopay\s+(?:scheduled|upcoming|created|mandate))\b""",
        RegexOption.IGNORE_CASE,
    )

    private val BALANCE_PREFIX_REGEX = Regex(
        """(?:available\s+bal(?:ance)?|avl\.?\s*bal(?:ance)?|bal(?:ance)?|limit|up\s*to|save|cashback)\s*[:\-]?\s*$""",
        RegexOption.IGNORE_CASE,
    )

    private val VPA_REGEX = Regex("""\b([a-zA-Z0-9._-]{2,64}@[a-zA-Z0-9.-]{2,32})\b""")
    private val EMAIL_DOMAINS = setOf("gmail.com", "yahoo.com", "outlook.com", "hotmail.com", "icloud.com", "proton.me")

    private val TXN_REF_REGEX = Regex(
        """(?:utr|ref(?:\s*no)?|txn(?:\s*id)?|upi\s*ref)[:.\s#-]*([A-Za-z0-9]{8,30})\b""",
        RegexOption.IGNORE_CASE,
    )

    private val UPI_SLASH_PAYEE_REGEX = Regex(
        """UPI/(?:DR|CR|P2M|P2A)?/?[0-9]{6,}/?([A-Za-z0-9 &'.@_-]{2,48})""",
        RegexOption.IGNORE_CASE,
    )

    private val PAYEE_PATTERNS = listOf(
        Regex(
            """\b(?:paid|sent|transferred)\s+(?:(?:₹|rs\.?|inr)\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?\s+)?(?:to|at)\s+([^\n|,;()·]{2,60}?)(?=\.(?:\s|$)|[\n|,;()·]|$)""",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            """\b(?:payment|transfer)\s+(?:of\s+(?:₹|rs\.?|inr)\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?\s+)?(?:to|at)\s+([^\n|,;()·]{2,60}?)(?=\.(?:\s|$)|[\n|,;()·]|$)""",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            """\b(?:debited|spent)\b(?:(?!\.\s)[^\n·]){0,100}?\s(?:at|to|for)\s+([^\n|,;()·]{2,60}?)(?=\.(?:\s|$)|[\n|,;()·]|$)""",
            RegexOption.IGNORE_CASE,
        ),
    )

    private val TRAILING_NOISE_REGEX = Regex(
        """\s+\b(?:via|from|using|through|on|successfully|successful|completed|done|for\s+upi|upi\s+ref|ref\s*no|utr|txn|payment)\b.*$""",
        RegexOption.IGNORE_CASE,
    )

    private val MASKED_CARD_REGEX = Regex("""\s*(?:x{2,}|\*{2,}|a/c)\s*[0-9]{2,6}.*$""", RegexOption.IGNORE_CASE)

    fun isSupportedPackage(
        packageName: String,
        dynamicUpiHandlers: Set<String> = emptySet(),
    ): Boolean {
        val pkg = packageName.trim()
        if (pkg.isEmpty() || pkg in EXCLUDED_PACKAGES) return false
        if (pkg in KNOWN_PAYMENT_PACKAGES || pkg in dynamicUpiHandlers) return true
        val lower = pkg.lowercase()
        return BANK_PACKAGE_HINTS.any { hint -> lower.contains(hint) }
    }

    fun resolveAppLabel(packageName: String): String =
        KNOWN_PAYMENT_PACKAGES[packageName] ?: packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }

    fun parse(
        packageName: String,
        title: String?,
        text: String?,
        bigText: String? = null,
        notificationCategory: String? = null,
        dynamicUpiHandlers: Set<String> = emptySet(),
    ): ParsedPaymentNotification? {
        if (!isSupportedPackage(packageName, dynamicUpiHandlers)) return null

        val parts = listOfNotNull(
            title?.trim()?.takeIf { it.isNotEmpty() },
            bigText?.trim()?.takeIf { it.isNotEmpty() } ?: text?.trim()?.takeIf { it.isNotEmpty() },
        ).distinct()
        if (parts.isEmpty()) return null

        val combined = parts.joinToString(" · ")
        val normalized = combined.replace(Regex("""\s+"""), " ").trim()

        // Guard WhatsApp chat messages so normal texts like "Rahul: paid ₹500" are never captured.
        if (packageName == "com.whatsapp" || packageName == "com.whatsapp.w4b") {
            if (notificationCategory == "msg") return null
            val hasExplicitPayContext = normalized.contains("whatsapp pay", ignoreCase = true) ||
                normalized.contains("upi", ignoreCase = true) ||
                Regex("""^You (?:paid|sent)\b""", RegexOption.IGNORE_CASE).containsMatchIn(normalized)
            if (!hasExplicitPayContext) return null
        }

        if (EXCLUSION_SIGNAL_REGEX.containsMatchIn(normalized)) return null
        if (!DEBIT_SIGNAL_REGEX.containsMatchIn(normalized)) return null

        val amountPaise = extractDebitAmountPaise(normalized) ?: return null
        val payeeVpa = extractVpa(normalized)
        val payeeName = extractPayeeName(normalized, payeeVpa)
        val txnRef = TXN_REF_REGEX.find(normalized)?.groupValues?.getOrNull(1)?.trim()

        val label = resolveAppLabel(packageName)
        val categoryHint = listOfNotNull(payeeName, payeeVpa, normalized).joinToString(" ")
        val categoryId = inferCategoryId(categoryHint)

        return ParsedPaymentNotification(
            sourcePackage = packageName,
            sourceAppLabel = label,
            amountPaise = amountPaise,
            payeeName = payeeName,
            payeeVpa = payeeVpa,
            txnRef = txnRef,
            suggestedCategoryId = categoryId,
            fingerprintText = normalized.take(180),
        )
    }

    internal fun inferCategoryId(hintText: String): String {
        val h = hintText.lowercase()
        return when {
            FOOD_KEYWORDS.any { h.contains(it) } -> "food"
            TRAVEL_KEYWORDS.any { h.contains(it) } -> "travel"
            HEALTH_KEYWORDS.any { h.contains(it) } -> "health"
            BILLS_KEYWORDS.any { h.contains(it) } -> "bills"
            ENTERTAINMENT_KEYWORDS.any { h.contains(it) } -> "entertainment"
            SHOPPING_KEYWORDS.any { h.contains(it) } -> "shopping"
            else -> "other"
        }
    }

    private fun extractDebitAmountPaise(text: String): MoneyPaise? {
        for (match in CURRENCY_AMOUNT_REGEX.findAll(text)) {
            val prefixWindow = text.substring((match.range.first - 24).coerceAtLeast(0), match.range.first)
            if (BALANCE_PREFIX_REGEX.containsMatchIn(prefixWindow)) continue

            val rawNumber = match.groupValues[1].replace(",", "")
            val paise = parseRupeeDecimalToPaise(rawNumber) ?: continue
            if (paise in 1L..10_000_000_00L) {
                return MoneyPaise(paise)
            }
        }
        return null
    }

    private fun parseRupeeDecimalToPaise(raw: String): Long? {
        val bd = raw.toBigDecimalOrNull() ?: return null
        if (bd <= BigDecimal.ZERO) return null
        return runCatching {
            bd.movePointRight(2).longValueExact()
        }.getOrNull()
    }

    private fun extractVpa(text: String): String? {
        for (match in VPA_REGEX.findAll(text)) {
            val candidate = match.groupValues[1].trim()
            val domain = candidate.substringAfter('@', "").lowercase()
            if (domain.isNotEmpty() && domain !in EMAIL_DOMAINS && !domain.contains("whatsapp")) {
                return candidate
            }
        }
        return null
    }

    private fun extractPayeeName(text: String, vpa: String?): String? {
        val slashMatch = UPI_SLASH_PAYEE_REGEX.find(text)?.groupValues?.getOrNull(1)
        val rawCandidate = slashMatch ?: PAYEE_PATTERNS.firstNotNullOfOrNull { pattern ->
            pattern.find(text)?.groupValues?.getOrNull(1)
        } ?: return null

        val cleaned = rawCandidate
            .replace(TRAILING_NOISE_REGEX, "")
            .replace(MASKED_CARD_REGEX, "")
            .replace(Regex("""^(?:upi|mr|ms|m/s)\b\.?\s*""", RegexOption.IGNORE_CASE), "")
            .trim()
            .trim('-', ':', '.', ',', '/', ' ')

        if (cleaned.length < 2) return null
        if (vpa != null && cleaned.equals(vpa, ignoreCase = true)) return null
        // Skip generic non-payee fragments like "bank account" / "merchant"
        val lower = cleaned.lowercase()
        if (lower in GENERIC_NON_PAYEES) return null
        return cleaned.take(50)
    }

    private val GENERIC_NON_PAYEES = setOf(
        "upi", "bank", "bank account", "your account", "account", "card", "hdfc card", "icici card",
    )

    private val FOOD_KEYWORDS = listOf(
        "swiggy", "zomato", "chai", "coffee", "tea", "cafe", "bakery", "bakers", "sweet",
        "restaurant", "hotel", "dhaba", "biryani", "pizza", "burger", "dominos", "mcdonald",
        "kfc", "starbucks", "barista", "blue tokai", "third wave", "eatclub", "juice", "dairy",
        "milk", "kitchen", "food", "dining", "tiffin", "mess", "canteen",
    )
    private val TRAVEL_KEYWORDS = listOf(
        "uber", "ola", "rapido", "metro", "bmrc", "dmrc", "irctc", "rail", "indigo", "air india",
        "akasa", "makemytrip", "redbus", "abhibus", "petrol", "diesel", "fuel", "iocl", "bpcl",
        "hpcl", "shell", "fastag", "toll", "parking", "cab", "auto", "transport", "fly",
    )
    private val SHOPPING_KEYWORDS = listOf(
        "amazon", "flipkart", "myntra", "ajio", "nykaa", "zepto", "blinkit", "instamart",
        "bigbasket", "dmart", "reliance", "trent", "zudio", "decathlon", "croma", "vijay sales",
        "apple", "store", "mart", "supermarket", "kirana", "grocer", "bazaar",
    )
    private val BILLS_KEYWORDS = listOf(
        "bescom", "electricity", "power", "water", "gas", "mahanagar", "adani", "tata power",
        "airtel", "jio", "vi ", "vodafone", "bsnl", "broadband", "act fibernet", "recharge",
        "postpaid", "prepaid", "dth", "tata play", "insurance", "lic", "rent", "maintenance",
        "bill", "broadband", "utility", "municipal", "challan",
    )
    private val HEALTH_KEYWORDS = listOf(
        "pharmacy", "chemist", "medical", "apollo", "pharmeasy", "1mg", "netmeds", "medplus",
        "hospital", "clinic", "doctor", "diagnostic", "lal path", "thyrocare", "dental",
        "optical", "health", "fitness", "cult.fit", "gym",
    )
    private val ENTERTAINMENT_KEYWORDS = listOf(
        "bookmyshow", "pvr", "inox", "cinepolis", "netflix", "spotify", "prime video",
        "hotstar", "jiohotstar", "sony liv", "zee5", "youtube", "steam", "playstation",
        "xbox", "gaming", "cinema", "movie", "concert", "event",
    )
}

