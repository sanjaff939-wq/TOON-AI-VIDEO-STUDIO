package com.example.video

import com.example.model.AspectRatioOption
import com.example.model.DurationOption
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
    data class Submitted(
        val providerJobId: String,
        val initialStatus: JobStatus = JobStatus.WAITING,
        val immediateVideoUrl: String? = null,
        val immediateLocalFilePath: String? = null,
    ) : ProviderSubmissionResult

    data class NotConfigured(
        val message: String = "Model not configured. Please configure the API.",
        val classifiedError: ClassifiedApiError = ApiErrorClassifier.missingCredentialsError(message),
    ) : ProviderSubmissionResult

    data class Error(
        val message: String,
        val classifiedError: ClassifiedApiError? = null,
    ) : ProviderSubmissionResult
}

sealed interface ProviderJobStatusResult {
    data class Status(
        val status: JobStatus,
        val videoUrl: String? = null,
        val localFilePath: String? = null,
        val errorMessage: String? = null,
        val classifiedError: ClassifiedApiError? = null,
    ) : ProviderJobStatusResult

    data class Error(
        val message: String,
        val classifiedError: ClassifiedApiError? = null,
    ) : ProviderJobStatusResult
}

sealed interface ProviderVideoResult {
    data class Ready(val videoUrl: String, val localFilePath: String? = null) : ProviderVideoResult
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
 * Shared HTTP adapter for server-side video generation proxies (e.g. Vertex AI Veo 3.1 GA, Kling, Runway, Luma).
 */
abstract class ServerBackedVideoProvider : VideoProvider {
    protected val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun validateEndpoint(url: String?): String? {
        val trimmed = url?.trim().orEmpty()
        return if (trimmed.startsWith("https://")) trimmed.trimEnd('/') else null
    }

    override suspend fun generateTextToVideo(request: TextToVideoRequest): ProviderSubmissionResult {
        val baseUrl = validateEndpoint(request.backendEndpointUrl)
            ?: return ProviderSubmissionResult.NotConfigured(
                message = "${request.modelId} requires an HTTPS server proxy URL in Admin Settings."
            )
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
            val endpoint = "$baseUrl/v1/videos/generations"
            val httpRequest = Request.Builder()
                .url(endpoint)
                .post(body)
                .build()
            httpClient.newCall(httpRequest).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val classified = ApiErrorClassifier.fromHttpResponse(response.code, raw, endpoint)
                    return@runCatching ProviderSubmissionResult.Error(classified.adminMessage, classified)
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
            val classified = ApiErrorClassifier.fromException(e, "$baseUrl/v1/videos/generations")
            ProviderSubmissionResult.Error(classified.adminMessage, classified)
        }
    }

    override suspend fun generateImageToVideo(request: ImageToVideoRequest): ProviderSubmissionResult {
        val baseUrl = validateEndpoint(request.backendEndpointUrl)
            ?: return ProviderSubmissionResult.NotConfigured(
                message = "${request.modelId} requires an HTTPS server proxy URL in Admin Settings."
            )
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
            val endpoint = "$baseUrl/v1/videos/generations"
            val httpRequest = Request.Builder()
                .url(endpoint)
                .post(body)
                .build()
            httpClient.newCall(httpRequest).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val classified = ApiErrorClassifier.fromHttpResponse(response.code, raw, endpoint)
                    return@runCatching ProviderSubmissionResult.Error(classified.adminMessage, classified)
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
            val classified = ApiErrorClassifier.fromException(e, "$baseUrl/v1/videos/generations")
            ProviderSubmissionResult.Error(classified.adminMessage, classified)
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
            val endpoint = "$baseUrl/v1/videos/generations/$providerJobId"
            val httpRequest = Request.Builder()
                .url(endpoint)
                .get()
                .build()
            httpClient.newCall(httpRequest).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val classified = ApiErrorClassifier.fromHttpResponse(response.code, raw, endpoint)
                    return@runCatching ProviderJobStatusResult.Error(classified.adminMessage, classified)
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
                ProviderJobStatusResult.Status(status = status, videoUrl = videoUrl, errorMessage = err)
            }
        }.getOrElse { e ->
            val classified = ApiErrorClassifier.fromException(e, "$baseUrl/v1/videos/generations/$providerJobId")
            ProviderJobStatusResult.Error(classified.adminMessage, classified)
        }
    }

    override suspend fun getGeneratedVideo(
        providerJobId: String,
        modelId: String,
        backendEndpointUrl: String?,
    ): ProviderVideoResult {
        return when (val status = getGenerationStatus(providerJobId, modelId, backendEndpointUrl)) {
            is ProviderJobStatusResult.Status -> {
                if (status.status == JobStatus.COMPLETED && (!status.localFilePath.isNullOrBlank() || !status.videoUrl.isNullOrBlank())) {
                    ProviderVideoResult.Ready(
                        videoUrl = status.videoUrl ?: status.localFilePath.orEmpty(),
                        localFilePath = status.localFilePath,
                    )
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
