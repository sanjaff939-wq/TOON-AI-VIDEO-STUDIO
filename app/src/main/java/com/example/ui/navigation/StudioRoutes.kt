package com.example.ui.navigation

object StudioRoutes {
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val SIGNUP = "signup"
    const val DASHBOARD = "dashboard"
    const val TEXT_TO_VIDEO = "text_to_video"
    const val IMAGE_TO_VIDEO = "image_to_video"
    const val STORY_TO_VIDEO = "story_to_video"
    const val PROMPT_GENERATOR = "prompt_generator"
    const val VOICE_GENERATOR = "voice_generator"
    const val MODEL_SELECTION = "model_selection"
    const val GENERATION_PROGRESS = "generation_progress/{jobId}"
    const val VIDEO_PREVIEW = "video_preview/{creationId}"
    const val MY_CREATIONS = "my_creations"
    const val USER_PROFILE = "user_profile"
    const val SETTINGS = "settings"
    const val ADMIN_DASHBOARD = "admin_dashboard"
    const val COMPLETE_VIDEO_MAKER = "complete_video_maker"
    const val TIMELINE_EDITOR = "timeline_editor"

    fun generationProgress(jobId: String) = "generation_progress/$jobId"
    fun videoPreview(creationId: String) = "video_preview/$creationId"
}
