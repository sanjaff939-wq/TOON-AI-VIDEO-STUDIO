package com.example.video

import com.example.model.AspectRatioOption
import com.example.model.DurationOption
import com.example.model.GenerationType
import com.example.model.VideoModelSpec
import java.io.File

class VertexVeoProxyAdapter : ServerBackedVideoProvider() {
    override val providerName: String = "Google Vertex AI (Proxy)"
    override val models: List<VideoModelSpec> = listOf(
        VideoModelSpec(
            modelId = "veo-3.1-generate-001",
            providerName = providerName,
            modelName = "Veo 3.1 GA (Proxy)",
            description = "Vertex AI production Veo 3.1 model via an administrator-hosted HTTPS backend proxy.",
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
            supportsNegativePrompt = true,
            docsNote = "Requires Google Cloud Vertex AI credentials on an HTTPS backend proxy.",
            maxSingleClipSeconds = 8,
        )
    )
}

class RunwayProviderAdapter : ServerBackedVideoProvider() {
    override val providerName: String = "Runway"
    override val models: List<VideoModelSpec> = listOf(
        VideoModelSpec(
            modelId = "gen3a_turbo",
            providerName = providerName,
            modelName = "Gen-3 Alpha Turbo",
            description = "Fast stylized motion synthesis ideal for image-to-video animation and camera control.",
            supportedModes = setOf(
                GenerationType.TEXT_TO_VIDEO,
                GenerationType.IMAGE_TO_VIDEO,
            ),
            supportedAspectRatios = listOf(
                AspectRatioOption.LANDSCAPE_16_9,
                AspectRatioOption.PORTRAIT_9_16,
            ),
            supportedDurations = listOf(
                DurationOption.SEC_5,
                DurationOption.SEC_10,
            ),
            supportsNegativePrompt = false,
            docsNote = "Requires Runway API key on an HTTPS backend proxy.",
        )
    )
}

class KlingProviderAdapter : ServerBackedVideoProvider() {
    override val providerName: String = "Kling AI"
    override val models: List<VideoModelSpec> = listOf(
        VideoModelSpec(
            modelId = "kling-v1-6",
            providerName = providerName,
            modelName = "Kling 1.6 Pro",
            description = "Expressive anime, 3D cartoon, and multi-aspect character motion generation.",
            supportedModes = setOf(
                GenerationType.TEXT_TO_VIDEO,
                GenerationType.IMAGE_TO_VIDEO,
                GenerationType.STORY_TO_VIDEO,
            ),
            supportedAspectRatios = listOf(
                AspectRatioOption.LANDSCAPE_16_9,
                AspectRatioOption.PORTRAIT_9_16,
                AspectRatioOption.SQUARE_1_1,
            ),
            supportedDurations = listOf(
                DurationOption.SEC_5,
                DurationOption.SEC_10,
                DurationOption.SEC_15,
                DurationOption.SEC_30,
                DurationOption.SEC_60,
            ),
            supportsNegativePrompt = true,
            docsNote = "Requires Kling API credentials on an HTTPS backend proxy.",
            maxSingleClipSeconds = 10,
        )
    )
}

class LumaProviderAdapter : ServerBackedVideoProvider() {
    override val providerName: String = "Luma Labs"
    override val models: List<VideoModelSpec> = listOf(
        VideoModelSpec(
            modelId = "ray-2",
            providerName = providerName,
            modelName = "Dream Machine Ray 2",
            description = "Smooth fantasy & cartoon keyframe transitions with multi-aspect framing.",
            supportedModes = setOf(
                GenerationType.TEXT_TO_VIDEO,
                GenerationType.IMAGE_TO_VIDEO,
            ),
            supportedAspectRatios = listOf(
                AspectRatioOption.LANDSCAPE_16_9,
                AspectRatioOption.PORTRAIT_9_16,
                AspectRatioOption.SQUARE_1_1,
            ),
            supportedDurations = listOf(
                DurationOption.SEC_5,
                DurationOption.SEC_10,
            ),
            supportsNegativePrompt = false,
            docsNote = "Requires Luma API key on an HTTPS backend proxy.",
        )
    )
}

class VideoProviderRegistry(
    videoStorageDir: File = File(System.getProperty("java.io.tmpdir") ?: ".", "toon_videos"),
    private val providers: List<VideoProvider> = listOf(
        GeminiOmniVideoProvider(videoStorageDir = videoStorageDir),
        VertexVeoProxyAdapter(),
        RunwayProviderAdapter(),
        KlingProviderAdapter(),
        LumaProviderAdapter(),
    )
) {
    val allModels: List<VideoModelSpec> = providers.flatMap { it.models }

    fun findProviderForModel(modelId: String): VideoProvider? =
        providers.firstOrNull { provider -> provider.models.any { it.modelId == modelId } }

    fun findModelSpec(modelId: String): VideoModelSpec? =
        allModels.firstOrNull { it.modelId == modelId }
}
