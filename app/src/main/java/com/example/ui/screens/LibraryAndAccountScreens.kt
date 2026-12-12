package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.CreationEntity
import com.example.data.local.GenerationJobEntity
import com.example.data.local.ModelConfigEntity
import com.example.data.local.ProviderErrorEntity
import com.example.data.local.UserEntity
import com.example.data.preferences.StudioPrefsSnapshot
import com.example.model.CompleteVideoProject
import com.example.model.GenerationType
import com.example.model.PipelineStageStatus
import com.example.ui.components.FreeQuotaBadge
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
import com.example.video.ApiDiagnosticReport
import com.example.video.GeminiApiKeyProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyCreationsScreen(
    creations: List<CreationEntity>,
    onOpenCreation: (String) -> Unit,
    onDeleteCreation: (String) -> Unit,
    onBack: () -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFilter by rememberSaveable { mutableStateOf("ALL") }

    val filtered = remember(creations, searchQuery, activeFilter) {
        creations.filter { item ->
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.prompt.contains(searchQuery, ignoreCase = true) ||
                item.modelName.contains(searchQuery, ignoreCase = true)
            val matchesType = when (activeFilter) {
                "ALL" -> true
                "DRAFTS" -> item.isDraft
                else -> item.generationType == activeFilter
            }
            matchesQuery && matchesType
        }
    }

    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "My Creations", onBack = onBack) },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search creations by title, prompt, or model") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("creations_search_input"),
                    )
                }

                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val filters = listOf(
                            "ALL" to "All",
                            GenerationType.TEXT_TO_VIDEO.name to "Text to Video",
                            GenerationType.IMAGE_TO_VIDEO.name to "Image to Video",
                            GenerationType.STORY_TO_VIDEO.name to "Story to Video",
                            "DRAFTS" to "Offline Drafts",
                        )
                        filters.forEach { (key, label) ->
                            FilterChip(
                                selected = activeFilter == key,
                                onClick = { activeFilter = key },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_creations_1797009247804),
                                contentDescription = "Empty studio library",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("No saved creations match this view", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Save drafts offline or generate clips with a configured provider to build your library.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        val dateStr = SimpleDateFormat("MMM d, yyyy", Locale.US)
                            .format(Date(item.createdAt))
                        StudioGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenCreation(item.id) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!item.thumbnailUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = item.thumbnailUri,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_empty_creations_1797009247804),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${item.modelName} • $dateStr",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StudioTextSecondary,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    StatusPill(
                                        label = if (item.isDraft) "Draft" else item.status,
                                        color = if (item.isDraft) StudioPurpleBright else StudioCyanBright,
                                    )
                                }
                                IconButton(onClick = { onDeleteCreation(item.id) }) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete creation",
                                        tint = StudioError,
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

