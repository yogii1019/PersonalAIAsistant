package com.example.util

object LanguageDetector {
    fun detectLanguage(text: String): String {
        for (char in text) {
            val code = char.code
            when {
                // Tamil range: 0B80 - 0BFF
                code in 0x0B80..0x0BFF -> return "ta"
                // Devanagari (Hindi) range: 0900 - 097F
                code in 0x0900..0x097F -> return "hi"
                // Malayalam range: 0D00 - 0D7F
                code in 0x0D00..0x0D7F -> return "ml"
                // Telugu range: 0C00 - 0C7F
                code in 0x0C00..0x0C7F -> return "te"
            }
        }
        return "en" // Default to English
    }

    fun getLanguageName(code: String): String {
        return when (code.lowercase()) {
            "ta" -> "Tamil (தமிழ்)"
            "hi" -> "Hindi (हिन्दी)"
            "ml" -> "Malayalam (മലയാളം)"
            "te" -> "Telugu (తెలుగు)"
            else -> "English"
        }
    }
}
