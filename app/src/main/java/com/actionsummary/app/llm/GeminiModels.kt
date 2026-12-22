package com.actionsummary.app.llm

import kotlinx.serialization.Serializable

@Serializable
data class ExtractedDigestResponse(
    val items: List<ExtractedDigestItem> = emptyList()
)

@Serializable
data class ExtractedDigestItem(
    val category: String = "other",
    val priority: String = "medium",
    val title: String = "",
    val summary: String = "",
    val chatTitle: String = "",
    val actionLinks: List<String> = emptyList(),
    val contacts: List<String> = emptyList(),
    val sourceMessageIds: List<Long> = emptyList()
)

@Serializable
data class PromptFilterConfig(
    val signalKeywords: List<String> = emptyList(),
    val antiPatterns: List<String> = emptyList()
)

@Serializable
data class GeminiErrorResponse(
    val error: GeminiErrorBody? = null
)

@Serializable
data class GeminiErrorBody(
    val code: Int? = null,
    val message: String? = null,
    val status: String? = null
)
