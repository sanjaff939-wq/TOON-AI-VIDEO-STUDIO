package com.example.production

import com.example.ai.AiRepository
import com.example.data.local.ModelConfigEntity
import com.example.data.local.ProviderErrorEntity
import com.example.data.local.StudioDao
import com.example.data.preferences.StudioPrefsSnapshot
import com.example.model.AspectRatioOption
import com.example.model.CompleteProductionStage
import com.example.model.CompleteVideoProject
import com.example.model.DirectGenerationPhase
import com.example.model.DurationOption
import com.example.model.JobStatus
import com.example.model.MusicCategory
import com.example.model.PipelineStageStatus
import com.example.model.SfxCategory
import com.example.model.StoryLanguage
import com.example.model.TimelineCaptionItem
import com.example.model.TimelineSceneClip
import com.example.model.VideoModelSpec
import com.example.model.VideoStyle
import com.example.model.VoiceStylePreset
import com.example.tts.VoiceGender
import com.example.video.ProviderJobStatusResult
import com.example.video.ProviderSubmissionResult
import com.example.video.TextToVideoRequest
import com.example.video.VideoProviderRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.UUID

class CompleteVideoOrchestrator(
    private val aiRepository: AiRepository,
    private val videoRegistry: VideoProviderRegistry,
    private val musicAdapter: MusicProviderAdapter,
    private val sfxAdapter: SoundEffectsAdapter,
    private val transcriptionAdapter: SpeechTranscriptionAdapter,
    private val renderMixerAdapter: VideoRenderMixerAdapter,
    private val dao: StudioDao,
) {

    fun detectSceneSfx(text: String): List<SfxCategory> {
        val lower = text.lowercase()
        val matched = mutableListOf<SfxCategory>()
        if ("walk" in lower || "run" in lower || "step" in lower || "foot" in lower) matched += SfxCategory.FOOTSTEPS
        if ("door" in lower || "enter" in lower || "open" in lower) matched += SfxCategory.DOOR_OPENING
        if ("wind" in lower || "breeze" in lower || "sky" in lower || "fly" in lower) matched += SfxCategory.WIND
        if ("rain" in lower || "storm" in lower || "wet" in lower) matched += SfxCategory.RAIN
        if ("thunder" in lower || "lightning" in lower) matched += SfxCategory.THUNDER
        if ("bird" in lower || "forest" in lower || "morning" in lower || "tree" in lower) matched += SfxCategory.BIRDS
        if ("crowd" in lower || "city" in lower || "market" in lower || "street" in lower) matched += SfxCategory.CROWD_AMBIENCE
        if ("funny" in lower || "laugh" in lower || "cartoon" in lower || "boing" in lower || "jump" in lower) matched += SfxCategory.CARTOON_COMEDY
        if (matched.isEmpty()) matched += SfxCategory.CINEMATIC_TRANSITION
        return matched.distinct().take(3)
    }

    suspend fun runFullProductionPipeline(
        prompt: String,
        language: StoryLanguage,
        duration: DurationOption,
        aspectRatio: AspectRatioOption,
        visualStyle: VideoStyle,
        voiceGender: VoiceGender,
        voicePreset: VoiceStylePreset,
        lipSyncEnabled: Boolean,
        musicCategory: MusicCategory,
        selectedModel: VideoModelSpec,
        modelConfig: ModelConfigEntity?,
        prefs: StudioPrefsSnapshot,
        onProgressUpdate: (CompleteVideoProject) -> Unit,
    ): CompleteVideoProject = withContext(Dispatchers.IO) {
        val projectId = UUID.randomUUID().toString()
        val stages = mutableListOf(
            CompleteProductionStage("1. Story & Scene Plan", PipelineStageStatus.PENDING, "Waiting"),
            CompleteProductionStage("2. Video Scene Generation", PipelineStageStatus.PENDING, "Waiting"),
            CompleteProductionStage("3. Voice & Dialogue", PipelineStageStatus.PENDING, "Waiting"),
            CompleteProductionStage("4. Background Music", PipelineStageStatus.PENDING, "Waiting"),
            CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.PENDING, "Waiting"),
            CompleteProductionStage("6. Automatic Captions", PipelineStageStatus.PENDING, "Waiting"),
            CompleteProductionStage("7. Audio Mix & FFmpeg MP4", PipelineStageStatus.PENDING, "Waiting"),
        )

        var project = CompleteVideoProject(
            projectId = projectId,
            title = prompt.trim().take(42).ifBlank { "Complete AI Video" },
            sourcePrompt = prompt.trim(),
            language = language,
            targetDuration = duration,
            aspectRatio = aspectRatio,
            visualStyle = visualStyle,
            voiceGender = voiceGender,
            voicePreset = voicePreset,
            lipSyncEnabled = lipSyncEnabled,
            musicCategory = musicCategory,
            selectedModelId = selectedModel.modelId,
            scenes = emptyList(),
            captions = emptyList(),
            stages = stages.toList(),
            directPhase = DirectGenerationPhase.GENERATING_VIDEO,
            userStatusMessage = DirectGenerationPhase.GENERATING_VIDEO.label,
        )

        val provider = videoRegistry.findProviderForModel(selectedModel.modelId)
        val readiness = VideoSettingsValidator.validateBackendReadiness(
            videoEndpointUrl = modelConfig?.backendEndpointUrl,
            modelEnabled = modelConfig?.isEnabled == true,
            modelApiConfigured = modelConfig?.isApiConfigured == true && provider != null,
            musicEndpointUrl = prefs.musicEndpointUrl,
            sfxEndpointUrl = prefs.sfxEndpointUrl,
            asrEndpointUrl = prefs.asrEndpointUrl,
            renderEndpointUrl = prefs.renderEndpointUrl,
        )

        if (!readiness.isReady) {
            if ("Video Generation API" in readiness.missingServices) {
                stages[1] = CompleteProductionStage(
                    "2. Video Scene Generation",
                    PipelineStageStatus.NEEDS_CONFIG,
                    "${selectedModel.modelName}: HTTPS video API proxy is not configured or disabled.",
                )
            }
            if ("Music API" in readiness.missingServices) {
                stages[3] = CompleteProductionStage(
                    "4. Background Music",
                    PipelineStageStatus.NEEDS_CONFIG,
                    "Music HTTPS proxy URL is not configured.",
                )
            }
            if ("Sound Effects API" in readiness.missingServices) {
                stages[4] = CompleteProductionStage(
                    "5. Scene Sound Effects",
                    PipelineStageStatus.NEEDS_CONFIG,
                    "Sound Effects HTTPS proxy URL is not configured.",
                )
            }
            if ("Speech-to-Text (ASR) API" in readiness.missingServices) {
                stages[5] = CompleteProductionStage(
                    "6. Automatic Captions",
                    PipelineStageStatus.NEEDS_CONFIG,
                    "Speech-to-Text (ASR) HTTPS proxy URL is not configured.",
                )
            }
            if ("FFmpeg Render Server" in readiness.missingServices) {
                stages[6] = CompleteProductionStage(
                    "7. Audio Mix & FFmpeg MP4",
                    PipelineStageStatus.NEEDS_CONFIG,
                    "FFmpeg Render & Mixer HTTPS proxy URL is not configured.",
                )
            }
            val unavailable = project.copy(
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.UNAVAILABLE,
                userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                adminDiagnosticMessage = readiness.adminDetails,
            )
            onProgressUpdate(unavailable)
            return@withContext unavailable
        }

        // Phase 1: Generating Video...
        stages[0] = CompleteProductionStage("1. Story & Scene Plan", PipelineStageStatus.RUNNING, "Breaking prompt into consecutive scenes...")
        project = project.copy(stages = stages.toList())
        onProgressUpdate(project)

        val breakdown = aiRepository.breakStoryIntoScenes(prompt, language, visualStyle)
        val plannedClipDurations = VideoSettingsValidator.planConsecutiveClips(duration.seconds, selectedModel)
        val initialClips = buildConsecutiveSceneClips(
            plannedClipDurations = plannedClipDurations,
            storyScenes = breakdown.scenes,
            characterBible = breakdown.characterBible,
            voiceGender = voiceGender,
            voicePreset = voicePreset,
            lipSyncEnabled = lipSyncEnabled,
        )
        val totalPlannedSec = initialClips.sumOf { it.durationSeconds }
        stages[0] = CompleteProductionStage(
            "1. Story & Scene Plan",
            PipelineStageStatus.COMPLETED,
            "Planned ${initialClips.size} consecutive clip(s) (${totalPlannedSec}s total) with character & scene continuity.",
        )
        stages[1] = CompleteProductionStage(
            "2. Video Scene Generation",
            PipelineStageStatus.RUNNING,
            "Submitting ${initialClips.size} clip(s) to ${selectedModel.modelName}...",
        )
        project = project.copy(scenes = initialClips, stages = stages.toList(), isSampleStoryPlan = breakdown.isSampleOutput)
        onProgressUpdate(project)

        val endpoint = modelConfig!!.backendEndpointUrl
        val nativeFallback = VideoSettingsValidator.nativeClipDurations(selectedModel).first()
        var submissionError: String? = null
        val submittedClips = initialClips.map { clip ->
            val clipDurationOption = DurationOption.entries.firstOrNull { it.seconds == clip.durationSeconds }
                ?: nativeFallback
            val res = provider!!.generateTextToVideo(
                TextToVideoRequest(
                    modelId = selectedModel.modelId,
                    prompt = clip.visualPrompt,
                    negativePrompt = "",
                    style = visualStyle,
                    aspectRatio = aspectRatio,
                    duration = clipDurationOption,
                    backendEndpointUrl = endpoint,
                )
            )
            when (res) {
                is ProviderSubmissionResult.Submitted -> clip.copy(
                    videoJobId = res.providerJobId,
                    videoStatus = res.initialStatus,
                )
                is ProviderSubmissionResult.NotConfigured -> {
                    submissionError = res.message
                    clip.copy(videoStatus = JobStatus.FAILED, errorMessage = res.message)
                }
                is ProviderSubmissionResult.Error -> {
                    submissionError = res.message
                    dao.insertProviderError(
                        ProviderErrorEntity(
                            providerName = selectedModel.providerName,
                            modelId = selectedModel.modelId,
                            errorMessage = res.message,
                        )
                    )
                    clip.copy(videoStatus = JobStatus.FAILED, errorMessage = res.message)
                }
            }
        }

        if (submissionError != null || submittedClips.any { it.videoStatus == JobStatus.FAILED }) {
            val diag = submissionError ?: "One or more video scene submissions failed."
            stages[1] = CompleteProductionStage("2. Video Scene Generation", PipelineStageStatus.FAILED, diag)
            val failedProject = project.copy(
                scenes = submittedClips,
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.UNAVAILABLE,
                userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                adminDiagnosticMessage = diag,
            )
            onProgressUpdate(failedProject)
            return@withContext failedProject
        }

        project = project.copy(scenes = submittedClips)
        onProgressUpdate(project)

        // Automatically poll async video scene jobs until all scene MP4 URLs are ready
        var pollRound = 0
        while (pollRound < 60 && project.scenes.any { it.videoUrl.isNullOrBlank() && it.videoStatus != JobStatus.FAILED && it.videoStatus != JobStatus.CANCELLED }) {
            delay(3000L)
            project = pollSceneVideoJobs(project, modelConfig)
            onProgressUpdate(project)
            pollRound++
        }

        val clipsReady = project.scenes.isNotEmpty() && project.scenes.all { !it.videoUrl.isNullOrBlank() }
        if (!clipsReady) {
            val errDetail = project.scenes.firstOrNull { !it.errorMessage.isNullOrBlank() }?.errorMessage
                ?: "Video provider did not finish all scene clips within timeout."
            dao.insertProviderError(
                ProviderErrorEntity(
                    providerName = selectedModel.providerName,
                    modelId = selectedModel.modelId,
                    errorMessage = errDetail,
                )
            )
            stages[1] = CompleteProductionStage("2. Video Scene Generation", PipelineStageStatus.FAILED, errDetail)
            val failedProject = project.copy(
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.UNAVAILABLE,
                userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                adminDiagnosticMessage = errDetail,
            )
            onProgressUpdate(failedProject)
            return@withContext failedProject
        }

        stages[1] = CompleteProductionStage(
            "2. Video Scene Generation",
            PipelineStageStatus.COMPLETED,
            "All ${project.scenes.size} clip(s) (${totalPlannedSec}s total) generated by ${selectedModel.modelName}.",
        )

        // Phase 2: Processing Audio & Captions...
        stages[2] = CompleteProductionStage(
            "3. Voice & Dialogue",
            PipelineStageStatus.COMPLETED,
            "${language.label} ${voiceGender.label} (${voicePreset.label}) tracks prepared.",
        )
        stages[3] = CompleteProductionStage("4. Background Music", PipelineStageStatus.RUNNING, "Generating ${musicCategory.label} soundtrack...")
        project = project.copy(
            stages = stages.toList(),
            directPhase = DirectGenerationPhase.PROCESSING_AUDIO_CAPTIONS,
            userStatusMessage = DirectGenerationPhase.PROCESSING_AUDIO_CAPTIONS.label,
        )
        onProgressUpdate(project)

        val musicResult = musicAdapter.fetchOrGenerateMusic(
            category = musicCategory,
            durationSeconds = duration.seconds,
            endpointUrl = prefs.musicEndpointUrl,
        )
        val resolvedMusicUrl = when (musicResult) {
            is MusicLookupResult.Ready -> {
                stages[3] = CompleteProductionStage("4. Background Music", PipelineStageStatus.COMPLETED, "${musicCategory.label} track attached.")
                musicResult.trackUrl
            }
            is MusicLookupResult.NotConfigured -> {
                stages[3] = CompleteProductionStage("4. Background Music", PipelineStageStatus.NEEDS_CONFIG, musicResult.message)
                val failed = project.copy(
                    stages = stages.toList(),
                    directPhase = DirectGenerationPhase.UNAVAILABLE,
                    userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                    adminDiagnosticMessage = musicResult.message,
                )
                onProgressUpdate(failed)
                return@withContext failed
            }
            is MusicLookupResult.Error -> {
                stages[3] = CompleteProductionStage("4. Background Music", PipelineStageStatus.FAILED, musicResult.message)
                dao.insertProviderError(
                    ProviderErrorEntity(
                        providerName = "Music API",
                        modelId = "music",
                        errorMessage = musicResult.message,
                    )
                )
                val failed = project.copy(
                    stages = stages.toList(),
                    directPhase = DirectGenerationPhase.UNAVAILABLE,
                    userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                    adminDiagnosticMessage = musicResult.message,
                )
                onProgressUpdate(failed)
                return@withContext failed
            }
        }

        // Stage 5: Sound Effects
        val allSfx = project.scenes.flatMap { it.sfxTags }.distinct()
        stages[4] = CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.RUNNING, "Resolving scene SFX...")
        project = project.copy(musicTrackUrl = resolvedMusicUrl, stages = stages.toList())
        onProgressUpdate(project)

        val sfxResult = sfxAdapter.resolveSceneSfx(allSfx, prefs.sfxEndpointUrl)
        when (sfxResult) {
            is SfxLookupResult.Ready ->
                stages[4] = CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.COMPLETED, "Resolved ${sfxResult.assetUrls.size} SFX cue(s).")
            is SfxLookupResult.NotConfigured -> {
                stages[4] = CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.NEEDS_CONFIG, sfxResult.message)
                val failed = project.copy(
                    stages = stages.toList(),
                    directPhase = DirectGenerationPhase.UNAVAILABLE,
                    userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                    adminDiagnosticMessage = sfxResult.message,
                )
                onProgressUpdate(failed)
                return@withContext failed
            }
            is SfxLookupResult.Error -> {
                stages[4] = CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.FAILED, sfxResult.message)
                dao.insertProviderError(
                    ProviderErrorEntity(
                        providerName = "SFX API",
                        modelId = "sfx",
                        errorMessage = sfxResult.message,
                    )
                )
                val failed = project.copy(
                    stages = stages.toList(),
                    directPhase = DirectGenerationPhase.UNAVAILABLE,
                    userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                    adminDiagnosticMessage = sfxResult.message,
                )
                onProgressUpdate(failed)
                return@withContext failed
            }
        }

        // Stage 6: Automatic Speech Transcription / Multi-Scene Synchronized Captions
        stages[5] = CompleteProductionStage("6. Automatic Captions", PipelineStageStatus.RUNNING, "Generating synchronized captions (${language.label})...")
        project = project.copy(stages = stages.toList())
        onProgressUpdate(project)

        val collectedCaptions = mutableListOf<TimelineCaptionItem>()
        var asrNotConfiguredMsg: String? = null
        var asrErrorMsg: String? = null
        var timelineOffsetMs = 0L
        for (clip in project.scenes) {
            val asrResult = transcriptionAdapter.transcribeDialogueAudio(
                audioFilePath = clip.localVoiceWavPath.orEmpty(),
                language = language,
                sceneNumber = clip.sceneNumber,
                endpointUrl = prefs.asrEndpointUrl,
            )
            when (asrResult) {
                is SpeechTranscriptionResult.Transcribed -> {
                    collectedCaptions += asrResult.captions.map { cap ->
                        cap.copy(
                            startMs = cap.startMs + timelineOffsetMs,
                            endMs = cap.endMs + timelineOffsetMs,
                        )
                    }
                }
                is SpeechTranscriptionResult.NotConfigured -> {
                    asrNotConfiguredMsg = asrResult.message
                    break
                }
                is SpeechTranscriptionResult.Error -> {
                    asrErrorMsg = asrResult.message
                }
            }
            timelineOffsetMs += clip.durationSeconds * 1000L
        }
        if (asrNotConfiguredMsg != null || (asrErrorMsg != null && collectedCaptions.isEmpty())) {
            val diag = asrNotConfiguredMsg ?: asrErrorMsg ?: "Speech-to-Text transcription failed."
            stages[5] = CompleteProductionStage("6. Automatic Captions", PipelineStageStatus.FAILED, diag)
            dao.insertProviderError(
                ProviderErrorEntity(
                    providerName = "ASR API",
                    modelId = "asr",
                    errorMessage = diag,
                )
            )
            val failed = project.copy(
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.UNAVAILABLE,
                userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                adminDiagnosticMessage = diag,
            )
            onProgressUpdate(failed)
            return@withContext failed
        }

        stages[5] = CompleteProductionStage(
            "6. Automatic Captions",
            PipelineStageStatus.COMPLETED,
            "Generated ${collectedCaptions.size} synchronized caption segment(s).",
        )

        // Stage 7: FFmpeg Combine & Final MP4 Render + Automatic Polling
        stages[6] = CompleteProductionStage(
            "7. Audio Mix & FFmpeg MP4",
            PipelineStageStatus.RUNNING,
            "Combining video clips, dialogue, music, SFX & captions into final MP4...",
        )
        var finalProject = project.copy(
            captions = collectedCaptions.toList(),
            stages = stages.toList(),
        )
        onProgressUpdate(finalProject)

        finalProject = submitFinalExport(finalProject, aspectRatio, prefs.renderEndpointUrl)
        if (finalProject.finalRenderError != null || finalProject.finalRenderJobId.isNullOrBlank()) {
            val diag = finalProject.finalRenderError ?: "Failed to queue FFmpeg render job."
            stages[6] = CompleteProductionStage("7. Audio Mix & FFmpeg MP4", PipelineStageStatus.FAILED, diag)
            dao.insertProviderError(
                ProviderErrorEntity(
                    providerName = "FFmpeg Render",
                    modelId = "ffmpeg",
                    errorMessage = diag,
                )
            )
            val failed = finalProject.copy(
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.UNAVAILABLE,
                userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                adminDiagnosticMessage = diag,
            )
            onProgressUpdate(failed)
            return@withContext failed
        }

        onProgressUpdate(finalProject)

        // Poll FFmpeg render until COMPLETED with real finalVideoUrl or FAILED/timeout
        var renderPollRound = 0
        while (renderPollRound < 80 && finalProject.finalRenderStatus != JobStatus.COMPLETED && finalProject.finalRenderStatus != JobStatus.FAILED && finalProject.finalRenderStatus != JobStatus.CANCELLED) {
            delay(3000L)
            finalProject = pollFinalExport(finalProject, prefs.renderEndpointUrl)
            onProgressUpdate(finalProject)
            renderPollRound++
        }

        return@withContext if (finalProject.finalRenderStatus == JobStatus.COMPLETED && !finalProject.finalVideoUrl.isNullOrBlank()) {
            stages[6] = CompleteProductionStage(
                "7. Audio Mix & FFmpeg MP4",
                PipelineStageStatus.COMPLETED,
                "Final MP4 rendered and ready.",
            )
            val completed = finalProject.copy(
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.VIDEO_READY,
                userStatusMessage = DirectGenerationPhase.VIDEO_READY.label,
                adminDiagnosticMessage = null,
            )
            onProgressUpdate(completed)
            completed
        } else {
            val diag = finalProject.finalRenderError ?: "FFmpeg rendering did not finish with a valid MP4."
            stages[6] = CompleteProductionStage("7. Audio Mix & FFmpeg MP4", PipelineStageStatus.FAILED, diag)
            dao.insertProviderError(
                ProviderErrorEntity(
                    providerName = "FFmpeg Render",
                    modelId = "ffmpeg",
                    errorMessage = diag,
                )
            )
            val failed = finalProject.copy(
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.UNAVAILABLE,
                userStatusMessage = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                adminDiagnosticMessage = diag,
            )
            onProgressUpdate(failed)
            failed
        }
    }

    suspend fun regenerateSingleScene(
        project: CompleteVideoProject,
        sceneId: String,
        model: VideoModelSpec,
        modelConfig: ModelConfigEntity?,
    ): CompleteVideoProject = withContext(Dispatchers.IO) {
        val provider = videoRegistry.findProviderForModel(model.modelId)
        val endpoint = modelConfig?.backendEndpointUrl?.takeIf { modelConfig.isEnabled && modelConfig.isApiConfigured }
        val updatedScenes = project.scenes.map { clip ->
            if (clip.id != sceneId) clip
            else if (provider == null || endpoint.isNullOrBlank()) {
                clip.copy(videoStatus = JobStatus.FAILED, errorMessage = "Model not configured. Please configure the API.")
            } else {
                val clipDur = DurationOption.entries.firstOrNull { it.seconds == clip.durationSeconds }
                    ?: VideoSettingsValidator.nativeClipDurations(model).first()
                when (
                    val res = provider.generateTextToVideo(
                        TextToVideoRequest(
                            modelId = model.modelId,
                            prompt = clip.visualPrompt,
                            negativePrompt = "",
                            style = project.visualStyle,
                            aspectRatio = project.aspectRatio,
                            duration = clipDur,
                            backendEndpointUrl = endpoint,
                        )
                    )
                ) {
                    is ProviderSubmissionResult.Submitted -> clip.copy(
                        videoJobId = res.providerJobId,
                        videoStatus = res.initialStatus,
                        errorMessage = null,
                    )
                    is ProviderSubmissionResult.NotConfigured -> clip.copy(
                        videoStatus = JobStatus.FAILED,
                        errorMessage = res.message,
                    )
                    is ProviderSubmissionResult.Error -> clip.copy(
                        videoStatus = JobStatus.FAILED,
                        errorMessage = res.message,
                    )
                }
            }
        }
        project.copy(scenes = updatedScenes)
    }

    suspend fun pollSceneVideoJobs(
        project: CompleteVideoProject,
        modelConfig: ModelConfigEntity?,
    ): CompleteVideoProject = withContext(Dispatchers.IO) {
        val provider = videoRegistry.findProviderForModel(project.selectedModelId) ?: return@withContext project
        val endpoint = modelConfig?.backendEndpointUrl
        val updatedScenes = project.scenes.map { clip ->
            val jobId = clip.videoJobId
            if (jobId.isNullOrBlank() || clip.videoStatus == JobStatus.COMPLETED) clip
            else {
                when (val status = provider.getGenerationStatus(jobId, project.selectedModelId, endpoint)) {
                    is ProviderJobStatusResult.Status -> clip.copy(
                        videoStatus = status.status,
                        videoUrl = status.videoUrl ?: clip.videoUrl,
                        errorMessage = status.errorMessage,
                    )
                    is ProviderJobStatusResult.Error -> clip.copy(
                        videoStatus = JobStatus.FAILED,
                        errorMessage = status.message,
                    )
                }
            }
        }
        project.copy(scenes = updatedScenes)
    }

    suspend fun submitFinalExport(
        project: CompleteVideoProject,
        exportAspectRatio: AspectRatioOption,
        renderEndpointUrl: String,
    ): CompleteVideoProject = withContext(Dispatchers.IO) {
        when (val res = renderMixerAdapter.submitRenderMixJob(project, exportAspectRatio, renderEndpointUrl)) {
            is RenderSubmissionResult.Submitted -> project.copy(
                finalRenderJobId = res.renderJobId,
                finalRenderStatus = JobStatus.PROCESSING,
                finalRenderError = null,
            )
            is RenderSubmissionResult.NotConfigured -> project.copy(
                finalRenderStatus = JobStatus.FAILED,
                finalRenderError = res.message,
            )
            is RenderSubmissionResult.Error -> project.copy(
                finalRenderStatus = JobStatus.FAILED,
                finalRenderError = res.message,
            )
        }
    }

    fun buildConsecutiveSceneClips(
        plannedClipDurations: List<DurationOption>,
        storyScenes: List<com.example.model.StoryScene>,
        characterBible: String,
        voiceGender: VoiceGender,
        voicePreset: VoiceStylePreset,
        lipSyncEnabled: Boolean,
    ): List<TimelineSceneClip> {
        val totalClips = plannedClipDurations.size.coerceAtLeast(1)
        val sourceBeats = storyScenes.ifEmpty {
            listOf(
                com.example.model.StoryScene(
                    sceneNumber = 1,
                    title = "Scene 1",
                    narration = "",
                    visualPrompt = "Continuous animated storytelling sequence",
                    characterConsistencyNotes = characterBible,
                    durationSeconds = plannedClipDurations.first().seconds,
                )
            )
        }
        return plannedClipDurations.mapIndexed { idx, clipDur ->
            val clipNum = idx + 1
            val mappedIndex = (idx * sourceBeats.size) / totalClips
            val beat = sourceBeats[mappedIndex.coerceIn(sourceBeats.indices)]
            val continuityCue = if (idx == 0) {
                "Opening shot establishing setting, lighting and character design."
            } else {
                "Seamless continuation from Clip $idx: preserve exact character face, outfit, palette and camera flow."
            }
            val lipSyncNote = if (lipSyncEnabled) " Lip-sync clear facial framing." else ""
            val visual = "[Clip $clipNum/$totalClips • ${clipDur.seconds}s] ${beat.visualPrompt} $continuityCue$lipSyncNote"
            val sfx = detectSceneSfx("${beat.narration} ${beat.visualPrompt}")
            TimelineSceneClip(
                id = UUID.randomUUID().toString(),
                sceneNumber = clipNum,
                title = "Clip $clipNum (${clipDur.seconds}s) • ${beat.title}",
                visualPrompt = visual,
                characterNotes = characterBible.ifBlank { beat.characterConsistencyNotes },
                dialogueText = beat.narration,
                narrationText = beat.narration,
                voiceGender = voiceGender,
                voicePreset = voicePreset,
                sfxTags = sfx,
                durationSeconds = clipDur.seconds,
            )
        }
    }

    suspend fun pollFinalExport(
        project: CompleteVideoProject,
        renderEndpointUrl: String,
    ): CompleteVideoProject = withContext(Dispatchers.IO) {
        val jobId = project.finalRenderJobId ?: return@withContext project
        when (val res = renderMixerAdapter.pollRenderJob(jobId, renderEndpointUrl)) {
            is RenderPollResult.Status -> project.copy(
                finalRenderStatus = res.status,
                finalVideoUrl = res.outputMp4Url ?: project.finalVideoUrl,
                finalRenderError = res.errorMessage,
            )
            is RenderPollResult.Error -> project.copy(
                finalRenderStatus = JobStatus.FAILED,
                finalRenderError = res.message,
            )
        }
    }
}
