package com.example.production

import com.example.model.AspectRatioOption
import com.example.model.DurationOption
import com.example.model.GenerationType
import com.example.model.ModelAvailability
import com.example.model.StoryLanguage
import com.example.model.VideoModelSpec

object VideoSettingsValidator {
    const val VEO_2_MODEL_ID = "veo-2.0-generate-001"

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
            ?: availableModels.firstOrNull { it.modelId == VEO_2_MODEL_ID }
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
            DurationOption.SEC_30 in supported -> DurationOption.SEC_30
            else -> supported.last()
        }
    }

    fun nativeClipDurations(model: VideoModelSpec?): List<DurationOption> {
        if (model == null) return listOf(DurationOption.SEC_5, DurationOption.SEC_10)
        return model.supportedDurations
            .filter { it.seconds <= model.maxSingleClipSeconds }
            .ifEmpty { listOf(model.supportedDurations.firstOrNull() ?: DurationOption.SEC_5) }
    }

    /**
     * Partitions [targetSeconds] into consecutive single-request clip durations supported by [model]
     * using minimum-clip-count DP so FFmpeg stitching matches [targetSeconds] accurately
     * (e.g. 30s -> [10s, 10s, 10s], 60s -> [10s x 6], 15s -> [10s, 5s]).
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
        "Video generation is temporarily unavailable. Please contact the administrator."

    data class BackendReadinessReport(
        val isReady: Boolean,
        val missingServices: List<String>,
        val userMessage: String?,
        val adminDetails: String?,
    )

    fun validateBackendReadiness(
        videoEndpointUrl: String?,
        modelEnabled: Boolean,
        modelApiConfigured: Boolean,
        musicEndpointUrl: String?,
        sfxEndpointUrl: String?,
        asrEndpointUrl: String?,
        renderEndpointUrl: String?,
    ): BackendReadinessReport {
        val missing = mutableListOf<String>()
        if (!modelEnabled || !modelApiConfigured || videoEndpointUrl.isNullOrBlank() || !videoEndpointUrl.startsWith("https://")) {
            missing += "Video Generation API"
        }
        if (musicEndpointUrl.isNullOrBlank() || !musicEndpointUrl.startsWith("https://")) {
            missing += "Music API"
        }
        if (sfxEndpointUrl.isNullOrBlank() || !sfxEndpointUrl.startsWith("https://")) {
            missing += "Sound Effects API"
        }
        if (asrEndpointUrl.isNullOrBlank() || !asrEndpointUrl.startsWith("https://")) {
            missing += "Speech-to-Text (ASR) API"
        }
        if (renderEndpointUrl.isNullOrBlank() || !renderEndpointUrl.startsWith("https://")) {
            missing += "FFmpeg Render Server"
        }
        return if (missing.isEmpty()) {
            BackendReadinessReport(
                isReady = true,
                missingServices = emptyList(),
                userMessage = null,
                adminDetails = null,
            )
        } else {
            BackendReadinessReport(
                isReady = false,
                missingServices = missing,
                userMessage = USER_UNAVAILABLE_MESSAGE,
                adminDetails = "Missing HTTPS backend configuration: ${missing.joinToString(", ")}.",
            )
        }
    }
}
