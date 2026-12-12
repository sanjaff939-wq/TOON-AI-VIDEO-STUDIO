package com.example.ui.screens

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.preferences.StudioPrefsSnapshot
import com.example.model.AspectRatioOption
import com.example.model.CompleteVideoProject
import com.example.model.DirectGenerationPhase
import com.example.model.DurationOption
import com.example.model.JobStatus
import com.example.model.ModelAvailability
import com.example.model.MusicCategory
import com.example.model.StoryLanguage
import com.example.model.VideoModelSpec
import com.example.model.VideoStyle
import com.example.model.VoiceStylePreset
import com.example.production.LocalMp4ClipStitcher
import com.example.production.VideoSettingsValidator
import com.example.tts.VoiceGender
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioBackground
import com.example.ui.components.StudioGlassCard
import com.example.ui.components.StudioPrimaryButton
import com.example.ui.components.StudioSecondaryButton
import com.example.ui.components.StudioTopBar
import com.example.ui.theme.StudioCyanBright
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioWarning
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompleteVideoMakerScreen(
    models: List<VideoModelSpec>,
    selectedModel: VideoModelSpec,
    prefs: StudioPrefsSnapshot,
    availabilityFor: (String) -> ModelAvailability,
    isAdmin: Boolean,
    initialPrompt: String = "",
    completeProject: CompleteVideoProject?,
    isRunningPipeline: Boolean,
    isOnline: Boolean,
    studioError: String?,
    onSelectModel: (String) -> Unit,
    onPromptChange: (String) -> Unit = {},
    onSavePreferences: (
        modelId: String?,
        language: StoryLanguage?,
        aspectRatio: AspectRatioOption?,
        duration: DurationOption?,
        style: VideoStyle?,
        voiceGender: VoiceGender?,
        voicePreset: VoiceStylePreset?,
        music: MusicCategory?,
        lipSync: Boolean?,
    ) -> Unit,
    onEnhancePrompt: (String, VideoStyle, (String) -> Unit) -> Unit,
    onGenerateCompleteVideo: (
        prompt: String,
        language: StoryLanguage,
        duration: DurationOption,
        aspectRatio: AspectRatioOption,
        style: VideoStyle,
        voiceGender: VoiceGender,
        voicePreset: VoiceStylePreset,
        lipSync: Boolean,
        music: MusicCategory,
        model: VideoModelSpec,
    ) -> Unit,
    onOpenAdminDashboard: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current

    val availableVideoModels = remember(models, availabilityFor) {
        VideoSettingsValidator.availableVideoModels(models, availabilityFor)
    }

    val effectiveModel = remember(availableVideoModels, prefs.preferredModelId, selectedModel.modelId) {
        VideoSettingsValidator.resolveDefaultModel(
            availableModels = availableVideoModels,
            preferredModelId = prefs.preferredModelId,
            currentSelectedModelId = selectedModel.modelId,
        )
    }

    var prompt by rememberSaveable { mutableStateOf(initialPrompt) }
    var downloadFeedback by rememberSaveable { mutableStateOf<String?>(null) }

    var selectedLanguage by rememberSaveable {
        mutableStateOf(
            StoryLanguage.entries.firstOrNull { it.name == prefs.preferredLanguage }
                ?: StoryLanguage.ENGLISH
        )
    }
    var selectedAspect by rememberSaveable {
        mutableStateOf(
            AspectRatioOption.entries.firstOrNull { it.code == prefs.preferredAspectRatio }
                ?: AspectRatioOption.LANDSCAPE_16_9
        )
    }
    var selectedDuration by rememberSaveable {
        mutableStateOf(
            DurationOption.entries.firstOrNull { it.seconds == prefs.preferredDurationSeconds }
                ?: DurationOption.SEC_30
        )
    }
    var selectedStyle by rememberSaveable {
        mutableStateOf(
            VideoStyle.entries.firstOrNull { it.name == prefs.preferredVisualStyle }
                ?: VideoStyle.PIXAR_INSPIRED
        )
    }
    var selectedGender by rememberSaveable {
        mutableStateOf(
            VoiceGender.entries.firstOrNull { it.name == prefs.preferredVoiceGender }
                ?: VoiceGender.FEMALE
        )
    }
    var selectedVoicePreset by rememberSaveable {
        mutableStateOf(
            VoiceStylePreset.entries.firstOrNull { it.name == prefs.preferredVoicePreset }
                ?: VoiceStylePreset.CHARACTER_DIALOGUE
        )
    }
    var selectedMusic by rememberSaveable {
        mutableStateOf(
            MusicCategory.entries.firstOrNull { it.name == prefs.preferredMusicCategory }
                ?: MusicCategory.CINEMATIC
        )
    }
    var lipSyncEnabled by rememberSaveable { mutableStateOf(prefs.preferredLipSync) }

    LaunchedEffect(initialPrompt) {
        if (initialPrompt.isNotBlank() && prompt.isBlank()) {
            prompt = initialPrompt
        }
    }

    LaunchedEffect(prefs.isLoaded) {
        if (prefs.isLoaded) {
            selectedLanguage = StoryLanguage.entries.firstOrNull { it.name == prefs.preferredLanguage }
                ?: StoryLanguage.ENGLISH
            val savedAspect = AspectRatioOption.entries.firstOrNull { it.code == prefs.preferredAspectRatio }
                ?: AspectRatioOption.LANDSCAPE_16_9
            val savedDuration = DurationOption.entries.firstOrNull { it.seconds == prefs.preferredDurationSeconds }
                ?: DurationOption.SEC_30
            selectedAspect = VideoSettingsValidator.validateAspectRatio(savedAspect, effectiveModel)
            selectedDuration = VideoSettingsValidator.validateDuration(savedDuration, effectiveModel)
            selectedStyle = VideoStyle.entries.firstOrNull { it.name == prefs.preferredVisualStyle }
                ?: VideoStyle.PIXAR_INSPIRED
            selectedGender = VoiceGender.entries.firstOrNull { it.name == prefs.preferredVoiceGender }
                ?: VoiceGender.FEMALE
            selectedVoicePreset = VoiceStylePreset.entries.firstOrNull { it.name == prefs.preferredVoicePreset }
                ?: VoiceStylePreset.CHARACTER_DIALOGUE
            selectedMusic = MusicCategory.entries.firstOrNull { it.name == prefs.preferredMusicCategory }
                ?: MusicCategory.CINEMATIC
            lipSyncEnabled = prefs.preferredLipSync
        }
    }

    val supportedAspectRatios = remember(effectiveModel) {
        VideoSettingsValidator.supportedAspectRatios(effectiveModel)
    }
    val supportedDurations = remember(effectiveModel) {
        VideoSettingsValidator.supportedDurations(effectiveModel)
    }
    val supportedLanguages = remember(effectiveModel) {
        VideoSettingsValidator.supportedLanguages(effectiveModel)
    }

    LaunchedEffect(effectiveModel?.modelId) {
        if (effectiveModel != null && effectiveModel.modelId != selectedModel.modelId) {
            onSelectModel(effectiveModel.modelId)
        }
        val validatedAspect = VideoSettingsValidator.validateAspectRatio(selectedAspect, effectiveModel)
        val validatedDuration = VideoSettingsValidator.validateDuration(selectedDuration, effectiveModel)
        if (validatedAspect != selectedAspect) {
            selectedAspect = validatedAspect
            onSavePreferences(null, null, validatedAspect, null, null, null, null, null, null)
        }
        if (validatedDuration != selectedDuration) {
            selectedDuration = validatedDuration
            onSavePreferences(null, null, null, validatedDuration, null, null, null, null, null)
        }
    }

    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                StudioTopBar(
                    title = "Create Video",
                    onBack = onBack,
                )
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item { OfflineStatusBanner(isOnline = isOnline) }

                if (!studioError.isNullOrBlank()) {
                    item { ErrorBannerCard(studioError) }
                }

                if (!downloadFeedback.isNullOrBlank()) {
                    item { NoticeBannerCard(downloadFeedback!!) }
                }

                // 1. Video Prompt Input + AI Enhance Prompt
                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = prompt,
                            onValueChange = {
                                prompt = it
                                onPromptChange(it)
                            },
                            label = { Text("Describe Your Video") },
                            placeholder = {
                                Text("Write your video prompt here... Describe characters, story, dialogue, scenes and actions.")
                            },
                            minLines = 5,
                            maxLines = 10,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("describe_your_video_input"),
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        StudioSecondaryButton(
                            text = "AI Enhance Prompt",
                            onClick = {
                                onEnhancePrompt(prompt, selectedStyle) { enhanced ->
                                    prompt = enhanced
                                    onPromptChange(enhanced)
                                }
                            },
                            icon = Icons.Filled.AutoAwesome,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "ai_enhance_prompt_button",
                        )
                    }
                }

                // 2. Visible & Editable Video Settings + GENERATE VIDEO button
                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("AI Model", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        if (availableVideoModels.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.testTag("model_selector_row"),
                            ) {
                                availableVideoModels.forEach { model ->
                                    FilterChip(
                                        selected = model.modelId == effectiveModel?.modelId,
                                        onClick = {
                                            onSelectModel(model.modelId)
                                            val validAspect = VideoSettingsValidator.validateAspectRatio(selectedAspect, model)
                                            val validDuration = VideoSettingsValidator.validateDuration(selectedDuration, model)
                                            selectedAspect = validAspect
                                            selectedDuration = validDuration
                                            onSavePreferences(
                                                model.modelId,
                                                null,
                                                validAspect,
                                                validDuration,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                            )
                                        },
                                        label = { Text(model.modelName) },
                                        modifier = Modifier.testTag("model_chip_${model.modelId}"),
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioWarning,
                            )
                            if (isAdmin) {
                                Spacer(modifier = Modifier.height(8.dp))
                                StudioSecondaryButton(
                                    text = "Configure in Admin Settings",
                                    onClick = onOpenAdminDashboard,
                                    icon = Icons.Filled.AdminPanelSettings,
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "admin_configure_providers_button",
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text("Language", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("language_selector_row"),
                        ) {
                            supportedLanguages.forEach { lang ->
                                FilterChip(
                                    selected = lang == selectedLanguage,
                                    onClick = {
                                        selectedLanguage = lang
                                        onSavePreferences(null, lang, null, null, null, null, null, null, null)
                                    },
                                    label = { Text(lang.label) },
                                    modifier = Modifier.testTag("language_chip_${lang.name.lowercase()}"),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text("Aspect Ratio", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("aspect_ratio_selector_row"),
                        ) {
                            supportedAspectRatios.forEach { ratio ->
                                FilterChip(
                                    selected = ratio == selectedAspect,
                                    onClick = {
                                        selectedAspect = ratio
                                        onSavePreferences(null, null, ratio, null, null, null, null, null, null)
                                    },
                                    label = { Text(ratio.label) },
                                    modifier = Modifier.testTag("aspect_chip_${ratio.code}"),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text("Duration", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("duration_selector_row"),
                        ) {
                            supportedDurations.forEach { dur ->
                                FilterChip(
                                    selected = dur == selectedDuration,
                                    onClick = {
                                        selectedDuration = dur
                                        onSavePreferences(null, null, null, dur, null, null, null, null, null)
                                    },
                                    label = { Text(dur.label) },
                                    modifier = Modifier.testTag("duration_chip_${dur.seconds}s"),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        val targetModel = effectiveModel ?: selectedModel
                        StudioPrimaryButton(
                            text = if (isRunningPipeline) "GENERATING VIDEO..." else "GENERATE VIDEO",
                            enabled = !isRunningPipeline,
                            onClick = {
                                downloadFeedback = null
                                onSavePreferences(
                                    effectiveModel?.modelId,
                                    selectedLanguage,
                                    selectedAspect,
                                    selectedDuration,
                                    selectedStyle,
                                    selectedGender,
                                    selectedVoicePreset,
                                    selectedMusic,
                                    lipSyncEnabled,
                                )
                                onGenerateCompleteVideo(
                                    prompt,
                                    selectedLanguage,
                                    selectedDuration,
                                    selectedAspect,
                                    selectedStyle,
                                    selectedGender,
                                    selectedVoicePreset,
                                    lipSyncEnabled,
                                    selectedMusic,
                                    targetModel,
                                )
                            },
                            icon = Icons.Filled.MovieCreation,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            testTag = "generate_complete_video_button",
                        )
                    }
                }

                // 3. Simple 3-State User Experience (NO technical pipeline or config messages for normal users)
                if (completeProject != null) {
                    when (completeProject.directPhase) {
                        DirectGenerationPhase.GENERATING_VIDEO -> {
                            item {
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "Generating Video...",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = StudioCyanBright,
                                        modifier = Modifier.testTag("phase_generating_video"),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(),
                                        color = StudioCyanBright,
                                    )
                                }
                            }
                        }

                        DirectGenerationPhase.PROCESSING_AUDIO_CAPTIONS -> {
                            item {
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "Processing Audio & Captions...",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = StudioCyanBright,
                                        modifier = Modifier.testTag("phase_processing_audio_captions"),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(),
                                        color = StudioCyanBright,
                                    )
                                }
                            }
                        }

                        DirectGenerationPhase.VIDEO_READY -> {
                            val localPath = completeProject.finalLocalFilePath?.takeIf { File(it).exists() && File(it).length() > 0L }
                            val remoteUrl = completeProject.finalVideoUrl?.takeIf { it.isNotBlank() }
                            val playableUri = localPath?.let { Uri.fromFile(File(it)) } ?: remoteUrl?.let { Uri.parse(it) }
                            if (playableUri != null && completeProject.finalRenderStatus == JobStatus.COMPLETED) {
                                item {
                                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "Video Ready!",
                                                style = MaterialTheme.typography.titleLarge,
                                                modifier = Modifier.testTag("phase_video_ready"),
                                            )
                                            StatusPill(label = "Video Ready!", color = StudioSuccess)
                                        }
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(220.dp)
                                                .clip(RoundedCornerShape(16.dp)),
                                        ) {
                                            AndroidView(
                                                factory = { ctx ->
                                                    VideoView(ctx).apply {
                                                        setMediaController(MediaController(ctx).apply { setAnchorView(this@apply) })
                                                        setVideoURI(playableUri)
                                                        setOnPreparedListener { mp ->
                                                            mp.isLooping = true
                                                            start()
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(12.dp))
                                        StudioPrimaryButton(
                                            text = "Download Video",
                                            onClick = {
                                                if (localPath != null) {
                                                    LocalMp4ClipStitcher.exportMp4ToDownloads(
                                                        context = context,
                                                        sourceFilePath = localPath,
                                                        displayFileName = "ToonAIStudio_${completeProject.projectId.take(8)}.mp4",
                                                    ).onSuccess { savedMsg ->
                                                        downloadFeedback = savedMsg
                                                    }.onFailure { err ->
                                                        downloadFeedback = err.message ?: "Unable to export MP4."
                                                    }
                                                } else if (remoteUrl != null) {
                                                    runCatching {
                                                        val req = DownloadManager.Request(Uri.parse(remoteUrl))
                                                            .setTitle("ToonAIStudio_${completeProject.projectId.take(8)}.mp4")
                                                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                                            .setDestinationInExternalPublicDir(
                                                                Environment.DIRECTORY_DOWNLOADS,
                                                                "ToonAIStudio/${completeProject.projectId.take(8)}.mp4",
                                                            )
                                                        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                                        dm.enqueue(req)
                                                        downloadFeedback = "Video download started."
                                                    }.onFailure {
                                                        downloadFeedback = "Unable to start download."
                                                    }
                                                }
                                            },
                                            icon = Icons.Filled.Download,
                                            modifier = Modifier.fillMaxWidth(),
                                            testTag = "complete_download_mp4_button",
                                        )
                                    }
                                }
                            }
                        }

                        DirectGenerationPhase.FAILED, DirectGenerationPhase.UNAVAILABLE -> {
                            item {
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = completeProject.userStatusMessage ?: VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (completeProject.directPhase == DirectGenerationPhase.FAILED) StudioError else StudioWarning,
                                        modifier = Modifier.testTag("phase_unavailable_message"),
                                    )
                                    if (isAdmin && !completeProject.adminDiagnosticMessage.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = "Admin Diagnostics: ${completeProject.adminDiagnosticMessage}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = StudioTextSecondary,
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        StudioSecondaryButton(
                                            text = "Open Admin Diagnostics & API Test",
                                            onClick = onOpenAdminDashboard,
                                            icon = Icons.Filled.AdminPanelSettings,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }

                        DirectGenerationPhase.IDLE -> Unit
                    }
                }
            }
        }
    }
}
