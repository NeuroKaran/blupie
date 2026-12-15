package com.blupie.app.core.model

enum class AiMessageRole {
    USER,
    ASSISTANT,
}

data class AiChatSession(
    val id: String,
    val title: String,
    val rollingMemory: String,
    val activeTopic: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

data class AiChatMessage(
    val id: String,
    val sessionId: String,
    val role: AiMessageRole,
    val content: String,
    val groundingSummary: String? = null,
    val generationMs: Long? = null,
    val createdAt: Long,
)

data class AiChatSessionPreview(
    val session: AiChatSession,
    val messageCount: Int,
    val lastMessagePreview: String?,
)

