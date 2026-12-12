package com.example.video

import com.example.BuildConfig

object GeminiApiKeyProvider {
    private val placeholderValues = setOf(
        "",
        "MY_GEMINI_API_KEY",
        "YOUR_API_KEY",
        "GEMINI_API_KEY",
        "null",
    )

    fun resolveApiKey(overrideForTest: String? = null): String? {
        val candidate = (overrideForTest ?: BuildConfig.GEMINI_API_KEY).trim()
        if (candidate in placeholderValues || candidate.startsWith("MY_")) return null
        return candidate
    }

    fun isConfigured(overrideForTest: String? = null): Boolean =
        resolveApiKey(overrideForTest) != null

    fun maskedKeyLabel(overrideForTest: String? = null): String {
        val key = resolveApiKey(overrideForTest) ?: return "Missing / Placeholder"
        return if (key.length > 8) {
            "${key.take(4)}••••${key.takeLast(4)}"
        } else {
            "Configured (masked)"
        }
    }

    fun redactSecret(text: String, key: String? = resolveApiKey()): String {
        var sanitized = text
        if (!key.isNullOrBlank()) {
            sanitized = sanitized.replace(key, "[REDACTED]")
        }
        sanitized = sanitized.replace(Regex("([?&]key=)[^&\\s]+"), "$1[REDACTED]")
        return sanitized
    }
}
