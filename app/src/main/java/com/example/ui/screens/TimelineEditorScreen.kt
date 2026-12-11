package com.example.ui.screens

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.AspectRatioOption
import com.example.model.AudioMixerSettings
import com.example.model.CaptionFontStyle
import com.example.model.CaptionPosition
import com.example.model.CaptionStyleConfig
import com.example.model.CompleteVideoProject
import com.example.model.JobStatus
import com.example.model.MusicCategory
import com.example.model.SfxCategory
import com.example.model.TimelineSceneClip
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioBackground
import com.example.ui.components.StudioGlassCard
import com.example.ui.components.StudioPrimaryButton
import com.example.ui.components.StudioSecondaryButton
import com.example.ui.components.StudioTopBar
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StudioCyanBright
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioPurpleBright
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioWarning

private enum class TimelineTrackTab(val label: String) {
    VIDEO("Video"),
    VOICE("Voice"),
    MUSIC_SFX("Music & SFX"),
    CAPTIONS("Captions"),
    MIXER_EXPORT("Mixer & Export"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelineEditorScreen(
    project: CompleteVideoProject?,
    studioError: String?,
    onPollSceneJobs: () -> Unit,
    onRegenerateScene: (String) -> Unit,
    onMoveScene: (String, Int) -> Unit,
    onUpdateSceneContent: (sceneId: String, dialogue: String, narration: String, sfx: List<SfxCategory>) -> Unit,
    onPreviewSceneVoice: (TimelineSceneClip) -> Unit,
    onExportSceneVoiceWav: (TimelineSceneClip) -> Unit,
    onUpdateMusicCategory: (MusicCategory) -> Unit,
    onUpdateMixer: (AudioMixerSettings) -> Unit,
    onCreateDraftCaptions: () -> Unit,
    onUpdateCaptionText: (captionId: String, newText: String) -> Unit,
    onUpdateCaptionStyle: (CaptionStyleConfig) -> Unit,
    onSubmitFinalExport: (AspectRatioOption) -> Unit,
    onPollFinalExport: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(TimelineTrackTab.VIDEO) }
    var exportAspect by rememberSaveable { mutableStateOf(project?.aspectRatio ?: AspectRatioOption.LANDSCAPE_16_9) }
    var downloadMsg by rememberSaveable { mutableStateOf<String?>(null) }

    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "Timeline Editor & Mixer", onBack = onBack) },
        ) { innerPadding ->
            if (project == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp),
                ) {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("No Active Complete Video Project", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Start from AI Complete Video Maker to build a multi-track timeline.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioTextSecondary,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!studioError.isNullOrBlank()) {
                        item { ErrorBannerCard(studioError) }
                    }
                    if (!downloadMsg.isNullOrBlank()) {
                        item { NoticeBannerCard(downloadMsg!!) }
                    }

                    // 5-Track Timeline Selector
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TimelineTrackTab.entries.forEach { tab ->
                                FilterChip(
                                    selected = tab == activeTab,
                                    onClick = { activeTab = tab },
                                    label = { Text(tab.label) },
                                )
                            }
                        }
                    }

                    when (activeTab) {
                        TimelineTrackTab.VIDEO -> {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Video Track (${project.scenes.size} Scenes)", style = MaterialTheme.typography.titleLarge)
                                    StudioSecondaryButton(
                                        text = "Poll Jobs",
                                        onClick = onPollSceneJobs,
                                        icon = Icons.Filled.Refresh,
                                    )
                                }
                            }
                            items(project.scenes, key = { it.id }) { clip ->
                                val statusColor = when (clip.videoStatus) {
                                    JobStatus.COMPLETED -> StudioSuccess
                                    JobStatus.FAILED, JobStatus.CANCELLED -> StudioError
                                    JobStatus.PROCESSING -> StudioCyanBright
                                    JobStatus.WAITING -> StudioWarning
                                }
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Scene ${clip.sceneNumber} (${clip.durationSeconds}s)", style = MaterialTheme.typography.titleMedium)
                                        StatusPill(label = clip.videoStatus.label, color = statusColor)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(clip.visualPrompt, style = MaterialTheme.typography.bodyMedium, color = StudioTextSecondary)
                                    if (!clip.errorMessage.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(clip.errorMessage, style = MaterialTheme.typography.bodyMedium, color = StudioWarning)
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row {
                                            IconButton(onClick = { onMoveScene(clip.id, -1) }) {
                                                Icon(Icons.Filled.ArrowUpward, contentDescription = "Move scene earlier")
                                            }
                                            IconButton(onClick = { onMoveScene(clip.id, 1) }) {
                                                Icon(Icons.Filled.ArrowDownward, contentDescription = "Move scene later")
                                            }
                                        }
                                        StudioSecondaryButton(
                                            text = "Regenerate Scene",
                                            onClick = { onRegenerateScene(clip.id) },
                                            icon = Icons.Filled.Refresh,
                                        )
                                    }
                                }
                            }
                        }

                        TimelineTrackTab.VOICE -> {
                            item {
                                Text("Voice & Dialogue Track (${project.language.label})", style = MaterialTheme.typography.titleLarge)
                            }
                            items(project.scenes, key = { "voice_${it.id}" }) { clip ->
                                var dialogue by remember(clip.id, clip.dialogueText) { mutableStateOf(clip.dialogueText) }
                                var narration by remember(clip.id, clip.narrationText) { mutableStateOf(clip.narrationText) }
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "Scene ${clip.sceneNumber} • ${clip.voiceGender.label} (${clip.voicePreset.label})",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = StudioCyanBright,
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = dialogue,
                                        onValueChange = {
                                            dialogue = it
                                            onUpdateSceneContent(clip.id, it, narration, clip.sfxTags)
                                        },
                                        label = { Text("Character Dialogue") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = narration,
                                        onValueChange = {
                                            narration = it
                                            onUpdateSceneContent(clip.id, dialogue, it, clip.sfxTags)
                                        },
                                        label = { Text("Scene Narration") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        StudioSecondaryButton(
                                            text = "Preview TTS",
                                            onClick = { onPreviewSceneVoice(clip.copy(dialogueText = dialogue, narrationText = narration)) },
                                            icon = Icons.Filled.PlayArrow,
                                            modifier = Modifier.weight(1f),
                                        )
                                        StudioSecondaryButton(
                                            text = "Export WAV",
                                            onClick = { onExportSceneVoiceWav(clip.copy(dialogueText = dialogue, narrationText = narration)) },
                                            icon = Icons.Filled.Download,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }

                        TimelineTrackTab.MUSIC_SFX -> {
                            item {
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text("Background Music Track", style = MaterialTheme.typography.titleLarge)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        MusicCategory.entries.forEach { cat ->
                                            FilterChip(
                                                selected = cat == project.musicCategory,
                                                onClick = { onUpdateMusicCategory(cat) },
                                                label = { Text(cat.label) },
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = project.musicTrackUrl ?: "No licensed music URL resolved yet (configure Music API in Admin Settings).",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (project.musicTrackUrl != null) StudioSuccess else StudioWarning,
                                    )
                                }
                            }

                            item {
                                Text("Sound Effects Track (Per Scene)", style = MaterialTheme.typography.titleLarge)
                            }
                            items(project.scenes, key = { "sfx_${it.id}" }) { clip ->
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text("Scene ${clip.sceneNumber} SFX Cues", style = MaterialTheme.typography.titleMedium)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        SfxCategory.entries.forEach { sfx ->
                                            val active = sfx in clip.sfxTags
                                            FilterChip(
                                                selected = active,
                                                onClick = {
                                                    val next = if (active) clip.sfxTags - sfx else clip.sfxTags + sfx
                                                    onUpdateSceneContent(clip.id, clip.dialogueText, clip.narrationText, next)
                                                },
                                                label = { Text(sfx.label) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        TimelineTrackTab.CAPTIONS -> {
                            item {
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text("Caption Style & Position", style = MaterialTheme.typography.titleLarge)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("Subtitle Font", style = MaterialTheme.typography.labelLarge)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CaptionFontStyle.entries.forEach { font ->
                                            FilterChip(
                                                selected = font == project.captionStyle.fontStyle,
                                                onClick = { onUpdateCaptionStyle(project.captionStyle.copy(fontStyle = font)) },
                                                label = { Text(font.label) },
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("Caption Position", style = MaterialTheme.typography.labelLarge)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CaptionPosition.entries.forEach { pos ->
                                            FilterChip(
                                                selected = pos == project.captionStyle.position,
                                                onClick = { onUpdateCaptionStyle(project.captionStyle.copy(position = pos)) },
                                                label = { Text(pos.label) },
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("Text Color", style = MaterialTheme.typography.labelLarge)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val colors = listOf(
                                            0xFFFFFFFF to "White",
                                            0xFF22D3EE to "Cyan",
                                            0xFFFACC15 to "Yellow",
                                        )
                                        colors.forEach { (hex, name) ->
                                            FilterChip(
                                                selected = project.captionStyle.textColorHex == hex,
                                                onClick = { onUpdateCaptionStyle(project.captionStyle.copy(textColorHex = hex)) },
                                                label = { Text(name) },
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    // Live Caption Preview Box
                                    val previewFont: FontFamily = when (project.captionStyle.fontStyle) {
                                        CaptionFontStyle.SANS -> PlusJakartaSansFontFamily
                                        CaptionFontStyle.DISPLAY -> SpaceGroteskFontFamily
                                        CaptionFontStyle.MONO -> JetBrainsMonoFontFamily
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(project.captionStyle.backgroundColorHex))
                                            .padding(14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = project.captions.firstOrNull()?.text ?: "Caption Preview (${project.language.label})",
                                            fontFamily = previewFont,
                                            color = Color(project.captionStyle.textColorHex),
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                }
                            }

                            if (project.captions.isEmpty()) {
                                item {
                                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Text("No ASR Captions Available Yet", style = MaterialTheme.typography.titleMedium, color = StudioWarning)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Automatic speech transcription requires an HTTPS ASR backend in Admin Settings. You can also create editable draft captions directly from your script dialogue.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = StudioTextSecondary,
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        StudioSecondaryButton(
                                            text = "Create Editable Script Caption Drafts",
                                            onClick = onCreateDraftCaptions,
                                            icon = Icons.Filled.Subtitles,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            } else {
                                items(project.captions, key = { it.id }) { cap ->
                                    var text by remember(cap.id, cap.text) { mutableStateOf(cap.text) }
                                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = "Scene ${cap.sceneNumber} (${cap.startMs / 1000}s – ${cap.endMs / 1000}s)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StudioCyanBright,
                                            )
                                            StatusPill(
                                                label = if (cap.isFromAsr) "ASR Synced" else "Script Draft",
                                                color = if (cap.isFromAsr) StudioSuccess else StudioPurpleBright,
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        OutlinedTextField(
                                            value = text,
                                            onValueChange = {
                                                text = it
                                                onUpdateCaptionText(cap.id, it)
                                            },
                                            label = { Text("Edit Caption (${cap.language.label})") },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }

                        TimelineTrackTab.MIXER_EXPORT -> {
                            item {
                                val mixer = project.mixer
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = StudioCyanBright)
                                        Text("4-Track Audio Mixer", style = MaterialTheme.typography.titleLarge)
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    MixerSliderRow("1. Main Dialogue", mixer.dialogueVolume) {
                                        onUpdateMixer(mixer.copy(dialogueVolume = it))
                                    }
                                    MixerSliderRow("2. Background Music", mixer.musicVolume) {
                                        onUpdateMixer(mixer.copy(musicVolume = it))
                                    }
                                    MixerSliderRow("3. Sound Effects", mixer.sfxVolume) {
                                        onUpdateMixer(mixer.copy(sfxVolume = it))
                                    }
                                    MixerSliderRow("4. Narration", mixer.narrationVolume) {
                                        onUpdateMixer(mixer.copy(narrationVolume = it))
                                    }
                                    MixerToggleRow("Auto-Duck Music During Dialogue", mixer.autoDuckingEnabled) {
                                        onUpdateMixer(mixer.copy(autoDuckingEnabled = it))
                                    }
                                    MixerToggleRow("Fade In / Fade Out", mixer.fadeInEnabled) {
                                        onUpdateMixer(mixer.copy(fadeInEnabled = it, fadeOutEnabled = it))
                                    }
                                    MixerToggleRow("Noise Reduction (when supported)", mixer.noiseReductionEnabled) {
                                        onUpdateMixer(mixer.copy(noiseReductionEnabled = it))
                                    }
                                }
                            }

                            item {
                                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text("Final Video Export (Server FFmpeg)", style = MaterialTheme.typography.titleLarge)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        AspectRatioOption.entries.forEach { ratio ->
                                            FilterChip(
                                                selected = ratio == exportAspect,
                                                onClick = { exportAspect = ratio },
                                                label = { Text(ratio.label) },
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Render Status: ${project.finalRenderStatus.label}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StudioCyanBright,
                                    )
                                    if (!project.finalRenderError.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = project.finalRenderError,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = StudioError,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        StudioPrimaryButton(
                                            text = "Render Complete MP4",
                                            onClick = { onSubmitFinalExport(exportAspect) },
                                            icon = Icons.Filled.MovieCreation,
                                            modifier = Modifier.weight(1.3f),
                                            testTag = "timeline_render_mp4_button",
                                        )
                                        if (!project.finalRenderJobId.isNullOrBlank()) {
                                            StudioSecondaryButton(
                                                text = "Poll Render",
                                                onClick = onPollFinalExport,
                                                icon = Icons.Filled.Refresh,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }

                                    if (!project.finalVideoUrl.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(210.dp)
                                                .clip(RoundedCornerShape(14.dp)),
                                        ) {
                                            AndroidView(
                                                factory = { ctx ->
                                                    VideoView(ctx).apply {
                                                        setMediaController(MediaController(ctx).apply { setAnchorView(this@apply) })
                                                        setVideoURI(Uri.parse(project.finalVideoUrl))
                                                        start()
                                                    }
                                                },
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        StudioPrimaryButton(
                                            text = "Download Final MP4",
                                            onClick = {
                                                runCatching {
                                                    val req = DownloadManager.Request(Uri.parse(project.finalVideoUrl))
                                                        .setTitle("${project.title}.mp4")
                                                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                                        .setDestinationInExternalPublicDir(
                                                            Environment.DIRECTORY_DOWNLOADS,
                                                            "ToonAIStudio/${project.projectId}.mp4",
                                                        )
                                                    val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                                    dm.enqueue(req)
                                                    downloadMsg = "Final MP4 download queued in Android Downloads."
                                                }.onFailure {
                                                    downloadMsg = it.message ?: "MP4 download failed."
                                                }
                                            },
                                            icon = Icons.Filled.Download,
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
    }
}

@Composable
private fun MixerSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = StudioCyanBright)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = 0f..1f)
    }
}

@Composable
private fun MixerToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
