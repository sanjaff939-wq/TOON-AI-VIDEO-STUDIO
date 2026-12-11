package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.model.GenerationType
import com.example.ui.StudioViewModel
import com.example.ui.navigation.StudioRoutes
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.CompleteVideoMakerScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GenerationProgressScreen
import com.example.ui.screens.ImageToVideoScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.ModelSelectionScreen
import com.example.ui.screens.MyCreationsScreen
import com.example.ui.screens.PromptGeneratorScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SignupScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StoryToVideoScreen
import com.example.ui.screens.TimelineEditorScreen
import com.example.ui.screens.UserProfileScreen
import com.example.ui.screens.VideoPreviewScreen
import com.example.ui.screens.VoiceGeneratorScreen
import com.example.ui.theme.ToonAIStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            ToonAIStudioTheme {
                ToonAiStudioApp()
            }
        }
    }
}

@Composable
fun ToonAiStudioApp(
    viewModel: StudioViewModel = viewModel(),
) {
    val navController = rememberNavController()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val user by viewModel.currentUser.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val creations by viewModel.creations.collectAsStateWithLifecycle()
    val modelConfigs by viewModel.modelConfigs.collectAsStateWithLifecycle()
    val allJobs by viewModel.allJobs.collectAsStateWithLifecycle()
    val providerErrors by viewModel.providerErrors.collectAsStateWithLifecycle()
    val selectedModelId by viewModel.selectedModelId.collectAsStateWithLifecycle()
    val draftPrompt by viewModel.draftTextToVideoPrompt.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val authMessage by viewModel.authMessage.collectAsStateWithLifecycle()
    val studioError by viewModel.studioError.collectAsStateWithLifecycle()
    val studioNotice by viewModel.studioNotice.collectAsStateWithLifecycle()
    val generatedPrompt by viewModel.generatedPrompt.collectAsStateWithLifecycle()
    val storyBreakdown by viewModel.storyBreakdown.collectAsStateWithLifecycle()
    val preparedImage by viewModel.preparedImage.collectAsStateWithLifecycle()
    val imageUploadError by viewModel.imageUploadError.collectAsStateWithLifecycle()
    val ttsStatus by viewModel.ttsStatus.collectAsStateWithLifecycle()
    val ttsVoices by viewModel.ttsVoices.collectAsStateWithLifecycle()
    val completeProject by viewModel.completeProject.collectAsStateWithLifecycle()
    val isRunningCompletePipeline by viewModel.isRunningCompletePipeline.collectAsStateWithLifecycle()

    val selectedModel = viewModel.allModels.firstOrNull { it.modelId == selectedModelId }
        ?: viewModel.allModels.first()

    NavHost(
        navController = navController,
        startDestination = StudioRoutes.SPLASH,
    ) {
        composable(StudioRoutes.SPLASH) {
            SplashScreen(
                isSignedIn = !prefs.currentUserId.isNullOrBlank(),
                onNavigateNext = { authenticated ->
                    val dest = if (authenticated) StudioRoutes.DASHBOARD else StudioRoutes.LOGIN
                    navController.navigate(dest) {
                        popUpTo(StudioRoutes.SPLASH) { inclusive = true }
                    }
                },
            )
        }

        composable(StudioRoutes.LOGIN) {
            LoginScreen(
                authError = authError,
                authMessage = authMessage,
                onLogin = { email, password ->
                    viewModel.login(email, password) {
                        navController.navigate(StudioRoutes.DASHBOARD) {
                            popUpTo(StudioRoutes.LOGIN) { inclusive = true }
                        }
                    }
                },
                onDemoMode = { asAdmin ->
                    viewModel.enterDemoMode(asAdmin) {
                        navController.navigate(StudioRoutes.DASHBOARD) {
                            popUpTo(StudioRoutes.LOGIN) { inclusive = true }
                        }
                    }
                },
                onResetPassword = { email, newPass ->
                    viewModel.resetPassword(email, newPass)
                },
                onGoToSignup = {
                    navController.navigate(StudioRoutes.SIGNUP)
                },
                onClearFeedback = { viewModel.clearFeedback() },
            )
        }

        composable(StudioRoutes.SIGNUP) {
            SignupScreen(
                authError = authError,
                onSignup = { name, email, password, makeAdmin ->
                    viewModel.signUp(name, email, password, makeAdmin) {
                        navController.navigate(StudioRoutes.DASHBOARD) {
                            popUpTo(StudioRoutes.LOGIN) { inclusive = true }
                        }
                    }
                },
                onGoToLogin = { navController.popBackStack() },
                onClearFeedback = { viewModel.clearFeedback() },
            )
        }

        composable(StudioRoutes.DASHBOARD) {
            DashboardScreen(
                user = user,
                prefs = prefs,
                isOnline = isOnline,
                recentCreations = creations,
                models = viewModel.allModels,
                modelConfigs = modelConfigs,
                availabilityFor = { id -> viewModel.availabilityFor(id, modelConfigs) },
                onNavigate = { route ->
                    viewModel.clearFeedback()
                    navController.navigate(route)
                },
            )
        }

        composable(StudioRoutes.TEXT_TO_VIDEO) {
            CompleteVideoMakerScreen(
                models = viewModel.allModels,
                selectedModel = selectedModel,
                prefs = prefs,
                availabilityFor = { id -> viewModel.availabilityFor(id, modelConfigs) },
                initialPrompt = draftPrompt,
                completeProject = completeProject,
                isRunningPipeline = isRunningCompletePipeline,
                isOnline = isOnline,
                isFirebaseAiConnected = viewModel.isFirebaseAiConnected,
                studioError = studioError,
                studioNotice = studioNotice,
                onSelectModel = { viewModel.selectModel(it) },
                onPromptChange = { viewModel.updateDraftTextToVideoPrompt(it) },
                onSavePreferences = { modelId, lang, ratio, dur, style, gender, preset, music, lipSync ->
                    viewModel.updateGenerationPreferences(
                        modelId = modelId,
                        language = lang,
                        aspectRatio = ratio,
                        duration = dur,
                        visualStyle = style,
                        voiceGender = gender,
                        voicePreset = preset,
                        musicCategory = music,
                        lipSyncEnabled = lipSync,
                    )
                },
                onEnhancePrompt = { raw, style, cb -> viewModel.enhancePrompt(raw, style, cb) },
                onGenerateCompleteVideo = { prompt, lang, dur, ratio, style, gender, preset, lipSync, music, model ->
                    viewModel.generateCompleteVideo(
                        prompt = prompt,
                        language = lang,
                        duration = dur,
                        aspectRatio = ratio,
                        visualStyle = style,
                        voiceGender = gender,
                        voicePreset = preset,
                        lipSyncEnabled = lipSync,
                        musicCategory = music,
                        model = model,
                    )
                },
                onPollSceneJobs = { viewModel.pollCompleteSceneJobs() },
                onPollFinalExport = { viewModel.pollFinalCompleteExport() },
                onOpenTimelineEditor = { navController.navigate(StudioRoutes.TIMELINE_EDITOR) },
                onOpenModelRegistry = { navController.navigate(StudioRoutes.MODEL_SELECTION) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.IMAGE_TO_VIDEO) {
            ImageToVideoScreen(
                models = viewModel.allModels,
                selectedModel = selectedModel,
                preparedImage = preparedImage,
                imageUploadError = imageUploadError,
                availabilityFor = { id -> viewModel.availabilityFor(id, modelConfigs) },
                isOnline = isOnline,
                studioError = studioError,
                studioNotice = studioNotice,
                onImagePicked = { viewModel.onImagePicked(it) },
                onClearImage = { viewModel.clearPickedImage() },
                onSelectModel = { viewModel.selectModel(it) },
                onSaveDraft = { title, prompt, model, dur, thumb ->
                    viewModel.saveDraft(
                        title = title,
                        prompt = prompt,
                        negativePrompt = "",
                        generationType = GenerationType.IMAGE_TO_VIDEO,
                        model = model,
                        style = com.example.model.VideoStyle.REALISTIC_CINEMATIC,
                        aspectRatio = com.example.model.AspectRatioOption.LANDSCAPE_16_9,
                        duration = dur,
                        thumbnailUri = thumb,
                    )
                },
                onGenerate = { title, prompt, model, dur ->
                    viewModel.submitImageToVideo(title, prompt, model, dur) { jobId ->
                        navController.navigate(StudioRoutes.generationProgress(jobId))
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.STORY_TO_VIDEO) {
            StoryToVideoScreen(
                models = viewModel.allModels,
                selectedModel = selectedModel,
                storyBreakdown = storyBreakdown,
                isOnline = isOnline,
                isFirebaseAiConnected = viewModel.isFirebaseAiConnected,
                studioError = studioError,
                onSelectModel = { viewModel.selectModel(it) },
                onAnalyzeStory = { story, lang, style -> viewModel.analyzeStory(story, lang, style) },
                onGenerateScene = { scene, model, style ->
                    viewModel.generateStoryScene(scene, model, style) { jobId ->
                        navController.navigate(StudioRoutes.generationProgress(jobId))
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.PROMPT_GENERATOR) {
            PromptGeneratorScreen(
                generatedPrompt = generatedPrompt,
                isFirebaseAiConnected = viewModel.isFirebaseAiConnected,
                studioError = studioError,
                onGeneratePrompt = { idea, style, dur ->
                    viewModel.generateDetailedPrompt(idea, style, dur)
                },
                onSendToTextToVideo = { fullPrompt ->
                    viewModel.sendPromptToTextToVideo(fullPrompt)
                    navController.navigate(StudioRoutes.TEXT_TO_VIDEO)
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.VOICE_GENERATOR) {
            VoiceGeneratorScreen(
                ttsManager = viewModel.ttsManager,
                ttsStatus = ttsStatus,
                voices = ttsVoices,
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.MODEL_SELECTION) {
            ModelSelectionScreen(
                models = viewModel.allModels,
                selectedModelId = selectedModelId,
                availabilityFor = { id -> viewModel.availabilityFor(id, modelConfigs) },
                onSelectModel = { viewModel.selectModel(it) },
                onUseInStudio = {
                    navController.navigate(StudioRoutes.TEXT_TO_VIDEO)
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = StudioRoutes.GENERATION_PROGRESS,
            arguments = listOf(navArgument("jobId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val jobId = backStackEntry.arguments?.getString("jobId").orEmpty()
            val job by viewModel.observeJob(jobId).collectAsStateWithLifecycle(initialValue = null)
            GenerationProgressScreen(
                job = job,
                studioError = studioError,
                onRefresh = { viewModel.refreshJob(it) },
                onCancel = { viewModel.cancelJob(it) },
                onOpenPreview = { creationId ->
                    navController.navigate(StudioRoutes.videoPreview(creationId))
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = StudioRoutes.VIDEO_PREVIEW,
            arguments = listOf(navArgument("creationId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val creationId = backStackEntry.arguments?.getString("creationId").orEmpty()
            val creation by viewModel.observeCreation(creationId).collectAsStateWithLifecycle(initialValue = null)
            VideoPreviewScreen(
                creation = creation,
                studioNotice = studioNotice,
                onSaveToLibrary = { viewModel.saveToLibrary(it) },
                onDelete = { viewModel.deleteCreation(it) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.MY_CREATIONS) {
            MyCreationsScreen(
                creations = creations,
                onOpenCreation = { creationId ->
                    navController.navigate(StudioRoutes.videoPreview(creationId))
                },
                onDeleteCreation = { viewModel.deleteCreation(it) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.USER_PROFILE) {
            UserProfileScreen(
                user = user,
                prefs = prefs,
                creationCount = creations.size,
                onLogout = {
                    viewModel.logout {
                        navController.navigate(StudioRoutes.LOGIN) {
                            popUpTo(StudioRoutes.DASHBOARD) { inclusive = true }
                        }
                    }
                },
                onOpenAdmin = { navController.navigate(StudioRoutes.ADMIN_DASHBOARD) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.SETTINGS) {
            SettingsScreen(
                user = user,
                prefs = prefs,
                onUpdateSettings = { offline, enhance, aspect ->
                    viewModel.updateSettings(offline, enhance, aspect)
                },
                onOpenAdmin = { navController.navigate(StudioRoutes.ADMIN_DASHBOARD) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.ADMIN_DASHBOARD) {
            AdminDashboardScreen(
                user = user,
                prefs = prefs,
                modelConfigs = modelConfigs,
                allJobs = allJobs,
                providerErrors = providerErrors,
                studioError = studioError,
                studioNotice = studioNotice,
                onSaveModelConfig = { id, enabled, url ->
                    viewModel.adminSaveModelConfig(id, enabled, url)
                },
                onSaveProductionEndpoints = { musicUrl, sfxUrl, asrUrl, renderUrl ->
                    viewModel.adminSaveProductionEndpoints(musicUrl, sfxUrl, asrUrl, renderUrl)
                },
                onUpdateDailyLimit = { viewModel.adminUpdateDailyLimit(it) },
                onResetQuota = { viewModel.adminResetQuota() },
                onClearErrors = { viewModel.adminClearErrors() },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.COMPLETE_VIDEO_MAKER) {
            CompleteVideoMakerScreen(
                models = viewModel.allModels,
                selectedModel = selectedModel,
                prefs = prefs,
                availabilityFor = { id -> viewModel.availabilityFor(id, modelConfigs) },
                initialPrompt = draftPrompt,
                completeProject = completeProject,
                isRunningPipeline = isRunningCompletePipeline,
                isOnline = isOnline,
                isFirebaseAiConnected = viewModel.isFirebaseAiConnected,
                studioError = studioError,
                studioNotice = studioNotice,
                onSelectModel = { viewModel.selectModel(it) },
                onPromptChange = { viewModel.updateDraftTextToVideoPrompt(it) },
                onSavePreferences = { modelId, lang, ratio, dur, style, gender, preset, music, lipSync ->
                    viewModel.updateGenerationPreferences(
                        modelId = modelId,
                        language = lang,
                        aspectRatio = ratio,
                        duration = dur,
                        visualStyle = style,
                        voiceGender = gender,
                        voicePreset = preset,
                        musicCategory = music,
                        lipSyncEnabled = lipSync,
                    )
                },
                onEnhancePrompt = { raw, style, cb -> viewModel.enhancePrompt(raw, style, cb) },
                onGenerateCompleteVideo = { prompt, lang, dur, ratio, style, gender, preset, lipSync, music, model ->
                    viewModel.generateCompleteVideo(
                        prompt = prompt,
                        language = lang,
                        duration = dur,
                        aspectRatio = ratio,
                        visualStyle = style,
                        voiceGender = gender,
                        voicePreset = preset,
                        lipSyncEnabled = lipSync,
                        musicCategory = music,
                        model = model,
                    )
                },
                onPollSceneJobs = { viewModel.pollCompleteSceneJobs() },
                onPollFinalExport = { viewModel.pollFinalCompleteExport() },
                onOpenTimelineEditor = { navController.navigate(StudioRoutes.TIMELINE_EDITOR) },
                onOpenModelRegistry = { navController.navigate(StudioRoutes.MODEL_SELECTION) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(StudioRoutes.TIMELINE_EDITOR) {
            TimelineEditorScreen(
                project = completeProject,
                studioError = studioError,
                onPollSceneJobs = { viewModel.pollCompleteSceneJobs() },
                onRegenerateScene = { viewModel.regenerateCompleteScene(it) },
                onMoveScene = { id, delta -> viewModel.moveCompleteScene(id, delta) },
                onUpdateSceneContent = { id, dialogue, narration, sfx ->
                    viewModel.updateSceneContent(id, dialogue, narration, sfx)
                },
                onPreviewSceneVoice = { viewModel.previewSceneVoice(it) },
                onExportSceneVoiceWav = { viewModel.exportSceneVoiceWav(it) },
                onUpdateMusicCategory = { viewModel.updateCompleteMusicCategory(it) },
                onUpdateMixer = { viewModel.updateCompleteMixer(it) },
                onCreateDraftCaptions = { viewModel.createEditableCaptionDraftsFromDialogue() },
                onUpdateCaptionText = { id, text -> viewModel.updateCaptionText(id, text) },
                onUpdateCaptionStyle = { viewModel.updateCaptionStyle(it) },
                onSubmitFinalExport = { viewModel.submitFinalCompleteExport(it) },
                onPollFinalExport = { viewModel.pollFinalCompleteExport() },
                onBack = { navController.popBackStack() },
            )
        }
    }
}
