package com.example

import com.example.util.LanguageDetector
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageDetectorTest {
    @Test fun detectsSupportedScripts() {
        assertEquals("en", LanguageDetector.detectLanguage("Hello Nova"))
        assertEquals("ta", LanguageDetector.detectLanguage("வணக்கம்"))
        assertEquals("hi", LanguageDetector.detectLanguage("नमस्ते"))
        assertEquals("ml", LanguageDetector.detectLanguage("നമസ്കാരം"))
        assertEquals("te", LanguageDetector.detectLanguage("నమస్కారం"))
    }

    @Test fun defaultsToEnglishForEmptyInput() {
        assertEquals("en", LanguageDetector.detectLanguage(""))
    }
}
