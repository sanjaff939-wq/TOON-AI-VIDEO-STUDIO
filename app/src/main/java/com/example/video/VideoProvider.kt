package com.example.video

import com.example.model.AspectRatioOption
import com.example.model.DurationOption
import com.example.model.GenerationType
import com.example.model.JobStatus
import com.example.model.VideoModelSpec
import com.example.model.VideoStyle
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class TextToVideoRequest(
    val modelId: String,
    val prompt: String,
    val negativePrompt: String,
    val style: VideoStyle,
    val aspectRatio: AspectRatioOption,
    val duration: DurationOption,
    val backendEndpointUrl: String?,
)

data class ImageToVideoRequest(
    val modelId: String,
    val imageBase64: String,
    val mimeType: String,
    val animationPrompt: String,
    val duration: DurationOption,
    val backendEndpointUrl: String?,
)

sealed interface ProviderSubmissionResult {
    data class Submitted(val providerJobId: String, val initialStatus: JobStatus = JobStatus.WAITING) : ProviderSubmissionResult
    data class NotConfigured(val message: String = "Model not configured. Please configure the API.") : ProviderSubmissionResult
    data class Error(val message: String) : ProviderSubmissionResult
}

sealed interface ProviderJobStatusResult {
    data class Status(
        val status: JobStatus,
        val videoUrl: String? = null,
        val errorMessage: String? = null,
    ) : ProviderJobStatusResult

    data class Error(val message: String) : ProviderJobStatusResult
}

sealed interface ProviderVideoResult {
    data class Ready(val videoUrl: String) : ProviderVideoResult
    data class Unavailable(val message: String) : ProviderVideoResult
}

interface VideoProvider {
    val providerName: String
    val models: List<VideoModelSpec>

    suspend fun generateTextToVideo(request: TextToVideoRequest): ProviderSubmissionResult
    suspend fun generateImageToVideo(request: ImageToVideoRequest): ProviderSubmissionResult
    suspend fun getGenerationStatus(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): ProviderJobStatusResult

    suspend fun getGeneratedVideo(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): ProviderVideoResult

    suspend fun cancelGeneration(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): Boolean
}

/**
 * Shared HTTP adapter for server-side video generation proxies.
 *
 * Secret provider API keys MUST NEVER be embedded in the Android APK.
 * Instead, an administrator configures a secure server-side proxy endpoint
 * (which holds provider API keys on the server) via Admin Settings.
 * When no valid HTTPS backend endpoint is configured, all generation requests
 * transparently report: "Model not configured. Please configure the API."
 */
abstract class ServerBackedVideoProvider : VideoProvider {
    protected val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun validateEndpoint(url: String?): String? {
        val trimmed = url?.trim().orEmpty()
        return if (trimmed.startsWith("https://")) trimmed.trimEnd('/') else null
    }

