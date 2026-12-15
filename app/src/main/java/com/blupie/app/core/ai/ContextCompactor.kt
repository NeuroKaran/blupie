package com.blupie.app.core.ai

/**
 * Deterministic rolling-memory compactor & response sanitizer.
 * Keeps multi-turn session continuity crisp and capped under 260 characters without invoking
 * an extra LLM summarization pass (critical for battery and CPU latency on 4GB RAM devices).
 */
object ContextCompactor {

    private const val MAX_ROLLING_MEMORY_CHARS = 260
    private const val MAX_TITLE_CHARS = 42

    fun compactMemory(
        previousTopic: String?,
        newTopic: String,
        userQuestion: String,
        assistantResponse: String,
        rollingFactLine: String,
    ): String {
        val cleanQuestion = userQuestion.replace('\n', ' ').replace(Regex("\\s+"), " ").trim().take(72)
        val firstTakeaway = extractFirstSentence(assistantResponse).take(105)

        // When user switches topic (e.g. Food -> Paused Savings or Dec -> Nov), drop stale figures
        val topicShifted = !previousTopic.isNullOrBlank() &&
            !previousTopic.equals(newTopic, ignoreCase = true)

        val candidate = buildString {
            append("Topic: ").append(newTopic)
            if (topicShifted) {
                append(" (new focus)")
            }
            append("; ").append(rollingFactLine)
            if (cleanQuestion.isNotBlank()) {
                append("; Last Q: ").append(cleanQuestion)
            }
            if (firstTakeaway.isNotBlank()) {
                append(" -> ").append(firstTakeaway)
            }
        }
        return if (candidate.length <= MAX_ROLLING_MEMORY_CHARS) {
            candidate
        } else {
            candidate.take(MAX_ROLLING_MEMORY_CHARS - 1).trimEnd() + "…"
        }
    }

    fun deriveSessionTitle(currentTitle: String, firstUserQuestion: String): String {
        if (currentTitle.isNotBlank() && currentTitle != "New chat") {
            return currentTitle
        }
        val cleaned = firstUserQuestion
            .replace('\n', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('?', '.', '!')
        if (cleaned.isEmpty()) return "New chat"
        val words = cleaned.split(' ').take(6).joinToString(" ")
        val titled = words.replaceFirstChar { it.uppercase() }
        return if (titled.length <= MAX_TITLE_CHARS) titled else titled.take(MAX_TITLE_CHARS - 1).trimEnd() + "…"
    }

    fun sanitizeAssistantOutput(raw: String): String {
        return raw
            .replace("<end_of_turn>", "")
            .replace("<start_of_turn>", "")
            .replace("<eos>", "")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trimStart()
    }

    private fun extractFirstSentence(text: String): String {
        val clean = sanitizeAssistantOutput(text)
            .replace('\n', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.isEmpty()) return ""
        val endIdx = clean.indexOfAny(charArrayOf('.', '!', '?'))
        return if (endIdx in 12..105) {
            clean.substring(0, endIdx + 1)
        } else {
            clean.take(105)
        }
    }
}

