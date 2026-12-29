package com.example.data.repository

import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiHttpErrorTest {
    @Test fun safeMessagesDistinguishAuthQuotaAndServiceErrors() {
        assertTrue(openAiHttpError(401).contains("authorization"))
        assertTrue(openAiHttpError(403).contains("authorization"))
        assertTrue(openAiHttpError(429).contains("quota"))
        assertTrue(openAiHttpError(503).contains("unavailable"))
        assertTrue(openAiHttpError(400).contains("HTTP 400"))
    }
}
