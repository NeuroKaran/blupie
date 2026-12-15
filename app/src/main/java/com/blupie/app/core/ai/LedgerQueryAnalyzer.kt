package com.blupie.app.core.ai

import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId

enum class QueryTimeScopeKind {
    TODAY,
    YESTERDAY,
    THIS_WEEK,
    THIS_MONTH,
    LAST_MONTH,
    SPECIFIC_MONTH,
    ALL_TIME,
}

data class QueryTimeScope(
    val kind: QueryTimeScopeKind,
    val label: String,
    val startEpoch: Long,
    val endEpoch: Long,
    val comparisonMonth: YearMonth? = null,
)

data class AnalyzedLedgerQuery(
    val timeScope: QueryTimeScope,
    val categoryFocusIds: Set<String>,
    val includePausedFocus: Boolean,
    val includeReflectionFocus: Boolean,
    val includePendingFocus: Boolean,
    val searchKeywords: List<String>,
    val isFollowUp: Boolean,
    val topicTag: String,
)

object LedgerQueryAnalyzer {

    private val categoryKeywords: Map<String, Set<String>> = mapOf(
        "food" to setOf(
            "food", "eat", "ate", "meal", "meals", "lunch", "dinner", "breakfast",
            "brunch", "snack", "snacks", "chai", "tea", "coffee", "cafe", "zomato",
            "swiggy", "blinkit", "zepto", "instamart", "grocer", "grocery", "groceries",
            "restaurant", "hotel", "bakery", "biryani", "pizza", "burger", "canteen",
        ),
        "travel" to setOf(
            "travel", "commute", "cab", "taxi", "uber", "ola", "rapido", "auto",
            "rickshaw", "metro", "bus", "train", "irctc", "flight", "fuel", "petrol",
            "diesel", "parking", "toll", "trip", "ride",
        ),
        "shopping" to setOf(
            "shop", "shopping", "buy", "bought", "purchase", "amazon", "flipkart",
            "myntra", "ajio", "meesho", "clothes", "shirt", "shoes", "sneakers",
            "gadget", "electronics", "order", "ordered", "mall", "gift",
        ),
        "bills" to setOf(
            "bill", "bills", "utility", "utilities", "electricity", "power", "water",
            "gas", "wifi", "broadband", "internet", "recharge", "mobile", "postpaid",
            "prepaid", "rent", "maintenance", "emi", "insurance", "subscription",
        ),
        "health" to setOf(
            "health", "medical", "medicine", "medicines", "pharmacy", "apollo",
            "doctor", "clinic", "hospital", "checkup", "lab", "gym", "fitness", "wellness",
        ),
        "entertainment" to setOf(
            "entertainment", "movie", "movies", "cinema", "pvr", "inox", "bookmyshow",
            "netflix", "spotify", "youtube", "prime", "game", "games", "gaming",
            "concert", "party", "outing", "fun",
        ),
    )

    private val pausedKeywords = setOf(
        "pause", "paused", "skip", "skipped", "save", "saved", "savings",
        "impulse", "resist", "resisted", "avoid", "avoided", "habit", "habits",
    )

    private val reflectionKeywords = setOf(
        "reflect", "reflection", "reflections", "worth", "regret", "regrets",
        "future", "alternative", "alternatives", "cut", "reduce", "advice",
        "tip", "tips", "coach", "pattern", "patterns", "why", "mindful",
    )

    private val pendingKeywords = setOf(
        "pending", "confirm", "unconfirmed", "failed", "cancelled", "canceled", "bank",
    )

    private val followUpMarkers = listOf(
        "what about", "how about", "those", "them", "that", "which one", "which ones",
        "compare", "versus", "vs", "more", "details", "break it down", "cut it",
        "reduce it", "reduce that", "explain", "elaborate",
    )
    private val followUpTokens = setOf("why", "that", "those", "them", "it", "compare", "more", "details")

    private val stopWords = setOf(
        "the", "and", "for", "with", "this", "that", "what", "when", "where", "which",
        "how", "much", "many", "did", "does", "have", "has", "had", "was", "were",
        "are", "you", "your", "can", "could", "would", "should", "about", "from",
        "into", "last", "month", "week", "today", "yesterday", "all", "time", "ever",
        "total", "spend", "spent", "spending", "expense", "expenses", "money", "rupees",
        "inr", "show", "tell", "give", "summary", "insights", "blupie", "please",
        "most", "highest", "top", "compare", "between", "over", "save", "saved",
        "paused", "skipped", "worth", "regret", "cut", "reduce", "my", "me", "i",
    )

