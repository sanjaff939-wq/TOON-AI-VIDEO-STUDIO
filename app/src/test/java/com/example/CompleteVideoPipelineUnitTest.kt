package com.example

import com.example.ai.PlaceholderAiRepository
import com.example.model.AspectRatioOption
import com.example.model.DirectGenerationPhase
import com.example.model.DurationOption
import com.example.model.ModelAvailability
import com.example.model.SfxCategory
import com.example.model.StoryLanguage
import com.example.model.VideoStyle
import com.example.model.VoiceStylePreset
import com.example.production.VideoSettingsValidator
import com.example.tts.VoiceGender
import com.example.video.VideoProviderRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompleteVideoPipelineUnitTest {
    @Test
    fun registryContainsValidProvidersAndSupportedCapabilities() {
        val registry = VideoProviderRegistry()
        assertTrue(registry.allModels.isNotEmpty())
        val veo = registry.findModelSpec(VideoSettingsValidator.VEO_2_MODEL_ID)
        assertTrue(veo != null)
        assertTrue(DurationOption.SEC_30 in veo!!.supportedDurations)
        assertTrue(DurationOption.SEC_60 in veo.supportedDurations)
        assertFalse(AspectRatioOption.SQUARE_1_1 in veo.supportedAspectRatios)
    }

    @Test
    fun validatorDefaultsToVeo2OnlyWhenAvailableAndClampsUnsupportedOptions() {
        val registry = VideoProviderRegistry()

        val allAvailable = VideoSettingsValidator.availableVideoModels(registry.allModels) {
            ModelAvailability.AVAILABLE
        }
        val defaultWithVeo = VideoSettingsValidator.resolveDefaultModel(
            availableModels = allAvailable,
            preferredModelId = "",
            currentSelectedModelId = "",
        )
        assertEquals(VideoSettingsValidator.VEO_2_MODEL_ID, defaultWithVeo?.modelId)

        val withoutVeo = VideoSettingsValidator.availableVideoModels(registry.allModels) { id ->
            if (id == "kling-v1-6") ModelAvailability.AVAILABLE else ModelAvailability.NOT_CONFIGURED
        }
        val fallbackModel = VideoSettingsValidator.resolveDefaultModel(
            availableModels = withoutVeo,
            preferredModelId = "",
            currentSelectedModelId = "",
        )
        assertEquals("kling-v1-6", fallbackModel?.modelId)

        val none = VideoSettingsValidator.availableVideoModels(registry.allModels) {
            ModelAvailability.NOT_CONFIGURED
        }
        assertNull(VideoSettingsValidator.resolveDefaultModel(none, "", ""))

        val runway = registry.findModelSpec("gen3a_turbo")!!
        assertEquals(
            AspectRatioOption.LANDSCAPE_16_9,
            VideoSettingsValidator.validateAspectRatio(AspectRatioOption.SQUARE_1_1, runway),
        )
        assertEquals(
            DurationOption.SEC_10,
            VideoSettingsValidator.validateDuration(DurationOption.SEC_60, runway),
        )
    }

    @Test
    fun multiClipPlannerMatchesTargetDurationFor30sAnd60s() {
        val registry = VideoProviderRegistry()
        val veo = registry.findModelSpec(VideoSettingsValidator.VEO_2_MODEL_ID)!!

        val plan15 = VideoSettingsValidator.planConsecutiveClips(15, veo)
        assertEquals(15, plan15.sumOf { it.seconds })
        assertTrue(plan15.all { it.seconds <= veo.maxSingleClipSeconds })

        val plan30 = VideoSettingsValidator.planConsecutiveClips(30, veo)
        assertEquals(30, plan30.sumOf { it.seconds })
        assertEquals(3, plan30.size)

        val plan60 = VideoSettingsValidator.planConsecutiveClips(60, veo)
        assertEquals(60, plan60.sumOf { it.seconds })
        assertEquals(6, plan60.size)
    }

    @Test
    fun backendReadinessSeparatesUserUnavailableMessageFromAdminDiagnostics() {
        val unconfigured = VideoSettingsValidator.validateBackendReadiness(
            videoEndpointUrl = "",
            modelEnabled = true,
            modelApiConfigured = false,
            musicEndpointUrl = "https://music.example.com",
            sfxEndpointUrl = "",
            asrEndpointUrl = "https://asr.example.com",
            renderEndpointUrl = "",
        )
        assertFalse(unconfigured.isReady)
        assertEquals(
            "Video generation is temporarily unavailable. Please contact the administrator.",
            unconfigured.userMessage,
        )
        assertTrue("Video Generation API" in unconfigured.missingServices)
        assertTrue("Sound Effects API" in unconfigured.missingServices)
        assertTrue("FFmpeg Render Server" in unconfigured.missingServices)

        val ready = VideoSettingsValidator.validateBackendReadiness(
            videoEndpointUrl = "https://video.example.com",
            modelEnabled = true,
            modelApiConfigured = true,
            musicEndpointUrl = "https://music.example.com",
            sfxEndpointUrl = "https://sfx.example.com",
            asrEndpointUrl = "https://asr.example.com",
            renderEndpointUrl = "https://ffmpeg.example.com",
        )
        assertTrue(ready.isReady)
        assertTrue(ready.missingServices.isEmpty())
        assertEquals("Generating Video...", DirectGenerationPhase.GENERATING_VIDEO.label)
        assertEquals("Processing Audio & Captions...", DirectGenerationPhase.PROCESSING_AUDIO_CAPTIONS.label)
        assertEquals("Video Ready!", DirectGenerationPhase.VIDEO_READY.label)
    }

    @Test
    fun placeholderAiMarksSampleOutputAndCreatesScenes() = runTest {
        val ai = PlaceholderAiRepository()
        assertFalse(ai.isFirebaseConnected)
        val result = ai.breakStoryIntoScenes(
            story = "A cartoon fox runs in the rain. It opens a glowing door.",
            language = StoryLanguage.ENGLISH,
            style = VideoStyle.PIXAR_INSPIRED,
        )
        assertTrue(result.isSampleOutput)
        assertEquals(2, result.scenes.size)
        assertTrue(SfxCategory.RAIN.label.isNotBlank())
        assertEquals(VoiceStylePreset.CHARACTER_DIALOGUE.label, "Character Dialogue")
        assertEquals(VoiceGender.FEMALE.label, "Female")
    }
}
