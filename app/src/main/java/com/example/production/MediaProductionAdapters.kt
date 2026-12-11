package com.example.production

import com.example.model.AspectRatioOption
import com.example.model.AudioMixerSettings
import com.example.model.CaptionStyleConfig
import com.example.model.CompleteVideoProject
import com.example.model.JobStatus
import com.example.model.MusicCategory
import com.example.model.SfxCategory
import com.example.model.StoryLanguage
import com.example.model.TimelineCaptionItem
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface MusicLookupResult {
    data class Ready(val trackUrl: String, val licenseNote: String) : MusicLookupResult
    data class NotConfigured(val message: String) : MusicLookupResult
    data class Error(val message: String) : MusicLookupResult
}

sealed interface SfxLookupResult {
    data class Ready(val assetUrls: Map<SfxCategory, String>) : SfxLookupResult
    data class NotConfigured(val message: String) : SfxLookupResult
    data class Error(val message: String) : SfxLookupResult
}

sealed interface SpeechTranscriptionResult {
    data class Transcribed(val captions: List<TimelineCaptionItem>) : SpeechTranscriptionResult
    data class NotConfigured(val message: String) : SpeechTranscriptionResult
    data class Error(val message: String) : SpeechTranscriptionResult
}

sealed interface RenderSubmissionResult {
    data class Submitted(val renderJobId: String) : RenderSubmissionResult
    data class NotConfigured(val message: String) : RenderSubmissionResult
    data class Error(val message: String) : RenderSubmissionResult
}

sealed interface RenderPollResult {
    data class Status(
        val status: JobStatus,
        val outputMp4Url: String? = null,
        val errorMessage: String? = null,
    ) : RenderPollResult
    data class Error(val message: String) : RenderPollResult
}

interface MusicProviderAdapter {
    suspend fun fetchOrGenerateMusic(
        category: MusicCategory,
        durationSeconds: Int,
        endpointUrl: String?,
    ): MusicLookupResult
}

interface SoundEffectsAdapter {
    suspend fun resolveSceneSfx(
        categories: List<SfxCategory>,
        endpointUrl: String?,
    ): SfxLookupResult
}

interface SpeechTranscriptionAdapter {
    suspend fun transcribeDialogueAudio(
        audioFilePath: String,
        language: StoryLanguage,
        sceneNumber: Int,
        endpointUrl: String?,
    ): SpeechTranscriptionResult
}

interface VideoRenderMixerAdapter {
    suspend fun submitRenderMixJob(
        project: CompleteVideoProject,
        exportAspectRatio: AspectRatioOption,
        endpointUrl: String?,
    ): RenderSubmissionResult

    suspend fun pollRenderJob(
        renderJobId: String,
        endpointUrl: String?,
    ): RenderPollResult
}

private fun validHttps(url: String?): String? {
    val clean = url?.trim().orEmpty()
    return if (clean.startsWith("https://")) clean.trimEnd('/') else null
}

private fun sharedClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(35, TimeUnit.SECONDS)
    .writeTimeout(35, TimeUnit.SECONDS)
    .build()

class ServerMusicProviderAdapter : MusicProviderAdapter {
    private val client = sharedClient()

    override suspend fun fetchOrGenerateMusic(
        category: MusicCategory,
        durationSeconds: Int,
        endpointUrl: String?,
    ): MusicLookupResult {
        val base = validHttps(endpointUrl)
            ?: return MusicLookupResult.NotConfigured(
                "Background Music provider not configured. Add an HTTPS Music API proxy in Admin Settings."
            )
        return runCatching {
            val payload = JSONObject().apply {
                put("category", category.name.lowercase())
                put("durationSeconds", durationSeconds)
            }
            val req = Request.Builder()
                .url("$base/v1/audio/music")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@runCatching MusicLookupResult.Error("Music provider HTTP ${res.code}")
                }
                val json = JSONObject(raw)
                val trackUrl = json.optString("trackUrl")
                if (trackUrl.isBlank()) {
                    MusicLookupResult.Error("Music provider returned empty trackUrl.")
                } else {
                    MusicLookupResult.Ready(
                        trackUrl = trackUrl,
                        licenseNote = json.optString("license", "Licensed audio track"),
                    )
                }
            }
        }.getOrElse { MusicLookupResult.Error(it.localizedMessage ?: "Music lookup failed.") }
    }
}

