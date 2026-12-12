package com.example.video

import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class ApiErrorCategory(val label: String) {
    MISSING_CREDENTIALS("Missing Credentials"),
    INVALID_REQUEST("400 Invalid Request"),
    AUTH_OR_PERMISSION("401/403 Auth or Billing Error"),
    NOT_FOUND("404 Model/Endpoint Not Found"),
    RATE_LIMIT_OR_QUOTA("429 Rate Limit / Quota Exceeded"),
    SERVER_ERROR("500+ Provider Server Error"),
    NETWORK_TIMEOUT("Network Timeout"),
    NETWORK_ERROR("Network Error"),
    UNKNOWN("Provider Error"),
}

data class ClassifiedApiError(
    val category: ApiErrorCategory,
    val httpCode: Int?,
    val userMessage: String,
    val adminMessage: String,
)

object ApiErrorClassifier {

    fun missingCredentialsError(detail: String? = null): ClassifiedApiError =
        ClassifiedApiError(
            category = ApiErrorCategory.MISSING_CREDENTIALS,
            httpCode = null,
            userMessage = "Video generation credentials are not configured yet. Please contact the administrator.",
            adminMessage = detail ?: "GEMINI_API_KEY is missing or placeholder in AI Studio Secrets. Set a billing-enabled GEMINI_API_KEY.",
        )

    fun extractProviderMessage(rawBody: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ""
        val parsed = runCatching {
            val root = JsonCompat.parseObject(trimmed) ?: return@runCatching ""
            val errObj = JsonCompat.asMap(root["error"])
            when {
                errObj != null -> {
                    val status = JsonCompat.asString(errObj["status"])?.takeIf { it.isNotBlank() }
                    val msg = JsonCompat.asString(errObj["message"])?.takeIf { it.isNotBlank() }
                    listOfNotNull(status, msg).joinToString(": ")
                }
                root["error"] is String -> root["error"] as String
                root["message"] is String -> root["message"] as String
                else -> ""
            }
        }.getOrDefault("")
        return GeminiApiKeyProvider.redactSecret(parsed.ifBlank { trimmed.take(300) })
    }

    fun fromHttpResponse(httpCode: Int, rawBody: String, endpointHint: String = ""): ClassifiedApiError {
        val providerMsg = extractProviderMessage(rawBody)
        val suffix = if (providerMsg.isNotBlank()) " — $providerMsg" else ""
        val endpointPart = if (endpointHint.isNotBlank()) " [$endpointHint]" else ""
        val lower = providerMsg.lowercase()

        return when (httpCode) {
            400 -> ClassifiedApiError(
                category = ApiErrorCategory.INVALID_REQUEST,
                httpCode = 400,
                userMessage = "The video prompt or settings were rejected as an invalid request. Please revise your prompt or options and try again.",
                adminMessage = "HTTP 400 Invalid Request$endpointPart$suffix",
            )
            401, 403 -> {
                val billingHint = if ("billing" in lower || "tier" in lower || "paid" in lower || "permission" in lower) {
                    " Note: Video generation requires an enabled paid Gemini API billing tier."
                } else {
                    ""
                }
                ClassifiedApiError(
                    category = ApiErrorCategory.AUTH_OR_PERMISSION,
                    httpCode = httpCode,
                    userMessage = "Video provider authentication or billing permission failed (HTTP $httpCode). Please contact the administrator.",
                    adminMessage = "HTTP $httpCode Auth/Permission Error$endpointPart$suffix.$billingHint",
                )
            }
            404 -> ClassifiedApiError(
                category = ApiErrorCategory.NOT_FOUND,
                httpCode = 404,
                userMessage = "The selected video model or endpoint was not found (HTTP 404). Please contact the administrator.",
                adminMessage = "HTTP 404 Model or Endpoint Not Found$endpointPart$suffix",
            )
            429 -> ClassifiedApiError(
                category = ApiErrorCategory.RATE_LIMIT_OR_QUOTA,
                httpCode = 429,
                userMessage = "Video generation quota or rate limit was exceeded. Please wait a moment and try again, or contact the administrator.",
                adminMessage = "HTTP 429 Rate Limit / Quota Exceeded$endpointPart$suffix",
            )
            in 500..599 -> ClassifiedApiError(
                category = ApiErrorCategory.SERVER_ERROR,
                httpCode = httpCode,
                userMessage = "The AI video provider returned a server error (HTTP $httpCode). Please try again shortly.",
                adminMessage = "HTTP $httpCode Provider Server Error$endpointPart$suffix",
            )
            else -> ClassifiedApiError(
                category = ApiErrorCategory.UNKNOWN,
                httpCode = httpCode,
                userMessage = "Video generation failed with provider status HTTP $httpCode. Please try again or contact the administrator.",
                adminMessage = "HTTP $httpCode Provider Error$endpointPart$suffix",
            )
        }
    }

    fun fromException(throwable: Throwable, endpointHint: String = ""): ClassifiedApiError {
        val rawMsg = GeminiApiKeyProvider.redactSecret(throwable.localizedMessage ?: throwable::class.java.simpleName)
        val endpointPart = if (endpointHint.isNotBlank()) " [$endpointHint]" else ""
        return when (throwable) {
            is SocketTimeoutException, is InterruptedIOException -> ClassifiedApiError(
                category = ApiErrorCategory.NETWORK_TIMEOUT,
                httpCode = null,
                userMessage = "The request timed out while communicating with the video provider. Please check your connection and try again.",
                adminMessage = "Network timeout$endpointPart: $rawMsg",
            )
            is UnknownHostException, is IOException -> ClassifiedApiError(
                category = ApiErrorCategory.NETWORK_ERROR,
                httpCode = null,
                userMessage = "Unable to reach the video provider. Please check your internet connection and try again.",
                adminMessage = "Network I/O error$endpointPart: $rawMsg",
            )
            else -> ClassifiedApiError(
                category = ApiErrorCategory.UNKNOWN,
                httpCode = null,
                userMessage = "Video generation encountered an unexpected error. Please try again or contact the administrator.",
                adminMessage = "Unexpected error$endpointPart: $rawMsg",
            )
        }
    }
}
