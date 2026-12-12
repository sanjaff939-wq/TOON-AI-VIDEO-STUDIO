package com.example.model

enum class VoiceStylePreset(val label: String) {
    NATURAL("Natural Speech"),
    CHARACTER_DIALOGUE("Character Dialogue"),
    EMOTIONAL_NARRATION("Emotional Narration"),
    COMEDY("Comedy Voice"),
}

enum class MusicCategory(val label: String) {
    COMEDY("Comedy"),
    EMOTIONAL("Emotional"),
    HORROR("Horror"),
    ACTION("Action"),
    CINEMATIC("Cinematic"),
    DEVOTIONAL("Devotional"),
    SUSPENSE("Suspense"),
    MOTIVATIONAL("Motivational"),
}

enum class SfxCategory(val label: String) {
    FOOTSTEPS("Footsteps"),
    DOOR_OPENING("Door Opening"),
    WIND("Wind"),
    RAIN("Rain"),
    THUNDER("Thunder"),
    BIRDS("Birds"),
    CROWD_AMBIENCE("Crowd Ambience"),
    CARTOON_COMEDY("Cartoon Comedy Sounds"),
    CINEMATIC_TRANSITION("Cinematic Transitions"),
}

enum class CaptionPosition(val label: String) {
    BOTTOM("Bottom"),
    CENTER("Center"),
    TOP("Top"),
}

enum class CaptionFontStyle(val label: String) {
    SANS("Clean Sans"),
    DISPLAY("Studio Display"),
    MONO("Subtitle Mono"),
}

enum class PipelineStageStatus(val label: String) {
    PENDING("Pending"),
    RUNNING("Running"),
    COMPLETED("Completed"),
    NEEDS_CONFIG("Needs Configuration"),
    FAILED("Failed"),
}

enum class DirectGenerationPhase(val label: String) {
    IDLE("Ready"),
    GENERATING_VIDEO("Generating Video..."),
    PROCESSING_AUDIO_CAPTIONS("Processing Audio & Captions..."),
    VIDEO_READY("Video Ready!"),
    FAILED("Generation Failed"),
    UNAVAILABLE("Not Configured"),
}

data class AudioMixerSettings(
    val dialogueVolume: Float = 1.0f,
    val narrationVolume: Float = 0.9f,
    val musicVolume: Float = 0.35f,
    val sfxVolume: Float = 0.65f,
    val fadeInEnabled: Boolean = true,
    val fadeOutEnabled: Boolean = true,
    val noiseReductionEnabled: Boolean = true,
    val autoDuckingEnabled: Boolean = true,
)

data class CaptionStyleConfig(
    val fontStyle: CaptionFontStyle = CaptionFontStyle.DISPLAY,
    val textColorHex: Long = 0xFFFFFFFF,
    val backgroundColorHex: Long = 0xCC060913,
    val position: CaptionPosition = CaptionPosition.BOTTOM,
)

data class TimelineCaptionItem(
    val id: String,
    val sceneNumber: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val language: StoryLanguage,
    val isFromAsr: Boolean,
)

data class TimelineSceneClip(
    val id: String,
    val sceneNumber: Int,
    val title: String,
    val visualPrompt: String,
    val characterNotes: String,
    val dialogueText: String,
    val narrationText: String,
    val voiceGender: com.example.tts.VoiceGender,
    val voicePreset: VoiceStylePreset,
    val sfxTags: List<SfxCategory>,
    val durationSeconds: Int,
    val videoJobId: String? = null,
    val videoStatus: JobStatus = JobStatus.WAITING,
    val videoUrl: String? = null,
    val localVideoPath: String? = null,
    val localVoiceWavPath: String? = null,
    val errorMessage: String? = null,
)

data class CompleteProductionStage(
    val stageName: String,
    val status: PipelineStageStatus,
    val detail: String,
)

data class CompleteVideoProject(
    val projectId: String,
    val title: String,
    val sourcePrompt: String,
    val language: StoryLanguage,
    val targetDuration: DurationOption,
    val aspectRatio: AspectRatioOption,
    val visualStyle: VideoStyle,
    val voiceGender: com.example.tts.VoiceGender,
    val voicePreset: VoiceStylePreset,
    val lipSyncEnabled: Boolean,
    val musicCategory: MusicCategory,
    val selectedModelId: String,
    val scenes: List<TimelineSceneClip>,
    val captions: List<TimelineCaptionItem>,
    val captionStyle: CaptionStyleConfig = CaptionStyleConfig(),
    val mixer: AudioMixerSettings = AudioMixerSettings(),
    val stages: List<CompleteProductionStage> = emptyList(),
    val musicTrackUrl: String? = null,
    val finalRenderJobId: String? = null,
    val finalRenderStatus: JobStatus = JobStatus.WAITING,
    val finalVideoUrl: String? = null,
    val finalLocalFilePath: String? = null,
    val finalRenderError: String? = null,
    val isSampleStoryPlan: Boolean = true,
    val directPhase: DirectGenerationPhase = DirectGenerationPhase.IDLE,
    val userStatusMessage: String? = null,
    val adminDiagnosticMessage: String? = null,
)