class ServerSoundEffectsAdapter : SoundEffectsAdapter {
    private val client = sharedClient()

    override suspend fun resolveSceneSfx(
        categories: List<SfxCategory>,
        endpointUrl: String?,
    ): SfxLookupResult {
        val base = validHttps(endpointUrl)
            ?: return SfxLookupResult.NotConfigured(
                "Sound Effects provider not configured. Add an HTTPS SFX API proxy in Admin Settings."
            )
        return runCatching {
            val payload = JSONObject().apply {
                put("effects", JSONArray(categories.map { it.name.lowercase() }))
            }
            val req = Request.Builder()
                .url("$base/v1/audio/sfx")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@runCatching SfxLookupResult.Error("SFX provider HTTP ${res.code}")
                }
                val json = JSONObject(raw)
                val assetsObj = json.optJSONObject("assets") ?: JSONObject()
                val map = buildMap {
                    categories.forEach { cat ->
                        val url = assetsObj.optString(cat.name.lowercase())
                        if (url.isNotBlank()) put(cat, url)
                    }
                }
                SfxLookupResult.Ready(map)
            }
        }.getOrElse { SfxLookupResult.Error(it.localizedMessage ?: "SFX lookup failed.") }
    }
}

class ServerSpeechTranscriptionAdapter : SpeechTranscriptionAdapter {
    private val client = sharedClient()

    override suspend fun transcribeDialogueAudio(
        audioFilePath: String,
        language: StoryLanguage,
        sceneNumber: Int,
        endpointUrl: String?,
    ): SpeechTranscriptionResult {
        val base = validHttps(endpointUrl)
            ?: return SpeechTranscriptionResult.NotConfigured(
                "Speech-to-Text (ASR) provider not configured. Add an HTTPS ASR API proxy in Admin Settings for automatic word-level captions."
            )
        return runCatching {
            val payload = JSONObject().apply {
                put("language", language.localeTag)
                put("sceneNumber", sceneNumber)
                put("audioRef", audioFilePath)
            }
            val req = Request.Builder()
                .url("$base/v1/audio/transcribe")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@runCatching SpeechTranscriptionResult.Error("ASR HTTP ${res.code}")
                }
                val json = JSONObject(raw)
                val segments = json.optJSONArray("segments") ?: JSONArray()
                val captions = (0 until segments.length()).map { idx ->
                    val seg = segments.getJSONObject(idx)
                    TimelineCaptionItem(
                        id = "asr_${sceneNumber}_$idx",
                        sceneNumber = sceneNumber,
                        startMs = seg.optLong("startMs", 0L),
                        endMs = seg.optLong("endMs", 2500L),
                        text = seg.optString("text"),
                        language = language,
                        isFromAsr = true,
                    )
                }.filter { it.text.isNotBlank() }
                SpeechTranscriptionResult.Transcribed(captions)
            }
        }.getOrElse { SpeechTranscriptionResult.Error(it.localizedMessage ?: "ASR transcription failed.") }
    }
}

class ServerFfmpegRenderMixerAdapter : VideoRenderMixerAdapter {
    private val client = sharedClient()

