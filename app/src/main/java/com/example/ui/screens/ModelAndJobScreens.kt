package com.example.ui.screens

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.data.local.CreationEntity
import com.example.data.local.GenerationJobEntity
import com.example.model.JobStatus
import com.example.model.ModelAvailability
import com.example.model.VideoModelSpec
import com.example.production.LocalMp4ClipStitcher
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
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioWarning
import java.io.File

@Composable
fun ModelSelectionScreen(
    models: List<VideoModelSpec>,
    selectedModelId: String,
    availabilityFor: (String) -> ModelAvailability,
    onSelectModel: (String) -> Unit,
    onUseInStudio: (String) -> Unit,
    onBack: () -> Unit,
) {
    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "AI Video Models", onBack = onBack) },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(models, key = { it.modelId }) { model ->
                    val avail = availabilityFor(model.modelId)
                    val isSelected = model.modelId == selectedModelId
                    val pillColor = when (avail) {
                        ModelAvailability.AVAILABLE -> StudioSuccess
                        ModelAvailability.DISABLED_BY_ADMIN -> StudioTextSecondary
                        ModelAvailability.NOT_CONFIGURED -> StudioWarning
                    }

                    StudioGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("model_registry_card_${model.modelId}"),
                        borderColor = if (isSelected) StudioCyanBright else pillColor.copy(alpha = 0.5f),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(model.modelName, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    text = "${model.providerName} • ${model.modelId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioPurpleBright,
                                )
                            }
                            StatusPill(label = avail.label, color = pillColor)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(model.description, style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Modes: ${model.supportedModes.joinToString { it.label }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary,
                        )
                        Text(
                            text = "Ratios: ${model.supportedAspectRatios.joinToString { it.code }} • Durations: ${model.supportedDurations.joinToString { "${it.seconds}s" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary,
                        )
                        if (avail == ModelAvailability.NOT_CONFIGURED) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Model not configured. Please configure the API. (${model.docsNote})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioWarning,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StudioSecondaryButton(
                                text = if (isSelected) "Selected" else "Select",
                                onClick = { onSelectModel(model.modelId) },
                                modifier = Modifier.weight(1f),
                            )
                            StudioPrimaryButton(
                                text = "Open in Studio",
                                onClick = {
                                    onSelectModel(model.modelId)
                                    onUseInStudio(model.modelId)
                                },
                                icon = Icons.Filled.Movie,
                                modifier = Modifier.weight(1.2f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GenerationProgressScreen(
    job: GenerationJobEntity?,
    studioError: String?,
    onRefresh: (String) -> Unit,
    onCancel: (String) -> Unit,
    onOpenPreview: (String) -> Unit,
    onBack: () -> Unit,
) {
    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "Generation Progress", onBack = onBack) },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!studioError.isNullOrBlank()) {
                    ErrorBannerCard(studioError)
                }

                if (job == null) {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Job not found", style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    val statusEnum = runCatching { JobStatus.valueOf(job.status) }.getOrDefault(JobStatus.WAITING)
                    val statusColor = when (statusEnum) {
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
                            Text(job.modelName, style = MaterialTheme.typography.titleLarge)
                            StatusPill(label = statusEnum.label, color = statusColor)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Provider Job ID: ${job.providerJobId ?: "Pending"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioPurpleBright,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(job.prompt, style = MaterialTheme.typography.bodyMedium)

                        if (statusEnum == JobStatus.WAITING || statusEnum == JobStatus.PROCESSING) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = StudioCyanBright,
                            )
                        }

                        if (!job.errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = job.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioError,
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StudioSecondaryButton(
                                text = "Poll Status",
                                onClick = { onRefresh(job.jobId) },
                                icon = Icons.Filled.Refresh,
                                modifier = Modifier.weight(1f),
                                testTag = "job_poll_button",
                            )
                            if (statusEnum == JobStatus.WAITING || statusEnum == JobStatus.PROCESSING) {
                                StudioSecondaryButton(
                                    text = "Cancel",
                                    onClick = { onCancel(job.jobId) },
                                    icon = Icons.Filled.Cancel,
                                    modifier = Modifier.weight(1f),
                                    testTag = "job_cancel_button",
                                )
                            }
                        }

                        if (job.creationId != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            StudioPrimaryButton(
                                text = "Open Project Details",
                                onClick = { onOpenPreview(job.creationId) },
                                icon = Icons.Filled.CheckCircle,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "job_open_preview_button",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VideoPreviewScreen(
    creation: CreationEntity?,
    studioNotice: String?,
    onSaveToLibrary: (String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var isPlaying by remember { mutableStateOf(false) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var localFeedback by remember { mutableStateOf<String?>(null) }

    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "Video Preview", onBack = onBack) },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!studioNotice.isNullOrBlank()) {
                    item { NoticeBannerCard(studioNotice) }
                }
                if (!localFeedback.isNullOrBlank()) {
                    item { NoticeBannerCard(localFeedback!!) }
                }

                if (creation == null) {
                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Project not found", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else {
                    val localFile = creation.localFilePath?.takeIf { File(it).exists() && File(it).length() > 0L }
                    val playableUri = localFile?.let { Uri.fromFile(File(it)) }
                        ?: creation.videoUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }

                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            if (playableUri != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                        .clip(RoundedCornerShape(16.dp)),
                                ) {
                                    AndroidView(
                                        factory = { ctx ->
                                            VideoView(ctx).apply {
                                                setMediaController(MediaController(ctx).apply {
                                                    setAnchorView(this@apply)
                                                })
                                                setVideoURI(playableUri)
                                                setOnPreparedListener { mp ->
                                                    mp.isLooping = true
                                                    start()
                                                    isPlaying = true
                                                }
                                                videoViewRef = this
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                StudioSecondaryButton(
                                    text = if (isPlaying) "Pause Video" else "Play Video",
                                    onClick = {
                                        val vv = videoViewRef ?: return@StudioSecondaryButton
                                        if (vv.isPlaying) {
                                            vv.pause()
                                            isPlaying = false
                                        } else {
                                            vv.start()
                                            isPlaying = true
                                        }
                                    },
                                    icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                if (!creation.thumbnailUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = creation.thumbnailUri,
                                        contentDescription = creation.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(180.dp)
                                            .clip(RoundedCornerShape(14.dp)),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                                Text(
                                    text = if (creation.isDraft) "Saved Draft — Not Yet Rendered" else "Video Stream Unavailable (${creation.status})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudioWarning,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "A playable MP4 appears here only once a configured video provider returns a completed video URL.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioTextSecondary,
                                )
                            }
                        }
                    }

                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(creation.title, style = MaterialTheme.typography.titleLarge)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${creation.modelName} • ${creation.style} • ${creation.aspectRatio} • ${creation.durationSeconds}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioCyanBright,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(creation.prompt, style = MaterialTheme.typography.bodyMedium)

                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                StudioSecondaryButton(
                                    text = "Download MP4",
                                    enabled = localFile != null || !creation.videoUrl.isNullOrBlank(),
                                    onClick = {
                                        if (localFile != null) {
                                            LocalMp4ClipStitcher.exportMp4ToDownloads(
                                                context = context,
                                                sourceFilePath = localFile,
                                                displayFileName = "${creation.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32)}.mp4",
                                            ).onSuccess { msg ->
                                                localFeedback = msg
                                            }.onFailure { err ->
                                                localFeedback = err.message ?: "Download failed."
                                            }
                                        } else {
                                            val url = creation.videoUrl ?: return@StudioSecondaryButton
                                            runCatching {
                                                val req = DownloadManager.Request(Uri.parse(url))
                                                    .setTitle("${creation.title}.mp4")
                                                    .setDescription("Downloading video from Toon AI Video Studio")
                                                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                                    .setDestinationInExternalPublicDir(
                                                        Environment.DIRECTORY_DOWNLOADS,
                                                        "ToonAIStudio/${creation.id}.mp4",
                                                    )
                                                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                                dm.enqueue(req)
                                                localFeedback = "Download queued in Android Downloads."
                                            }.onFailure {
                                                localFeedback = it.message ?: "Download failed."
                                            }
                                        }
                                    },
                                    icon = Icons.Filled.Download,
                                    modifier = Modifier.weight(1f),
                                )
                                StudioSecondaryButton(
                                    text = "Copy Link",
                                    enabled = !creation.videoUrl.isNullOrBlank(),
                                    onClick = {
                                        creation.videoUrl?.let {
                                            clipboard.setText(AnnotatedString(it))
                                            localFeedback = "Video link copied."
                                        }
                                    },
                                    icon = Icons.Filled.ContentCopy,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                StudioSecondaryButton(
                                    text = "Share",
                                    onClick = {
                                        val shareText = buildString {
                                            append(creation.title)
                                            if (!creation.videoUrl.isNullOrBlank()) {
                                                append("\n${creation.videoUrl}")
                                            } else {
                                                append("\nPrompt: ${creation.prompt}")
                                            }
                                        }
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Share Creation"))
                                    },
                                    icon = Icons.Filled.Share,
                                    modifier = Modifier.weight(1f),
                                )
                                StudioSecondaryButton(
                                    text = "Save",
                                    onClick = { onSaveToLibrary(creation.id) },
                                    icon = Icons.Filled.Bookmark,
                                    modifier = Modifier.weight(1f),
                                )
                                StudioSecondaryButton(
                                    text = "Delete",
                                    onClick = {
                                        onDelete(creation.id)
                                        onBack()
                                    },
                                    icon = Icons.Filled.Delete,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
