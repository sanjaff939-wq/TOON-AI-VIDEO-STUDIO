package com.example.model

enum class GenerationType(val label: String) {
    TEXT_TO_VIDEO("Text to Video"),
    IMAGE_TO_VIDEO("Image to Video"),
    STORY_TO_VIDEO("Story to Video"),
    VOICEOVER("AI Voiceover"),
}

enum class AspectRatioOption(val code: String, val label: String) {
    PORTRAIT_9_16("9:16", "9:16 Portrait"),
    LANDSCAPE_16_9("16:9", "16:9 Landscape"),
    SQUARE_1_1("1:1", "1:1 Square"),
}

enum class DurationOption(val seconds: Int, val label: String) {
    SEC_5(5, "5 seconds"),
    SEC_10(10, "10 seconds"),
    SEC_15(15, "15 seconds"),
    SEC_30(30, "30 seconds"),
    SEC_60(60, "60 seconds (1 min)"),
}

enum class VideoStyle(val label: String) {
    REALISTIC_CINEMATIC("Realistic Cinematic"),
    CARTOON_3D("3D Cartoon"),
    ANIME("Anime"),
    PIXAR_INSPIRED("Pixar-Inspired Cartoon"),
    FANTASY("Fantasy"),
    HORROR("Horror"),
    COMEDY("Comedy"),
    EMOTIONAL_STORY("Emotional Story"),
    BOLLYWOOD_CINEMATIC("Bollywood Cinematic"),
    DOCUMENTARY("Documentary"),
}

enum class StoryLanguage(val label: String, val localeTag: String) {
    ENGLISH("English", "en"),
    HINDI("Hindi", "hi"),
    BENGALI("Bengali", "bn"),
}

enum class JobStatus(val label: String) {
    WAITING("Waiting"),
    PROCESSING("Processing"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
}

enum class ModelAvailability(val label: String) {
    NOT_CONFIGURED("Not Configured"),
    AVAILABLE("Ready"),
    DISABLED_BY_ADMIN("Disabled"),
}

data class VideoModelSpec(
    val modelId: String,
    val providerName: String,
    val modelName: String,
    val description: String,
    val supportedModes: Set<GenerationType>,
    val supportedAspectRatios: List<AspectRatioOption>,
    val supportedDurations: List<DurationOption>,
    val supportsNegativePrompt: Boolean,
    val docsNote: String,
    val maxSingleClipSeconds: Int = 10,
)

data class DetailedVideoPrompt(
    val idea: String,
    val sceneDescription: String,
    val characterAppearance: String,
    val characterActions: String,
    val cameraMovement: String,
    val lighting: String,
    val environment: String,
    val visualStyle: String,
    val audioInstructions: String,
    val dialogue: String,
    val durationSeconds: Int,
    val isSampleOutput: Boolean = true,
) {
    fun toFormattedPrompt(): String = buildString {
        appendLine("Scene: $sceneDescription")
        appendLine("Character: $characterAppearance")
        appendLine("Action: $characterActions")
        appendLine("Camera: $cameraMovement")
        appendLine("Lighting: $lighting")
        appendLine("Environment: $environment")
        appendLine("Style: $visualStyle")
        appendLine("Audio: $audioInstructions")
        appendLine("Dialogue: $dialogue")
        append("Duration: ${durationSeconds}s")
    }
}

data class StoryScene(
    val sceneNumber: Int,
    val title: String,
    val narration: String,
    val visualPrompt: String,
    val characterConsistencyNotes: String,
    val durationSeconds: Int,
    val jobId: String? = null,
    val status: JobStatus = JobStatus.WAITING,
    val errorMessage: String? = null,
)
