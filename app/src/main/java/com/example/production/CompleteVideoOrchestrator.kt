package com.example.production

import com.example.ai.AiRepository
import com.example.data.local.ModelConfigEntity
import com.example.data.local.ProviderErrorEntity
import com.example.data.local.StudioDao
import com.example.data.preferences.StudioPrefsSnapshot
import com.example.model.AspectRatioOption
import com.example.model.CompleteProductionStage
import com.example.model.CompleteVideoProject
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
            CompleteProductionStage("1. Story & Scene Plan", PipelineStageStatus.RUNNING, "Breaking prompt into consistent scenes..."),
            CompleteProductionStage("2. Video Scene Generation", PipelineStageStatus.PENDING, "Waiting for scene plan"),
            CompleteProductionStage("3. Voice & Dialogue", PipelineStageStatus.PENDING, "Waiting for scene dialogue"),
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
        )
        onProgressUpdate(project)

        // Stage 1: Story & Scene Breakdown + Exact Multi-Clip Continuity Planning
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
        val multiClipSummary = if (plannedClipDurations.size > 1) {
            "Planned ${initialClips.size} consecutive clips (${totalPlannedSec}s total) for FFmpeg stitching with character & scene lock."
        } else {
            "Planned 1 scene (${totalPlannedSec}s) with character consistency."
        }
        stages[0] = CompleteProductionStage(
            "1. Story & Scene Plan",
            PipelineStageStatus.COMPLETED,
            if (breakdown.isSampleOutput) {
                "$multiClipSummary (Sample AI plan — enable Firebase AI Logic for live Gemini.)"
            } else {
                multiClipSummary
            },
        )

        // Stage 2: Consecutive Video Scene Generation
        stages[1] = CompleteProductionStage(
            "2. Video Scene Generation",
            PipelineStageStatus.RUNNING,
            "Submitting ${initialClips.size} consecutive clip(s) to ${selectedModel.modelName}...",
        )
        project = project.copy(scenes = initialClips, stages = stages.toList(), isSampleStoryPlan = breakdown.isSampleOutput)
        onProgressUpdate(project)

        val provider = videoRegistry.findProviderForModel(selectedModel.modelId)
        val endpoint = modelConfig?.backendEndpointUrl?.takeIf { modelConfig.isEnabled && modelConfig.isApiConfigured }
        var videoNeedsConfig = false
        val nativeFallback = VideoSettingsValidator.nativeClipDurations(selectedModel).first()
        val updatedClips = initialClips.map { clip ->
            val clipDurationOption = DurationOption.entries.firstOrNull { it.seconds == clip.durationSeconds }
                ?: nativeFallback
            if (provider == null || endpoint.isNullOrBlank()) {
                videoNeedsConfig = true
                clip.copy(
                    videoStatus = JobStatus.FAILED,
                    errorMessage = "Model not configured. Please configure the API.",
                )
            } else {
                val res = provider.generateTextToVideo(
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
                        videoNeedsConfig = true
                        clip.copy(videoStatus = JobStatus.FAILED, errorMessage = res.message)
                    }
                    is ProviderSubmissionResult.Error -> {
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
        }

        stages[1] = if (videoNeedsConfig) {
            CompleteProductionStage(
                "2. Video Scene Generation",
                PipelineStageStatus.NEEDS_CONFIG,
                "${selectedModel.modelName}: Model not configured. Configure HTTPS video API proxy in Admin Settings.",
            )
        } else {
            CompleteProductionStage(
                "2. Video Scene Generation",
                PipelineStageStatus.COMPLETED,
                "Submitted ${updatedClips.count { it.videoJobId != null }}/${updatedClips.size} consecutive clip jobs (${totalPlannedSec}s total) to ${selectedModel.modelName}.",
            )
        }

        // Stage 3: Voice & Dialogue Ready (on-device Android TTS engine)
        stages[2] = CompleteProductionStage(
            "3. Voice & Dialogue",
            PipelineStageStatus.COMPLETED,
            "${language.label} ${voiceGender.label} (${voicePreset.label}) tracks ready for live Android TTS preview & WAV export.",
        )

        // Stage 4: Background Music
        stages[3] = CompleteProductionStage("4. Background Music", PipelineStageStatus.RUNNING, "Requesting ${musicCategory.label} soundtrack...")
        project = project.copy(scenes = updatedClips, stages = stages.toList())
        onProgressUpdate(project)

        val musicResult = musicAdapter.fetchOrGenerateMusic(
            category = musicCategory,
            durationSeconds = duration.seconds,
            endpointUrl = prefs.musicEndpointUrl,
        )
        var resolvedMusicUrl: String? = null
        stages[3] = when (musicResult) {
            is MusicLookupResult.Ready -> {
                resolvedMusicUrl = musicResult.trackUrl
                CompleteProductionStage("4. Background Music", PipelineStageStatus.COMPLETED, "${musicCategory.label} track attached (${musicResult.licenseNote}).")
            }
            is MusicLookupResult.NotConfigured ->
                CompleteProductionStage("4. Background Music", PipelineStageStatus.NEEDS_CONFIG, musicResult.message)
            is MusicLookupResult.Error ->
                CompleteProductionStage("4. Background Music", PipelineStageStatus.FAILED, musicResult.message)
        }

        // Stage 5: Sound Effects
        val allSfx = updatedClips.flatMap { it.sfxTags }.distinct()
        stages[4] = CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.RUNNING, "Resolving ${allSfx.joinToString { it.label }}...")
        project = project.copy(musicTrackUrl = resolvedMusicUrl, stages = stages.toList())
        onProgressUpdate(project)

        val sfxResult = sfxAdapter.resolveSceneSfx(allSfx, prefs.sfxEndpointUrl)
        stages[4] = when (sfxResult) {
            is SfxLookupResult.Ready ->
                CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.COMPLETED, "Resolved ${sfxResult.assetUrls.size} SFX cue(s).")
            is SfxLookupResult.NotConfigured ->
                CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.NEEDS_CONFIG, sfxResult.message)
            is SfxLookupResult.Error ->
                CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.FAILED, sfxResult.message)
        }

        // Stage 6: Automatic Speech Transcription / Multi-Scene Synchronized Captions
        stages[5] = CompleteProductionStage("6. Automatic Captions", PipelineStageStatus.RUNNING, "Requesting ASR transcription (${language.label})...")
        project = project.copy(stages = stages.toList())
        onProgressUpdate(project)

        val collectedCaptions = mutableListOf<TimelineCaptionItem>()
        var asrNotConfiguredMsg: String? = null
        var asrErrorMsg: String? = null
        var timelineOffsetMs = 0L
        for (clip in updatedClips) {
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
        val captions: List<TimelineCaptionItem> = collectedCaptions.toList()
        stages[5] = when {
            asrNotConfiguredMsg != null ->
                CompleteProductionStage("6. Automatic Captions", PipelineStageStatus.NEEDS_CONFIG, asrNotConfiguredMsg)
            asrErrorMsg != null && captions.isEmpty() ->
                CompleteProductionStage("6. Automatic Captions", PipelineStageStatus.FAILED, asrErrorMsg)
            else ->
                CompleteProductionStage("6. Automatic Captions", PipelineStageStatus.COMPLETED, "Generated ${captions.size} time-synchronized ASR captions across ${updatedClips.size} clip(s).")
        }

        var finalProject = project.copy(
            captions = captions,
            stages = stages.toList(),
        )

        // Stage 7: Final Render / Audio Mixer auto-combine
        val renderConfigMissing = prefs.renderEndpointUrl.isBlank() || !prefs.renderEndpointUrl.startsWith("https://")
        val allClipsReady = updatedClips.isNotEmpty() && updatedClips.all { !it.videoUrl.isNullOrBlank() }
        if (renderConfigMissing) {
            stages[6] = CompleteProductionStage(
                "7. Audio Mix & FFmpeg MP4",
                PipelineStageStatus.NEEDS_CONFIG,
                "FFmpeg render server not configured. Configure Render Server URL in Admin Settings to automatically combine clips into MP4.",
            )
            finalProject = finalProject.copy(stages = stages.toList())
        } else if (allClipsReady) {
            stages[6] = CompleteProductionStage(
                "7. Audio Mix & FFmpeg MP4",
                PipelineStageStatus.RUNNING,
                "Combining scenes, dialogue, music, SFX & captions into MP4...",
            )
            finalProject = finalProject.copy(stages = stages.toList())
            onProgressUpdate(finalProject)
            finalProject = submitFinalExport(finalProject, aspectRatio, prefs.renderEndpointUrl)
            stages[6] = if (finalProject.finalRenderError == null) {
                CompleteProductionStage(
                    "7. Audio Mix & FFmpeg MP4",
                    PipelineStageStatus.RUNNING,
                    "Render job ${finalProject.finalRenderJobId} queued on FFmpeg server.",
                )
            } else {
                CompleteProductionStage(
                    "7. Audio Mix & FFmpeg MP4",
                    PipelineStageStatus.FAILED,
                    finalProject.finalRenderError ?: "Render failed.",
                )
            }
            finalProject = finalProject.copy(stages = stages.toList())
        } else {
            stages[6] = CompleteProductionStage(
                "7. Audio Mix & FFmpeg MP4",
                PipelineStageStatus.PENDING,
                "Waiting for all video scenes to complete before combining into final MP4.",
            )
            finalProject = finalProject.copy(stages = stages.toList())
        }

        onProgressUpdate(finalProject)
        finalProject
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
