package com.example.tts

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.model.StoryLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale
import java.util.UUID

enum class VoiceGender(val label: String) {
    FEMALE("Female"),
    MALE("Male"),
}

data class TtsVoiceOption(
    val id: String,
    val displayName: String,
    val language: StoryLanguage,
    val gender: VoiceGender,
    val systemVoiceName: String?,
)

sealed interface TtsUiStatus {
    data object Initializing : TtsUiStatus
    data object Ready : TtsUiStatus
    data object Speaking : TtsUiStatus
    data object SynthesizingFile : TtsUiStatus
    data class Exported(val filePath: String, val fileName: String) : TtsUiStatus
    data class Error(val message: String) : TtsUiStatus
}

class StudioTtsManager(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var isEngineReady = false

    private val _status = MutableStateFlow<TtsUiStatus>(TtsUiStatus.Initializing)
    val status: StateFlow<TtsUiStatus> = _status.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext) { initStatus ->
            if (initStatus == TextToSpeech.SUCCESS) {
                isEngineReady = true
                refreshVoices()
                _status.value = TtsUiStatus.Ready
            } else {
                isEngineReady = false
                _status.value = TtsUiStatus.Error(
                    "Device Text-to-Speech engine is unavailable. Check Android TTS settings."
                )
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId?.startsWith("export_") == true) {
                    _status.value = TtsUiStatus.SynthesizingFile
                } else {
                    _status.value = TtsUiStatus.Speaking
                }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId?.startsWith("export_") == true) {
                    val fileName = utteranceId.removePrefix("export_")
                    val file = File(exportsDir(), fileName)
                    if (file.exists() && file.length() > 0L) {
                        _status.value = TtsUiStatus.Exported(file.absolutePath, fileName)
                    } else {
                        _status.value = TtsUiStatus.Error("Audio export completed with empty file.")
                    }
                } else {
                    _status.value = TtsUiStatus.Ready
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _status.value = TtsUiStatus.Error("TTS synthesis failed. Language voice pack may need installation.")
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _status.value = TtsUiStatus.Error("TTS synthesis error (code $errorCode). Ensure selected language voice is installed.")
            }
        })
    }

    private fun exportsDir(): File = File(context.filesDir, "exports").apply { mkdirs() }

    private fun localeFor(language: StoryLanguage): Locale = when (language) {
        StoryLanguage.ENGLISH -> Locale.US
        StoryLanguage.HINDI -> Locale("hi", "IN")
        StoryLanguage.BENGALI -> Locale("bn", "BD")
    }

    private fun refreshVoices() {
        val engine = tts ?: return
        val systemVoices: Set<Voice> = runCatching { engine.voices ?: emptySet() }.getOrDefault(emptySet())
        val options = mutableListOf<TtsVoiceOption>()

        StoryLanguage.entries.forEach { lang ->
            val matching = systemVoices.filter {
                it.locale.language.equals(lang.localeTag, ignoreCase = true)
            }
            val femaleSystem = matching.firstOrNull {
                val n = it.name.lowercase()
                "female" in n || "f00" in n || "sfg" in n || "iob" in n || "tpf" in n
            } ?: matching.firstOrNull()

            val maleSystem = matching.firstOrNull {
                val n = it.name.lowercase()
                "male" in n || "m00" in n || "sfb" in n || "iom" in n || "tpm" in n
            } ?: matching.lastOrNull()

            options += TtsVoiceOption(
                id = "${lang.localeTag}_female",
                displayName = "${lang.label} — Studio Female",
                language = lang,
                gender = VoiceGender.FEMALE,
                systemVoiceName = femaleSystem?.name,
            )
            options += TtsVoiceOption(
                id = "${lang.localeTag}_male",
                displayName = "${lang.label} — Studio Male",
                language = lang,
                gender = VoiceGender.MALE,
                systemVoiceName = maleSystem?.name,
            )
        }
        _availableVoices.value = options
    }

    private fun configureVoice(option: TtsVoiceOption): String? {
        val engine = tts ?: return "TTS engine not initialized."
        if (!isEngineReady) return "TTS engine is still initializing."

        val locale = localeFor(option.language)
        val availability = engine.isLanguageAvailable(locale)
        if (availability == TextToSpeech.LANG_MISSING_DATA || availability == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Try generic language locale fallback (e.g. bn_IN for Bengali)
            val altLocale = if (option.language == StoryLanguage.BENGALI) Locale("bn", "IN") else locale
            val altAvail = engine.isLanguageAvailable(altLocale)
            if (altAvail == TextToSpeech.LANG_MISSING_DATA || altAvail == TextToSpeech.LANG_NOT_SUPPORTED) {
                return "${option.language.label} voice data is not installed on this Android device."
            }
            engine.language = altLocale
        } else {
            engine.language = locale
        }

        val targetVoice = option.systemVoiceName?.let { name ->
            runCatching { engine.voices?.firstOrNull { it.name == name } }.getOrNull()
        }
        if (targetVoice != null) {
            engine.voice = targetVoice
        }

        // Apply subtle studio pitch distinction if device shares one base voice per language
        val pitch = when (option.gender) {
            VoiceGender.FEMALE -> 1.08f
            VoiceGender.MALE -> 0.88f
        }
        engine.setPitch(pitch)
        engine.setSpeechRate(1.0f)
        return null
    }

    fun speakPreview(text: String, voice: TtsVoiceOption) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            _status.value = TtsUiStatus.Error("Enter text before previewing voice.")
            return
        }
        val err = configureVoice(voice)
        if (err != null) {
            _status.value = TtsUiStatus.Error(err)
            return
        }
        val utteranceId = "preview_${UUID.randomUUID()}"
        tts?.speak(trimmed, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun exportToWav(text: String, voice: TtsVoiceOption) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            _status.value = TtsUiStatus.Error("Enter text before exporting audio.")
            return
        }
        val err = configureVoice(voice)
        if (err != null) {
            _status.value = TtsUiStatus.Error(err)
            return
        }
        val fileName = "toon_voice_${voice.language.localeTag}_${System.currentTimeMillis()}.wav"
        val outFile = File(exportsDir(), fileName)
        _status.value = TtsUiStatus.SynthesizingFile
        val result = tts?.synthesizeToFile(trimmed, null, outFile, "export_$fileName")
        if (result != TextToSpeech.SUCCESS) {
            _status.value = TtsUiStatus.Error("Unable to start audio file synthesis.")
        }
    }

    fun saveWavToDownloads(sourceFilePath: String, fileName: String): Result<String> = runCatching {
        val src = File(sourceFilePath)
        require(src.exists()) { "Audio file not found." }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "audio/wav")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ToonAIStudio")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Failed to create Downloads entry.")
            resolver.openOutputStream(uri)?.use { out ->
                src.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Failed to write Downloads file.")
            "Saved to Downloads/ToonAIStudio/$fileName"
        } else {
            "Saved to app exports: $fileName"
        }
    }

    fun stop() {
        tts?.stop()
        if (isEngineReady) {
            _status.value = TtsUiStatus.Ready
        }
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
