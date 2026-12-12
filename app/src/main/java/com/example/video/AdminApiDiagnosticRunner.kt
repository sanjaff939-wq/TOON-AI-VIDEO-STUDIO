package com.example.video

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

data class ApiDiagnosticCheck(
    val stepName: String,
    val passed: Boolean,
    val httpCode: Int?,
    val endpoint: String,
    val detail: String,
)

data class ApiDiagnosticReport(
    val checks: List<ApiDiagnosticCheck>,
    val overallPassed: Boolean,
    val summary: String,
    val maskedKeyStatus: String,
    val testedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Admin-only real HTTP diagnostic runner covering:
 * - API key presence & validity (without exposing the key)
 * - Provider reachability & Authentication
 * - Model availability (`gemini-omni-1.2-flash`)
 * - Billing / Quota / Invalid Request / Rate Limit checks
 * - Live Video Generation Request -> Operation Status Polling -> Video Retrieval
 */
class AdminApiDiagnosticRunner(
    private val cacheDir: File,
    private val baseUrl: String = GeminiOmniVideoProvider.DEFAULT_BASE_URL,
    private val apiKeyOverride: String? = null,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun runDiagnostics(includeLiveVideoGeneration: Boolean): ApiDiagnosticReport =
        withContext(Dispatchers.IO) {
            val checks = mutableListOf<ApiDiagnosticCheck>()
            val apiKey = GeminiApiKeyProvider.resolveApiKey(apiKeyOverride)
            val masked = GeminiApiKeyProvider.maskedKeyLabel(apiKeyOverride)

            // 1. API Key Configuration Check
            if (apiKey == null) {
                checks += ApiDiagnosticCheck(
                    stepName = "1. API Key Configuration",
                    passed = false,
                    httpCode = null,
                    endpoint = "BuildConfig.GEMINI_API_KEY",
                    detail = "GEMINI_API_KEY is missing or set to placeholder. Add a paid-tier GEMINI_API_KEY in AI Studio Secrets and rebuild.",
                )
                return@withContext ApiDiagnosticReport(
                    checks = checks,
                    overallPassed = false,
                    summary = "Blocked: GEMINI_API_KEY is missing or placeholder.",
                    maskedKeyStatus = masked,
                )
            }
            checks += ApiDiagnosticCheck(
                stepName = "1. API Key Configuration",
                passed = true,
                httpCode = null,
                endpoint = "BuildConfig.GEMINI_API_KEY",
                detail = "Key present ($masked).",
            )

            // 2. Provider Availability, Authentication & Key Validity
            val modelsEndpoint = "${baseUrl.trimEnd('/')}/models"
            val authPassed = runCatching {
                val req = Request.Builder()
                    .url(modelsEndpoint)
                    .addHeader("x-goog-api-key", apiKey)
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    if (res.isSuccessful) {
                        checks += ApiDiagnosticCheck(
                            stepName = "2. Provider Auth & Key Validity",
                            passed = true,
                            httpCode = res.code,
                            endpoint = modelsEndpoint,
                            detail = "HTTP ${res.code} OK — Google Gemini API reachable and API key accepted.",
                        )
                        true
                    } else {
                        val classified = ApiErrorClassifier.fromHttpResponse(res.code, raw, modelsEndpoint)
                        checks += ApiDiagnosticCheck(
                            stepName = "2. Provider Auth & Key Validity",
                            passed = false,
                            httpCode = res.code,
                            endpoint = modelsEndpoint,
                            detail = classified.adminMessage,
                        )
                        false
                    }
                }
            }.getOrElse { e ->
                val classified = ApiErrorClassifier.fromException(e, modelsEndpoint)
                checks += ApiDiagnosticCheck(
                    stepName = "2. Provider Auth & Key Validity",
                    passed = false,
                    httpCode = null,
                    endpoint = modelsEndpoint,
                    detail = classified.adminMessage,
                )
                false
            }
            if (!authPassed) {
                return@withContext ApiDiagnosticReport(
                    checks = checks,
                    overallPassed = false,
                    summary = "Failed at Provider Auth / Key Validity check.",
                    maskedKeyStatus = masked,
                )
            }

            // 3. Model Availability (`gemini-omni-1.2-flash`)
            val modelEndpoint = "${baseUrl.trimEnd('/')}/models/${GeminiOmniVideoProvider.MODEL_ID}"
            val modelPassed = runCatching {
                val req = Request.Builder()
                    .url(modelEndpoint)
                    .addHeader("x-goog-api-key", apiKey)
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    if (res.isSuccessful) {
                        val displayName = JsonCompat.asString(JsonCompat.parseObject(raw)?.get("displayName")).orEmpty()
                        checks += ApiDiagnosticCheck(
                            stepName = "3. Model Availability (${GeminiOmniVideoProvider.MODEL_ID})",
                            passed = true,
                            httpCode = res.code,
                            endpoint = modelEndpoint,
                            detail = "HTTP ${res.code} OK — Model active${if (displayName.isNotBlank()) " ($displayName)" else ""}.",
                        )
                        true
                    } else {
                        val classified = ApiErrorClassifier.fromHttpResponse(res.code, raw, modelEndpoint)
                        checks += ApiDiagnosticCheck(
                            stepName = "3. Model Availability (${GeminiOmniVideoProvider.MODEL_ID})",
                            passed = false,
                            httpCode = res.code,
                            endpoint = modelEndpoint,
                            detail = classified.adminMessage,
                        )
                        false
                    }
                }
            }.getOrElse { e ->
                val classified = ApiErrorClassifier.fromException(e, modelEndpoint)
                checks += ApiDiagnosticCheck(
                    stepName = "3. Model Availability (${GeminiOmniVideoProvider.MODEL_ID})",
                    passed = false,
                    httpCode = null,
                    endpoint = modelEndpoint,
                    detail = classified.adminMessage,
                )
                false
            }

            if (!includeLiveVideoGeneration || !modelPassed) {
                return@withContext ApiDiagnosticReport(
                    checks = checks,
                    overallPassed = modelPassed,
                    summary = if (modelPassed) {
                        "Auth & model availability verified (no video quota spent)."
                    } else {
                        "Model check failed — inspect HTTP status above."
                    },
                    maskedKeyStatus = masked,
                )
            }

            // 4. Billing/Quota & Live Video Generation Request (`POST /v1beta/interactions`)
            val interactionsEndpoint = "${baseUrl.trimEnd('/')}/interactions"
            var interactionId: String? = null
            var immediateStatus = ""
            var immediateRaw = ""
            val submitPassed = runCatching {
                val payload = JsonCompat.toJson(
                    mapOf(
                        "model" to GeminiOmniVideoProvider.MODEL_ID,
                        "input" to "A glowing cyan sphere gently rotating in dark studio space.",
                        "background" to true,
                        "response_format" to mapOf(
                            "type" to "video",
                            "delivery" to "uri",
                            "aspect_ratio" to "16:9",
                            "resolution" to "360p",
                            "duration" to "3s",
                        ),
                    )
                )
                val req = Request.Builder()
                    .url(interactionsEndpoint)
                    .addHeader("x-goog-api-key", apiKey)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    immediateRaw = raw
                    if (res.isSuccessful) {
                        val json = JsonCompat.parseObject(raw).orEmpty()
                        interactionId = JsonCompat.asString(json["id"])?.takeIf { it.isNotBlank() }
                            ?: JsonCompat.asString(json["name"])?.takeIf { it.isNotBlank() }
                        immediateStatus = JsonCompat.asString(json["status"]).orEmpty()
                        checks += ApiDiagnosticCheck(
                            stepName = "4. Video Request & Billing Check",
                            passed = !interactionId.isNullOrBlank(),
                            httpCode = res.code,
                            endpoint = interactionsEndpoint,
                            detail = "HTTP ${res.code} OK — Interaction ID: $interactionId (status=$immediateStatus).",
                        )
                        !interactionId.isNullOrBlank()
                    } else {
                        val classified = ApiErrorClassifier.fromHttpResponse(res.code, raw, interactionsEndpoint)
                        checks += ApiDiagnosticCheck(
                            stepName = "4. Video Request & Billing Check",
                            passed = false,
                            httpCode = res.code,
                            endpoint = interactionsEndpoint,
                            detail = classified.adminMessage,
                        )
                        false
                    }
                }
            }.getOrElse { e ->
                val classified = ApiErrorClassifier.fromException(e, interactionsEndpoint)
                checks += ApiDiagnosticCheck(
                    stepName = "4. Video Request & Billing Check",
                    passed = false,
                    httpCode = null,
                    endpoint = interactionsEndpoint,
                    detail = classified.adminMessage,
                )
                false
            }

            if (!submitPassed || interactionId.isNullOrBlank()) {
                return@withContext ApiDiagnosticReport(
                    checks = checks,
                    overallPassed = false,
                    summary = "Video generation request rejected — check billing tier, quota, or endpoint status.",
                    maskedKeyStatus = masked,
                )
            }

            // 5. Status Polling (`GET /v1beta/interactions/{id}`)
            val pollEndpoint = "${baseUrl.trimEnd('/')}/interactions/${interactionId!!.removePrefix("interactions/")}"
            var latestJson = JsonCompat.parseObject(immediateRaw).orEmpty()
            var currentStatus = immediateStatus.lowercase()
            var pollHttpCode: Int? = null
            var pollError: String? = null
            var round = 0
            while (round < 20 && currentStatus !in setOf("completed", "succeeded", "done", "failed", "cancelled", "canceled")) {
                delay(3000L)
                round++
                runCatching {
                    val req = Request.Builder()
                        .url(pollEndpoint)
                        .addHeader("x-goog-api-key", apiKey)
                        .get()
                        .build()
                    client.newCall(req).execute().use { res ->
                        pollHttpCode = res.code
                        val raw = res.body?.string().orEmpty()
                        if (!res.isSuccessful) {
                            pollError = ApiErrorClassifier.fromHttpResponse(res.code, raw, pollEndpoint).adminMessage
                            currentStatus = "failed"
                        } else {
                            latestJson = JsonCompat.parseObject(raw).orEmpty()
                            currentStatus = JsonCompat.asString(latestJson["status"])?.lowercase().orEmpty()
                        }
                    }
                }.onFailure { e ->
                    pollError = ApiErrorClassifier.fromException(e, pollEndpoint).adminMessage
                    currentStatus = "failed"
                }
            }

            val pollPassed = currentStatus in setOf("completed", "succeeded", "done") && pollError == null
            checks += ApiDiagnosticCheck(
                stepName = "5. Generation Status Polling",
                passed = pollPassed,
                httpCode = pollHttpCode ?: 200,
                endpoint = pollEndpoint,
                detail = pollError ?: "Status='$currentStatus' after $round poll round(s).",
            )

            if (!pollPassed) {
                return@withContext ApiDiagnosticReport(
                    checks = checks,
                    overallPassed = false,
                    summary = "Generation status did not complete successfully (status=$currentStatus).",
                    maskedKeyStatus = masked,
                )
            }

            // 6. Video Retrieval Verification
            val provider = GeminiOmniVideoProvider(
                videoStorageDir = File(cacheDir, "diag_videos"),
                baseUrl = baseUrl,
                apiKeyOverride = apiKey,
            )
            val artifact = provider.extractVideoArtifact(latestJson)
            if (artifact == null) {
                checks += ApiDiagnosticCheck(
                    stepName = "6. MP4 Video Retrieval",
                    passed = false,
                    httpCode = 200,
                    endpoint = pollEndpoint,
                    detail = "Completed payload lacked video URI or base64 data.",
                )
                return@withContext ApiDiagnosticReport(
                    checks = checks,
                    overallPassed = false,
                    summary = "Video retrieval failed: missing media payload.",
                    maskedKeyStatus = masked,
                )
            }

            val retrievalResult = provider.getGenerationStatus(interactionId!!, GeminiOmniVideoProvider.MODEL_ID, null)
            when (retrievalResult) {
                is ProviderJobStatusResult.Status -> {
                    val file = retrievalResult.localFilePath?.let { File(it) }
                    val valid = file != null && file.exists() && file.length() > 0L
                    checks += ApiDiagnosticCheck(
                        stepName = "6. MP4 Video Retrieval",
                        passed = valid,
                        httpCode = 200,
                        endpoint = GeminiApiKeyProvider.redactSecret(artifact.uri ?: "inline_base64", apiKey),
                        detail = if (valid) {
                            "Downloaded valid MP4 (${file!!.length() / 1024} KB)."
                        } else {
                            "Downloaded file was empty or missing."
                        },
                    )
                    ApiDiagnosticReport(
                        checks = checks,
                        overallPassed = valid,
                        summary = if (valid) "All 6 checks passed! Real MP4 generated & retrieved." else "Video retrieval failed.",
                        maskedKeyStatus = masked,
                    )
                }
                is ProviderJobStatusResult.Error -> {
                    checks += ApiDiagnosticCheck(
                        stepName = "6. MP4 Video Retrieval",
                        passed = false,
                        httpCode = retrievalResult.classifiedError?.httpCode,
                        endpoint = GeminiApiKeyProvider.redactSecret(artifact.uri ?: pollEndpoint, apiKey),
                        detail = retrievalResult.message,
                    )
                    ApiDiagnosticReport(
                        checks = checks,
                        overallPassed = false,
                        summary = "Video download failed: ${retrievalResult.message}",
                        maskedKeyStatus = masked,
                    )
                }
            }
        }
}