    override suspend fun submitRenderMixJob(
        project: CompleteVideoProject,
        exportAspectRatio: AspectRatioOption,
        endpointUrl: String?,
    ): RenderSubmissionResult {
        val base = validHttps(endpointUrl)
            ?: return RenderSubmissionResult.NotConfigured(
                "FFmpeg Render & Audio Mixer server not configured. Configure an HTTPS FFmpeg render backend in Admin Settings to export combined MP4s."
            )

        val missingScenes = project.scenes.count { it.videoUrl.isNullOrBlank() }
        if (missingScenes > 0) {
            return RenderSubmissionResult.Error(
                "Cannot combine into final MP4: $missingScenes scene(s) do not have a completed video clip from a configured video provider yet."
            )
        }

        return runCatching {
            var cursorMs = 0L
            val sceneJsonArray = JSONArray(project.scenes.map { scene ->
                val startMs = cursorMs
                val endMs = startMs + scene.durationSeconds * 1000L
                cursorMs = endMs
                JSONObject().apply {
                    put("sceneNumber", scene.sceneNumber)
                    put("videoUrl", scene.videoUrl ?: "")
                    put("dialogueText", scene.dialogueText)
                    put("narrationText", scene.narrationText)
                    put("durationSeconds", scene.durationSeconds)
                    put("startMs", startMs)
                    put("endMs", endMs)
                    put("characterNotes", scene.characterNotes)
                    put("sfx", JSONArray(scene.sfxTags.map { it.name.lowercase() }))
                }
            })
            val payload = JSONObject().apply {
                put("projectId", project.projectId)
                put("aspectRatio", exportAspectRatio.code)
                put("targetDurationSeconds", project.targetDuration.seconds)
                put("totalPlannedSeconds", project.scenes.sumOf { it.durationSeconds })
                put("multiClipStitch", project.scenes.size > 1)
                put("continuityMode", "sequential_crossfade_sync")
                put(
                    "voiceConsistencyId",
                    "${project.language.localeTag}_${project.voiceGender.name.lowercase()}_${project.voicePreset.name.lowercase()}",
                )
                put("musicLoopToDuration", true)
                put("lipSync", project.lipSyncEnabled)
                put("musicUrl", project.musicTrackUrl ?: "")
                put("mixer", mixerJson(project.mixer))
                put("captionStyle", captionStyleJson(project.captionStyle))
                put("scenes", sceneJsonArray)
                put("captions", JSONArray(project.captions.map { cap ->
                    JSONObject().apply {
                        put("sceneNumber", cap.sceneNumber)
                        put("startMs", cap.startMs)
                        put("endMs", cap.endMs)
                        put("text", cap.text)
                    }
                }))
            }
            val req = Request.Builder()
                .url("$base/v1/render/complete-video")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@runCatching RenderSubmissionResult.Error("FFmpeg render server HTTP ${res.code}")
                }
                val json = JSONObject(raw)
                val jobId = json.optString("renderJobId")
                if (jobId.isBlank()) {
                    RenderSubmissionResult.Error("Render server response missing renderJobId.")
                } else {
                    RenderSubmissionResult.Submitted(jobId)
                }
            }
        }.getOrElse { RenderSubmissionResult.Error(it.localizedMessage ?: "Render submission failed.") }
    }

    override suspend fun pollRenderJob(
        renderJobId: String,
        endpointUrl: String?,
    ): RenderPollResult {
        val base = validHttps(endpointUrl)
            ?: return RenderPollResult.Error("FFmpeg Render server not configured.")
        return runCatching {
            val req = Request.Builder()
                .url("$base/v1/render/jobs/$renderJobId")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@runCatching RenderPollResult.Error("Render poll HTTP ${res.code}")
                }
                val json = JSONObject(raw)
                val status = when (json.optString("status").lowercase()) {
                    "waiting", "queued" -> JobStatus.WAITING
                    "processing", "rendering" -> JobStatus.PROCESSING
                    "completed", "done" -> JobStatus.COMPLETED
                    "cancelled" -> JobStatus.CANCELLED
                    else -> JobStatus.FAILED
                }
                RenderPollResult.Status(
                    status = status,
                    outputMp4Url = json.optString("outputMp4Url").takeIf { it.isNotBlank() },
                    errorMessage = json.optString("error").takeIf { it.isNotBlank() },
                )
            }
        }.getOrElse { RenderPollResult.Error(it.localizedMessage ?: "Render poll failed.") }
    }

    private fun mixerJson(mixer: AudioMixerSettings) = JSONObject().apply {
        put("dialogueVolume", mixer.dialogueVolume.toDouble())
        put("narrationVolume", mixer.narrationVolume.toDouble())
        put("musicVolume", mixer.musicVolume.toDouble())
        put("sfxVolume", mixer.sfxVolume.toDouble())
        put("fadeIn", mixer.fadeInEnabled)
        put("fadeOut", mixer.fadeOutEnabled)
        put("noiseReduction", mixer.noiseReductionEnabled)
        put("autoDucking", mixer.autoDuckingEnabled)
    }

    private fun captionStyleJson(style: CaptionStyleConfig) = JSONObject().apply {
        put("font", style.fontStyle.name.lowercase())
        put("textColorHex", String.format("#%08X", style.textColorHex))
        put("bgColorHex", String.format("#%08X", style.backgroundColorHex))
        put("position", style.position.name.lowercase())
    }
}
