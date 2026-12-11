package com.example.ui.screens

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.model.DurationOption
import com.example.model.JobStatus
import com.example.model.ModelAvailability
import com.example.model.MusicCategory
import com.example.model.PipelineStageStatus
import com.example.model.StoryLanguage
import com.example.model.VideoModelSpec
import com.example.model.VideoStyle
import com.example.model.VoiceStylePreset
import com.example.production.VideoSettingsValidator
import com.example.tts.VoiceGender
import com.example.ui.components.FirebaseAiNoticeBanner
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompleteVideoMakerScreen(
    models: List<VideoModelSpec>,
    selectedModel: VideoModelSpec,
    prefs: StudioPrefsSnapshot,
    availabilityFor: (String) -> ModelAvailability,
    initialPrompt: String = "",
    completeProject: CompleteVideoProject?,
    isRunningPipeline: Boolean,
    isOnline: Boolean,
    isFirebaseAiConnected: Boolean,
    studioError: String?,
    studioNotice: String?,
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
    onPollSceneJobs: () -> Unit,
    onPollFinalExport: () -> Unit,
    onOpenTimelineEditor: () -> Unit,
    onOpenModelRegistry: () -> Unit,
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
    var showedSampleEnhance by rememberSaveable { mutableStateOf(false) }
    var showAudioAndStyleExtras by rememberSaveable { mutableStateOf(false) }
    var downloadFeedback by rememberSaveable { mutableStateOf<String?>(null) }

    // Initialize from remembered preferences with required defaults (English, 16:9, 30s)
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

    // Keep prompt synced when arriving from Prompt Generator
    LaunchedEffect(initialPrompt) {
        if (initialPrompt.isNotBlank() && prompt.isBlank()) {
            prompt = initialPrompt
        }
    }

    // Hydrate remembered user settings once DataStore finishes initial load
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

    // Automatically validate aspect ratio & duration whenever the active model changes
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
                    title = "AI Video Studio",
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

                if (!isFirebaseAiConnected && (showedSampleEnhance || completeProject != null)) {
                    item { FirebaseAiNoticeBanner() }
                }

                if (!studioError.isNullOrBlank()) {
                    item { ErrorBannerCard(studioError) }
                }

                if (!studioNotice.isNullOrBlank()) {
                    item { NoticeBannerCard(studioNotice) }
                }

                if (!downloadFeedback.isNullOrBlank()) {
                    item { NoticeBannerCard(downloadFeedback!!) }
                }

                // 1. Main Video Prompt Card (ONLY Describe Your Video + AI Enhance Prompt)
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
                                    showedSampleEnhance = true
                                }
                            },
                            icon = Icons.Filled.AutoAwesome,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "ai_enhance_prompt_button",
                        )
                    }
                }

                // 2. Visible & Editable Video Generation Settings Card
                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Video Settings", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(10.dp))

                        // AI Video Model Selector (only connected & available models)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("AI Video Model", style = MaterialTheme.typography.titleMedium)
                            if (effectiveModel != null) {
                                StatusPill(label = "Connected", color = StudioSuccess)
                            } else {
                                StatusPill(label = "Setup Required", color = StudioWarning)
                            }
                        }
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
                                        label = { Text("${model.providerName} • ${model.modelName}") },
                                        modifier = Modifier.testTag("model_chip_${model.modelId}"),
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "No connected AI video models are configured yet. Veo 2 Studio and other providers appear here once their HTTPS endpoints are configured.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioWarning,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            StudioSecondaryButton(
                                text = "View Model Configuration",
                                onClick = onOpenModelRegistry,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "open_model_registry_button",
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Language Selector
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

                        // Aspect Ratio Selector (only supported by active model)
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

                        // Video Duration Selector (only supported by active model)
                        Text("Video Duration", style = MaterialTheme.typography.titleMedium)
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
                        val clipPlan = remember(selectedDuration, effectiveModel) {
                            VideoSettingsValidator.planConsecutiveClips(selectedDuration.seconds, effectiveModel)
                        }
                        if (clipPlan.size > 1) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Auto-generates ${clipPlan.size} consecutive clips (${clipPlan.joinToString("+") { "${it.seconds}s" }}) and combines them via FFmpeg with continuous audio, character lock & synced captions.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioCyanBright,
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Voice, Music & Visual Style inline expandable section
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Style, Voice & Music (${selectedStyle.label} • ${selectedMusic.label})",
                                style = MaterialTheme.typography.labelLarge,
                                color = StudioTextSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { showAudioAndStyleExtras = !showAudioAndStyleExtras },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("toggle_style_voice_music_button"),
                            ) {
                                Text(if (showAudioAndStyleExtras) "Hide" else "Customize", color = StudioCyanBright)
                                Icon(
                                    imageVector = if (showAudioAndStyleExtras) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (showAudioAndStyleExtras) "Hide style and audio settings" else "Customize style and audio settings",
                                    tint = StudioCyanBright,
                                )
                            }
                        }

                        AnimatedVisibility(visible = showAudioAndStyleExtras) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Visual Style", style = MaterialTheme.typography.titleMedium)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    VideoStyle.entries.forEach { style ->
                                        FilterChip(
                                            selected = style == selectedStyle,
                                            onClick = {
                                                selectedStyle = style
                                                onSavePreferences(null, null, null, null, style, null, null, null, null)
                                            },
                                            label = { Text(style.label) },
                                        )
                                    }
                                }

                                Text("Voice Selection", style = MaterialTheme.typography.titleMedium)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    VoiceGender.entries.forEach { gender ->
                                        FilterChip(
                                            selected = gender == selectedGender,
                                            onClick = {
                                                selectedGender = gender
                                                onSavePreferences(null, null, null, null, null, gender, null, null, null)
                                            },
                                            label = { Text("${gender.label} Voice") },
                                        )
                                    }
                                    VoiceStylePreset.entries.forEach { preset ->
                                        FilterChip(
                                            selected = preset == selectedVoicePreset,
                                            onClick = {
                                                selectedVoicePreset = preset
                                                onSavePreferences(null, null, null, null, null, null, preset, null, null)
                                            },
                                            label = { Text(preset.label) },
                                        )
                                    }
                                }

                                Text("Background Music", style = MaterialTheme.typography.titleMedium)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    MusicCategory.entries.forEach { cat ->
                                        FilterChip(
                                            selected = cat == selectedMusic,
                                            onClick = {
                                                selectedMusic = cat
                                                onSavePreferences(null, null, null, null, null, null, null, cat, null)
                                            },
                                            label = { Text(cat.label) },
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Lip-Sync Alignment (when supported)", style = MaterialTheme.typography.bodyLarge)
                                    Switch(
                                        checked = lipSyncEnabled,
                                        onCheckedChange = {
                                            lipSyncEnabled = it
                                            onSavePreferences(null, null, null, null, null, null, null, null, it)
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // 3. Prominent Generate Complete Video Button
                        val targetModel = effectiveModel ?: selectedModel
                        StudioPrimaryButton(
                            text = if (isRunningPipeline) "GENERATING COMPLETE VIDEO..." else "GENERATE COMPLETE VIDEO",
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

                if (isRunningPipeline) {
                    item {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = StudioCyanBright,
                        )
                    }
                }

                // Live Automatic Pipeline Progress & Result Preview
                if (completeProject != null) {
                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Automatic Production Pipeline", style = MaterialTheme.typography.titleLarge)
                                IconButton(
                                    onClick = onPollSceneJobs,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh status", tint = StudioCyanBright)
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            completeProject.stages.forEach { stage ->
                                val color = when (stage.status) {
                                    PipelineStageStatus.COMPLETED -> StudioSuccess
                                    PipelineStageStatus.RUNNING -> StudioCyanBright
                                    PipelineStageStatus.NEEDS_CONFIG -> StudioWarning
                                    PipelineStageStatus.FAILED -> StudioError
                                    PipelineStageStatus.PENDING -> StudioTextSecondary
                                }
                                Column(modifier = Modifier.padding(vertical = 5.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(stage.stageName, style = MaterialTheme.typography.titleMedium)
                                        StatusPill(label = stage.status.label, color = color)
                                    }
                                    Text(
                                        text = stage.detail,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StudioTextSecondary,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            StudioSecondaryButton(
                                text = "Open Timeline Editor & Audio Mixer",
                                onClick = onOpenTimelineEditor,
                                icon = Icons.Filled.Tune,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "open_timeline_editor_button",
                            )
                        }
                    }

                    // Video Preview & MP4 Download (ONLY shown when FFmpeg rendering is COMPLETED with a real MP4 URL)
                    val readyUrl = completeProject.finalVideoUrl
                    if (!readyUrl.isNullOrBlank() && completeProject.finalRenderStatus == JobStatus.COMPLETED) {
                        item {
                            StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Final Video Preview", style = MaterialTheme.typography.titleLarge)
                                Spacer(modifier = Modifier.height(10.dp))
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
                                                setVideoURI(Uri.parse(readyUrl))
                                                start()
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                StudioPrimaryButton(
                                    text = "Download MP4",
                                    onClick = {
                                        runCatching {
                                            val req = DownloadManager.Request(Uri.parse(readyUrl))
                                                .setTitle("ToonAIStudio_${completeProject.projectId}.mp4")
                                                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                                .setDestinationInExternalPublicDir(
                                                    Environment.DIRECTORY_DOWNLOADS,
                                                    "ToonAIStudio/${completeProject.projectId}.mp4",
                                                )
                                            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                            dm.enqueue(req)
                                            downloadFeedback = "MP4 download started in Android Downloads."
                                        }.onFailure {
                                            downloadFeedback = it.message ?: "Download failed."
                                        }
                                    },
                                    icon = Icons.Filled.Download,
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "complete_download_mp4_button",
                                )
                            }
                        }
                    } else if (!completeProject.finalRenderJobId.isNullOrBlank()) {
                        item {
                            StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Rendering Final MP4 (${completeProject.finalRenderStatus.label})", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(8.dp))
                                StudioSecondaryButton(
                                    text = "Check MP4 Render Status",
                                    onClick = onPollFinalExport,
                                    icon = Icons.Filled.Refresh,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
