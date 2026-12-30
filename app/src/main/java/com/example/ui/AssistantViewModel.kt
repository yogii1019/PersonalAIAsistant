package com.example.ui

import android.app.Application
import android.os.Build
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.database.ChatMessageEntity
import com.example.data.database.ChatSessionEntity
import com.example.data.database.OfflineNoteEntity
import com.example.data.repository.AssistantRepository
import com.example.util.LanguageDetector
import com.example.util.VoiceHelper
import com.example.util.OfflineCommandProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

class AssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AssistantRepository(application)
    
    // --- UI Configurations ---
    val themeMode = MutableStateFlow("System")
    val fontSize = MutableStateFlow(16)
    val aiProvider = MutableStateFlow("Google Gemini")
    val aiModel = MutableStateFlow("gemini-4-hydrogen")
    val aiPersonality = MutableStateFlow("Friendly")
    val openaiApiKey = MutableStateFlow("")
    val ttsVoice = MutableStateFlow("female")

    // --- Core Conversation States ---
    val sessions = repository.getAllSessions().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _currentSessionId = MutableStateFlow<Long?>(null)
    val currentSessionId: StateFlow<Long?> = _currentSessionId.asStateFlow()

    val messages: StateFlow<List<ChatMessageEntity>> = _currentSessionId
        .flatMapLatest { sessionId ->
            if (sessionId != null) {
                repository.getMessagesForSession(sessionId)
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _streamedContent = MutableStateFlow("")
    val streamedContent: StateFlow<String> = _streamedContent.asStateFlow()

    // --- Voice Assistant States ---
    private var voiceHelper: VoiceHelper? = null
    
    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _micRssLevel = MutableStateFlow(0f)
    val micRssLevel: StateFlow<Float> = _micRssLevel.asStateFlow()

    // --- Offline Mode States ---
    val notes = repository.getAllNotes().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    init {
        loadSettings()
        
        // Initialize voice helper with direct speech trigger
        voiceHelper = VoiceHelper(
            context = application,
            onSpeechResults = { text ->
                if (text.isNotEmpty()) {
                    sendMessage(text)
                }
            },
            onRssLevelChanged = { rss ->
                _micRssLevel.value = rss
            },
            onError = { error ->
                _isListening.value = false
                _micRssLevel.value = 0f
            }
        )
    }

    // --- Settings Storage ---
    private fun loadSettings() {
        viewModelScope.launch {
            themeMode.value = repository.getSetting("theme_mode", "System")
            fontSize.value = repository.getSetting("font_size", "16").toIntOrNull() ?: 16
            aiProvider.value = repository.getSetting("ai_provider", "Google Gemini")
            aiModel.value = repository.getSetting("ai_model", "gemini-4-hydrogen")
            aiPersonality.value = repository.getSetting("ai_personality", "Friendly")
            openaiApiKey.value = repository.getSetting("custom_openai_key", "")
            // Migrate any legacy secrets even for providers not currently selected.
            repository.getSetting("custom_gemini_key", "")
            repository.getSetting("ollama_url", "")
            ttsVoice.value = repository.getSetting("tts_voice", "female")
        }
    }

    private val _settingError = MutableStateFlow<String?>(null)
    val settingError = _settingError.asStateFlow()

    fun dismissSettingError() { _settingError.value = null }

    fun updateSetting(key: String, value: String, onSaved: (() -> Unit)? = null) {
        viewModelScope.launch {
            val saved = try {
                repository.saveSetting(key, value)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (!saved) {
                _settingError.value = "Unable to save setting securely. Please retry."
                return@launch
            }
            when (key) {
                "theme_mode" -> themeMode.value = value
                "font_size" -> fontSize.value = value.toIntOrNull() ?: 16
                "ai_provider" -> {
                    aiProvider.value = value
                    // Set default model depending on provider
                    val defaultModel = if (value == "Google Gemini") "gemini-4-hydrogen" else "gpt-4o-mini"
                    updateSetting("ai_model", defaultModel)
                }
                "ai_model" -> aiModel.value = value
                "ai_personality" -> aiPersonality.value = value
                "custom_openai_key" -> openaiApiKey.value = value
                "tts_voice" -> ttsVoice.value = value
            }
            onSaved?.invoke()
        }
    }

    // --- Chat Actions ---
    fun selectSession(sessionId: Long) {
        _currentSessionId.value = sessionId
    }

    fun createNewSession(title: String = "New Conversation") {
        viewModelScope.launch {
            val sId = repository.createSession(
                title = title,
                provider = aiProvider.value,
                model = aiModel.value,
                personality = aiPersonality.value
            )
            _currentSessionId.value = sId
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            if (_currentSessionId.value == sessionId) {
                _currentSessionId.value = null
            }
            repository.deleteSession(sessionId)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            _currentSessionId.value = null
            repository.clearAllHistory()
        }
    }

    fun sendMessage(content: String, mimeType: String? = null, mediaData: String? = null) {
        val sessionId = _currentSessionId.value
        if (sessionId == null) {
            // Auto create session if none selected
            viewModelScope.launch {
                val sId = repository.createSession(
                    title = content.take(20) + if (content.length > 20) "..." else "",
                    provider = aiProvider.value,
                    model = aiModel.value,
                    personality = aiPersonality.value
                )
                _currentSessionId.value = sId
                executeResponseGeneration(sId, content, mimeType, mediaData)
            }
        } else {
            executeResponseGeneration(sessionId, content, mimeType, mediaData)
        }
    }

    private fun executeResponseGeneration(
        sessionId: Long,
        prompt: String,
        mimeType: String?,
        mediaData: String?
    ) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            
            if (!OfflineCommandProcessor.isOnline(context)) {
                // Offline Mode - local command execution
                _isGenerating.value = true
                _streamedContent.value = ""
                
                // Log user action in DB
                repository.insertMessage(sessionId, "user", prompt, mimeType, mediaData)
                
                // Try executing custom pattern processor
                val localResponse = OfflineCommandProcessor.tryExecuteOfflineCommand(context, prompt, repository)
                    ?: ("📴 [NOVA CORE - OFFLINE]\n\n" +
                        "I am currently offline. Connect to the internet to run the multi-provider LLM matrix, or run local patterns:\n" +
                        "• **Time / Date**: Ask \"What time is it?\"\n" +
                        "• **Diagnostics**: Ask \"diagnostic status\"\n" +
                        "• **Local Notes**: Type \"note: Buy groceries\"\n" +
                        "• **App Launcher**: Type \"open camera\" or \"open browser\"\n" +
                        "• **Neural Math**: Type \"calc 23 * 45\"")

                // Animate typing locally to match streaming effect
                var currentText = ""
                val words = localResponse.split(" ")
                for (word in words) {
                    currentText += "$word "
                    _streamedContent.value = currentText
                    kotlinx.coroutines.delay(20)
                }
                
                // Commit assistant response to DB
                repository.insertMessage(sessionId, "assistant", localResponse)
                
                // Speak response
                val lang = LanguageDetector.detectLanguage(localResponse)
                voiceHelper?.speak(localResponse, lang)
                
                _isGenerating.value = false
                _streamedContent.value = ""
                return@launch
            }

            // Online Mode - Dynamic Multi-Provider streaming through AssistantRepository
            _isGenerating.value = true
            _streamedContent.value = ""
            
            try {
                repository.generateChatResponse(
                    sessionId = sessionId,
                    userPrompt = prompt,
                    mimeType = mimeType,
                    mediaData = mediaData,
                    onChunkReceived = { chunk ->
                        _streamedContent.value = _streamedContent.value + chunk
                    },
                    onReset = {
                        _streamedContent.value = ""
                    }
                )

                // Speak response if voice option is appropriate
                val speakResponse = _streamedContent.value
                if (speakResponse.isNotBlank() && !speakResponse.startsWith("Error") && !speakResponse.startsWith("Pipeline Error")) {
                    val lang = LanguageDetector.detectLanguage(speakResponse)
                    voiceHelper?.speak(speakResponse, lang)
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isGenerating.value = false
                _streamedContent.value = ""
            }
        }
    }

    // --- Voice Actions ---
    fun toggleVoiceListening() {
        if (_isListening.value) {
            stopListening()
        } else {
            startListening()
        }
    }

    fun startListening() {
        val lang = when (aiPersonality.value) {
            // detect/use appropriate speaking mode languages if needed
            else -> "en"
        }
        val started = voiceHelper?.startListening(lang) == true
        _isListening.value = started
        if (!started) {
            _micRssLevel.value = 0f
        }
    }

    fun stopListening() {
        _isListening.value = false
        voiceHelper?.stopListening()
    }

    fun stopSpeaking() {
        voiceHelper?.stopSpeaking()
    }

    // --- Offline Notes ---
    fun addOfflineNote(title: String, content: String) {
        viewModelScope.launch {
            repository.addNote(title, content)
        }
    }

    fun updateOfflineNote(note: OfflineNoteEntity) {
        viewModelScope.launch {
            repository.updateNote(note)
        }
    }

    fun deleteOfflineNote(id: Long) {
        viewModelScope.launch {
            repository.deleteNote(id)
        }
    }

    // --- History Export (Markdown) ---
    fun exportChatHistory(sessionId: Long): File? {
        val currentSession = sessions.value.find { it.id == sessionId } ?: return null
        val sessionMessages = messages.value

        val exportDir = File(getApplication<Application>().cacheDir, "exports")
        if (!exportDir.exists()) exportDir.mkdirs()

        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val file = File(exportDir, "Nova_Chat_${sessionId}_${System.currentTimeMillis()}.md")

        return try {
            FileOutputStream(file).use { stream ->
                val writer = stream.bufferedWriter(Charsets.UTF_8)
                writer.write("# ${currentSession.title}\n\n")
                writer.write("- **Provider:** ${currentSession.provider}\n")
                writer.write("- **Model:** ${currentSession.modelName}\n")
                writer.write("- **Personality:** ${currentSession.personality}\n")
                writer.write("- **Date:** ${dateFormat.format(Date(currentSession.timestamp))}\n\n")
                writer.write("---\n\n")

                if (sessionMessages.isEmpty()) {
                    writer.write("_No messages in this conversation yet._\n")
                } else {
                    sessionMessages.forEach { msg ->
                        val sender = if (msg.role == "user") "User" else "Nova"
                        val time = timeFormat.format(Date(msg.timestamp))
                        writer.write("### $sender · $time\n\n")
                        writer.write("${msg.content}\n\n")
                        if (msg.mimeType != null) {
                            writer.write("> Attachment: `${msg.mimeType}`\n\n")
                        }
                    }
                }
                writer.flush()
            }
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun clearExportCache(): Int {
        val exportDir = File(getApplication<Application>().cacheDir, "exports")
        if (!exportDir.exists() || !exportDir.isDirectory) return 0
        var deletedCount = 0
        exportDir.listFiles()?.forEach { file ->
            if (file.isFile && file.delete()) {
                deletedCount++
            }
        }
        return deletedCount
    }

    // --- Device Information helper ---
    fun getDeviceInfo(): Map<String, String> {
        return mapOf(
            "Device Model" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "Android Version" to "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Supported ABIs" to Build.SUPPORTED_ABIS.joinToString(", "),
            "Hardware" to Build.HARDWARE,
            "Build Time" to Date(Build.TIME).toString()
        )
    }

    override fun onCleared() {
        super.onCleared()
        voiceHelper?.destroy()
    }
}