    override suspend fun generateTextToVideo(request: TextToVideoRequest): ProviderSubmissionResult {
        val baseUrl = validateEndpoint(request.backendEndpointUrl)
            ?: return ProviderSubmissionResult.NotConfigured()
        return runCatching {
            val payload = JSONObject().apply {
                put("provider", providerName)
                put("modelId", request.modelId)
                put("mode", "text_to_video")
                put("prompt", request.prompt)
                put("negativePrompt", request.negativePrompt)
                put("style", request.style.label)
                put("aspectRatio", request.aspectRatio.code)
                put("durationSeconds", request.duration.seconds)
            }
            val body = payload.toString().toRequestBody("application/json".toMediaType())
            val httpRequest = Request.Builder()
                .url("$baseUrl/v1/videos/generations")
                .post(body)
                .build()
            httpClient.newCall(httpRequest).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: "Provider HTTP ${response.code}"
                    return@runCatching ProviderSubmissionResult.Error(msg)
                }
                val json = JSONObject(raw)
                val jobId = json.optString("jobId")
                if (jobId.isBlank()) {
                    ProviderSubmissionResult.Error("Backend response missing jobId.")
                } else {
                    ProviderSubmissionResult.Submitted(jobId, JobStatus.WAITING)
                }
            }
        }.getOrElse { e ->
            ProviderSubmissionResult.Error(e.localizedMessage ?: "Failed to connect to video provider.")
        }
    }

    override suspend fun generateImageToVideo(request: ImageToVideoRequest): ProviderSubmissionResult {
        val baseUrl = validateEndpoint(request.backendEndpointUrl)
            ?: return ProviderSubmissionResult.NotConfigured()
        return runCatching {
            val payload = JSONObject().apply {
                put("provider", providerName)
                put("modelId", request.modelId)
                put("mode", "image_to_video")
                put("imageBase64", request.imageBase64)
                put("mimeType", request.mimeType)
                put("prompt", request.animationPrompt)
                put("durationSeconds", request.duration.seconds)
            }
            val body = payload.toString().toRequestBody("application/json".toMediaType())
            val httpRequest = Request.Builder()
                .url("$baseUrl/v1/videos/generations")
                .post(body)
                .build()
            httpClient.newCall(httpRequest).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: "Provider HTTP ${response.code}"
                    return@runCatching ProviderSubmissionResult.Error(msg)
                }
                val json = JSONObject(raw)
                val jobId = json.optString("jobId")
                if (jobId.isBlank()) {
                    ProviderSubmissionResult.Error("Backend response missing jobId.")
                } else {
                    ProviderSubmissionResult.Submitted(jobId, JobStatus.WAITING)
                }
            }
        }.getOrElse { e ->
            ProviderSubmissionResult.Error(e.localizedMessage ?: "Failed to connect to video provider.")
        }
    }

    override suspend fun getGenerationStatus(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): ProviderJobStatusResult {
        val baseUrl = validateEndpoint(backendEndpointUrl)
            ?: return ProviderJobStatusResult.Error("Model not configured. Please configure the API.")
        return runCatching {
            val httpRequest = Request.Builder()
                .url("$baseUrl/v1/videos/generations/$providerJobId")
                .get()
                .build()
            httpClient.newCall(httpRequest).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@runCatching ProviderJobStatusResult.Error("Status check failed (HTTP ${response.code}).")
                }
                val json = JSONObject(raw)
                val status = when (json.optString("status").lowercase()) {
                    "waiting", "queued" -> JobStatus.WAITING
                    "processing", "running" -> JobStatus.PROCESSING
                    "completed", "succeeded" -> JobStatus.COMPLETED
                    "cancelled" -> JobStatus.CANCELLED
                    else -> JobStatus.FAILED
                }
                val videoUrl = json.optString("videoUrl").takeIf { it.isNotBlank() }
                val err = json.optString("error").takeIf { it.isNotBlank() }
                ProviderJobStatusResult.Status(status, videoUrl, err)
            }
        }.getOrElse { e ->
            ProviderJobStatusResult.Error(e.localizedMessage ?: "Polling error.")
        }
    }

    override suspend fun getGeneratedVideo(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): ProviderVideoResult {
        return when (val status = getGenerationStatus(providerJobId, modelId, backendEndpointUrl)) {
            is ProviderJobStatusResult.Status -> {
                if (status.status == JobStatus.COMPLETED && !status.videoUrl.isNullOrBlank()) {
                    ProviderVideoResult.Ready(status.videoUrl)
                } else {
                    ProviderVideoResult.Unavailable(status.errorMessage ?: "Video is not ready yet.")
                }
            }
            is ProviderJobStatusResult.Error -> ProviderVideoResult.Unavailable(status.message)
        }
    }

    override suspend fun cancelGeneration(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): Boolean {
        val baseUrl = validateEndpoint(backendEndpointUrl) ?: return false
        return runCatching {
            val httpRequest = Request.Builder()
                .url("$baseUrl/v1/videos/generations/$providerJobId/cancel")
                .post("".toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(httpRequest).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }
}
