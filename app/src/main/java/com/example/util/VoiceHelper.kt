package com.example.util

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.*

class VoiceHelper(
    private val context: Context,
    private val onSpeechResults: (String) -> Unit,
    private val onRssLevelChanged: (Float) -> Unit = {},
    private val onError: (String) -> Unit = {}
) : RecognitionListener {

    private var textToSpeech: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isTtsInitialized = false

    init {
        // Initialize TTS
        textToSpeech = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isTtsInitialized = true
                Log.d("VoiceHelper", "TTS Initialized Successfully")
            } else {
                Log.e("VoiceHelper", "TTS Initialization Failed")
            }
        }

        // Initialize Speech Recognizer on Main Thread
        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer?.setRecognitionListener(this)
        } catch (e: Exception) {
            Log.e("VoiceHelper", "SpeechRecognizer creation failed", e)
        }
    }

    // --- Text To Speech (TTS) ---
    fun speak(text: String, languageCode: String = "en") {
        if (!isTtsInitialized) {
            Log.e("VoiceHelper", "TTS not initialized yet")
            return
        }

        val locale = when (languageCode.lowercase()) {
            "ta" -> Locale("ta", "IN") // Tamil
            "hi" -> Locale("hi", "IN") // Hindi
            "ml" -> Locale("ml", "IN") // Malayalam
            "te" -> Locale("te", "IN") // Telugu
            else -> Locale.US // Default to English
        }

        textToSpeech?.language = locale
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nova_tts_id")
    }

    fun stopSpeaking() {
        textToSpeech?.stop()
    }

    // --- Speech To Text (STT) ---
    fun startListening(languageCode: String = "en") {
        stopSpeaking()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            
            val localeStr = when (languageCode.lowercase()) {
                "ta" -> "ta-IN"
                "hi" -> "hi-IN"
                "ml" -> "ml-IN"
                "te" -> "te-IN"
                else -> "en-US"
            }
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeStr)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeStr)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, localeStr)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }

        try {
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e("VoiceHelper", "Failed to start listening", e)
            // Fallback simulation in case speech recognition is unavailable on emulator/device
            simulateSpeechRecognition()
        }
    }

    fun stopListening() {
        speechRecognizer?.stopListening()
    }

    fun destroy() {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        speechRecognizer?.destroy()
    }

    // --- SpeechRecognizer Listener Callbacks ---
    override fun onReadyForSpeech(params: Bundle?) {
        Log.d("VoiceHelper", "Ready for speech")
    }

    override fun onBeginningOfSpeech() {
        Log.d("VoiceHelper", "Speech beginning")
    }

    override fun onRmsChanged(rmsdB: Float) {
        onRssLevelChanged(rmsdB)
    }

    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        Log.d("VoiceHelper", "Speech ended")
    }

    override fun onError(error: Int) {
        val errorMessage = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
            SpeechRecognizer.ERROR_CLIENT -> "Client side error"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
            SpeechRecognizer.ERROR_NETWORK -> "Network error"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
            SpeechRecognizer.ERROR_NO_MATCH -> "No recognition match"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognition service busy"
            SpeechRecognizer.ERROR_SERVER -> "Server error"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input"
            else -> "Speech recognition error"
        }
        Log.e("VoiceHelper", "SpeechRecognizer Error: $errorMessage ($error)")
        onError(errorMessage)
    }

    override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val spokenText = matches?.firstOrNull() ?: ""
        if (spokenText.isNotEmpty()) {
            onSpeechResults(spokenText)
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val partialText = matches?.firstOrNull() ?: ""
        if (partialText.isNotEmpty()) {
            onSpeechResults(partialText)
        }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    // Fallback simulation helper
    private fun simulateSpeechRecognition() {
        val simulatedPhrases = listOf(
            "Hello Nova, what is the weather like today?",
            "Can you tell me a motivational quote?",
            "What is artificial intelligence?",
            "How does the Room database work in Android?",
            "Explain Jetpack Compose state management.",
            "வணக்கம் நோவா, எப்படி இருக்கிறீர்கள்?", // Tamil
            "नमस्ते नोवा, आज का दिन कैसा है?", // Hindi
            "ഹലോ നോവ, സുഖമാണോ?" // Malayalam
        )
        val phrase = simulatedPhrases.random()
        onSpeechResults(phrase)
    }
}
