package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiRepository
import com.example.ai.AiStoryBreakdownResult
import com.example.ai.GeminiTextAiRepository
import com.example.data.local.CreationEntity
import com.example.data.local.GenerationJobEntity
import com.example.data.local.ModelConfigEntity
import com.example.data.local.ProviderErrorEntity
import com.example.data.local.StudioDatabase
import com.example.data.local.UserEntity
import com.example.data.preferences.StudioPreferences
import com.example.data.preferences.StudioPrefsSnapshot
import com.example.data.repository.PreparedImage
import com.example.data.repository.StudioRepository
import com.example.model.AspectRatioOption
import com.example.model.AudioMixerSettings
import com.example.model.CaptionStyleConfig
import com.example.model.CompleteVideoProject
import com.example.model.DetailedVideoPrompt
import com.example.model.DirectGenerationPhase
import com.example.model.DurationOption
import com.example.model.GenerationType
import com.example.model.JobStatus
import com.example.model.ModelAvailability
import com.example.model.MusicCategory
import com.example.model.PipelineStageStatus
import com.example.model.SfxCategory
import com.example.model.StoryLanguage
import com.example.model.StoryScene
import com.example.model.TimelineCaptionItem
import com.example.model.TimelineSceneClip
import com.example.model.VideoModelSpec
import com.example.model.VideoStyle
import com.example.model.VoiceStylePreset
import com.example.production.CompleteVideoOrchestrator
import com.example.production.ServerFfmpegRenderMixerAdapter
import com.example.production.ServerMusicProviderAdapter
import com.example.production.ServerSoundEffectsAdapter
import com.example.production.ServerSpeechTranscriptionAdapter
import com.example.tts.StudioTtsManager
import com.example.tts.TtsUiStatus
import com.example.tts.TtsVoiceOption
import com.example.tts.VoiceGender
import com.example.util.NetworkMonitor
import com.example.video.AdminApiDiagnosticRunner
import com.example.video.ApiDiagnosticReport
import com.example.video.GeminiApiKeyProvider
import com.example.video.GeminiOmniVideoProvider
import com.example.video.VideoProviderRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val videoOutputDir = File(application.filesDir, "videos").apply { mkdirs() }
    private val database = StudioDatabase.getInstance(application)
    private val preferences = StudioPreferences(application)
    private val registry = VideoProviderRegistry(videoStorageDir = videoOutputDir)
    private val repository = StudioRepository(
        context = application,
        dao = database.studioDao(),
        preferences = preferences,
        registry = registry,
    )
    private val aiRepository: AiRepository = GeminiTextAiRepository()
    private val orchestrator = CompleteVideoOrchestrator(
        aiRepository = aiRepository,
        videoRegistry = registry,
        musicAdapter = ServerMusicProviderAdapter(),
        sfxAdapter = ServerSoundEffectsAdapter(),
        transcriptionAdapter = ServerSpeechTranscriptionAdapter(),
        renderMixerAdapter = ServerFfmpegRenderMixerAdapter(),
        dao = database.studioDao(),
        videoOutputDir = videoOutputDir,
    )
    private val diagnosticRunner = AdminApiDiagnosticRunner(cacheDir = application.cacheDir)
    private val networkMonitor = NetworkMonitor(application)
    val ttsManager = StudioTtsManager(application)

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

    val prefs: StateFlow<StudioPrefsSnapshot> = repository.prefsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StudioPrefsSnapshot(),
    )

    val currentUser: StateFlow<UserEntity?> = prefs
        .flatMapLatest { snapshot ->
            val uid = snapshot.currentUserId
            if (uid.isNullOrBlank()) flowOf(null) else repository.observeUser(uid)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    val creations: StateFlow<List<CreationEntity>> = prefs
        .flatMapLatest { snapshot ->
            val uid = snapshot.currentUserId
            if (uid.isNullOrBlank()) flowOf(emptyList()) else repository.observeCreations(uid)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val userJobs: StateFlow<List<GenerationJobEntity>> = prefs
        .flatMapLatest { snapshot ->
            val uid = snapshot.currentUserId
            if (uid.isNullOrBlank()) flowOf(emptyList()) else repository.observeJobsForUser(uid)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val modelConfigs: StateFlow<List<ModelConfigEntity>> = repository.modelConfigsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val allJobs: StateFlow<List<GenerationJobEntity>> = repository.allJobsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val providerErrors: StateFlow<List<ProviderErrorEntity>> = repository.providerErrorsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val ttsStatus: StateFlow<TtsUiStatus> = ttsManager.status
    val ttsVoices: StateFlow<List<TtsVoiceOption>> = ttsManager.availableVoices

    val allModels: List<VideoModelSpec> = registry.allModels
    val isFirebaseAiConnected: Boolean = aiRepository.isLiveAiConfigured

    // Selected studio model shared across creation screens
    private val _selectedModelId = MutableStateFlow("")
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    // Draft prompt passed from Prompt Generator -> Text-to-Video
    private val _draftTextToVideoPrompt = MutableStateFlow("")
    val draftTextToVideoPrompt: StateFlow<String> = _draftTextToVideoPrompt.asStateFlow()

    // Auth UI State
    private val _authMessage = MutableStateFlow<String?>(null)
    val authMessage: StateFlow<String?> = _authMessage.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    // Prompt Generator state
    private val _generatedPrompt = MutableStateFlow<DetailedVideoPrompt?>(null)
    val generatedPrompt: StateFlow<DetailedVideoPrompt?> = _generatedPrompt.asStateFlow()

    // Story-to-Video state
    private val _storyBreakdown = MutableStateFlow<AiStoryBreakdownResult?>(null)
    val storyBreakdown: StateFlow<AiStoryBreakdownResult?> = _storyBreakdown.asStateFlow()

    // Image upload state
    private val _preparedImage = MutableStateFlow<PreparedImage?>(null)
    val preparedImage: StateFlow<PreparedImage?> = _preparedImage.asStateFlow()

    private val _imageUploadError = MutableStateFlow<String?>(null)
    val imageUploadError: StateFlow<String?> = _imageUploadError.asStateFlow()

    // Action feedback
    private val _studioError = MutableStateFlow<String?>(null)
    val studioError: StateFlow<String?> = _studioError.asStateFlow()

    private val _studioNotice = MutableStateFlow<String?>(null)
    val studioNotice: StateFlow<String?> = _studioNotice.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeededDefaults()
        }
    }

    fun clearFeedback() {
        _authError.value = null
        _authMessage.value = null
        _studioError.value = null
        _studioNotice.value = null
        _imageUploadError.value = null
    }

    fun selectModel(modelId: String) {
        _selectedModelId.value = modelId
        viewModelScope.launch {
            preferences.updateGenerationPreferences(modelId = modelId)
        }
    }

    fun updateGenerationPreferences(
        modelId: String? = null,
        language: StoryLanguage? = null,
        aspectRatio: AspectRatioOption? = null,
        duration: DurationOption? = null,
        visualStyle: VideoStyle? = null,
        voiceGender: VoiceGender? = null,
        voicePreset: VoiceStylePreset? = null,
        musicCategory: MusicCategory? = null,
        lipSyncEnabled: Boolean? = null,
    ) {
        viewModelScope.launch {
            preferences.updateGenerationPreferences(
                modelId = modelId,
                language = language?.name,
                aspectRatioCode = aspectRatio?.code,
                durationSeconds = duration?.seconds,
                visualStyle = visualStyle?.name,
                voiceGender = voiceGender?.name,
                voicePreset = voicePreset?.name,
                musicCategory = musicCategory?.name,
                lipSync = lipSyncEnabled,
            )
        }
    }

    fun getSelectedModel(): VideoModelSpec =
        registry.findModelSpec(_selectedModelId.value) ?: registry.allModels.first()

    fun availabilityFor(modelId: String, configs: List<ModelConfigEntity>): ModelAvailability {
        val cfg = configs.firstOrNull { it.modelId == modelId }
        val isDirectGemini = modelId == GeminiOmniVideoProvider.MODEL_ID && GeminiApiKeyProvider.isConfigured()
        return when {
            cfg != null && !cfg.isEnabled -> ModelAvailability.DISABLED_BY_ADMIN
            isDirectGemini -> ModelAvailability.AVAILABLE
            cfg != null && cfg.isApiConfigured && cfg.backendEndpointUrl.startsWith("https://") -> ModelAvailability.AVAILABLE
            else -> ModelAvailability.NOT_CONFIGURED
        }
    }

    // --- Authentication ---

    fun login(email: String, password: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            clearFeedback()
            repository.login(email, password)
                .onSuccess { onSuccess() }
                .onFailure { _authError.value = it.message ?: "Login failed." }
        }
    }

    fun signUp(
        displayName: String,
        email: String,
        password: String,
        makeAdmin: Boolean,
        onSuccess: () -> Unit,
    ) {
        viewModelScope.launch {
            clearFeedback()
            repository.signUp(displayName, email, password, makeAdmin)
                .onSuccess { onSuccess() }
                .onFailure { _authError.value = it.message ?: "Sign up failed." }
        }
    }

    fun enterDemoMode(asAdmin: Boolean, onSuccess: () -> Unit) {
        viewModelScope.launch {
            clearFeedback()
            repository.enterDemoMode(asAdmin)
            onSuccess()
        }
    }

    fun resetPassword(email: String, newPassword: String) {
        viewModelScope.launch {
            clearFeedback()
            repository.resetPassword(email, newPassword)
                .onSuccess { _authMessage.value = "Local account password updated." }
                .onFailure { _authError.value = it.message ?: "Password reset failed." }
        }
    }

    fun logout(onLoggedOut: () -> Unit) {
        viewModelScope.launch {
            repository.logout()
            onLoggedOut()
        }
    }

    // --- AI Prompt & Story Tools ---

    fun enhancePrompt(rawPrompt: String, style: VideoStyle, onEnhanced: (String) -> Unit) {
        viewModelScope.launch {
            val result = aiRepository.enhanceVideoPrompt(rawPrompt, style)
            onEnhanced(result.enhancedPrompt)
            _studioNotice.value = result.notice
        }
    }

    fun generateDetailedPrompt(idea: String, style: VideoStyle, durationSeconds: Int) {
        viewModelScope.launch {
            clearFeedback()
            if (idea.isBlank()) {
                _studioError.value = "Please enter an idea to expand into a prompt."
                return@launch
            }
            _generatedPrompt.value = aiRepository.generateDetailedPrompt(idea, style, durationSeconds)
        }
    }

    fun sendPromptToTextToVideo(prompt: String) {
        _draftTextToVideoPrompt.value = prompt
    }

    fun updateDraftTextToVideoPrompt(prompt: String) {
        _draftTextToVideoPrompt.value = prompt
    }

    fun analyzeStory(story: String, language: StoryLanguage, style: VideoStyle) {
        viewModelScope.launch {
            clearFeedback()
            if (story.trim().length < 10) {
                _studioError.value = "Please enter a story (at least 10 characters) to break into scenes."
                return@launch
            }
            _storyBreakdown.value = aiRepository.breakStoryIntoScenes(story, language, style)
        }
    }

    // --- Image Upload ---

    fun onImagePicked(uri: Uri) {
        viewModelScope.launch {
            _imageUploadError.value = null
            repository.prepareImageUpload(uri)
                .onSuccess { _preparedImage.value = it }
                .onFailure {
                    _preparedImage.value = null
                    _imageUploadError.value = it.message ?: "Failed to load selected image."
                }
        }
    }

    fun clearPickedImage() {
        _preparedImage.value = null
        _imageUploadError.value = null
    }

    // --- Video Generation Submissions ---

    fun submitTextToVideo(
        title: String,
        prompt: String,
        negativePrompt: String,
        model: VideoModelSpec,
        style: VideoStyle,
        aspectRatio: AspectRatioOption,
        duration: DurationOption,
        onJobCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            clearFeedback()
            val uid = prefs.value.currentUserId
            if (uid.isNullOrBlank()) {
                _studioError.value = "Please sign in or enter Demo Mode first."
                return@launch
            }
            if (!isOnline.value) {
                _studioError.value = "Internet connection required for AI video generation. Save as a draft instead."
                return@launch
            }
            if (prompt.trim().length < 5) {
                _studioError.value = "Please enter a descriptive prompt (at least 5 characters)."
                return@launch
            }
            repository.submitTextToVideo(
                userId = uid,
                title = title,
                prompt = prompt,
                negativePrompt = negativePrompt,
                model = model,
                style = style,
                aspectRatio = aspectRatio,
                duration = duration,
            ).onSuccess { jobId ->
                onJobCreated(jobId)
            }.onFailure { err ->
                _studioError.value = err.message ?: "Video generation could not start."
            }
        }
    }

    fun submitImageToVideo(
        title: String,
        animationPrompt: String,
        model: VideoModelSpec,
        duration: DurationOption,
        onJobCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            clearFeedback()
            val uid = prefs.value.currentUserId
            if (uid.isNullOrBlank()) {
                _studioError.value = "Please sign in or enter Demo Mode first."
                return@launch
            }
            if (!isOnline.value) {
                _studioError.value = "Internet connection required for Image-to-Video generation. Save as a draft instead."
                return@launch
            }
            val image = _preparedImage.value
            if (image == null) {
                _studioError.value = "Please upload a JPG, PNG, or WEBP image first."
                return@launch
            }
            if (animationPrompt.trim().length < 3) {
                _studioError.value = "Please enter animation instructions."
                return@launch
            }
            repository.submitImageToVideo(
                userId = uid,
                title = title,
                animationPrompt = animationPrompt,
                preparedImage = image,
                model = model,
                duration = duration,
            ).onSuccess { jobId ->
                onJobCreated(jobId)
            }.onFailure { err ->
                _studioError.value = err.message ?: "Image-to-Video generation could not start."
            }
        }
    }

    fun generateStoryScene(
        scene: StoryScene,
        model: VideoModelSpec,
        style: VideoStyle,
        onJobCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            clearFeedback()
            val uid = prefs.value.currentUserId ?: return@launch
            if (!isOnline.value) {
                _studioError.value = "Internet connection required to generate story scenes."
                return@launch
            }
            val duration = model.supportedDurations.firstOrNull() ?: DurationOption.SEC_5
            val ratio = model.supportedAspectRatios.firstOrNull() ?: AspectRatioOption.LANDSCAPE_16_9
            repository.submitTextToVideo(
                userId = uid,
                title = scene.title,
                prompt = scene.visualPrompt,
                negativePrompt = "",
                model = model,
                style = style,
                aspectRatio = ratio,
                duration = duration,
            ).onSuccess { jobId ->
                onJobCreated(jobId)
            }.onFailure { err ->
                _studioError.value = err.message ?: "Scene generation failed."
            }
        }
    }

    fun saveDraft(
        title: String,
        prompt: String,
        negativePrompt: String,
        generationType: GenerationType,
        model: VideoModelSpec,
        style: VideoStyle,
        aspectRatio: AspectRatioOption,
        duration: DurationOption,
        thumbnailUri: String? = null,
    ) {
        viewModelScope.launch {
            clearFeedback()
            val uid = prefs.value.currentUserId ?: return@launch
            repository.saveProjectDraft(
                userId = uid,
                title = title,
                prompt = prompt,
                negativePrompt = negativePrompt,
                generationType = generationType,
                model = model,
                style = style,
                aspectRatio = aspectRatio,
                duration = duration,
                thumbnailUri = thumbnailUri,
            )
            _studioNotice.value = "Draft saved locally for offline access."
        }
    }

    // --- Job & Creation Observation ---

    fun observeJob(jobId: String) = repository.observeJob(jobId)

    fun observeCreation(creationId: String) = repository.observeCreation(creationId)

    fun refreshJob(jobId: String) {
        viewModelScope.launch {
            clearFeedback()
            repository.refreshJobStatus(jobId)
                .onFailure { _studioError.value = it.message }
        }
    }

    fun cancelJob(jobId: String) {
        viewModelScope.launch {
            repository.cancelJob(jobId)
            _studioNotice.value = "Generation job cancelled."
        }
    }

    fun saveToLibrary(creationId: String) {
        viewModelScope.launch {
            repository.saveCreationToLibrary(creationId)
            _studioNotice.value = "Saved to My Creations."
        }
    }

    fun deleteCreation(creationId: String) {
        viewModelScope.launch {
            repository.deleteCreation(creationId)
            _studioNotice.value = "Project deleted."
        }
    }

    // --- Settings & Admin ---

    fun updateSettings(
        offlineCacheEnabled: Boolean? = null,
        autoEnhancePrompts: Boolean? = null,
        preferredAspectRatio: String? = null,
    ) {
        viewModelScope.launch {
            repository.updateAppSettings(offlineCacheEnabled, autoEnhancePrompts, preferredAspectRatio)
        }
    }

    fun adminSaveModelConfig(modelId: String, isEnabled: Boolean, backendEndpointUrl: String) {
        viewModelScope.launch {
            clearFeedback()
            val uid = prefs.value.currentUserId ?: return@launch
            repository.updateModelConfiguration(uid, modelId, isEnabled, backendEndpointUrl)
                .onSuccess { _studioNotice.value = "Provider configuration saved." }
                .onFailure { _studioError.value = it.message ?: "Admin update failed." }
        }
    }

    fun adminUpdateDailyLimit(limit: Int) {
        viewModelScope.launch {
            clearFeedback()
            val uid = prefs.value.currentUserId ?: return@launch
            repository.updateDailyFreeLimit(uid, limit)
                .onSuccess { _studioNotice.value = "Daily free limit updated to $limit." }
                .onFailure { _studioError.value = it.message }
        }
    }

    fun adminResetQuota() {
        viewModelScope.launch {
            val uid = prefs.value.currentUserId ?: return@launch
            repository.resetQuotaCounter(uid)
                .onSuccess { _studioNotice.value = "Today's usage counter reset." }
                .onFailure { _studioError.value = it.message }
        }
    }

    fun adminClearErrors() {
        viewModelScope.launch {
            val uid = prefs.value.currentUserId ?: return@launch
            repository.clearProviderErrors(uid)
                .onSuccess { _studioNotice.value = "Error logs cleared." }
                .onFailure { _studioError.value = it.message }
        }
    }

    // Complete Video Maker & Timeline Editor State
    private val _completeProject = MutableStateFlow<CompleteVideoProject?>(null)
    val completeProject: StateFlow<CompleteVideoProject?> = _completeProject.asStateFlow()

    private val _isRunningCompletePipeline = MutableStateFlow(false)
    val isRunningCompletePipeline: StateFlow<Boolean> = _isRunningCompletePipeline.asStateFlow()

    fun generateCompleteVideo(
        prompt: String,
        language: StoryLanguage,
        duration: DurationOption,
        aspectRatio: AspectRatioOption,
        visualStyle: VideoStyle,
        voiceGender: VoiceGender,
        voicePreset: VoiceStylePreset,
        lipSyncEnabled: Boolean,
        musicCategory: MusicCategory,
        model: VideoModelSpec,
    ) {
        viewModelScope.launch {
            clearFeedback()
            if (prompt.trim().length < 5) {
                _studioError.value = "Please enter a video idea or story (at least 5 characters)."
                return@launch
            }
            _isRunningCompletePipeline.value = true
            try {
                val config = modelConfigs.value.firstOrNull { it.modelId == model.modelId }
                val result = orchestrator.runFullProductionPipeline(
                    prompt = prompt,
                    language = language,
                    duration = duration,
                    aspectRatio = aspectRatio,
                    visualStyle = visualStyle,
                    voiceGender = voiceGender,
                    voicePreset = voicePreset,
                    lipSyncEnabled = lipSyncEnabled,
                    musicCategory = musicCategory,
                    selectedModel = model,
                    modelConfig = config,
                    prefs = prefs.value,
                    onProgressUpdate = { updated -> _completeProject.value = updated },
                )
                _completeProject.value = result
                val readyUrl = result.finalVideoUrl
                val readyLocal = result.finalLocalFilePath
                val uid = prefs.value.currentUserId
                if (
                    result.directPhase == DirectGenerationPhase.VIDEO_READY &&
                    (!readyLocal.isNullOrBlank() || !readyUrl.isNullOrBlank()) &&
                    !uid.isNullOrBlank()
                ) {
                    repository.saveCompletedDirectVideo(
                        userId = uid,
                        title = result.title,
                        prompt = result.sourcePrompt,
                        model = model,
                        style = visualStyle,
                        aspectRatio = aspectRatio,
                        duration = duration,
                        videoUrl = readyUrl,
                        localFilePath = readyLocal,
                    )
                }
            } finally {
                _isRunningCompletePipeline.value = false
            }
        }
    }

    private val _apiDiagnosticReport = MutableStateFlow<ApiDiagnosticReport?>(null)
    val apiDiagnosticReport: StateFlow<ApiDiagnosticReport?> = _apiDiagnosticReport.asStateFlow()

    private val _isRunningApiTest = MutableStateFlow(false)
    val isRunningApiTest: StateFlow<Boolean> = _isRunningApiTest.asStateFlow()

    fun adminRunApiTest(includeLiveVideo: Boolean) {
        viewModelScope.launch {
            clearFeedback()
            if (currentUser.value?.role != "ADMIN") {
                _studioError.value = "Admin role required to run API diagnostics."
                return@launch
            }
            _isRunningApiTest.value = true
            try {
                val report = diagnosticRunner.runDiagnostics(includeLiveVideoGeneration = includeLiveVideo)
                _apiDiagnosticReport.value = report
                report.checks.filter { !it.passed }.forEach { check ->
                    database.studioDao().insertProviderError(
                        ProviderErrorEntity(
                            providerName = "API Diagnostic",
                            modelId = GeminiOmniVideoProvider.MODEL_ID,
                            errorMessage = "${check.stepName}: ${check.detail}",
                        )
                    )
                }
            } finally {
                _isRunningApiTest.value = false
            }
        }
    }

    fun pollCompleteSceneJobs() {
        val current = _completeProject.value ?: return
        viewModelScope.launch {
            val cfg = modelConfigs.value.firstOrNull { it.modelId == current.selectedModelId }
            var polled = orchestrator.pollSceneVideoJobs(current, cfg)
            val renderUrl = prefs.value.renderEndpointUrl
            val allClipsReady = polled.scenes.isNotEmpty() && polled.scenes.all { !it.videoUrl.isNullOrBlank() }
            if (allClipsReady && polled.finalRenderJobId.isNullOrBlank() && renderUrl.startsWith("https://")) {
                polled = orchestrator.submitFinalExport(polled, polled.aspectRatio, renderUrl)
                val updatedStages = polled.stages.map { stage ->
                    if (stage.stageName.startsWith("7.")) {
                        if (polled.finalRenderError == null) {
                            stage.copy(
                                status = PipelineStageStatus.RUNNING,
                                detail = "Render job ${polled.finalRenderJobId} queued on FFmpeg server.",
                            )
                        } else {
                            stage.copy(
                                status = PipelineStageStatus.FAILED,
                                detail = polled.finalRenderError ?: "Render failed.",
                            )
                        }
                    } else stage
                }
                polled = polled.copy(stages = updatedStages)
            }
            _completeProject.value = polled
        }
    }

    fun regenerateCompleteScene(sceneId: String) {
        val current = _completeProject.value ?: return
        val model = registry.findModelSpec(current.selectedModelId) ?: registry.allModels.first()
        viewModelScope.launch {
            val cfg = modelConfigs.value.firstOrNull { it.modelId == model.modelId }
            _completeProject.value = orchestrator.regenerateSingleScene(current, sceneId, model, cfg)
        }
    }

    fun moveCompleteScene(sceneId: String, delta: Int) {
        val current = _completeProject.value ?: return
        val list = current.scenes.toMutableList()
        val index = list.indexOfFirst { it.id == sceneId }
        val target = index + delta
        if (index >= 0 && target in list.indices) {
            val moved = list.removeAt(index)
            list.add(target, moved)
            val renumbered = list.mapIndexed { idx, clip -> clip.copy(sceneNumber = idx + 1) }
            _completeProject.value = current.copy(scenes = renumbered)
        }
    }

    fun updateSceneContent(
        sceneId: String,
        dialogue: String,
        narration: String,
        sfxTags: List<SfxCategory>,
    ) {
        val current = _completeProject.value ?: return
        _completeProject.value = current.copy(
            scenes = current.scenes.map { clip ->
                if (clip.id == sceneId) {
                    clip.copy(
                        dialogueText = dialogue,
                        narrationText = narration,
                        sfxTags = sfxTags,
                    )
                } else clip
            }
        )
    }

    fun previewSceneVoice(clip: TimelineSceneClip) {
        val current = _completeProject.value ?: return
        val voice = ttsVoices.value.firstOrNull {
            it.language == current.language && it.gender == clip.voiceGender
        } ?: TtsVoiceOption(
            id = "${current.language.localeTag}_${clip.voiceGender.name.lowercase()}",
            displayName = "${current.language.label} ${clip.voiceGender.label}",
            language = current.language,
            gender = clip.voiceGender,
            systemVoiceName = null,
        )
        val spoken = clip.dialogueText.ifBlank { clip.narrationText }
        ttsManager.speakPreview(spoken, voice)
    }

    fun exportSceneVoiceWav(clip: TimelineSceneClip) {
        val current = _completeProject.value ?: return
        val voice = ttsVoices.value.firstOrNull {
            it.language == current.language && it.gender == clip.voiceGender
        } ?: TtsVoiceOption(
            id = "${current.language.localeTag}_${clip.voiceGender.name.lowercase()}",
            displayName = "${current.language.label} ${clip.voiceGender.label}",
            language = current.language,
            gender = clip.voiceGender,
            systemVoiceName = null,
        )
        val spoken = clip.dialogueText.ifBlank { clip.narrationText }
        ttsManager.exportToWav(spoken, voice)
    }

    fun updateCompleteMusicCategory(category: MusicCategory) {
        val current = _completeProject.value ?: return
        _completeProject.value = current.copy(musicCategory = category)
    }

    fun updateCompleteMixer(mixer: AudioMixerSettings) {
        val current = _completeProject.value ?: return
        _completeProject.value = current.copy(mixer = mixer)
    }

    fun createEditableCaptionDraftsFromDialogue() {
        val current = _completeProject.value ?: return
        var cursorMs = 0L
        val drafts = current.scenes.map { clip ->
            val durMs = clip.durationSeconds * 1000L
            val item = TimelineCaptionItem(
                id = UUID.randomUUID().toString(),
                sceneNumber = clip.sceneNumber,
                startMs = cursorMs,
                endMs = cursorMs + durMs,
                text = clip.dialogueText.ifBlank { clip.narrationText },
                language = current.language,
                isFromAsr = false,
            )
            cursorMs += durMs
            item
        }.filter { it.text.isNotBlank() }
        _completeProject.value = current.copy(captions = drafts)
    }

    fun updateCaptionText(captionId: String, text: String) {
        val current = _completeProject.value ?: return
        _completeProject.value = current.copy(
            captions = current.captions.map { if (it.id == captionId) it.copy(text = text) else it }
        )
    }

    fun updateCaptionStyle(style: CaptionStyleConfig) {
        val current = _completeProject.value ?: return
        _completeProject.value = current.copy(captionStyle = style)
    }

    fun submitFinalCompleteExport(exportAspectRatio: AspectRatioOption) {
        val current = _completeProject.value ?: return
        viewModelScope.launch {
            clearFeedback()
            _completeProject.value = orchestrator.submitFinalExport(
                project = current,
                exportAspectRatio = exportAspectRatio,
                renderEndpointUrl = prefs.value.renderEndpointUrl,
            )
        }
    }

    fun pollFinalCompleteExport() {
        val current = _completeProject.value ?: return
        viewModelScope.launch {
            val polled = orchestrator.pollFinalExport(
                project = current,
                renderEndpointUrl = prefs.value.renderEndpointUrl,
            )
            val updatedStages = polled.stages.map { stage ->
                if (!stage.stageName.startsWith("7.")) stage
                else when {
                    !polled.finalVideoUrl.isNullOrBlank() -> stage.copy(
                        status = PipelineStageStatus.COMPLETED,
                        detail = "Final MP4 ready to preview and download.",
                    )
                    polled.finalRenderStatus == JobStatus.FAILED -> stage.copy(
                        status = PipelineStageStatus.FAILED,
                        detail = polled.finalRenderError ?: "Render failed.",
                    )
                    else -> stage
                }
            }
            _completeProject.value = polled.copy(stages = updatedStages)
        }
    }

    fun adminSaveProductionEndpoints(
        musicUrl: String,
        sfxUrl: String,
        asrUrl: String,
        renderUrl: String,
    ) {
        viewModelScope.launch {
            clearFeedback()
            val uid = prefs.value.currentUserId ?: return@launch
            val user = currentUser.value
            if (user?.role != "ADMIN") {
                _studioError.value = "Admin role required to update media backend endpoints."
                return@launch
            }
            val urls = listOf(musicUrl, sfxUrl, asrUrl, renderUrl).map { it.trim() }
            if (urls.any { it.isNotEmpty() && !it.startsWith("https://") }) {
                _studioError.value = "All configured media service endpoints must start with https://"
                return@launch
            }
            preferences.updateProductionEndpoints(musicUrl, sfxUrl, asrUrl, renderUrl)
            _studioNotice.value = "Media production endpoints saved."
        }
    }

    override fun onCleared() {
        super.onCleared()
        networkMonitor.unregister()
        ttsManager.release()
    }
}