@Composable
fun UserProfileScreen(
    user: UserEntity?,
    prefs: StudioPrefsSnapshot,
    creationCount: Int,
    onLogout: () -> Unit,
    onOpenAdmin: () -> Unit,
    onBack: () -> Unit,
) {
    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "User Profile", onBack = onBack) },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = "User avatar",
                            tint = StudioCyanBright,
                            modifier = Modifier.size(44.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(user?.displayName ?: "Creator", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = user?.email ?: "Local Session",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                            )
                        }
                        StatusPill(
                            label = if (user?.isDemo == true) "Demo" else (user?.role ?: "USER"),
                            color = if (user?.role == "ADMIN") StudioWarning else StudioCyanBright,
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    FreeQuotaBadge(usedToday = prefs.usedTodayCount, dailyLimit = prefs.dailyFreeLimit)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Saved Projects & Drafts: $creationCount",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTextSecondary,
                    )
                }

                if (user?.role == "ADMIN") {
                    StudioSecondaryButton(
                        text = "Open Admin Dashboard",
                        onClick = onOpenAdmin,
                        icon = Icons.Filled.AdminPanelSettings,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                StudioPrimaryButton(
                    text = "Sign Out",
                    onClick = onLogout,
                    icon = Icons.Filled.Logout,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "profile_logout_button",
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    user: UserEntity?,
    prefs: StudioPrefsSnapshot,
    onUpdateSettings: (offlineCache: Boolean?, autoEnhance: Boolean?, preferredAspect: String?) -> Unit,
    onOpenAdmin: () -> Unit,
    onBack: () -> Unit,
) {
    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "Studio Settings", onBack = onBack) },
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
                        Text("Offline & Creative Preferences", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Offline Metadata & Draft Cache", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Keep drafts and saved creations accessible offline.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioTextSecondary,
                                )
                            }
                            Switch(
                                checked = prefs.offlineCacheEnabled,
                                onCheckedChange = { onUpdateSettings(it, null, null) },
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto-Suggest Prompt Polish", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Offer cinematic structure hints while drafting.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioTextSecondary,
                                )
                            }
                            Switch(
                                checked = prefs.autoEnhancePrompts,
                                onCheckedChange = { onUpdateSettings(null, it, null) },
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Default Aspect Ratio", style = MaterialTheme.typography.labelLarge)
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("16:9", "9:16", "1:1").forEach { code ->
                                FilterChip(
                                    selected = prefs.preferredAspectRatio == code,
                                    onClick = { onUpdateSettings(null, null, code) },
                                    label = { Text(code) },
                                )
                            }
                        }
                    }
                }

                item {
                    StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Free Platform Policy", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "TOON AI VIDEO STUDIO is free for every user—no paid plans, no credit cards, and no paywalls. Daily usage quotas help preserve shared API capacity fairly.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioTextSecondary,
                        )
                    }
                }

                if (user?.role == "ADMIN") {
                    item {
                        StudioPrimaryButton(
                            text = "Admin Dashboard",
                            onClick = onOpenAdmin,
                            icon = Icons.Filled.AdminPanelSettings,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_admin_button",
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AdminDashboardScreen(
    user: UserEntity?,
    prefs: StudioPrefsSnapshot,
    modelConfigs: List<ModelConfigEntity>,
    allJobs: List<GenerationJobEntity>,
    providerErrors: List<ProviderErrorEntity>,
    latestCompleteProject: CompleteVideoProject?,
    apiDiagnosticReport: ApiDiagnosticReport?,
    isRunningApiTest: Boolean,
    studioError: String?,
    studioNotice: String?,
    onSaveModelConfig: (modelId: String, isEnabled: Boolean, endpointUrl: String) -> Unit,
    onSaveProductionEndpoints: (musicUrl: String, sfxUrl: String, asrUrl: String, renderUrl: String) -> Unit,
    onUpdateDailyLimit: (Int) -> Unit,
    onResetQuota: () -> Unit,
    onClearErrors: () -> Unit,
    onRunApiTest: (includeLiveVideo: Boolean) -> Unit,
    onOpenTimelineEditor: () -> Unit,
    onBack: () -> Unit,
) {
    StudioBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { StudioTopBar(title = "Admin Dashboard", onBack = onBack) },
        ) { innerPadding ->
            if (user?.role != "ADMIN") {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp),
                ) {
                    ErrorBannerCard("Access Denied: Admin role is required to view or modify studio provider settings.")
                }
            } else {
                var sliderLimit by remember(prefs.dailyFreeLimit) {
                    mutableFloatStateOf(prefs.dailyFreeLimit.toFloat())
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!studioError.isNullOrBlank()) {
                        item { ErrorBannerCard(studioError) }
                    }
                    if (!studioNotice.isNullOrBlank()) {
                        item { NoticeBannerCard(studioNotice) }
                    }

                    // Daily Quota Controls
                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Free-Tier Usage Limits", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Daily limit: ${sliderLimit.toInt()} credits/user (Used today: ${prefs.usedTodayCount})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioCyanBright,
                            )
                            Slider(
                                value = sliderLimit,
                                onValueChange = { sliderLimit = it },
                                valueRange = 1f..50f,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                StudioPrimaryButton(
                                    text = "Apply Limit",
                                    onClick = { onUpdateDailyLimit(sliderLimit.toInt()) },
                                    modifier = Modifier.weight(1f),
                                )
                                StudioSecondaryButton(
                                    text = "Reset Today",
                                    onClick = onResetQuota,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // Admin-Only API Connection & Video Generation Test
                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("API Connection Test", style = MaterialTheme.typography.titleLarge)
                                StatusPill(
                                    label = GeminiApiKeyProvider.maskedKeyLabel(),
                                    color = if (GeminiApiKeyProvider.isConfigured()) StudioSuccess else StudioWarning,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Verifies API key validity, Google Gemini endpoint reachability, model availability (gemini-omni-1.2-flash), billing/quota tier, job submission, status polling, and MP4 retrieval. API keys are never exposed.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Billing requirement: gemini-omni-1.2-flash requires a paid-tier Gemini API billing account in Google AI Studio. Free-tier keys return HTTP 403/429.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioWarning,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                StudioSecondaryButton(
                                    text = "Test Auth & Model",
                                    enabled = !isRunningApiTest,
                                    onClick = { onRunApiTest(false) },
                                    modifier = Modifier.weight(1f),
                                    testTag = "admin_test_auth_button",
                                )
                                StudioPrimaryButton(
                                    text = if (isRunningApiTest) "Testing..." else "Full Video Test",
                                    enabled = !isRunningApiTest,
                                    onClick = { onRunApiTest(true) },
                                    modifier = Modifier.weight(1f),
                                    testTag = "admin_test_full_video_button",
                                )
                            }
                            if (isRunningApiTest) {
                                Spacer(modifier = Modifier.height(10.dp))
                                androidx.compose.material3.LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = StudioCyanBright,
                                )
                            }
                            if (apiDiagnosticReport != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                StatusPill(
                                    label = if (apiDiagnosticReport.overallPassed) "PASSED" else "FAILED",
                                    color = if (apiDiagnosticReport.overallPassed) StudioSuccess else StudioError,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = apiDiagnosticReport.summary,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                apiDiagnosticReport.checks.forEach { check ->
                                    val codeBadge = check.httpCode?.let { "HTTP $it" } ?: "CHECK"
                                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(check.stepName, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                            StatusPill(
                                                label = if (check.passed) "$codeBadge OK" else "$codeBadge FAIL",
                                                color = if (check.passed) StudioSuccess else StudioError,
                                            )
                                        }
                                        Text(
                                            text = check.endpoint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StudioPurpleBright,
                                        )
                                        Text(
                                            text = check.detail,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = StudioTextSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Provider Configuration
                    item {
                        Text("AI Provider Configurations", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Gemini Omni 1.2 Flash connects directly via GEMINI_API_KEY in AI Studio Secrets (or optional HTTPS proxy below). Third-party models use your HTTPS server proxy.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioTextSecondary,
                        )
                    }

                    items(modelConfigs, key = { it.modelId }) { cfg ->
                        var enabled by remember(cfg.modelId, cfg.isEnabled) { mutableStateOf(cfg.isEnabled) }
                        var endpoint by remember(cfg.modelId, cfg.backendEndpointUrl) { mutableStateOf(cfg.backendEndpointUrl) }

                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${cfg.providerName} • ${cfg.modelName}", style = MaterialTheme.typography.titleMedium)
                                    Text(cfg.modelId, style = MaterialTheme.typography.labelSmall, color = StudioPurpleBright)
                                }
                                Switch(checked = enabled, onCheckedChange = { enabled = it })
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = endpoint,
                                onValueChange = { endpoint = it },
                                label = { Text("HTTPS Backend Proxy URL") },
                                placeholder = { Text("https://your-studio-backend.run.app") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill(
                                    label = if (cfg.isApiConfigured) "Configured" else "Not Configured",
                                    color = if (cfg.isApiConfigured) StudioSuccess else StudioWarning,
                                )
                                StudioSecondaryButton(
                                    text = "Save Config",
                                    onClick = { onSaveModelConfig(cfg.modelId, enabled, endpoint) },
                                )
                            }
                        }
                    }

                    // Media Production Backend Services (Music, SFX, ASR, FFmpeg Render)
                    item {
                        var musicUrl by remember(prefs.musicEndpointUrl) { mutableStateOf(prefs.musicEndpointUrl) }
                        var sfxUrl by remember(prefs.sfxEndpointUrl) { mutableStateOf(prefs.sfxEndpointUrl) }
                        var asrUrl by remember(prefs.asrEndpointUrl) { mutableStateOf(prefs.asrEndpointUrl) }
                        var renderUrl by remember(prefs.renderEndpointUrl) { mutableStateOf(prefs.renderEndpointUrl) }

                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Media Production Backend Adapters", style = MaterialTheme.typography.titleLarge)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Configure separate HTTPS server proxies for Music, Sound Effects, Speech-to-Text Captions, and FFmpeg Render/Mix.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = musicUrl,
                                onValueChange = { musicUrl = it },
                                label = { Text("Music Provider HTTPS Proxy") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = sfxUrl,
                                onValueChange = { sfxUrl = it },
                                label = { Text("Sound Effects HTTPS Proxy") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = asrUrl,
                                onValueChange = { asrUrl = it },
                                label = { Text("Speech-to-Text (ASR) HTTPS Proxy") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = renderUrl,
                                onValueChange = { renderUrl = it },
                                label = { Text("FFmpeg Video Render & Mixer HTTPS Proxy") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            StudioPrimaryButton(
                                text = "Save Media Service Endpoints",
                                onClick = { onSaveProductionEndpoints(musicUrl, sfxUrl, asrUrl, renderUrl) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    // Admin-Only Pipeline & Production Diagnostics
                    item {
                        Text("Pipeline & Production Diagnostics", style = MaterialTheme.typography.titleLarge)
                    }
                    item {
                        StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                            if (latestCompleteProject == null) {
                                Text(
                                    text = "No complete video production runs yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioTextSecondary,
                                )
                            } else {
                                Text(
                                    text = "Phase: ${latestCompleteProject.directPhase.label}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                latestCompleteProject.adminDiagnosticMessage?.let { diag ->
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = diag,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = StudioWarning,
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                latestCompleteProject.stages.forEach { stage ->
                                    val color = when (stage.status) {
                                        PipelineStageStatus.COMPLETED -> StudioSuccess
                                        PipelineStageStatus.RUNNING -> StudioCyanBright
                                        PipelineStageStatus.NEEDS_CONFIG -> StudioWarning
                                        PipelineStageStatus.FAILED -> StudioError
                                        PipelineStageStatus.PENDING -> StudioTextSecondary
                                    }
                                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(stage.stageName, style = MaterialTheme.typography.labelLarge)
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
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    // Recent Jobs
                    item {
                        Text("Recent Generation Jobs (${allJobs.size})", style = MaterialTheme.typography.titleLarge)
                    }
                    if (allJobs.isEmpty()) {
                        item {
                            StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text("No generation jobs dispatched yet.", color = StudioTextSecondary)
                            }
                        }
                    } else {
                        items(allJobs.take(10), key = { it.jobId }) { job ->
                            StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(job.modelName, style = MaterialTheme.typography.titleMedium)
                                    StatusPill(label = job.status, color = StudioCyanBright)
                                }
                                Text(
                                    text = job.prompt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioTextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Provider Errors
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Provider Errors (${providerErrors.size})", style = MaterialTheme.typography.titleLarge)
                            if (providerErrors.isNotEmpty()) {
                                androidx.compose.material3.TextButton(onClick = onClearErrors) {
                                    Text("Clear Logs", color = StudioCyanBright)
                                }
                            }
                        }
                    }
                    if (providerErrors.isEmpty()) {
                        item {
                            StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text("No provider errors logged.", color = StudioTextSecondary)
                            }
                        }
                    } else {
                        items(providerErrors.take(15), key = { it.id }) { err ->
                            StudioGlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text("${err.providerName} (${err.modelId})", style = MaterialTheme.typography.labelLarge, color = StudioError)
                                Text(err.errorMessage, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
