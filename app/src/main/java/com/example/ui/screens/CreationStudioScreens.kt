package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ai.AiStoryBreakdownResult
import com.example.data.repository.PreparedImage
import com.example.model.AspectRatioOption
import com.example.model.DurationOption
import com.example.model.GenerationType
import com.example.model.ModelAvailability
import com.example.model.StoryLanguage
import com.example.model.StoryScene
import com.example.model.VideoModelSpec
import com.example.model.VideoStyle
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
import com.example.ui.theme.StudioPurpleBright
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioWarning

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageToVideoScreen(
    models: List<VideoModelSpec>,
    selectedModel: VideoModelSpec,
    preparedImage: PreparedImage?,
    imageUploadError: String?,
    availabilityFor: (String) -> ModelAvailability,
    isOnline: Boolean,
    studioError: String?,
    studioNotice: String?,
    onImagePicked: (android.net.Uri) -> Unit,
    onClearImage: () -> Unit,
    onSelectModel: (String) -> Unit,
    onSaveDraft: (String, String, VideoModelSpec, DurationOption, String?) -> Unit,
    onGenerate: (String, String, VideoModelSpec, DurationOption) -> Unit,
    onBack: () -> Unit,
) {
    val imageModels = remember(models) {
        models.filter { GenerationType.IMAGE_TO_VIDEO in it.supportedModes }
    }
    var animationInstructions by rememberSaveable { mutableStateOf("") }
    val singleClipDurations = remember(selectedModel.modelId) {
        selectedModel.supportedDurations.filter { it.seconds <= selectedModel.maxSingleClipSeconds }
            .ifEmpty { listOf(selectedModel.supportedDurations.first()) }
    }
    var selectedDuration by remember(selectedModel.modelId) {
        mutableStateOf(singleClipDurations.first())
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> uri?.let(onImagePicked) },
    )

    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "Image to Video", onBack = onBack) },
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

                if (!imageUploadError.isNullOrBlank()) {
                    item { ErrorBannerCard(imageUploadError) }
                }
                if (!studioError.isNullOrBlank()) {
                    item { ErrorBannerCard(studioError) }
                }
                if (!studioNotice.isNullOrBlank()) {
                    item { NoticeBannerCard(studioNotice) }
                }

                // Upload Card
                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Reference Image (JPG, PNG, WEBP • Max 15 MB)", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(10.dp))

                        if (preparedImage != null) {
                            AsyncImage(
                                model = preparedImage.uri,
                                contentDescription = "Uploaded reference image preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Ready (${preparedImage.compressedSizeBytes / 1024} KB compressed)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioSuccess,
                                )
                                IconButton(onClick = onClearImage) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Remove image")
                                }
                            }
                        } else {
                            StudioSecondaryButton(
                                text = "Choose Image (Photo Picker)",
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                icon = Icons.Filled.UploadFile,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "i2v_pick_image_button",
                            )
                        }
                    }
                }

                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = animationInstructions,
                            onValueChange = { animationInstructions = it },
                            label = { Text("Animation Instructions") },
                            placeholder = { Text("Slow camera push-in, hair & cloak gently swaying in neon breeze") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("i2v_prompt_input"),
                        )
                    }
                }

                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("AI Model", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            imageModels.forEach { model ->
                                FilterChip(
                                    selected = model.modelId == selectedModel.modelId,
                                    onClick = { onSelectModel(model.modelId) },
                                    label = { Text("${model.providerName} • ${model.modelName}") },
                                )
                            }
                        }
                        if (availabilityFor(selectedModel.modelId) == ModelAvailability.NOT_CONFIGURED) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Model not configured. Please configure the API.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioWarning,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Supported Duration", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            singleClipDurations.forEach { dur ->
                                FilterChip(
                                    selected = dur == selectedDuration,
                                    onClick = { selectedDuration = dur },
                                    label = { Text(dur.label) },
                                )
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StudioSecondaryButton(
                            text = "Save Draft",
                            onClick = {
                                onSaveDraft(
                                    animationInstructions.trim().take(36),
                                    animationInstructions,
                                    selectedModel,
                                    selectedDuration,
                                    preparedImage?.uri,
                                )
                            },
                            icon = Icons.Filled.BookmarkAdd,
                            modifier = Modifier.weight(1f),
                        )
                        StudioPrimaryButton(
                            text = "Animate Image",
                            onClick = {
                                onGenerate(
                                    animationInstructions.trim().take(36),
                                    animationInstructions,
                                    selectedModel,
                                    selectedDuration,
                                )
                            },
                            icon = Icons.Filled.Image,
                            modifier = Modifier.weight(1.3f),
                            testTag = "i2v_generate_button",
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StoryToVideoScreen(
    models: List<VideoModelSpec>,
    selectedModel: VideoModelSpec,
    storyBreakdown: AiStoryBreakdownResult?,
    isOnline: Boolean,
    isFirebaseAiConnected: Boolean,
    studioError: String?,
    onSelectModel: (String) -> Unit,
    onAnalyzeStory: (String, StoryLanguage, VideoStyle) -> Unit,
    onGenerateScene: (StoryScene, VideoModelSpec, VideoStyle) -> Unit,
    onBack: () -> Unit,
) {
    val storyModels = remember(models) {
        models.filter { GenerationType.STORY_TO_VIDEO in it.supportedModes || GenerationType.TEXT_TO_VIDEO in it.supportedModes }
    }
    var storyText by rememberSaveable { mutableStateOf("") }
    var selectedLanguage by rememberSaveable { mutableStateOf(StoryLanguage.ENGLISH) }
    var selectedStyle by rememberSaveable { mutableStateOf(VideoStyle.PIXAR_INSPIRED) }

    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "AI Story to Video", onBack = onBack) },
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

                if (!isFirebaseAiConnected && storyBreakdown != null) {
                    item { FirebaseAiNoticeBanner() }
                }

                if (!studioError.isNullOrBlank()) {
                    item { ErrorBannerCard(studioError) }
                }

                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Story Language", style = MaterialTheme.typography.titleMedium)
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
                        OutlinedTextField(
                            value = storyText,
                            onValueChange = { storyText = it },
                            label = { Text("Write your story (${selectedLanguage.label})") },
                            placeholder = {
                                Text(
                                    when (selectedLanguage) {
                                        StoryLanguage.HINDI -> "एक छोटा रोबोट तारों के शहर में अपना खोया हुआ दोस्त ढूंढता है..."
                                        StoryLanguage.BENGALI -> "একটি ছোট্ট রোবট নীল আলোর শহরে তার হারানো বন্ধুকে খুঁজে বেড়ায়..."
                                        StoryLanguage.ENGLISH -> "A curious fox builds a glowing paper rocket. It flies across neon clouds to find the moon."
                                    }
                                )
                            },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("story_input"),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Visual Style", style = MaterialTheme.typography.titleMedium)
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
                        Spacer(modifier = Modifier.height(12.dp))
                        StudioPrimaryButton(
                            text = "Break Story into Scenes",
                            onClick = { onAnalyzeStory(storyText, selectedLanguage, selectedStyle) },
                            icon = Icons.Filled.AutoAwesome,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "story_analyze_button",
                        )
                    }
                }

                if (storyBreakdown != null) {
                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Character Consistency Bible", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = storyBreakdown.characterBible,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioCyanBright,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("Target Video Model", style = MaterialTheme.typography.labelLarge)
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                storyModels.forEach { m ->
                                    FilterChip(
                                        selected = m.modelId == selectedModel.modelId,
                                        onClick = { onSelectModel(m.modelId) },
                                        label = { Text(m.modelName) },
                                    )
                                }
                            }
                        }
                    }

                    items(storyBreakdown.scenes, key = { it.sceneNumber }) { scene ->
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(scene.title, style = MaterialTheme.typography.titleMedium)
                                StatusPill(label = "${scene.durationSeconds}s", color = StudioPurpleBright)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Narration: ${scene.narration}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextPrimary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = scene.visualPrompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            StudioSecondaryButton(
                                text = "Generate Scene ${scene.sceneNumber}",
                                onClick = { onGenerateScene(scene, selectedModel, selectedStyle) },
                                icon = Icons.Filled.PlayArrow,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "story_generate_scene_${scene.sceneNumber}",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ErrorBannerCard(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = StudioError.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, StudioError.copy(alpha = 0.55f)),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = StudioError,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
internal fun NoticeBannerCard(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = StudioCyanBright.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, StudioCyanBright.copy(alpha = 0.45f)),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = StudioCyanBright,
            modifier = Modifier.padding(14.dp),
        )
    }
}
