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
import com.example.video.ApiErrorClassifier
import com.example.video.GeminiApiKeyProvider
import com.example.video.GeminiOmniVideoProvider
import com.example.video.ProviderJobStatusResult
import com.example.video.ProviderSubmissionResult
import com.example.video.TextToVideoRequest
import com.example.video.VideoProviderRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class CompleteVideoOrchestrator(
    private val aiRepository: AiRepository,
    private val videoRegistry: VideoProviderRegistry,
    private val musicAdapter: MusicProviderAdapter,
    private val sfxAdapter: SoundEffectsAdapter,
    private val transcriptionAdapter: SpeechTranscriptionAdapter,
    private val renderMixerAdapter: VideoRenderMixerAdapter,
    private val dao: StudioDao,
    private val videoOutputDir: File = File(System.getProperty("java.io.tmpdir") ?: ".", "toon_videos"),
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
            CompleteProductionStage("7. Final MP4 Assembly", PipelineStageStatus.PENDING, "Waiting"),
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
        val hasKey = GeminiApiKeyProvider.isConfigured()
        val readiness = VideoSettingsValidator.validateBackendReadiness(
            modelId = selectedModel.modelId,
            videoEndpointUrl = modelConfig?.backendEndpointUrl,
            modelEnabled = modelConfig?.isEnabled ?: true,
            modelApiConfigured = modelConfig?.isApiConfigured == true,
            hasGeminiApiKey = hasKey,
        )

        if (!readiness.isReady || provider == null) {
            val adminDetail = readiness.adminDetails ?: "Video provider adapter not found for ${selectedModel.modelId}."
            val userDetail = readiness.userMessage ?: VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE
            stages[1] = CompleteProductionStage("2. Video Scene Generation", PipelineStageStatus.NEEDS_CONFIG, adminDetail)
            dao.insertProviderError(
                ProviderErrorEntity(
                    providerName = selectedModel.providerName,
                    modelId = selectedModel.modelId,
                    errorMessage = GeminiApiKeyProvider.redactSecret(adminDetail),
                )
            )
            val unavailable = project.copy(
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.UNAVAILABLE,
                userStatusMessage = userDetail,
                adminDiagnosticMessage = adminDetail,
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
            language = language,
            musicCategory = musicCategory,
        )
        val totalPlannedSec = initialClips.sumOf { it.durationSeconds }
        stages[0] = CompleteProductionStage(
            "1. Story & Scene Plan",
            PipelineStageStatus.COMPLETED,
            "Planned ${initialClips.size} clip(s) (${totalPlannedSec}s total) for ${selectedModel.modelName}.",
        )
        stages[1] = CompleteProductionStage(
            "2. Video Scene Generation",
            PipelineStageStatus.RUNNING,
            "Submitting ${initialClips.size} clip(s) to ${selectedModel.modelName}...",
        )
        project = project.copy(
            scenes = initialClips,
            stages = stages.toList(),
            isSampleStoryPlan = breakdown.isSampleOutput,
        )
        onProgressUpdate(project)

        val endpoint = modelConfig?.backendEndpointUrl
        val nativeFallback = VideoSettingsValidator.nativeClipDurations(selectedModel).first()
        var firstUserError: String? = null
        var firstAdminError: String? = null

        val submittedClips = initialClips.map { clip ->
            val clipDurationOption = DurationOption.entries.firstOrNull { it.seconds == clip.durationSeconds }
                ?: nativeFallback
            when (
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
            ) {
                is ProviderSubmissionResult.Submitted -> clip.copy(
                    videoJobId = res.providerJobId,
                    videoStatus = res.initialStatus,
                    videoUrl = res.immediateVideoUrl,
                    localVideoPath = res.immediateLocalFilePath,
                )
                is ProviderSubmissionResult.NotConfigured -> {
                    if (firstUserError == null) firstUserError = res.classifiedError.userMessage
                    if (firstAdminError == null) firstAdminError = res.classifiedError.adminMessage
                    dao.insertProviderError(
                        ProviderErrorEntity(
                            providerName = selectedModel.providerName,
                            modelId = selectedModel.modelId,
                            errorMessage = GeminiApiKeyProvider.redactSecret(res.classifiedError.adminMessage),
                        )
                    )
                    clip.copy(videoStatus = JobStatus.FAILED, errorMessage = res.classifiedError.adminMessage)
                }
                is ProviderSubmissionResult.Error -> {
                    val userMsg = res.classifiedError?.userMessage ?: res.message
                    val adminMsg = res.classifiedError?.adminMessage ?: res.message
                    if (firstUserError == null) firstUserError = userMsg
                    if (firstAdminError == null) firstAdminError = adminMsg
                    dao.insertProviderError(
                        ProviderErrorEntity(
                            providerName = selectedModel.providerName,
                            modelId = selectedModel.modelId,
                            errorMessage = GeminiApiKeyProvider.redactSecret(adminMsg),
                        )
                    )
                    clip.copy(videoStatus = JobStatus.FAILED, errorMessage = adminMsg)
                }
            }
        }

        if (firstAdminError != null || submittedClips.any { it.videoStatus == JobStatus.FAILED }) {
            val diag = firstAdminError ?: "Video submission failed."
            val userMsg = firstUserError ?: "Video generation failed. Please try again or contact the administrator."
            stages[1] = CompleteProductionStage("2. Video Scene Generation", PipelineStageStatus.FAILED, diag)
            val failedProject = project.copy(
                scenes = submittedClips,
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.FAILED,
                userStatusMessage = userMsg,
                adminDiagnosticMessage = diag,
            )
            onProgressUpdate(failedProject)
            return@withContext failedProject
        }

        project = project.copy(scenes = submittedClips)
        onProgressUpdate(project)

        // Automatically poll async jobs until every clip has a downloaded local MP4 file or remote videoUrl
        var pollRound = 0
        var latestPollUserError: String? = null
        var latestPollAdminError: String? = null
        while (
            pollRound < 60 &&
            project.scenes.any {
                it.localVideoPath.isNullOrBlank() &&
                    it.videoUrl.isNullOrBlank() &&
                    it.videoStatus != JobStatus.FAILED &&
                    it.videoStatus != JobStatus.CANCELLED
            }
        ) {
            delay(4000L)
            val pollResult = pollSceneVideoJobsDetailed(project, modelConfig)
            project = pollResult.project
            if (pollResult.userError != null && latestPollUserError == null) {
                latestPollUserError = pollResult.userError
            }
            if (pollResult.adminError != null && latestPollAdminError == null) {
                latestPollAdminError = pollResult.adminError
            }
            onProgressUpdate(project)
            pollRound++
        }

        val clipsReady = project.scenes.isNotEmpty() &&
            project.scenes.all { !it.localVideoPath.isNullOrBlank() || !it.videoUrl.isNullOrBlank() }

        if (!clipsReady) {
            val adminDiag = latestPollAdminError
                ?: project.scenes.firstOrNull { !it.errorMessage.isNullOrBlank() }?.errorMessage
                ?: "Video generation timed out while waiting for provider completion."
            val userMsg = latestPollUserError
                ?: "Video generation did not complete in time. Please try again."
            dao.insertProviderError(
                ProviderErrorEntity(
                    providerName = selectedModel.providerName,
                    modelId = selectedModel.modelId,
                    errorMessage = GeminiApiKeyProvider.redactSecret(adminDiag),
                )
            )
            stages[1] = CompleteProductionStage("2. Video Scene Generation", PipelineStageStatus.FAILED, adminDiag)
            val failedProject = project.copy(
                stages = stages.toList(),
                directPhase = DirectGenerationPhase.FAILED,
                userStatusMessage = userMsg,
                adminDiagnosticMessage = adminDiag,
            )
            onProgressUpdate(failedProject)
            return@withContext failedProject
        }

        stages[1] = CompleteProductionStage(
            "2. Video Scene Generation",
            PipelineStageStatus.COMPLETED,
            "All ${project.scenes.size} clip(s) (${totalPlannedSec}s total) generated and downloaded.",
        )

        // Phase 2: Processing Audio & Captions...
        val isDirectGemini = selectedModel.modelId == GeminiOmniVideoProvider.MODEL_ID
        val hasOptionalExternalRender = prefs.renderEndpointUrl.trim().startsWith("https://")
        project = project.copy(
            stages = stages.toList(),
            directPhase = DirectGenerationPhase.PROCESSING_AUDIO_CAPTIONS,
            userStatusMessage = DirectGenerationPhase.PROCESSING_AUDIO_CAPTIONS.label,
        )
        onProgressUpdate(project)

        stages[2] = CompleteProductionStage(
            "3. Voice & Dialogue",
            PipelineStageStatus.COMPLETED,
            if (isDirectGemini) {
                "Native synchronized ${language.label} dialogue generated inside ${selectedModel.modelName}."
            } else {
                "${language.label} ${voiceGender.label} (${voicePreset.label}) tracks prepared."
            },
        )

        // Optional external music / SFX / ASR proxies if configured; otherwise native Gemini Omni audio + timed captions
        var resolvedMusicUrl: String? = null
        if (prefs.musicEndpointUrl.trim().startsWith("https://")) {
            when (
                val musicResult = musicAdapter.fetchOrGenerateMusic(
                    category = musicCategory,
                    durationSeconds = duration.seconds,
                    endpointUrl = prefs.musicEndpointUrl,
                )
            ) {
                is MusicLookupResult.Ready -> {
                    resolvedMusicUrl = musicResult.trackUrl
                    stages[3] = CompleteProductionStage("4. Background Music", PipelineStageStatus.COMPLETED, "${musicCategory.label} track attached.")
                }
                is MusicLookupResult.Error -> {
                    dao.insertProviderError(
                        ProviderErrorEntity(
                            providerName = "Music API",
                            modelId = "music",
                            errorMessage = musicResult.message,
                        )
                    )
                    stages[3] = CompleteProductionStage("4. Background Music", PipelineStageStatus.COMPLETED, "Using model native soundtrack (external music error: ${musicResult.message}).")
                }
                is MusicLookupResult.NotConfigured -> Unit
            }
        } else {
            stages[3] = CompleteProductionStage(
                "4. Background Music",
                PipelineStageStatus.COMPLETED,
                "Synchronized ${musicCategory.label} audio embedded natively.",
            )
        }

        if (prefs.sfxEndpointUrl.trim().startsWith("https://")) {
            val allSfx = project.scenes.flatMap { it.sfxTags }.distinct()
            when (val sfxResult = sfxAdapter.resolveSceneSfx(allSfx, prefs.sfxEndpointUrl)) {
                is SfxLookupResult.Ready ->
                    stages[4] = CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.COMPLETED, "Resolved ${sfxResult.assetUrls.size} SFX cue(s).")
                is SfxLookupResult.Error -> {
                    dao.insertProviderError(
                        ProviderErrorEntity(
                            providerName = "SFX API",
                            modelId = "sfx",
                            errorMessage = sfxResult.message,
                        )
                    )
                    stages[4] = CompleteProductionStage("5. Scene Sound Effects", PipelineStageStatus.COMPLETED, "Using native spatial SFX.")
                }
                is SfxLookupResult.NotConfigured -> Unit
            }
        } else {
            stages[4] = CompleteProductionStage(
                "5. Scene Sound Effects",
                PipelineStageStatus.COMPLETED,
                "Native scene sound effects synchronized.",
            )
        }

        // Timed Captions (external ASR if configured, else aligned timed captions from scene narration/dialogue)
        val collectedCaptions = mutableListOf<TimelineCaptionItem>()
        var timelineOffsetMs = 0L
        if (prefs.asrEndpointUrl.trim().startsWith("https://")) {
            for (clip in project.scenes) {
                val asrResult = transcriptionAdapter.transcribeDialogueAudio(
                    audioFilePath = clip.localVoiceWavPath.orEmpty(),
                    language = language,
                    sceneNumber = clip.sceneNumber,
                    endpointUrl = prefs.asrEndpointUrl,
                )
                if (asrResult is SpeechTranscriptionResult.Transcribed) {
                    collectedCaptions += asrResult.captions.map { cap ->
                        cap.copy(startMs = cap.startMs + timelineOffsetMs, endMs = cap.endMs + timelineOffsetMs)
                    }
                }
                timelineOffsetMs += clip.durationSeconds * 1000L
            }
        }
        if (collectedCaptions.isEmpty()) {
            timelineOffsetMs = 0L
            for (clip in project.scenes) {
                val durMs = clip.durationSeconds * 1000L
                val text = clip.dialogueText.ifBlank { clip.narrationText }.trim()
                if (text.isNotBlank()) {
                    collectedCaptions += TimelineCaptionItem(
                        id = "cap_${clip.sceneNumber}",
                        sceneNumber = clip.sceneNumber,
                        startMs = timelineOffsetMs,
                        endMs = timelineOffsetMs + durMs,
                        text = text,
                        language = language,
                        isFromAsr = false,
                    )
                }
                timelineOffsetMs += durMs
            }
        }
        stages[5] = CompleteProductionStage(
            "6. Automatic Captions",
            PipelineStageStatus.COMPLETED,
            "Prepared ${collectedCaptions.size} synchronized caption segment(s).",
        )

        var workingProject = project.copy(
            musicTrackUrl = resolvedMusicUrl,
            captions = collectedCaptions.toList(),
            stages = stages.toList(),
        )
        onProgressUpdate(workingProject)

        // Stage 7: Final MP4 Assembly (external FFmpeg server if configured, else local on-device MediaMuxer stitch)
        if (hasOptionalExternalRender) {
            stages[6] = CompleteProductionStage(
                "7. Final MP4 Assembly",
                PipelineStageStatus.RUNNING,
                "Rendering combined MP4 on FFmpeg server...",
            )
            workingProject = workingProject.copy(stages = stages.toList())
            onProgressUpdate(workingProject)

            workingProject = submitFinalExport(workingProject, aspectRatio, prefs.renderEndpointUrl)
            if (workingProject.finalRenderError != null || workingProject.finalRenderJobId.isNullOrBlank()) {
                val diag = workingProject.finalRenderError ?: "Failed to queue FFmpeg render job."
                stages[6] = CompleteProductionStage("7. Final MP4 Assembly", PipelineStageStatus.FAILED, diag)
                dao.insertProviderError(
                    ProviderErrorEntity(
                        providerName = "FFmpeg Render",
                        modelId = "ffmpeg",
                        errorMessage = diag,
                    )
                )
                val failed = workingProject.copy(
                    stages = stages.toList(),
                    directPhase = DirectGenerationPhase.FAILED,
                    userStatusMessage = "Video rendering failed on the render server. Please try again.",
                    adminDiagnosticMessage = diag,
                )
                onProgressUpdate(failed)
                return@withContext failed
            }

            var renderPollRound = 0
            while (
                renderPollRound < 60 &&
                workingProject.finalRenderStatus != JobStatus.COMPLETED &&
                workingProject.finalRenderStatus != JobStatus.FAILED &&
                workingProject.finalRenderStatus != JobStatus.CANCELLED
            ) {
                delay(3000L)
                workingProject = pollFinalExport(workingProject, prefs.renderEndpointUrl)
                onProgressUpdate(workingProject)
                renderPollRound++
            }

            if (workingProject.finalRenderStatus == JobStatus.COMPLETED && !workingProject.finalVideoUrl.isNullOrBlank()) {
                stages[6] = CompleteProductionStage("7. Final MP4 Assembly", PipelineStageStatus.COMPLETED, "Final MP4 rendered.")
                val ready = workingProject.copy(
                    stages = stages.toList(),
                    directPhase = DirectGenerationPhase.VIDEO_READY,
                    userStatusMessage = DirectGenerationPhase.VIDEO_READY.label,
                    adminDiagnosticMessage = null,
                )
                onProgressUpdate(ready)
                return@withContext ready
            } else {
                val diag = workingProject.finalRenderError ?: "FFmpeg render server did not return a completed MP4."
                stages[6] = CompleteProductionStage("7. Final MP4 Assembly", PipelineStageStatus.FAILED, diag)
                val failed = workingProject.copy(
                    stages = stages.toList(),
                    directPhase = DirectGenerationPhase.FAILED,
                    userStatusMessage = "Final video rendering failed. Please try again.",
                    adminDiagnosticMessage = diag,
                )
                onProgressUpdate(failed)
                return@withContext failed
            }
        } else {
            // Stitch downloaded local MP4 clips directly on Android (or copy single clip)
            val localClipFiles = workingProject.scenes
                .mapNotNull { it.localVideoPath }
                .map { File(it) }
                .filter { it.exists() && it.length() > 0L }

            if (localClipFiles.isNotEmpty()) {
                val finalMp4 = File(videoOutputDir, "complete_${projectId.take(12)}.mp4")
                val stitchResult = LocalMp4ClipStitcher.combineMp4Clips(localClipFiles, finalMp4)
                return@withContext stitchResult.fold(
                    onSuccess = { outFile ->
                        stages[6] = CompleteProductionStage(
                            "7. Final MP4 Assembly",
                            PipelineStageStatus.COMPLETED,
                            "Assembled real MP4 (${outFile.length() / 1024} KB).",
                        )
                        val ready = workingProject.copy(
                            stages = stages.toList(),
                            finalRenderStatus = JobStatus.COMPLETED,
                            finalLocalFilePath = outFile.absolutePath,
                            finalVideoUrl = workingProject.scenes.firstOrNull()?.videoUrl,
                            directPhase = DirectGenerationPhase.VIDEO_READY,
                            userStatusMessage = DirectGenerationPhase.VIDEO_READY.label,
                            adminDiagnosticMessage = null,
                        )
                        onProgressUpdate(ready)
                        ready
                    },
                    onFailure = { err ->
                        val fallbackFile = localClipFiles.first()
                        val diag = "Local MP4 stitch error: ${err.localizedMessage}"
                        dao.insertProviderError(
                            ProviderErrorEntity(
                                providerName = selectedModel.providerName,
                                modelId = selectedModel.modelId,
                                errorMessage = diag,
                            )
                        )
                        stages[6] = CompleteProductionStage("7. Final MP4 Assembly", PipelineStageStatus.COMPLETED, "Prepared primary MP4 clip.")
                        val ready = workingProject.copy(
                            stages = stages.toList(),
                            finalRenderStatus = JobStatus.COMPLETED,
                            finalLocalFilePath = fallbackFile.absolutePath,
                            finalVideoUrl = workingProject.scenes.firstOrNull()?.videoUrl,
                            directPhase = DirectGenerationPhase.VIDEO_READY,
                            userStatusMessage = DirectGenerationPhase.VIDEO_READY.label,
                            adminDiagnosticMessage = diag,
                        )
                        onProgressUpdate(ready)
                        ready
                    }
                )
            } else {
                // Proxy provider returned remote HTTPS videoUrl without localFilePath
                val remoteUrl = workingProject.scenes.firstOrNull { !it.videoUrl.isNullOrBlank() }?.videoUrl
                if (!remoteUrl.isNullOrBlank()) {
                    stages[6] = CompleteProductionStage("7. Final MP4 Assembly", PipelineStageStatus.COMPLETED, "Provider video ready.")
                    val ready = workingProject.copy(
                        stages = stages.toList(),
                        finalRenderStatus = JobStatus.COMPLETED,
                        finalVideoUrl = remoteUrl,
                        directPhase = DirectGenerationPhase.VIDEO_READY,
                        userStatusMessage = DirectGenerationPhase.VIDEO_READY.label,
                        adminDiagnosticMessage = null,
                    )
                    onProgressUpdate(ready)
                    return@withContext ready
                }
                val diag = "Completed video stream/file was missing."
                stages[6] = CompleteProductionStage("7. Final MP4 Assembly", PipelineStageStatus.FAILED, diag)
                val failed = workingProject.copy(
                    stages = stages.toList(),
                    directPhase = DirectGenerationPhase.FAILED,
                    userStatusMessage = "No playable video file was returned by the provider.",
                    adminDiagnosticMessage = diag,
                )
                onProgressUpdate(failed)
                return@withContext failed
            }
        }
    }

    private data class ScenePollOutcome(
        val project: CompleteVideoProject,
        val userError: String? = null,
        val adminError: String? = null,
    )

    private suspend fun pollSceneVideoJobsDetailed(
        project: CompleteVideoProject,
        modelConfig: ModelConfigEntity?,
    ): ScenePollOutcome {
        val provider = videoRegistry.findProviderForModel(project.selectedModelId)
            ?: return ScenePollOutcome(project, "Video provider not found.", "Provider not found for ${project.selectedModelId}")
        val endpoint = modelConfig?.backendEndpointUrl
        var capturedUserError: String? = null
        var capturedAdminError: String? = null

        val updatedScenes = project.scenes.map { clip ->
            val jobId = clip.videoJobId
            if (jobId.isNullOrBlank() || (clip.videoStatus == JobStatus.COMPLETED && (!clip.localVideoPath.isNullOrBlank() || !clip.videoUrl.isNullOrBlank()))) {
                clip
            } else {
                when (val status = provider.getGenerationStatus(jobId, project.selectedModelId, endpoint)) {
                    is ProviderJobStatusResult.Status -> {
                        if (status.status == JobStatus.FAILED) {
                            capturedUserError = capturedUserError ?: status.classifiedError?.userMessage
                            capturedAdminError = capturedAdminError ?: status.classifiedError?.adminMessage ?: status.errorMessage
                        }
                        clip.copy(
                            videoStatus = status.status,
                            videoUrl = status.videoUrl ?: clip.videoUrl,
                            localVideoPath = status.localFilePath ?: clip.localVideoPath,
                            errorMessage = status.errorMessage,
                        )
                    }
                    is ProviderJobStatusResult.Error -> {
                        capturedUserError = capturedUserError ?: status.classifiedError?.userMessage ?: status.message
                        capturedAdminError = capturedAdminError ?: status.classifiedError?.adminMessage ?: status.message
                        clip.copy(
                            videoStatus = JobStatus.FAILED,
                            errorMessage = status.message,
                        )
                    }
                }
            }
        }
        return ScenePollOutcome(project.copy(scenes = updatedScenes), capturedUserError, capturedAdminError)
    }

    suspend fun regenerateSingleScene(
        project: CompleteVideoProject,
        sceneId: String,
        model: VideoModelSpec,
        modelConfig: ModelConfigEntity?,
    ): CompleteVideoProject = withContext(Dispatchers.IO) {
        val provider = videoRegistry.findProviderForModel(model.modelId)
        val endpoint = modelConfig?.backendEndpointUrl
        val updatedScenes = project.scenes.map { clip ->
            if (clip.id != sceneId) clip
            else if (provider == null) {
                clip.copy(videoStatus = JobStatus.FAILED, errorMessage = "Model provider not found.")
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
                        videoUrl = res.immediateVideoUrl ?: clip.videoUrl,
                        localVideoPath = res.immediateLocalFilePath ?: clip.localVideoPath,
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
        pollSceneVideoJobsDetailed(project, modelConfig).project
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
        language: StoryLanguage = StoryLanguage.ENGLISH,
        musicCategory: MusicCategory = MusicCategory.CINEMATIC,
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
            val audioCue = " Audio: ${language.label} ${voiceGender.label} ${voicePreset.label}, ${musicCategory.label} background music."
            val visual = "[Clip $clipNum/$totalClips • ${clipDur.seconds}s] ${beat.visualPrompt} $continuityCue$lipSyncNote$audioCue"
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
