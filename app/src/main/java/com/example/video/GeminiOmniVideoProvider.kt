package com.example.video

import com.example.model.AspectRatioOption
import com.example.model.DurationOption
import com.example.model.GenerationType
import com.example.model.JobStatus
import com.example.model.VideoModelSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Direct integration with Google AI Gemini Interactions API for `gemini-omni-1.2-flash`.
 *
 * Official Gemini API Video Model (2026):
 * - Endpoint: POST https://generativelanguage.googleapis.com/v1beta/interactions
 * - Polling:  GET  https://generativelanguage.googleapis.com/v1beta/interactions/{id}
 * - Auth:     x-goog-api-key header (configured via BuildConfig.GEMINI_API_KEY from AI Studio Secrets)
 * - Billing:  Requires a paid Gemini API billing tier (Free Tier does not allow video generation).
 *
 * Legacy models `veo-2.0-generate-001`, `veo-3.0-generate-001` (retired Jun 2026) and
 * `veo-3.1-generate-preview` (shut down Oct 2026) are not used here.
 */
class GeminiOmniVideoProvider(
    private val videoStorageDir: File,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val apiKeyOverride: String? = null,
    private val customHttpClient: OkHttpClient? = null,
) : VideoProvider {

    companion object {
        const val MODEL_ID = "gemini-omni-1.2-flash"
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    }

    private val httpClient: OkHttpClient = customHttpClient ?: OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    override val providerName: String = "Google Gemini AI"

    override val models: List<VideoModelSpec> = listOf(
        VideoModelSpec(
            modelId = MODEL_ID,
            providerName = providerName,
            modelName = "Gemini Omni 1.2 Flash",
            description = "Official Google AI video + native synchronized audio model via the Gemini Interactions API (3–15s clips, stitched for 30s/60s).",
            supportedModes = setOf(
                GenerationType.TEXT_TO_VIDEO,
                GenerationType.IMAGE_TO_VIDEO,
                GenerationType.STORY_TO_VIDEO,
            ),
            supportedAspectRatios = listOf(
                AspectRatioOption.LANDSCAPE_16_9,
                AspectRatioOption.PORTRAIT_9_16,
            ),
            supportedDurations = listOf(
                DurationOption.SEC_5,
                DurationOption.SEC_10,
                DurationOption.SEC_15,
                DurationOption.SEC_30,
                DurationOption.SEC_60,
            ),
            supportsNegativePrompt = false,
            docsNote = "Uses official Gemini Interactions API ($MODEL_ID). Requires a paid-tier GEMINI_API_KEY in AI Studio Secrets (or optional HTTPS proxy).",
            maxSingleClipSeconds = 15,
        )
    )

    private fun resolveBaseUrl(overrideEndpoint: String?): String {
        val clean = overrideEndpoint?.trim().orEmpty()
        return if (clean.startsWith("https://")) clean.trimEnd('/') else baseUrl.trimEnd('/')
    }

    private fun resolveApiKeyOrNull(): String? =
        GeminiApiKeyProvider.resolveApiKey(apiKeyOverride)

    override suspend fun generateTextToVideo(request: TextToVideoRequest): ProviderSubmissionResult {
        val customProxy = request.backendEndpointUrl?.trim()?.takeIf { it.startsWith("https://") }
        val apiKey = resolveApiKeyOrNull()
        if (customProxy == null && apiKey == null) {
            val classified = ApiErrorClassifier.missingCredentialsError()
            return ProviderSubmissionResult.NotConfigured(classified.adminMessage, classified)
        }

        val targetBase = resolveBaseUrl(customProxy)
        val endpoint = "$targetBase/interactions"
        val clipSeconds = request.duration.seconds.coerceIn(3, 15)
        val aspect = if (request.aspectRatio == AspectRatioOption.PORTRAIT_9_16) "9:16" else "16:9"

        return runCatching {
            val payload = mapOf(
                "model" to MODEL_ID,
                "input" to "${request.prompt}\nVisual style: ${request.style.label}. Generate crisp video with synchronized native audio.",
                "background" to true,
                "response_format" to mapOf(
                    "type" to "video",
                    "delivery" to "uri",
                    "aspect_ratio" to aspect,
                    "resolution" to "720p",
                    "duration" to "${clipSeconds}s",
                ),
            )
            executeInteractionSubmission(endpoint, JsonCompat.toJson(payload), apiKey)
        }.getOrElse { e ->
            val classified = ApiErrorClassifier.fromException(e, endpoint)
            ProviderSubmissionResult.Error(classified.adminMessage, classified)
        }
    }

    override suspend fun generateImageToVideo(request: ImageToVideoRequest): ProviderSubmissionResult {
        val customProxy = request.backendEndpointUrl?.trim()?.takeIf { it.startsWith("https://") }
        val apiKey = resolveApiKeyOrNull()
        if (customProxy == null && apiKey == null) {
            val classified = ApiErrorClassifier.missingCredentialsError()
            return ProviderSubmissionResult.NotConfigured(classified.adminMessage, classified)
        }

        val targetBase = resolveBaseUrl(customProxy)
        val endpoint = "$targetBase/interactions"
        val clipSeconds = request.duration.seconds.coerceIn(3, 15)

        return runCatching {
            val payload = mapOf(
                "model" to MODEL_ID,
                "input" to listOf(
                    mapOf("type" to "text", "text" to request.animationPrompt),
                    mapOf("type" to "image", "data" to request.imageBase64, "mime_type" to request.mimeType),
                ),
                "background" to true,
                "response_format" to mapOf(
                    "type" to "video",
                    "delivery" to "uri",
                    "aspect_ratio" to "16:9",
                    "resolution" to "720p",
                    "duration" to "${clipSeconds}s",
                ),
            )
            executeInteractionSubmission(endpoint, JsonCompat.toJson(payload), apiKey)
        }.getOrElse { e ->
            val classified = ApiErrorClassifier.fromException(e, endpoint)
            ProviderSubmissionResult.Error(classified.adminMessage, classified)
        }
    }

    private fun executeInteractionSubmission(
        endpoint: String,
        payloadJson: String,
        apiKey: String?,
    ): ProviderSubmissionResult {
        val builder = Request.Builder()
            .url(endpoint)
            .post(payloadJson.toRequestBody("application/json".toMediaType()))
        if (!apiKey.isNullOrBlank()) {
            builder.addHeader("x-goog-api-key", apiKey)
        }

        httpClient.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val classified = ApiErrorClassifier.fromHttpResponse(response.code, raw, endpoint)
                return ProviderSubmissionResult.Error(classified.adminMessage, classified)
            }

            val json = JsonCompat.parseObject(raw)
                ?: return ProviderSubmissionResult.Error("Gemini Interactions API returned invalid JSON.")
            val id = JsonCompat.asString(json["id"])?.takeIf { it.isNotBlank() }
                ?: JsonCompat.asString(json["name"])?.takeIf { it.isNotBlank() }
                ?: return ProviderSubmissionResult.Error("Gemini Interactions API response missing interaction id.")

            val parsedStatus = parseInteractionStatus(json)
            if (parsedStatus == JobStatus.COMPLETED) {
                val extracted = extractVideoArtifact(json)
                if (extracted != null) {
                    val localFile = saveVideoArtifactToFile(id, extracted, apiKey)
                    if (localFile != null) {
                        return ProviderSubmissionResult.Submitted(
                            providerJobId = id,
                            initialStatus = JobStatus.COMPLETED,
                            immediateVideoUrl = extracted.uri,
                            immediateLocalFilePath = localFile.absolutePath,
                        )
                    }
                }
            }
            return ProviderSubmissionResult.Submitted(
                providerJobId = id,
                initialStatus = parsedStatus,
            )
        }
    }

    override suspend fun getGenerationStatus(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): ProviderJobStatusResult {
        val customProxy = backendEndpointUrl?.trim()?.takeIf { it.startsWith("https://") }
        val apiKey = resolveApiKeyOrNull()
        if (customProxy == null && apiKey == null) {
            val classified = ApiErrorClassifier.missingCredentialsError()
            return ProviderJobStatusResult.Error(classified.adminMessage, classified)
        }

        val targetBase = resolveBaseUrl(customProxy)
        val cleanId = providerJobId.removePrefix("interactions/")
        val endpoint = "$targetBase/interactions/$cleanId"

        return runCatching {
            val builder = Request.Builder().url(endpoint).get()
            if (!apiKey.isNullOrBlank()) {
                builder.addHeader("x-goog-api-key", apiKey)
            }
            httpClient.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val classified = ApiErrorClassifier.fromHttpResponse(response.code, raw, endpoint)
                    return@runCatching ProviderJobStatusResult.Error(classified.adminMessage, classified)
                }

                val json = JsonCompat.parseObject(raw)
                    ?: return@runCatching ProviderJobStatusResult.Error("Invalid JSON while polling interaction status.")
                val status = parseInteractionStatus(json)
                if (status == JobStatus.FAILED) {
                    val errMsg = ApiErrorClassifier.extractProviderMessage(raw).ifBlank {
                        JsonCompat.asString(json["error"]) ?: "Video generation failed on provider."
                    }
                    return@runCatching ProviderJobStatusResult.Status(
                        status = JobStatus.FAILED,
                        errorMessage = errMsg,
                    )
                }

                if (status != JobStatus.COMPLETED) {
                    return@runCatching ProviderJobStatusResult.Status(status = status)
                }

                val artifact = extractVideoArtifact(json)
                    ?: return@runCatching ProviderJobStatusResult.Error(
                        "Interaction completed without a downloadable video URI or inline MP4 payload."
                    )

                val savedFile = saveVideoArtifactToFile(cleanId, artifact, apiKey)
                    ?: return@runCatching ProviderJobStatusResult.Error(
                        "Failed to download or save the generated MP4 video file."
                    )

                ProviderJobStatusResult.Status(
                    status = JobStatus.COMPLETED,
                    videoUrl = artifact.uri ?: savedFile.toURI().toString(),
                    localFilePath = savedFile.absolutePath,
                )
            }
        }.getOrElse { e ->
            val classified = ApiErrorClassifier.fromException(e, endpoint)
            ProviderJobStatusResult.Error(classified.adminMessage, classified)
        }
    }

    override suspend fun getGeneratedVideo(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): ProviderVideoResult {
        return when (val res = getGenerationStatus(providerJobId, modelId, backendEndpointUrl)) {
            is ProviderJobStatusResult.Status -> {
                if (res.status == JobStatus.COMPLETED && !res.localFilePath.isNullOrBlank()) {
                    ProviderVideoResult.Ready(
                        videoUrl = res.videoUrl ?: res.localFilePath,
                        localFilePath = res.localFilePath,
                    )
                } else {
                    ProviderVideoResult.Unavailable(res.errorMessage ?: "Video is still processing.")
                }
            }
            is ProviderJobStatusResult.Error -> ProviderVideoResult.Unavailable(res.message)
        }
    }

    override suspend fun cancelGeneration(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): Boolean {
        val customProxy = backendEndpointUrl?.trim()?.takeIf { it.startsWith("https://") }
        val apiKey = resolveApiKeyOrNull()
        if (customProxy == null && apiKey == null) return false
        val targetBase = resolveBaseUrl(customProxy)
        val cleanId = providerJobId.removePrefix("interactions/")
        return runCatching {
            val builder = Request.Builder()
                .url("$targetBase/interactions/$cleanId/cancel")
                .post("".toRequestBody("application/json".toMediaType()))
            if (!apiKey.isNullOrBlank()) {
                builder.addHeader("x-goog-api-key", apiKey)
            }
            httpClient.newCall(builder.build()).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    private fun parseInteractionStatus(json: Map<String, Any?>): JobStatus {
        val rawStatus = JsonCompat.asString(json["status"])?.lowercase().orEmpty()
        return when (rawStatus) {
            "completed", "succeeded", "done" -> JobStatus.COMPLETED
            "in_progress", "processing", "running", "requires_action" -> JobStatus.PROCESSING
            "pending", "queued", "waiting" -> JobStatus.WAITING
            "cancelled", "canceled" -> JobStatus.CANCELLED
            "failed", "error" -> JobStatus.FAILED
            else -> if (JsonCompat.asBoolean(json["done"])) JobStatus.COMPLETED else JobStatus.PROCESSING
        }
    }

    internal data class ExtractedVideoArtifact(
        val uri: String?,
        val base64Data: String?,
    )

    internal fun extractVideoArtifact(json: Map<String, Any?>): ExtractedVideoArtifact? {
        // 1. Check `steps` (standard REST Interactions API structure: steps -> model_output -> content)
        val steps = JsonCompat.asList(json["steps"])
        if (steps != null) {
            for (stepAny in steps.asReversed()) {
                val step = JsonCompat.asMap(stepAny) ?: continue
                val content = JsonCompat.asList(step["content"]) ?: continue
                for (itemAny in content) {
                    val item = JsonCompat.asMap(itemAny) ?: continue
                    val type = JsonCompat.asString(item["type"])?.lowercase().orEmpty()
                    val mime = JsonCompat.asString(item["mime_type"])?.lowercase().orEmpty()
                    if (type == "video" || mime.startsWith("video/")) {
                        val uri = JsonCompat.asString(item["uri"])?.takeIf { it.isNotBlank() }
                        val data = JsonCompat.asString(item["data"])?.takeIf { it.isNotBlank() }
                        if (uri != null || data != null) return ExtractedVideoArtifact(uri, data)
                    }
                }
            }
        }

        // 2. Check `outputs` array
        val outputs = JsonCompat.asList(json["outputs"])
        if (outputs != null) {
            for (itemAny in outputs.asReversed()) {
                val item = JsonCompat.asMap(itemAny) ?: continue
                val type = JsonCompat.asString(item["type"])?.lowercase().orEmpty()
                val mime = JsonCompat.asString(item["mime_type"])?.lowercase().orEmpty()
                if (type == "video" || mime.startsWith("video/")) {
                    val uri = JsonCompat.asString(item["uri"])?.takeIf { it.isNotBlank() }
                    val data = JsonCompat.asString(item["data"])?.takeIf { it.isNotBlank() }
                    if (uri != null || data != null) return ExtractedVideoArtifact(uri, data)
                }
            }
        }

        // 3. Check `output_video` object
        JsonCompat.asMap(json["output_video"])?.let { out ->
            val uri = JsonCompat.asString(out["uri"])?.takeIf { it.isNotBlank() }
            val data = JsonCompat.asString(out["data"])?.takeIf { it.isNotBlank() }
            if (uri != null || data != null) return ExtractedVideoArtifact(uri, data)
        }

        return null
    }

    private fun saveVideoArtifactToFile(
        jobId: String,
        artifact: ExtractedVideoArtifact,
        apiKey: String?,
    ): File? {
        if (!videoStorageDir.exists()) {
            videoStorageDir.mkdirs()
        }
        val safeName = jobId.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "video" }
        val outFile = File(videoStorageDir, "$safeName.mp4")

        if (!artifact.base64Data.isNullOrBlank()) {
            val bytes = artifact.base64Data.decodeBase64()?.toByteArray() ?: return null
            if (bytes.isEmpty()) return null
            outFile.writeBytes(bytes)
            return outFile
        }

        val uri = artifact.uri ?: return null
        val downloadUri = if (uri.contains("files/") && !uri.contains("alt=media")) {
            if (uri.contains("?")) "$uri&alt=media" else "$uri:download?alt=media"
        } else {
            uri
        }

        val reqBuilder = Request.Builder().url(downloadUri).get()
        if (!apiKey.isNullOrBlank() && downloadUri.contains("generativelanguage.googleapis.com")) {
            reqBuilder.addHeader("x-goog-api-key", apiKey)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { res ->
            if (!res.isSuccessful) return null
            val body = res.body ?: return null
            outFile.outputStream().use { fos ->
                body.byteStream().copyTo(fos)
            }
            return if (outFile.exists() && outFile.length() > 0L) outFile else null
        }
    }
}
