package com.example.data.repository

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.data.database.ChatMessageEntity
import com.example.util.isAppCheckConfigured
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

private const val GEMINI_TAG = "GeminiEngine"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val FLASH_MODEL_NAME = "gemini-3.8-flash"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

interface AIEngine {
    val providerName: String
    suspend fun generateResponseStream(
        context: Context,
        systemPrompt: String,
        history: List<ChatMessageEntity>,
        userPrompt: String,
        mimeType: String?,
        mediaData: String?,
        onChunkReceived: (String) -> Unit,
        onReset: () -> Unit = {}
    ): String
}

class GeminiEngine : AIEngine {
    override val providerName = "Google Gemini"

    private val fallbackTemplate by lazy {
        // Eager evaluation avoided until first inference.
        { prompt: String ->
            createModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, prompt)
        }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String
    ): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.7f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(systemPrompt) }
        )

    private fun resolvePrimaryModelConfig(storedModel: String): Pair<String, ThinkingLevel> {
        return when (storedModel) {
            FALLBACK_MODEL_NAME -> FALLBACK_MODEL_NAME to ThinkingLevel.MINIMAL
            FLASH_MODEL_NAME -> FLASH_MODEL_NAME to ThinkingLevel.LOW
            PRIMARY_MODEL_NAME -> PRIMARY_MODEL_NAME to ThinkingLevel.LOW
            else -> PRIMARY_MODEL_NAME to ThinkingLevel.LOW
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun decodeBitmapOrNull(mediaData: String?): android.graphics.Bitmap? {
        if (mediaData.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(mediaData, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            Log.w(GEMINI_TAG, "Failed to decode attached image bitmap")
            null
        }
    }

    private fun buildContent(role: String? = null, textValue: String, mediaData: String?): Content {
        val bitmap = decodeBitmapOrNull(mediaData)
        return if (role != null) {
            content(role = role) {
                if (bitmap != null) image(bitmap)
                text(textValue)
            }
        } else {
            content {
                if (bitmap != null) image(bitmap)
                text(textValue)
            }
        }
    }

    override suspend fun generateResponseStream(
        context: Context,
        systemPrompt: String,
        history: List<ChatMessageEntity>,
        userPrompt: String,
        mimeType: String?,
        mediaData: String?,
        onChunkReceived: (String) -> Unit,
        onReset: () -> Unit
    ): String = withContext(Dispatchers.IO) {
        if (!isAppCheckConfigured()) {
            val error = "Error: Firebase App Check is not configured. Restart the app or verify Firebase setup."
            onChunkReceived(error)
            return@withContext error
        }
        val storedModel = SecureStorage.decryptString(context, "ai_model", PRIMARY_MODEL_NAME)
        val (primaryName, primaryLevel) = resolvePrimaryModelConfig(storedModel)

        // Exclude the latest user message that AssistantRepository just persisted before calling us.
        val priorHistory = if (history.isNotEmpty() && history.last().role == "user" && history.last().content == userPrompt) {
            history.dropLast(1)
        } else {
            history
        }

        val chatHistory = priorHistory.map { msg ->
            buildContent(
                role = if (msg.role == "user") "user" else "model",
                textValue = msg.content,
                mediaData = msg.mediaData
            )
        }
        val latestMessageContent = buildContent(
            role = null,
            textValue = userPrompt,
            mediaData = mediaData
        )

        val primaryModel = createModel(primaryName, primaryLevel, systemPrompt)
        val fallbackModel = if (primaryName == FALLBACK_MODEL_NAME) null else fallbackTemplate(systemPrompt)
        var emittedPrimaryChunk = false

        suspend fun streamFrom(model: GenerativeModel, isPrimary: Boolean): String {
            val chat = model.startChat(history = chatHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(latestMessageContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    if (isPrimary) emittedPrimaryChunk = true
                    accumulated.append(delta)
                    onChunkReceived(delta)
                }
            }
            return accumulated.toString()
        }

        try {
            val result = try {
                withTimeout(PRIMARY_TIMEOUT_MS) { streamFrom(primaryModel, isPrimary = true) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (fallbackModel == null) throw e
                Log.w(GEMINI_TAG, "Primary model $primaryName timed out; failing over to $FALLBACK_MODEL_NAME")
                if (emittedPrimaryChunk) onReset()
                withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallbackModel, isPrimary = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (fallbackModel == null || !isTransientAiFailure(e)) {
                    throw e
                }
                Log.w(GEMINI_TAG, "Primary model $primaryName hit transient error; failing over to $FALLBACK_MODEL_NAME")
                if (emittedPrimaryChunk) onReset()
                withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallbackModel, isPrimary = false) }
            }

            if (result.isBlank()) {
                val emptyMsg = "Error: Model returned an empty response. Please try again."
                onChunkReceived(emptyMsg)
                return@withContext emptyMsg
            }
            return@withContext result
        } catch (e: TimeoutCancellationException) {
            Log.e(GEMINI_TAG, "Gemini streaming timed out")
            val msg = "Error: Request timed out. Please check your connection and try again."
            onChunkReceived(msg)
            return@withContext msg
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(GEMINI_TAG, "Firebase AI Logic streaming failed")
            val msg = when (e) {
                is QuotaExceededException -> "Error: Gemini quota exceeded. Please try again later."
                else -> "Error: Gemini request failed. Check network and Firebase App Check configuration."
            }
            onChunkReceived(msg)
            return@withContext msg
        }
    }
}

internal fun openAiHttpError(code: Int): String = when (code) {
    401, 403 -> "Error: OpenAI authorization failed. Verify your API key."
    429 -> "Error: OpenAI rate limit or quota exceeded. Try again later."
    in 500..599 -> "Error: OpenAI service unavailable. Try again later."
    else -> "Error: OpenAI request failed (HTTP $code). Check model and settings."
}

class OpenAiEngine : AIEngine {
    override val providerName = "OpenAI"

    override suspend fun generateResponseStream(
        context: Context,
        systemPrompt: String,
        history: List<ChatMessageEntity>,
        userPrompt: String,
        mimeType: String?,
        mediaData: String?,
        onChunkReceived: (String) -> Unit,
        onReset: () -> Unit
    ): String = withContext(Dispatchers.IO) {
        val apiKey = SecureStorage.decryptString(context, "custom_openai_key", "")
        val modelName = SecureStorage.decryptString(context, "ai_model", "gpt-4o-mini")

        if (apiKey.isEmpty() || apiKey == "MY_OPENAI_API_KEY") {
            val error = "Error: OpenAI API key is missing. Please configure your key in Settings."
            onChunkReceived(error)
            return@withContext error
        }

        try {
            val requestJson = JSONObject()
            requestJson.put("model", modelName)
            requestJson.put("stream", true)
            requestJson.put("temperature", 0.7)

            val messagesArray = JSONArray()

            // 1. System Prompt
            messagesArray.put(
                JSONObject()
                    .put("role", "system")
                    .put("content", systemPrompt)
            )

            // 2. Map History
            history.forEach { msg ->
                val msgObj = JSONObject().put("role", if (msg.role == "user") "user" else "assistant")
                
                if (msg.mimeType != null && msg.mediaData != null) {
                    val contents = JSONArray()
                    contents.put(JSONObject().put("type", "text").put("text", msg.content))
                    
                    val imageUrlObj = JSONObject().put("url", "data:${msg.mimeType};base64,${msg.mediaData}")
                    contents.put(JSONObject().put("type", "image_url").put("image_url", imageUrlObj))
                    msgObj.put("content", contents)
                } else {
                    msgObj.put("content", msg.content)
                }
                messagesArray.put(msgObj)
            }

            // 3. Current prompt
            val latestMsgObj = JSONObject().put("role", "user")
            if (mimeType != null && mediaData != null) {
                val contents = JSONArray()
                contents.put(JSONObject().put("type", "text").put("text", userPrompt))
                
                val imageUrlObj = JSONObject().put("url", "data:$mimeType;base64,$mediaData")
                contents.put(JSONObject().put("type", "image_url").put("image_url", imageUrlObj))
                latestMsgObj.put("content", contents)
            } else {
                latestMsgObj.put("content", userPrompt)
            }
            messagesArray.put(latestMsgObj)

            requestJson.put("messages", messagesArray)

            val client = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()

            val body = requestJson.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("https://api.openai.com/v1/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = openAiHttpError(response.code)
                    onChunkReceived(msg)
                    return@withContext msg
                }
                val responseBody = response.body ?: throw IllegalStateException("Missing response body")
                return@withContext parseOpenAiStream(responseBody, onChunkReceived)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            val msg = "Error: OpenAI request failed. Check connection and settings."
            onChunkReceived(msg)
            return@withContext msg
        }
    }

    private fun parseOpenAiStream(responseBody: ResponseBody, onChunk: (String) -> Unit): String {
        val reader = BufferedReader(InputStreamReader(responseBody.byteStream()))
        var line: String?
        val fullTextBuilder = StringBuilder()

        while (reader.readLine().also { line = it } != null) {
            val trimmed = line?.trim() ?: continue
            if (trimmed.startsWith("data:")) {
                val dataContent = trimmed.substring(5).trim()
                if (dataContent == "[DONE]") break
                try {
                    val json = JSONObject(dataContent)
                    val choices = json.optJSONArray("choices")
                    if (choices != null && choices.length() > 0) {
                        val choice = choices.getJSONObject(0)
                        val delta = choice.optJSONObject("delta")
                        val content = delta?.optString("content") ?: ""
                        if (content.isNotEmpty()) {
                            onChunk(content)
                            fullTextBuilder.append(content)
                        }
                    }
                } catch (e: Exception) {
                    // Ignore malformed SSE chunks
                }
            }
        }
        return fullTextBuilder.toString()
    }
}

class OllamaEngine : AIEngine {
    override val providerName = "Local Ollama"

    override suspend fun generateResponseStream(
        context: Context,
        systemPrompt: String,
        history: List<ChatMessageEntity>,
        userPrompt: String,
        mimeType: String?,
        mediaData: String?,
        onChunkReceived: (String) -> Unit,
        onReset: () -> Unit
    ): String = withContext(Dispatchers.IO) {
        val baseAddress = SecureStorage.decryptString(context, "ollama_url", "http://10.0.2.2:11434")
        val modelName = SecureStorage.decryptString(context, "ai_model", "llama3")

        try {
            val requestJson = JSONObject()
            requestJson.put("model", modelName)
            requestJson.put("stream", true)

            val messagesArray = JSONArray()

            // 1. System Prompt
            messagesArray.put(JSONObject().put("role", "system").put("content", systemPrompt))

            // 2. Map History
            history.forEach { msg ->
                val msgObj = JSONObject().put("role", if (msg.role == "user") "user" else "assistant")
                msgObj.put("content", msg.content)
                if (msg.mediaData != null && msg.mimeType != null) {
                    // Ollama accepts base64 strings in "images" array for multimodal models like LLaVA
                    val imagesArray = JSONArray().put(msg.mediaData)
                    msgObj.put("images", imagesArray)
                }
                messagesArray.put(msgObj)
            }

            // 3. Current user prompt
            val latestMsgObj = JSONObject().put("role", "user").put("content", userPrompt)
            if (mediaData != null && mimeType != null) {
                val imagesArray = JSONArray().put(mediaData)
                latestMsgObj.put("images", imagesArray)
            }
            messagesArray.put(latestMsgObj)

            requestJson.put("messages", messagesArray)

            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()

            val body = requestJson.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("$baseAddress/api/chat")
                .post(body)
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                val msg = "Ollama connection failed: server offline at $baseAddress or model '$modelName' is not pulled."
                onChunkReceived(msg)
                return@withContext msg
            }

            val responseBody = response.body ?: throw Exception("Null Ollama response body")
            return@withContext parseOllamaStream(responseBody, onChunkReceived)
        } catch (e: Exception) {
            val msg = "Ollama Error: Ensure server is running at '$baseAddress' and model '$modelName' is installed locally."
            onChunkReceived(msg)
            return@withContext msg
        }
    }

    private fun parseOllamaStream(responseBody: ResponseBody, onChunk: (String) -> Unit): String {
        val reader = BufferedReader(InputStreamReader(responseBody.byteStream()))
        var line: String?
        val fullTextBuilder = StringBuilder()

        while (reader.readLine().also { line = it } != null) {
            val trimmed = line?.trim() ?: continue
            try {
                val json = JSONObject(trimmed)
                val message = json.optJSONObject("message")
                val content = message?.optString("content") ?: ""
                if (content.isNotEmpty()) {
                    onChunk(content)
                    fullTextBuilder.append(content)
                }
                if (json.optBoolean("done", false)) {
                    break
                }
            } catch (e: Exception) {
                // Ignore parsing issues
            }
        }
        return fullTextBuilder.toString()
    }
}

object AIManager {
    private val engines = mapOf(
        "Google Gemini" to GeminiEngine(),
        "OpenAI" to OpenAiEngine(),
        "Local Ollama" to OllamaEngine()
    )

    fun getEngine(provider: String): AIEngine {
        return engines[provider] ?: engines["Google Gemini"]!!
    }
}
