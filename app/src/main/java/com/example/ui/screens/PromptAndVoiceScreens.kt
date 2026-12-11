package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.model.DetailedVideoPrompt
import com.example.model.StoryLanguage
import com.example.model.VideoStyle
import com.example.tts.StudioTtsManager
import com.example.tts.TtsUiStatus
import com.example.tts.TtsVoiceOption
import com.example.tts.VoiceGender
import com.example.ui.components.FirebaseAiNoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioBackground
import com.example.ui.components.StudioGlassCard
import com.example.ui.components.StudioPrimaryButton
import com.example.ui.components.StudioSecondaryButton
import com.example.ui.components.StudioTopBar
import com.example.ui.theme.StudioCyanBright
import com.example.ui.theme.StudioPurpleBright
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioWarning
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PromptGeneratorScreen(
    generatedPrompt: DetailedVideoPrompt?,
    isFirebaseAiConnected: Boolean,
    studioError: String?,
    onGeneratePrompt: (idea: String, style: VideoStyle, durationSeconds: Int) -> Unit,
    onSendToTextToVideo: (String) -> Unit,
    onBack: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var idea by rememberSaveable { mutableStateOf("") }
    var selectedStyle by rememberSaveable { mutableStateOf(VideoStyle.CARTOON_3D) }
    var selectedDuration by rememberSaveable { mutableIntStateOf(10) }
    var copiedFeedback by rememberSaveable { mutableStateOf(false) }

    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "AI Prompt Generator", onBack = onBack) },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!isFirebaseAiConnected && generatedPrompt != null) {
                    item { FirebaseAiNoticeBanner() }
                }
                if (!studioError.isNullOrBlank()) {
                    item { ErrorBannerCard(studioError) }
                }
                if (copiedFeedback) {
                    item { NoticeBannerCard("Detailed prompt copied to clipboard.") }
                }

                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = idea,
                            onValueChange = { idea = it; copiedFeedback = false },
                            label = { Text("Enter a simple video idea") },
                            placeholder = { Text("e.g., A baby dragon learns to fly over a glowing neon valley") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("prompt_gen_idea_input"),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Target Style", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            VideoStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = style == selectedStyle,
                                    onClick = { selectedStyle = style },
                                    label = { Text(style.label) },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Target Duration", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 10, 15, 30).forEach { sec ->
                                FilterChip(
                                    selected = sec == selectedDuration,
                                    onClick = { selectedDuration = sec },
                                    label = { Text("${sec}s") },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        StudioPrimaryButton(
                            text = "Generate Detailed Prompt",
                            onClick = {
                                copiedFeedback = false
                                onGeneratePrompt(idea, selectedStyle, selectedDuration)
                            },
                            icon = Icons.Filled.AutoAwesome,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "prompt_gen_submit_button",
                        )
                    }
                }

                if (generatedPrompt != null) {
                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Structured Production Prompt", style = MaterialTheme.typography.titleLarge)
                            Spacer(modifier = Modifier.height(10.dp))
                            PromptFieldRow("Scene Description", generatedPrompt.sceneDescription)
                            PromptFieldRow("Character Appearance", generatedPrompt.characterAppearance)
                            PromptFieldRow("Character Actions", generatedPrompt.characterActions)
                            PromptFieldRow("Camera Movement", generatedPrompt.cameraMovement)
                            PromptFieldRow("Lighting", generatedPrompt.lighting)
                            PromptFieldRow("Environment", generatedPrompt.environment)
                            PromptFieldRow("Visual Style", generatedPrompt.visualStyle)
                            PromptFieldRow("Audio Instructions", generatedPrompt.audioInstructions)
                            PromptFieldRow("Dialogue", generatedPrompt.dialogue)
                            PromptFieldRow("Duration", "${generatedPrompt.durationSeconds} seconds")

                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                StudioSecondaryButton(
                                    text = "Copy Prompt",
                                    onClick = {
                                        clipboard.setText(AnnotatedString(generatedPrompt.toFormattedPrompt()))
                                        copiedFeedback = true
                                    },
                                    icon = Icons.Filled.ContentCopy,
                                    modifier = Modifier.weight(1f),
                                    testTag = "prompt_gen_copy_button",
                                )
                                StudioPrimaryButton(
                                    text = "Use in Video",
                                    onClick = { onSendToTextToVideo(generatedPrompt.toFormattedPrompt()) },
                                    icon = Icons.Filled.MovieFilter,
                                    modifier = Modifier.weight(1f),
                                    testTag = "prompt_gen_use_button",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PromptFieldRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = StudioCyanBright,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceGeneratorScreen(
    ttsManager: StudioTtsManager,
    ttsStatus: TtsUiStatus,
    voices: List<TtsVoiceOption>,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var scriptText by rememberSaveable { mutableStateOf("") }
    var selectedLanguage by rememberSaveable { mutableStateOf(StoryLanguage.ENGLISH) }
    var selectedGender by rememberSaveable { mutableStateOf(VoiceGender.FEMALE) }
    var downloadFeedback by rememberSaveable { mutableStateOf<String?>(null) }

    val activeVoice = remember(voices, selectedLanguage, selectedGender) {
        voices.firstOrNull { it.language == selectedLanguage && it.gender == selectedGender }
            ?: TtsVoiceOption(
                id = "${selectedLanguage.localeTag}_${selectedGender.name.lowercase()}",
                displayName = "${selectedLanguage.label} — Studio ${selectedGender.label}",
                language = selectedLanguage,
                gender = selectedGender,
                systemVoiceName = null,
            )
    }

    val statusText = when (ttsStatus) {
        TtsUiStatus.Initializing -> "Initializing Android TTS engine..."
        TtsUiStatus.Ready -> "Connected to Android Text-to-Speech engine"
        TtsUiStatus.Speaking -> "Playing voice preview..."
        TtsUiStatus.SynthesizingFile -> "Synthesizing WAV audio file..."
        is TtsUiStatus.Exported -> "WAV synthesized: ${ttsStatus.fileName}"
        is TtsUiStatus.Error -> ttsStatus.message
    }

    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "AI Voice Generator", onBack = onBack) },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Multilingual TTS Engine", style = MaterialTheme.typography.titleMedium)
                            StatusPill(
                                label = if (ttsStatus is TtsUiStatus.Error) "Attention" else "Live TTS",
                                color = if (ttsStatus is TtsUiStatus.Error) StudioWarning else StudioSuccess,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioTextSecondary,
                        )
                    }
                }

                if (!downloadFeedback.isNullOrBlank()) {
                    item { NoticeBannerCard(downloadFeedback!!) }
                }

                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Language", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StoryLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = lang == selectedLanguage,
                                    onClick = { selectedLanguage = lang },
                                    label = { Text(lang.label) },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Voice Option", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VoiceGender.entries.forEach { gender ->
                                FilterChip(
                                    selected = gender == selectedGender,
                                    onClick = { selectedGender = gender },
                                    label = { Text("${gender.label} Voice") },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Selected: ${activeVoice.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPurpleBright,
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = scriptText,
                            onValueChange = { scriptText = it },
                            label = { Text("Voiceover Script (${selectedLanguage.label})") },
                            placeholder = {
                                Text(
                                    when (selectedLanguage) {
                                        StoryLanguage.HINDI -> "नमस्ते! टून एआई वीडियो स्टूडियो में आपका स्वागत है।"
                                        StoryLanguage.BENGALI -> "নমস্কার! টুন এআই ভিডিও স্টুডিওতে আপনাকে স্বাগতম।"
                                        StoryLanguage.ENGLISH -> "Welcome to Toon AI Video Studio. Let's bring your story to life!"
                                    }
                                )
                            },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_script_input"),
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StudioSecondaryButton(
                                text = if (ttsStatus is TtsUiStatus.Speaking) "Stop" else "Preview",
                                onClick = {
                                    if (ttsStatus is TtsUiStatus.Speaking) {
                                        ttsManager.stop()
                                    } else {
                                        ttsManager.speakPreview(scriptText, activeVoice)
                                    }
                                },
                                icon = if (ttsStatus is TtsUiStatus.Speaking) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                modifier = Modifier.weight(1f),
                                testTag = "voice_preview_button",
                            )
                            StudioPrimaryButton(
                                text = "Generate WAV",
                                onClick = {
                                    downloadFeedback = null
                                    ttsManager.exportToWav(scriptText, activeVoice)
                                },
                                icon = Icons.Filled.Download,
                                modifier = Modifier.weight(1.2f),
                                testTag = "voice_export_button",
                            )
                        }
                    }
                }

                if (ttsStatus is TtsUiStatus.Exported) {
                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Exported Audio Ready", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = ttsStatus.fileName,
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioCyanBright,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                StudioSecondaryButton(
                                    text = "Save to Downloads",
                                    onClick = {
                                        ttsManager.saveWavToDownloads(ttsStatus.filePath, ttsStatus.fileName)
                                            .onSuccess { msg -> downloadFeedback = msg }
                                            .onFailure { err -> downloadFeedback = err.message }
                                    },
                                    icon = Icons.Filled.Download,
                                    modifier = Modifier.weight(1f),
                                    testTag = "voice_save_downloads_button",
                                )
                                StudioPrimaryButton(
                                    text = "Share Audio",
                                    onClick = {
                                        val file = File(ttsStatus.filePath)
                                        if (file.exists()) {
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                file,
                                            )
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "audio/wav"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Share Voiceover Audio"))
                                        }
                                    },
                                    icon = Icons.Filled.Share,
                                    modifier = Modifier.weight(1f),
                                    testTag = "voice_share_button",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
