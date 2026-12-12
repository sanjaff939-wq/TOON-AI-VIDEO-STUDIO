package com.example.production

import com.example.model.AspectRatioOption
import com.example.model.DurationOption
import com.example.model.GenerationType
import com.example.model.ModelAvailability
import com.example.model.StoryLanguage
import com.example.model.VideoModelSpec
import com.example.video.GeminiOmniVideoProvider

object VideoSettingsValidator {
    const val DEFAULT_VIDEO_MODEL_ID = GeminiOmniVideoProvider.MODEL_ID

    fun availableVideoModels(
        allModels: List<VideoModelSpec>,
        availabilityFor: (String) -> ModelAvailability,
    ): List<VideoModelSpec> = allModels.filter { model ->
        GenerationType.TEXT_TO_VIDEO in model.supportedModes &&
            availabilityFor(model.modelId) == ModelAvailability.AVAILABLE
    }

    fun resolveDefaultModel(
        availableModels: List<VideoModelSpec>,
        preferredModelId: String,
        currentSelectedModelId: String,
    ): VideoModelSpec? {
        if (availableModels.isEmpty()) return null
        return availableModels.firstOrNull { it.modelId == currentSelectedModelId }
            ?: availableModels.firstOrNull { it.modelId == preferredModelId }
            ?: availableModels.firstOrNull { it.modelId == DEFAULT_VIDEO_MODEL_ID }
            ?: availableModels.first()
    }

    fun supportedLanguages(model: VideoModelSpec?): List<StoryLanguage> =
        StoryLanguage.entries

    fun supportedAspectRatios(model: VideoModelSpec?): List<AspectRatioOption> =
        model?.supportedAspectRatios ?: AspectRatioOption.entries

    fun supportedDurations(model: VideoModelSpec?): List<DurationOption> =
        model?.supportedDurations ?: DurationOption.entries

    fun validateAspectRatio(
        requested: AspectRatioOption,
        model: VideoModelSpec?,
    ): AspectRatioOption {
        val supported = supportedAspectRatios(model)
        return when {
            requested in supported -> requested
            AspectRatioOption.LANDSCAPE_16_9 in supported -> AspectRatioOption.LANDSCAPE_16_9
            else -> supported.first()
        }
    }

    fun validateDuration(
        requested: DurationOption,
        model: VideoModelSpec?,
    ): DurationOption {
        val supported = supportedDurations(model)
        return when {
            requested in supported -> requested
            DurationOption.SEC_15 in supported -> DurationOption.SEC_15
            DurationOption.SEC_30 in supported -> DurationOption.SEC_30
            else -> supported.last()
        }
    }

    fun nativeClipDurations(model: VideoModelSpec?): List<DurationOption> {
        if (model == null) return listOf(DurationOption.SEC_5, DurationOption.SEC_10, DurationOption.SEC_15)
        return model.supportedDurations
            .filter { it.seconds <= model.maxSingleClipSeconds }
            .ifEmpty { listOf(model.supportedDurations.firstOrNull() ?: DurationOption.SEC_5) }
    }

    /**
     * Partitions [targetSeconds] into consecutive single-request clip durations supported by [model]
     * using minimum-clip-count DP (e.g. 15s -> [15s], 30s -> [15s, 15s], 60s -> [15s x 4]).
     */
    fun planConsecutiveClips(
        targetSeconds: Int,
        model: VideoModelSpec?,
    ): List<DurationOption> {
        val native = nativeClipDurations(model).sortedByDescending { it.seconds }
        if (targetSeconds <= 0) return listOf(native.last())
        val dp = arrayOfNulls<List<DurationOption>>(targetSeconds + 1)
        dp[0] = emptyList()
        for (s in 1..targetSeconds) {
            for (clip in native) {
                val prev = s - clip.seconds
                if (prev >= 0 && dp[prev] != null) {
                    val candidate = dp[prev]!! + clip
                    if (dp[s] == null || candidate.size < dp[s]!!.size) {
                        dp[s] = candidate
                    }
                }
            }
        }
        dp[targetSeconds]?.let { if (it.isNotEmpty()) return it }
        for (s in targetSeconds - 1 downTo 1) {
            dp[s]?.let { if (it.isNotEmpty()) return it }
        }
        return listOf(native.first())
    }

    const val USER_UNAVAILABLE_MESSAGE =
        "Video generation credentials are not configured yet. Please contact the administrator."

    data class BackendReadinessReport(
        val isReady: Boolean,
        val missingServices: List<String>,
        val userMessage: String?,
        val adminDetails: String?,
    )

    fun validateBackendReadiness(
        modelId: String,
        videoEndpointUrl: String?,
        modelEnabled: Boolean,
        modelApiConfigured: Boolean,
        hasGeminiApiKey: Boolean,
    ): BackendReadinessReport {
        if (!modelEnabled) {
            return BackendReadinessReport(
                isReady = false,
                missingServices = listOf("Model Disabled"),
                userMessage = "The selected video model is currently disabled by an administrator.",
                adminDetails = "$modelId is disabled in Admin Settings.",
            )
        }

        val hasProxy = !videoEndpointUrl.isNullOrBlank() && videoEndpointUrl.trim().startsWith("https://")
        val isDirectGeminiModel = modelId == GeminiOmniVideoProvider.MODEL_ID
        val videoReady = if (isDirectGeminiModel) {
            hasGeminiApiKey || (modelApiConfigured && hasProxy)
        } else {
            modelApiConfigured && hasProxy
        }

        return if (videoReady) {
            BackendReadinessReport(
                isReady = true,
                missingServices = emptyList(),
                userMessage = null,
                adminDetails = null,
            )
        } else {
            val detail = if (isDirectGeminiModel) {
                "GEMINI_API_KEY is missing or still set to placeholder. Add a paid-tier GEMINI_API_KEY in AI Studio Secrets (or configure an HTTPS proxy in Admin Settings)."
            } else {
                "$modelId requires an administrator-configured HTTPS backend proxy URL."
            }
            BackendReadinessReport(
                isReady = false,
                missingServices = listOf("Video Generation API"),
                userMessage = USER_UNAVAILABLE_MESSAGE,
                adminDetails = detail,
            )
        }
    }
}
