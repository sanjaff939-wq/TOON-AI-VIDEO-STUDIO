package com.example.ai

import com.example.model.DetailedVideoPrompt
import com.example.model.JobStatus
import com.example.model.StoryLanguage
import com.example.model.StoryScene
import com.example.model.VideoStyle
import com.example.video.GeminiApiKeyProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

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

interface AiRepository {
    val isLiveAiConfigured: Boolean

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

/**
 * Calls Google Gemini REST API (`gemini-3.5-flash-lite`) when GEMINI_API_KEY is configured,
 * and falls back transparently to [PlaceholderAiRepository] when unconfigured.
 */
class GeminiTextAiRepository(
    private val fallback: PlaceholderAiRepository = PlaceholderAiRepository(),
) : AiRepository {
    companion object {
        private const val TEXT_MODEL_ID = "gemini-3.5-flash-lite"
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override val isLiveAiConfigured: Boolean
        get() = GeminiApiKeyProvider.isConfigured()

    private fun callGeminiText(promptText: String): String? {
        val apiKey = GeminiApiKeyProvider.resolveApiKey() ?: return null
        return runCatching {
            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().apply {
                            put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", promptText))
                            )
                        }
                    )
                )
            }
            val req = Request.Builder()
                .url("$BASE_URL/models/$TEXT_MODEL_ID:generateContent")
                .addHeader("x-goog-api-key", apiKey)
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                val raw = res.body?.string().orEmpty()
                val root = JSONObject(raw)
                val candidates = root.optJSONArray("candidates") ?: return@runCatching null
                if (candidates.length() == 0) return@runCatching null
                val parts = candidates.getJSONObject(0)
                    .optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: return@runCatching null
                if (parts.length() == 0) return@runCatching null
                parts.getJSONObject(0).optString("text").trim().takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    override suspend fun enhanceVideoPrompt(
        rawPrompt: String,
        style: VideoStyle,
    ): AiPromptEnhancementResult = withContext(Dispatchers.IO) {
        val cleaned = rawPrompt.trim()
        if (cleaned.isNotBlank() && isLiveAiConfigured) {
            val liveText = callGeminiText(
                "Rewrite and enrich this video generation prompt for a ${style.label} style video. " +
                    "Include vivid character details, camera movement, lighting, and sound cues in 2-3 concise sentences. " +
                    "Return only the enhanced prompt text:\n\n$cleaned"
            )
            if (!liveText.isNullOrBlank()) {
                return@withContext AiPromptEnhancementResult(
                    enhancedPrompt = liveText,
                    isSampleOutput = false,
                    notice = "Prompt enhanced with $TEXT_MODEL_ID.",
                )
            }
        }
        fallback.enhanceVideoPrompt(rawPrompt, style)
    }

    override suspend fun generateDetailedPrompt(
        idea: String,
        style: VideoStyle,
        durationSeconds: Int,
    ): DetailedVideoPrompt = withContext(Dispatchers.IO) {
        val cleaned = idea.trim()
        if (cleaned.isNotBlank() && isLiveAiConfigured) {
            val jsonPrompt = """
                Expand this video idea into structured JSON for a ${durationSeconds}s ${style.label} video:
                Idea: "$cleaned"
                Return strict JSON with keys: sceneDescription, characterAppearance, characterActions, cameraMovement, lighting, environment, visualStyle, audioInstructions, dialogue.
            """.trimIndent()
            val raw = callGeminiText(jsonPrompt)
            val parsed = raw?.let { text ->
                runCatching {
                    val cleanJson = text.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                    val obj = JSONObject(cleanJson)
                    DetailedVideoPrompt(
                        idea = cleaned,
                        sceneDescription = obj.optString("sceneDescription", cleaned),
                        characterAppearance = obj.optString("characterAppearance", ""),
                        characterActions = obj.optString("characterActions", ""),
                        cameraMovement = obj.optString("cameraMovement", ""),
                        lighting = obj.optString("lighting", ""),
                        environment = obj.optString("environment", ""),
                        visualStyle = obj.optString("visualStyle", style.label),
                        audioInstructions = obj.optString("audioInstructions", ""),
                        dialogue = obj.optString("dialogue", ""),
                        durationSeconds = durationSeconds,
                        isSampleOutput = false,
                    )
                }.getOrNull()
            }
            if (parsed != null) return@withContext parsed
        }
        fallback.generateDetailedPrompt(idea, style, durationSeconds)
    }

    override suspend fun breakStoryIntoScenes(
        story: String,
        language: StoryLanguage,
        style: VideoStyle,
    ): AiStoryBreakdownResult = withContext(Dispatchers.IO) {
        val cleaned = story.trim()
        if (cleaned.isNotBlank() && isLiveAiConfigured) {
            val scenePrompt = """
                Break this story into 3-4 sequential video scenes in ${language.label} for a ${style.label} video.
                Return strict JSON:
                {"characterBible":"...","scenes":[{"title":"...","narration":"...","visualPrompt":"..."}]}
                Story: "$cleaned"
            """.trimIndent()
            val raw = callGeminiText(scenePrompt)
            val parsed = raw?.let { text ->
                runCatching {
                    val cleanJson = text.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                    val obj = JSONObject(cleanJson)
                    val bible = obj.optString("characterBible")
                    val arr = obj.optJSONArray("scenes") ?: JSONArray()
                    val scenes = (0 until arr.length()).map { idx ->
                        val item = arr.getJSONObject(idx)
                        StoryScene(
                            sceneNumber = idx + 1,
                            title = item.optString("title", "Scene ${idx + 1}"),
                            narration = item.optString("narration", ""),
                            visualPrompt = item.optString("visualPrompt", cleaned),
                            characterConsistencyNotes = bible,
                            durationSeconds = 5,
                            status = JobStatus.WAITING,
                        )
                    }
                    if (scenes.isNotEmpty()) {
                        AiStoryBreakdownResult(
                            scenes = scenes,
                            characterBible = bible,
                            isSampleOutput = false,
                            notice = "Scenes generated live via $TEXT_MODEL_ID.",
                        )
                    } else null
                }.getOrNull()
            }
            if (parsed != null) return@withContext parsed
        }
        fallback.breakStoryIntoScenes(story, language, style)
    }
}

class PlaceholderAiRepository : AiRepository {
    override val isLiveAiConfigured: Boolean = false

    private val sampleNotice =
        "Offline draft template (configure GEMINI_API_KEY in AI Studio Secrets for live Gemini prompt expansion)."

    override suspend fun enhanceVideoPrompt(
        rawPrompt: String,
        style: VideoStyle,
    ): AiPromptEnhancementResult {
        val cleaned = rawPrompt.trim().ifBlank { "A futuristic neon cityscape at dusk" }
        val enhanced = "$cleaned. " +
            "${style.label} aesthetic, smooth cinematic tracking camera, volumetric cyan and violet rim lighting, " +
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
            sceneDescription = "A vivid ${style.label} sequence bringing \"$baseIdea\" to life with clear visual storytelling.",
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
            "Consistent lead protagonist (${language.label}), identical outfit palette, unified ${style.label} proportions across all scenes."

        val scenes = rawSegments.mapIndexed { idx, segment ->
            val sceneNum = idx + 1
            StoryScene(
                sceneNumber = sceneNum,
                title = "Scene $sceneNum (${language.label})",
                narration = segment,
                visualPrompt = "${style.label} scene: $segment. $characterBible",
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
