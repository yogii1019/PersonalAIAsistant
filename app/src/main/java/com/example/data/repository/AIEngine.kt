package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.data.database.ChatMessageEntity
import com.example.data.network.ApiService
import com.example.data.network.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

interface AIEngine {
    val providerName: String
    suspend fun generateResponseStream(
        context: Context,
        systemPrompt: String,
        history: List<ChatMessageEntity>,
        userPrompt: String,
        mimeType: String?,
        mediaData: String?,
        onChunkReceived: (String) -> Unit
    ): String
}

class GeminiEngine : AIEngine {
    override val providerName = "Google Gemini"

    override suspend fun generateResponseStream(
        context: Context,
        systemPrompt: String,
        history: List<ChatMessageEntity>,
        userPrompt: String,
        mimeType: String?,
        mediaData: String?,
        onChunkReceived: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val customKey = SecureStorage.decryptString(context, "custom_gemini_key", "")
        val apiKey = if (customKey.isNotEmpty()) customKey else BuildConfig.GEMINI_API_KEY
        val modelName = SecureStorage.decryptString(context, "ai_model", "gemini-3.5-flash")

        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            val error = "Error: Gemini API key is missing. Please configure your key in Settings."
            onChunkReceived(error)
            return@withContext error
        }

        try {
            // Construct request JSON manually to avoid tight model mapping coupling
            val requestJson = JSONObject()
            
            // System instructions
            val systemInstruction = JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            requestJson.put("systemInstruction", systemInstruction)

            // Configuration
            val genConfig = JSONObject().put("temperature", 0.7)
            requestJson.put("generationConfig", genConfig)

            // Content array (History + current user prompt)
            val contentsArray = JSONArray()

            // 1. Map history
            history.forEach { msg ->
                val contentObj = JSONObject()
                contentObj.put("role", if (msg.role == "user") "user" else "model")
                
                val partsArray = JSONArray()
                // Append media inline data if exists
                if (msg.mimeType != null && msg.mediaData != null) {
                    val inlineData = JSONObject()
                        .put("mimeType", msg.mimeType)
                        .put("data", msg.mediaData)
                    partsArray.put(JSONObject().put("inlineData", inlineData))
                }
                partsArray.put(JSONObject().put("text", msg.content))
                contentObj.put("parts", partsArray)
                contentsArray.put(contentObj)
            }

            // 2. Append current input
            val latestContentObj = JSONObject().put("role", "user")
            val latestPartsArray = JSONArray()
            if (mimeType != null && mediaData != null) {
                val inlineData = JSONObject()
                    .put("mimeType", mimeType)
                    .put("data", mediaData)
                latestPartsArray.put(JSONObject().put("inlineData", inlineData))
            }
            latestPartsArray.put(JSONObject().put("text", userPrompt))
            latestContentObj.put("parts", latestPartsArray)
            contentsArray.put(latestContentObj)

            requestJson.put("contents", contentsArray)

            val streamUrl = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:streamGenerateContent?key=$apiKey"
            
            val client = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()

            val body = requestJson.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url(streamUrl)
                .post(body)
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                val errorBody = response.body?.string() ?: ""
                val msg = "Error connecting to Gemini API ($modelName): ${response.code} $errorBody"
                onChunkReceived(msg)
                return@withContext msg
            }

            val responseBody = response.body ?: throw Exception("Null response body")
            return@withContext parseGeminiStream(responseBody, onChunkReceived)
        } catch (e: Exception) {
            val msg = "Gemini Stream Error: ${e.localizedMessage ?: "Connection Timeout"}"
            onChunkReceived(msg)
            return@withContext msg
        }
    }

    private fun parseGeminiStream(responseBody: ResponseBody, onChunk: (String) -> Unit): String {
        val reader = BufferedReader(InputStreamReader(responseBody.byteStream()))
        var line: String?
        val stringBuilder = StringBuilder()
        val fullTextBuilder = StringBuilder()

        while (reader.readLine().also { line = it } != null) {
            val trimmed = line?.trim() ?: continue
            stringBuilder.append(trimmed)
            try {
                var jsonStr = stringBuilder.toString()
                if (jsonStr.startsWith("[")) jsonStr = jsonStr.substring(1)
                if (jsonStr.endsWith("]")) jsonStr = jsonStr.substring(0, jsonStr.length - 1)
                if (jsonStr.startsWith(",")) jsonStr = jsonStr.substring(1)
                jsonStr = jsonStr.trim()

                if (jsonStr.startsWith("{") && jsonStr.endsWith("}")) {
                    val json = JSONObject(jsonStr)
                    val candidates = json.optJSONArray("candidates")
                    if (candidates != null && candidates.length() > 0) {
                        val firstCandidate = candidates.getJSONObject(0)
                        val content = firstCandidate.optJSONObject("content")
                        val parts = content?.optJSONArray("parts")
                        if (parts != null && parts.length() > 0) {
                            val part = parts.getJSONObject(0)
                            val text = part.optString("text")
                            if (text.isNotEmpty()) {
                                onChunk(text)
                                fullTextBuilder.append(text)
                            }
                        }
                    }
                    stringBuilder.setLength(0) // Clear buffer as it parsed successfully
                }
            } catch (e: Exception) {
                // Keep accumulating incomplete JSON chunks
            }
        }
        return fullTextBuilder.toString()
    }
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
        onChunkReceived: (String) -> Unit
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

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                val errorBody = response.body?.string() ?: ""
                val msg = "Error connecting to OpenAI ($modelName): ${response.code} $errorBody"
                onChunkReceived(msg)
                return@withContext msg
            }

            val responseBody = response.body ?: throw Exception("Null OpenAI response body")
            return@withContext parseOpenAiStream(responseBody, onChunkReceived)
        } catch (e: Exception) {
            val msg = "OpenAI Stream Error: ${e.localizedMessage ?: "Connection Timeout"}"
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
        onChunkReceived: (String) -> Unit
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
