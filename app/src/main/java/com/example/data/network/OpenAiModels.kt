package com.example.data.network

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class OpenAiRequest(
    val model: String,
    val messages: List<OpenAiMessage>,
    val temperature: Float? = null,
    val stream: Boolean = false
)

@JsonClass(generateAdapter = true)
data class OpenAiMessage(
    val role: String, // "system", "user", "assistant"
    val content: List<OpenAiContentPart> // support multimodal text and images
)

@JsonClass(generateAdapter = true)
data class OpenAiContentPart(
    val type: String, // "text" or "image_url"
    val text: String? = null,
    val image_url: OpenAiImageUrl? = null
)

@JsonClass(generateAdapter = true)
data class OpenAiImageUrl(
    val url: String // data:image/jpeg;base64,{base64_data}
)

@JsonClass(generateAdapter = true)
data class OpenAiResponse(
    val id: String? = null,
    val choices: List<OpenAiChoice>? = null,
    val error: OpenAiError? = null
)

@JsonClass(generateAdapter = true)
data class OpenAiChoice(
    val index: Int? = null,
    val message: OpenAiResponseMessage? = null,
    val delta: OpenAiResponseDelta? = null, // for streaming
    val finish_reason: String? = null
)

@JsonClass(generateAdapter = true)
data class OpenAiResponseMessage(
    val role: String? = null,
    val content: String? = null
)

@JsonClass(generateAdapter = true)
data class OpenAiResponseDelta(
    val role: String? = null,
    val content: String? = null
)

@JsonClass(generateAdapter = true)
data class OpenAiError(
    val message: String? = null,
    val type: String? = null
)
