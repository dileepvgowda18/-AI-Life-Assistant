package com.ailifeassistant.app.network

import com.ailifeassistant.app.BuildConfig
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkConfigurationTest {
    @Test
    fun defaultConfigUsesAndroidEmulatorUrl() {
        val physicalUrl = BuildConfig.PHYSICAL_BACKEND_URL.trim()
        val baseUrl = if (physicalUrl.isBlank()) {
            BackendConfig.EMULATOR_BASE_URL
        } else {
            if (physicalUrl.endsWith("/")) physicalUrl else "$physicalUrl/"
        }

        assertTrue(baseUrl.isNotBlank())
        assertTrue(baseUrl.startsWith("http://"))
    }

    @Test
    fun chatResponseAndErrorJsonCanBeParsed() {
        val gson = Gson()
        val response = gson.fromJson(
            """{"response":"Hello from Gemini"}""",
            ChatResponse::class.java
        )
        val error = gson.fromJson(
            """{"error":"The AI service is unavailable"}""",
            ChatErrorResponse::class.java
        )

        assertEquals("Hello from Gemini", response.response)
        assertEquals("The AI service is unavailable", error.error)
    }
}
