package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.database.*
import com.example.util.PdfTextExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

class AssistantRepository(private val context: Context) {
    private val db = AppDatabase.getDatabase(context)
    private val chatSessionDao = db.chatSessionDao()
    private val chatMessageDao = db.chatMessageDao()
    private val offlineNoteDao = db.offlineNoteDao()
    private val settingDao = db.settingDao()

    // --- Secure Settings Storage Helpers ---
    suspend fun getSetting(key: String, defaultValue: String): String {
        return if (isSecureKey(key)) {
            withContext(Dispatchers.IO) { SecureStorage.decryptString(context, key, defaultValue) }
        } else {
            settingDao.getSetting(key)?.value ?: defaultValue
        }
    }

    suspend fun saveSetting(key: String, value: String): Boolean {
        return if (isSecureKey(key)) {
            withContext(Dispatchers.IO) { SecureStorage.encryptString(context, key, value) }
        } else {
            settingDao.insertSetting(SettingEntity(key, value))
            true
        }
    }

    fun getSettingFlow(key: String, defaultValue: String): Flow<SettingEntity?> {
        return settingDao.getSettingFlow(key)
    }

    private fun isSecureKey(key: String): Boolean {
        return key == "custom_openai_key" || 
               key == "custom_gemini_key" || 
               key == "ollama_url" ||
               key == "ai_provider" ||
               key == "ai_model" ||
               key == "ai_personality"
    }

    // --- Chat Session Operations ---
    fun getAllSessions(): Flow<List<ChatSessionEntity>> = chatSessionDao.getAllSessions()

    suspend fun createSession(title: String, provider: String, model: String, personality: String): Long {
        val session = ChatSessionEntity(
            title = title,
            provider = provider,
            modelName = model,
            personality = personality
        )
        return chatSessionDao.insertSession(session)
    }

    suspend fun deleteSession(sessionId: Long) {
        chatMessageDao.deleteMessagesForSession(sessionId)
        chatSessionDao.deleteSessionById(sessionId)
    }

    suspend fun clearAllHistory() {
        chatMessageDao.clearAllMessages()
        chatSessionDao.clearAllSessions()
    }

    // --- Chat Messages Operations ---
    fun getMessagesForSession(sessionId: Long): Flow<List<ChatMessageEntity>> =
        chatMessageDao.getMessagesForSession(sessionId)

    suspend fun insertMessage(
        sessionId: Long,
        role: String,
        content: String,
        mimeType: String? = null,
        mediaData: String? = null
    ) {
        val message = ChatMessageEntity(
            sessionId = sessionId,
            role = role,
            content = content,
            mimeType = mimeType,
            mediaData = mediaData
        )
        chatMessageDao.insertMessage(message)
    }

    // --- Conversational Memory with Sliding Window Heuristics ---
    /**
     * Estimates token size roughly where ~4 characters equals 1 token (standard LLM rule of thumb).
     */
    private fun estimateTokens(text: String): Int {
        return (text.length / 4.0).toInt().coerceAtLeast(1)
    }

    suspend fun getRecentHistorySlidingWindow(sessionId: Long, maxTokens: Int = 3000): List<ChatMessageEntity> {
        val fullHistory = chatMessageDao.getMessagesForSessionSync(sessionId)
        val slidingHistory = mutableListOf<ChatMessageEntity>()
        var accumulatedTokens = 0

        // Iterate backwards from the most recent messages to construct the active cognitive window
        for (msg in fullHistory.reversed()) {
            val tokens = estimateTokens(msg.content) + (if (msg.mediaData != null) 250 else 0) // media counts for extra context
            if (accumulatedTokens + tokens > maxTokens) {
                break
            }
            slidingHistory.add(0, msg)
            accumulatedTokens += tokens
        }
        return slidingHistory
    }

    // --- PDF text loader ---
    fun extractTextFromPdf(uri: Uri): String {
        return PdfTextExtractor.extractTextFromPdfUri(context, uri)
    }

    // --- Offline Notes Operations ---
    fun getAllNotes(): Flow<List<OfflineNoteEntity>> = offlineNoteDao.getAllNotes()

    suspend fun addNote(title: String, content: String): Long {
        return offlineNoteDao.insertNote(OfflineNoteEntity(title = title, content = content))
    }

    suspend fun updateNote(note: OfflineNoteEntity) {
        offlineNoteDao.updateNote(note)
    }

    suspend fun deleteNote(id: Long) {
        offlineNoteDao.deleteNoteById(id)
    }

    // --- Conversation & LLM Integration ---
    suspend fun generateChatResponse(
        sessionId: Long,
        userPrompt: String,
        mimeType: String? = null,
        mediaData: String? = null,
        onChunkReceived: (String) -> Unit,
        onReset: () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        try {
            // 1. Load configuration securely
            val provider = getSetting("ai_provider", "Google Gemini")
            val personality = getSetting("ai_personality", "Friendly")

            // Save user prompt in DB
            insertMessage(sessionId, "user", userPrompt, mimeType, mediaData)

            // 2. Fetch history using modern sliding window memory heuristics to prevent context overflow
            val history = getRecentHistorySlidingWindow(sessionId, maxTokens = 3500)

            // 3. Construct System Prompt based on personality and bilingual rules
            val systemPrompt = when (personality) {
                "Professional" -> {
                    "You are Nova, a highly professional, concise, and structured AI assistant. Provide objective, clear, and logical information. Enforce exact adaptation: You MUST detect the input language and respond strictly in that language."
                }
                "Casual" -> {
                    "You are Nova, a casual AI companion. Speak like a close tech friend. Keep it relaxed, informal, and brief. Enforce exact adaptation: You MUST detect the input language and respond strictly in that language."
                }
                "Motivational" -> {
                    "You are Nova, an inspiring, motivational coach. Focus on helping the user achieve goals, stay disciplined, and stay positive. Enforce exact adaptation: You MUST detect the input language and respond strictly in that language."
                }
                else -> { // Friendly
                    "You are Nova, a friendly and warm AI companion. Speak with an encouraging, empathetic tone and use appropriate emojis. Enforce exact adaptation: You MUST detect the input language and respond strictly in that language."
                }
            }

            // 4. Resolve the correct Engine dynamically (hot-swappable AI manager)
            val activeEngine = AIManager.getEngine(provider)
            Log.d("AssistantRepository", "Executing AI call through Engine: ${activeEngine.providerName}")

            val fullResponseText = activeEngine.generateResponseStream(
                context = context,
                systemPrompt = systemPrompt,
                history = history,
                userPrompt = userPrompt,
                mimeType = mimeType,
                mediaData = mediaData,
                onChunkReceived = onChunkReceived,
                onReset = onReset
            )

            // 5. Commit response stream back to memory
            if (fullResponseText.isNotEmpty() && !fullResponseText.startsWith("Error") && !fullResponseText.startsWith("Connection Error")) {
                insertMessage(sessionId, "assistant", fullResponseText)
            } else if (fullResponseText.isEmpty()) {
                val failMsg = "Error: Connection timed out. Please check your network or credentials."
                onChunkReceived(failMsg)
                insertMessage(sessionId, "assistant", failMsg)
            } else {
                // If the stream returned an error code, register it in the chat
                insertMessage(sessionId, "assistant", fullResponseText)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AssistantRepository", "Error in pipeline execution")
            val errorMsg = "Pipeline Error: Process failed. Please check settings and try again."
            onChunkReceived(errorMsg)
            insertMessage(sessionId, "assistant", errorMsg)
        }
    }
}
