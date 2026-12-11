package com.example.ai

import com.example.model.DetailedVideoPrompt
import com.example.model.JobStatus
import com.example.model.StoryLanguage
import com.example.model.StoryScene
import com.example.model.VideoStyle

data class AiPromptEnhancementResult(
    val enhancedPrompt: String,
    val isSampleOutput: Boolean,
    val notice: String,
)

data class AiStoryBreakdownResult(
    val scenes: List<StoryScene>,
    val characterBible: String,
    val isSampleOutput: Boolean,
    val notice: String,
)

/**
 * Single AI repository interface for prompt enhancement, detailed prompt engineering,
 * and multilingual story-to-scene breakdown.
 *
 * Currently backed by [PlaceholderAiRepository] because Firebase AI Logic setup was declined.
 * Connect a Firebase AI Logic implementation here once Firebase is enabled.
 */
interface AiRepository {
    val isFirebaseConnected: Boolean

    suspend fun enhanceVideoPrompt(
        rawPrompt: String,
        style: VideoStyle,
    ): AiPromptEnhancementResult

    suspend fun generateDetailedPrompt(
        idea: String,
        style: VideoStyle,
        durationSeconds: Int,
    ): DetailedVideoPrompt

    suspend fun breakStoryIntoScenes(
        story: String,
        language: StoryLanguage,
        style: VideoStyle,
    ): AiStoryBreakdownResult
}

class PlaceholderAiRepository : AiRepository {
    override val isFirebaseConnected: Boolean = false

    private val sampleNotice =
        "Sample Output (Firebase AI Logic not enabled). Connect Firebase to use live Gemini models."

    override suspend fun enhanceVideoPrompt(
        rawPrompt: String,
        style: VideoStyle,
    ): AiPromptEnhancementResult {
        val cleaned = rawPrompt.trim().ifBlank { "A futuristic neon cityscape at dusk" }
        val enhanced = "[Sample AI Enhancement — ${style.label}] $cleaned. " +
            "Shot with smooth cinematic tracking camera, volumetric cyan and violet rim lighting, " +
            "expressive character motion, richly textured environment, 24fps filmic depth of field."
        return AiPromptEnhancementResult(
            enhancedPrompt = enhanced,
            isSampleOutput = true,
            notice = sampleNotice,
        )
    }

    override suspend fun generateDetailedPrompt(
        idea: String,
        style: VideoStyle,
        durationSeconds: Int,
    ): DetailedVideoPrompt {
        val baseIdea = idea.trim().ifBlank { "A young inventor testing holographic wings on a rooftop" }
        return DetailedVideoPrompt(
            idea = baseIdea,
            sceneDescription = "[Sample Scene] A vivid ${style.label} sequence bringing \"$baseIdea\" to life with clear visual storytelling.",
            characterAppearance = "Expressive lead character in futuristic studio attire with subtle cyan-lit goggles and cohesive silhouette.",
            characterActions = "Leans forward with anticipation, gestures dynamically toward the glowing focal object, and reacts with wonder.",
            cameraMovement = "Slow push-in dolly shot transitioning into a sweeping 180-degree orbital arc.",
            lighting = "Deep navy twilight ambient fill contrasted by electric purple and cyan rim lights.",
            environment = "Detailed atmospheric backdrop with subtle floating light particles and layered depth.",
            visualStyle = "${style.label}, sharp silhouette clarity, cohesive color grading, fluid motion.",
            audioInstructions = "Warm ambient synth swell paired with crisp spatial foley and gentle wind texture.",
            dialogue = "\"Watch closely—this changes everything.\"",
            durationSeconds = durationSeconds,
            isSampleOutput = true,
        )
    }

    override suspend fun breakStoryIntoScenes(
        story: String,
        language: StoryLanguage,
        style: VideoStyle,
    ): AiStoryBreakdownResult {
        val trimmed = story.trim()
        val rawSegments = trimmed
            .split(Regex("[.!?।\n]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(5)
            .ifEmpty {
                listOf(
                    "Opening moment introducing the hero",
                    "Rising action in the vibrant studio world",
                    "Climax and emotional resolution",
                )
            }

        val characterBible =
            "[Sample Character Bible (${language.label})] Consistent lead protagonist, identical outfit palette (cobalt & cyan accents), unified ${style.label} proportions across all scenes."

        val scenes = rawSegments.mapIndexed { idx, segment ->
            val sceneNum = idx + 1
            StoryScene(
                sceneNumber = sceneNum,
                title = "Scene $sceneNum (${language.label})",
                narration = segment,
                visualPrompt = "[Sample Scene $sceneNum — ${style.label}] Visual adaptation of: \"$segment\". $characterBible",
                characterConsistencyNotes = characterBible,
                durationSeconds = 5,
                status = JobStatus.WAITING,
            )
        }

        return AiStoryBreakdownResult(
            scenes = scenes,
            characterBible = characterBible,
            isSampleOutput = true,
            notice = sampleNotice,
        )
    }
}
