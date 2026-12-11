package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CreationEntity
import com.example.data.local.ModelConfigEntity
import com.example.data.local.UserEntity
import com.example.data.preferences.StudioPrefsSnapshot
import com.example.model.ModelAvailability
import com.example.model.VideoModelSpec
import com.example.ui.components.FreeQuotaBadge
import com.example.ui.components.OfflineStatusBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioBackground
import com.example.ui.components.StudioGlassCard
import com.example.ui.components.StudioPrimaryButton
import com.example.ui.components.ToonAiLogo
import com.example.ui.navigation.StudioRoutes
import com.example.ui.theme.StudioBlueBright
import com.example.ui.theme.StudioCyanBright
import com.example.ui.theme.StudioNavyDeep
import com.example.ui.theme.StudioPurpleBright
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class StudioToolTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val route: String,
    val testTag: String,
)

@Composable
fun DashboardScreen(
    user: UserEntity?,
    prefs: StudioPrefsSnapshot,
    isOnline: Boolean,
    recentCreations: List<CreationEntity>,
    models: List<VideoModelSpec>,
    modelConfigs: List<ModelConfigEntity>,
    availabilityFor: (String) -> ModelAvailability,
    onNavigate: (String) -> Unit,
) {
    val toolTiles = listOf(
        StudioToolTile(
            title = "Text to Video",
            subtitle = "Prompt to cinema & cartoon",
            icon = Icons.Filled.MovieFilter,
            accent = StudioCyanBright,
            route = StudioRoutes.TEXT_TO_VIDEO,
            testTag = "tile_text_to_video",
        ),
        StudioToolTile(
            title = "Image to Video",
            subtitle = "Animate JPG, PNG & WEBP",
            icon = Icons.Filled.Image,
            accent = StudioPurpleBright,
            route = StudioRoutes.IMAGE_TO_VIDEO,
            testTag = "tile_image_to_video",
        ),
        StudioToolTile(
            title = "Story to Video",
            subtitle = "Hindi, Bengali & English scenes",
            icon = Icons.Filled.AutoStories,
            accent = StudioBlueBright,
            route = StudioRoutes.STORY_TO_VIDEO,
            testTag = "tile_story_to_video",
        ),
        StudioToolTile(
            title = "AI Prompt Generator",
            subtitle = "Expand ideas into shot prompts",
            icon = Icons.Filled.AutoAwesome,
            accent = StudioCyanBright,
            route = StudioRoutes.PROMPT_GENERATOR,
            testTag = "tile_prompt_generator",
        ),
        StudioToolTile(
            title = "AI Voice Generator",
            subtitle = "Multilingual TTS & WAV export",
            icon = Icons.Filled.RecordVoiceOver,
            accent = StudioSuccess,
            route = StudioRoutes.VOICE_GENERATOR,
            testTag = "tile_voice_generator",
        ),
        StudioToolTile(
            title = "My Creations",
            subtitle = "Saved library, drafts & export",
            icon = Icons.Filled.FolderSpecial,
            accent = StudioPurpleBright,
            route = StudioRoutes.MY_CREATIONS,
            testTag = "tile_my_creations",
        ),
    )

    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 760.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToonAiLogo(compact = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (user?.role == "ADMIN") {
                                IconButton(
                                    onClick = { onNavigate(StudioRoutes.ADMIN_DASHBOARD) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("dashboard_admin_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AdminPanelSettings,
                                        contentDescription = "Admin Dashboard",
                                        tint = StudioWarning,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onNavigate(StudioRoutes.USER_PROFILE) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_profile_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = "User Profile",
                                    tint = StudioCyanBright,
                                )
                            }
                            IconButton(
                                onClick = { onNavigate(StudioRoutes.SETTINGS) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_settings_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "Settings",
                                    tint = StudioTextSecondary,
                                )
                            }
                        }
                    }
                }

                item {
                    OfflineStatusBanner(isOnline = isOnline)
                }

                // Welcome Hero Card
                item {
                    StudioGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_studio_hero_1797009248894),
                                contentDescription = "Toon AI Video Studio Banner",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                StudioNavyDeep.copy(alpha = 0.25f),
                                                StudioNavyDeep.copy(alpha = 0.92f),
                                            )
                                        )
                                    )
                                    .padding(18.dp),
                            ) {
                                Column(
                                    modifier = Modifier.align(Alignment.BottomStart),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FreeQuotaBadge(
                                        usedToday = prefs.usedTodayCount,
                                        dailyLimit = prefs.dailyFreeLimit,
                                    )
                                    Text(
                                        text = "Welcome, ${user?.displayName ?: "Creator"}",
                                        style = MaterialTheme.typography.headlineMedium,
                                    )
                                    Text(
                                        text = if (user?.isDemo == true) {
                                            "Demo Mode Active • Build prompts, stories & real TTS voiceovers free"
                                        } else {
                                            "Bring cartoons, cinema & multilingual stories to life for free"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StudioTextSecondary,
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.padding(16.dp)) {
                            StudioPrimaryButton(
                                text = "Create New Video",
                                onClick = { onNavigate(StudioRoutes.TEXT_TO_VIDEO) },
                                icon = Icons.Filled.VideoCall,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "dashboard_create_new_video_button",
                            )
                        }
                    }
                }

                // Featured: AI COMPLETE VIDEO MAKER
                item {
                    StudioGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tile_complete_video_maker"),
                        onClick = { onNavigate(StudioRoutes.COMPLETE_VIDEO_MAKER) },
                        borderColor = StudioCyanBright,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                StatusPill(label = "ALL-IN-ONE STUDIO", color = StudioCyanBright)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "AI COMPLETE VIDEO MAKER",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    text = "One prompt → Video, Dialogue, Music, SFX, Captions & Timeline Editor",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioTextSecondary,
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "AI Complete Video Maker",
                                tint = StudioCyanBright,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }

                // Creative Tools Grid (2 columns)
                item {
                    Text(
                        text = "Creative Studio Tools",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        toolTiles.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                rowItems.forEach { tile ->
                                    StudioGlassCard(
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag(tile.testTag),
                                        onClick = { onNavigate(tile.route) },
                                        contentPadding = PaddingValues(14.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(tile.accent.copy(alpha = 0.16f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = tile.icon,
                                                contentDescription = tile.title,
                                                tint = tile.accent,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = tile.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = tile.subtitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = StudioTextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Available AI Models
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Available AI Models",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        androidx.compose.material3.TextButton(
                            onClick = { onNavigate(StudioRoutes.MODEL_SELECTION) },
                            modifier = Modifier.testTag("dashboard_view_all_models_button"),
                        ) {
                            Text("All Models", color = StudioCyanBright)
                        }
                    }
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(models, key = { it.modelId }) { model ->
                            val avail = availabilityFor(model.modelId)
                            val statusColor = when (avail) {
                                ModelAvailability.AVAILABLE -> StudioSuccess
                                ModelAvailability.DISABLED_BY_ADMIN -> StudioTextSecondary
                                ModelAvailability.NOT_CONFIGURED -> StudioWarning
                            }
                            StudioGlassCard(
                                modifier = Modifier
                                    .width(240.dp)
                                    .testTag("dashboard_model_card_${model.modelId}"),
                                onClick = { onNavigate(StudioRoutes.MODEL_SELECTION) },
                                contentPadding = PaddingValues(14.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Memory,
                                        contentDescription = null,
                                        tint = StudioCyanBright,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    StatusPill(label = avail.label, color = statusColor)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = model.modelName,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = model.providerName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioPurpleBright,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = model.supportedDurations.joinToString(" • ") { "${it.seconds}s" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioTextSecondary,
                                )
                            }
                        }
                    }
                }

                // Recent Projects
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Recent Projects",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        androidx.compose.material3.TextButton(
                            onClick = { onNavigate(StudioRoutes.MY_CREATIONS) },
                            modifier = Modifier.testTag("dashboard_view_creations_button"),
                        ) {
                            Text("Open Library", color = StudioCyanBright)
                        }
                    }
                }

                if (recentCreations.isEmpty()) {
                    item {
                        StudioGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onNavigate(StudioRoutes.TEXT_TO_VIDEO) },
                        ) {
                            Text(
                                text = "No projects yet",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Create a prompt, save an offline draft, or synthesize a multilingual voiceover to see your studio history here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                            )
                        }
                    }
                } else {
                    items(recentCreations.take(4), key = { it.id }) { item ->
                        val dateStr = SimpleDateFormat("MMM d, HH:mm", Locale.US)
                            .format(Date(item.createdAt))
                        StudioGlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recent_project_${item.id}"),
                            onClick = { onNavigate(StudioRoutes.videoPreview(item.id)) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${item.modelName} • ${item.aspectRatio} • $dateStr",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StudioTextSecondary,
                                    )
                                }
                                StatusPill(
                                    label = if (item.isDraft) "Draft" else item.status,
                                    color = if (item.isDraft) StudioPurpleBright else StudioCyanBright,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