    private val monthTokens = mapOf(
        "jan" to Month.JANUARY, "january" to Month.JANUARY,
        "feb" to Month.FEBRUARY, "february" to Month.FEBRUARY,
        "mar" to Month.MARCH, "march" to Month.MARCH,
        "apr" to Month.APRIL, "april" to Month.APRIL,
        "may" to Month.MAY,
        "jun" to Month.JUNE, "june" to Month.JUNE,
        "jul" to Month.JULY, "july" to Month.JULY,
        "aug" to Month.AUGUST, "august" to Month.AUGUST,
        "sep" to Month.SEPTEMBER, "sept" to Month.SEPTEMBER, "september" to Month.SEPTEMBER,
        "oct" to Month.OCTOBER, "october" to Month.OCTOBER,
        "nov" to Month.NOVEMBER, "november" to Month.NOVEMBER,
        "dec" to Month.DECEMBER, "december" to Month.DECEMBER,
    )

    fun analyze(
        prompt: String,
        nowMillis: Long,
        activeTopic: String? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): AnalyzedLedgerQuery {
        val lower = prompt.lowercase()
        val tokens = lower
            .replace(Regex("[^a-z0-9@.\\s-]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        val tokenSet = tokens.toSet()

        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val currentMonth = YearMonth.from(today)

        val explicitTimeMentioned = hasExplicitTimeScope(lower, tokenSet)
        val isFollowUp = !activeTopic.isNullOrBlank() && (
            followUpMarkers.any { lower.startsWith(it) || lower.contains(" $it") } ||
                tokenSet.any { it in followUpTokens } ||
                tokens.size <= 6
            )

        var timeScope = resolveTimeScope(lower, tokenSet, today, currentMonth, zone)
        if (!explicitTimeMentioned && isFollowUp && !activeTopic.isNullOrBlank()) {
            // Preserve prior specific month across follow-up questions (e.g., "Why did I spend so much?")
            val prevMonthToken = activeTopic.lowercase()
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .split(Regex("\\s+"))
                .firstNotNullOfOrNull { monthTokens[it] }
            if (prevMonthToken != null) {
                val year = if (prevMonthToken.value > currentMonth.monthValue) {
                    currentMonth.year - 1
                } else {
                    currentMonth.year
                }
                val ym = YearMonth.of(year, prevMonthToken)
                timeScope = monthScope(QueryTimeScopeKind.SPECIFIC_MONTH, ym, ym.minusMonths(1), zone)
            }
        }

        var matchedCategories = categoryKeywords.entries
            .filter { (_, kws) -> tokenSet.any { it in kws } || kws.any { it.length >= 4 && lower.contains(it) } }
            .map { it.key }
            .toSet()

        // Preserve category focus across short follow-ups (e.g. "what about last month?")
        if (matchedCategories.isEmpty() && isFollowUp && !activeTopic.isNullOrBlank()) {
            val prevCat = categoryKeywords.keys.firstOrNull { activeTopic.lowercase().contains(it) }
            if (prevCat != null) {
                matchedCategories = setOf(prevCat)
            }
        }

        val includePaused = tokenSet.any { it in pausedKeywords }
        val includeReflections = tokenSet.any { it in reflectionKeywords }
        val includePending = tokenSet.any { it in pendingKeywords }

        val searchKeywords = tokens
            .filter { token ->
                token.length >= 3 &&
                    token !in stopWords &&
                    token !in monthTokens &&
                    token !in pausedKeywords &&
                    token !in reflectionKeywords
            }
            .distinct()
            .take(5)

        val topicTag = buildTopicTag(
            timeScope = timeScope,
            categories = matchedCategories,
            includePaused = includePaused,
            includeReflections = includeReflections,
        )

        return AnalyzedLedgerQuery(
            timeScope = timeScope,
            categoryFocusIds = matchedCategories,
            includePausedFocus = includePaused,
            includeReflectionFocus = includeReflections,
            includePendingFocus = includePending,
            searchKeywords = searchKeywords,
            isFollowUp = isFollowUp,
            topicTag = topicTag,
        )
    }

    private fun hasExplicitTimeScope(lower: String, tokenSet: Set<String>): Boolean {
        return "today" in tokenSet ||
            "yesterday" in tokenSet ||
            lower.contains("this week") ||
            lower.contains("past 7 days") ||
            lower.contains("last 7 days") ||
            lower.contains("last month") ||
            lower.contains("previous month") ||
            lower.contains("this month") ||
            lower.contains("current month") ||
            lower.contains("all time") ||
            lower.contains("overall") ||
            lower.contains("ever") ||
            lower.contains("lifetime") ||
            tokenSet.any { it in monthTokens }
    }

    private fun resolveTimeScope(
        lower: String,
        tokenSet: Set<String>,
        today: LocalDate,
        currentMonth: YearMonth,
        zone: ZoneId,
    ): QueryTimeScope {
        val monthEndToday = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L

        return when {
            "today" in tokenSet -> {
                val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
                QueryTimeScope(
                    kind = QueryTimeScopeKind.TODAY,
                    label = "Today (${today.dayOfMonth} ${today.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }})",
                    startEpoch = start,
                    endEpoch = monthEndToday,
                )
            }
            "yesterday" in tokenSet -> {
                val y = today.minusDays(1)
                val start = y.atStartOfDay(zone).toInstant().toEpochMilli()
                val end = today.atStartOfDay(zone).toInstant().toEpochMilli() - 1L
                QueryTimeScope(
                    kind = QueryTimeScopeKind.YESTERDAY,
                    label = "Yesterday (${y.dayOfMonth} ${y.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }})",
                    startEpoch = start,
                    endEpoch = end,
                )
            }
            lower.contains("this week") || lower.contains("past 7 days") || lower.contains("last 7 days") -> {
                val startDay = today.minusDays(6)
                val start = startDay.atStartOfDay(zone).toInstant().toEpochMilli()
                QueryTimeScope(
                    kind = QueryTimeScopeKind.THIS_WEEK,
                    label = "Last 7 days",
                    startEpoch = start,
                    endEpoch = monthEndToday,
                )
            }
            lower.contains("last month") || lower.contains("previous month") -> {
                val prev = currentMonth.minusMonths(1)
                monthScope(QueryTimeScopeKind.LAST_MONTH, prev, prev.minusMonths(1), zone)
            }
            lower.contains("all time") || lower.contains("overall") || lower.contains("ever") || lower.contains("lifetime") -> {
                QueryTimeScope(
                    kind = QueryTimeScopeKind.ALL_TIME,
                    label = "All time",
                    startEpoch = 0L,
                    endEpoch = Long.MAX_VALUE,
                )
            }
            else -> {
                val matchedMonth = tokenSet.firstNotNullOfOrNull { monthTokens[it] }
                if (matchedMonth != null) {
                    val year = if (matchedMonth.value > currentMonth.monthValue) {
                        currentMonth.year - 1
                    } else {
                        currentMonth.year
                    }
                    val ym = YearMonth.of(year, matchedMonth)
                    monthScope(QueryTimeScopeKind.SPECIFIC_MONTH, ym, ym.minusMonths(1), zone)
                } else {
                    monthScope(QueryTimeScopeKind.THIS_MONTH, currentMonth, currentMonth.minusMonths(1), zone)
                }
            }
        }
    }

    private fun monthScope(
        kind: QueryTimeScopeKind,
        ym: YearMonth,
        comparison: YearMonth,
        zone: ZoneId,
    ): QueryTimeScope {
        val start = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        val shortMonth = ym.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
        return QueryTimeScope(
            kind = kind,
            label = "$shortMonth ${ym.year}",
            startEpoch = start,
            endEpoch = end,
            comparisonMonth = comparison,
        )
    }

    private fun buildTopicTag(
        timeScope: QueryTimeScope,
        categories: Set<String>,
        includePaused: Boolean,
        includeReflections: Boolean,
    ): String {
        val parts = mutableListOf<String>()
        if (categories.isNotEmpty()) {
            parts.add(categories.joinToString("/") { it.replaceFirstChar { c -> c.uppercase() } })
        } else if (includePaused) {
            parts.add("Paused Savings")
        } else if (includeReflections) {
            parts.add("Habit Reflections")
        } else {
            parts.add("Spending")
        }
        parts.add(timeScope.label)
        return parts.joinToString(" · ")
    }
}
