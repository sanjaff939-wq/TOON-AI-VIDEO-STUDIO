package com.example

import com.example.ai.PlaceholderAiRepository
import com.example.model.AspectRatioOption
import com.example.model.DirectGenerationPhase
import com.example.model.DurationOption
import com.example.model.JobStatus
import com.example.model.ModelAvailability
import com.example.model.SfxCategory
import com.example.model.StoryLanguage
import com.example.model.VideoStyle
import com.example.model.VoiceStylePreset
import com.example.production.VideoSettingsValidator
import com.example.tts.VoiceGender
import com.example.video.AdminApiDiagnosticRunner
import com.example.video.ApiErrorCategory
import com.example.video.ApiErrorClassifier
import com.example.video.GeminiApiKeyProvider
import com.example.video.GeminiOmniVideoProvider
import com.example.video.ProviderJobStatusResult
import com.example.video.ProviderSubmissionResult
import com.example.video.TextToVideoRequest
import com.example.video.VideoProviderRegistry
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.nio.file.Files

class CompleteVideoPipelineUnitTest {

    @Test
    fun registryUsesOfficialGeminiOmniModelAndNoRetiredVeo2() {
        val registry = VideoProviderRegistry()
        assertTrue(registry.allModels.isNotEmpty())
        assertNull(registry.findModelSpec("veo-2.0-generate-001"))

        val omni = registry.findModelSpec(VideoSettingsValidator.DEFAULT_VIDEO_MODEL_ID)
        assertNotNull(omni)
        assertEquals("gemini-omni-1.2-flash", omni!!.modelId)
        assertEquals(15, omni.maxSingleClipSeconds)
        assertTrue(DurationOption.SEC_15 in omni.supportedDurations)
        assertTrue(DurationOption.SEC_30 in omni.supportedDurations)
        assertTrue(DurationOption.SEC_60 in omni.supportedDurations)
        assertFalse(AspectRatioOption.SQUARE_1_1 in omni.supportedAspectRatios)
    }

    @Test
    fun validatorDefaultsToGeminiOmniWhenAvailableAndClampsUnsupportedOptions() {
        val registry = VideoProviderRegistry()

        val allAvailable = VideoSettingsValidator.availableVideoModels(registry.allModels) {
            ModelAvailability.AVAILABLE
        }
        val defaultModel = VideoSettingsValidator.resolveDefaultModel(
            availableModels = allAvailable,
            preferredModelId = "",
            currentSelectedModelId = "",
        )
        assertEquals(VideoSettingsValidator.DEFAULT_VIDEO_MODEL_ID, defaultModel?.modelId)

        val withoutOmni = VideoSettingsValidator.availableVideoModels(registry.allModels) { id ->
            if (id == "kling-v1-6") ModelAvailability.AVAILABLE else ModelAvailability.NOT_CONFIGURED
        }
        val fallbackModel = VideoSettingsValidator.resolveDefaultModel(
            availableModels = withoutOmni,
            preferredModelId = "",
            currentSelectedModelId = "",
        )
        assertEquals("kling-v1-6", fallbackModel?.modelId)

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
    fun multiClipPlannerMatchesTargetDurationFor15s30sAnd60s() {
        val registry = VideoProviderRegistry()
        val omni = registry.findModelSpec(VideoSettingsValidator.DEFAULT_VIDEO_MODEL_ID)!!

        val plan15 = VideoSettingsValidator.planConsecutiveClips(15, omni)
        assertEquals(15, plan15.sumOf { it.seconds })
        assertEquals(1, plan15.size)

        val plan30 = VideoSettingsValidator.planConsecutiveClips(30, omni)
        assertEquals(30, plan30.sumOf { it.seconds })
        assertEquals(2, plan30.size)

        val plan60 = VideoSettingsValidator.planConsecutiveClips(60, omni)
        assertEquals(60, plan60.sumOf { it.seconds })
        assertEquals(4, plan60.size)
    }

    @Test
    fun backendReadinessAllowsDirectGeminiOmniWithValidKeyOnly() {
        val missingKey = VideoSettingsValidator.validateBackendReadiness(
            modelId = GeminiOmniVideoProvider.MODEL_ID,
            videoEndpointUrl = "",
            modelEnabled = true,
            modelApiConfigured = false,
            hasGeminiApiKey = false,
        )
        assertFalse(missingKey.isReady)
        assertEquals(VideoSettingsValidator.USER_UNAVAILABLE_MESSAGE, missingKey.userMessage)

        val readyDirect = VideoSettingsValidator.validateBackendReadiness(
            modelId = GeminiOmniVideoProvider.MODEL_ID,
            videoEndpointUrl = "",
            modelEnabled = true,
            modelApiConfigured = false,
            hasGeminiApiKey = true,
        )
        assertTrue(readyDirect.isReady)
        assertTrue(readyDirect.missingServices.isEmpty())
    }

    @Test
    fun errorClassifierDistinguishesHttpCodesTimeoutsAndRedactsKeys() {
        val fakeKey = "AIzaTestSecretKey987654321"
        assertNull(GeminiApiKeyProvider.resolveApiKey("MY_GEMINI_API_KEY"))
        assertNull(GeminiApiKeyProvider.resolveApiKey(""))
        assertEquals("AIza••••4321", GeminiApiKeyProvider.maskedKeyLabel(fakeKey))
        assertFalse(GeminiApiKeyProvider.redactSecret("Error with $fakeKey", fakeKey).contains(fakeKey))

        val e400 = ApiErrorClassifier.fromHttpResponse(400, """{"error":{"message":"Invalid aspect ratio"}}""")
        assertEquals(ApiErrorCategory.INVALID_REQUEST, e400.category)
        assertTrue(e400.userMessage.contains("invalid request", ignoreCase = true))

        val e403 = ApiErrorClassifier.fromHttpResponse(403, """{"error":{"message":"Billing account required"}}""")
        assertEquals(ApiErrorCategory.AUTH_OR_PERMISSION, e403.category)
        assertTrue(e403.adminMessage.contains("billing", ignoreCase = true))

        val e404 = ApiErrorClassifier.fromHttpResponse(404, """{"error":{"message":"Model not found"}}""")
        assertEquals(ApiErrorCategory.NOT_FOUND, e404.category)

        val e429 = ApiErrorClassifier.fromHttpResponse(429, """{"error":{"message":"Quota exceeded"}}""")
        assertEquals(ApiErrorCategory.RATE_LIMIT_OR_QUOTA, e429.category)

        val e500 = ApiErrorClassifier.fromHttpResponse(500, """{"error":{"message":"Internal error"}}""")
        assertEquals(ApiErrorCategory.SERVER_ERROR, e500.category)

        val timeout = ApiErrorClassifier.fromException(SocketTimeoutException("read timed out"))
        assertEquals(ApiErrorCategory.NETWORK_TIMEOUT, timeout.category)
    }

    @Test
    fun geminiOmniProviderExecutesInteractionLifecycleAndDownloadsMp4() = runTest {
        val tempDir = Files.createTempDirectory("gemini_omni_test").toFile()
        val server = HttpServer.create(InetSocketAddress(0), 0)
        val port = server.address.port
        val baseUrl = "http://127.0.0.1:$port/v1beta"
        val sampleMp4Bytes = byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70, 0x6D, 0x70, 0x34, 0x32)

        server.createContext("/v1beta/interactions") { exchange ->
            val path = exchange.requestURI.path
            when {
                exchange.requestMethod == "POST" && path == "/v1beta/interactions" -> {
                    val resp = """{"id":"int_test_123","status":"in_progress"}""".toByteArray()
                    exchange.sendResponseHeaders(200, resp.size.toLong())
                    exchange.responseBody.use { it.write(resp) }
                }
                exchange.requestMethod == "GET" && path == "/v1beta/interactions/int_test_123" -> {
                    val videoUri = "$baseUrl/files/sample123:download?alt=media"
                    val resp = """
                        {
                          "id": "int_test_123",
                          "status": "completed",
                          "steps": [
                            {
                              "type": "model_output",
                              "content": [
                                {
                                  "type": "video",
                                  "mime_type": "video/mp4",
                                  "uri": "$videoUri"
                                }
                              ]
                            }
                          ]
                        }
                    """.trimIndent().toByteArray()
                    exchange.sendResponseHeaders(200, resp.size.toLong())
                    exchange.responseBody.use { it.write(resp) }
                }
                else -> {
                    exchange.sendResponseHeaders(404, 0)
                    exchange.responseBody.close()
                }
            }
        }
        server.createContext("/v1beta/files/sample123:download") { exchange ->
            exchange.responseHeaders.add("Content-Type", "video/mp4")
            exchange.sendResponseHeaders(200, sampleMp4Bytes.size.toLong())
            exchange.responseBody.use { it.write(sampleMp4Bytes) }
        }
        server.start()

        try {
            val provider = GeminiOmniVideoProvider(
                videoStorageDir = tempDir,
                baseUrl = baseUrl,
                apiKeyOverride = "AIzaTestKey123456789",
            )
            val submit = provider.generateTextToVideo(
                TextToVideoRequest(
                    modelId = GeminiOmniVideoProvider.MODEL_ID,
                    prompt = "A cartoon robot waves at sunset",
                    negativePrompt = "",
                    style = VideoStyle.CARTOON_3D,
                    aspectRatio = AspectRatioOption.LANDSCAPE_16_9,
                    duration = DurationOption.SEC_5,
                    backendEndpointUrl = null,
                )
            )
            assertTrue(submit is ProviderSubmissionResult.Submitted)
            val jobId = (submit as ProviderSubmissionResult.Submitted).providerJobId
            assertEquals("int_test_123", jobId)

            val status = provider.getGenerationStatus(jobId, GeminiOmniVideoProvider.MODEL_ID, null)
            assertTrue(status is ProviderJobStatusResult.Status)
            val ready = status as ProviderJobStatusResult.Status
            assertEquals(JobStatus.COMPLETED, ready.status)
            assertNotNull(ready.localFilePath)
            val downloaded = File(ready.localFilePath!!)
            assertTrue(downloaded.exists())
            assertEquals(sampleMp4Bytes.size.toLong(), downloaded.length())
        } finally {
            server.stop(0)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun adminDiagnosticRunnerReports403BillingErrorsCleanly() = runTest {
        val tempDir = Files.createTempDirectory("admin_diag_test").toFile()
        val server = HttpServer.create(InetSocketAddress(0), 0)
        val port = server.address.port
        val baseUrl = "http://127.0.0.1:$port/v1beta"

        server.createContext("/v1beta/models") { exchange ->
            val path = exchange.requestURI.path
            val body = if (path.endsWith(GeminiOmniVideoProvider.MODEL_ID)) {
                """{"name":"models/gemini-omni-1.2-flash","displayName":"Gemini Omni 1.2 Flash"}"""
            } else {
                """{"models":[]}"""
            }.toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/v1beta/interactions") { exchange ->
            val err = """{"error":{"code":403,"message":"Paid tier billing required for video generation","status":"PERMISSION_DENIED"}}""".toByteArray()
            exchange.sendResponseHeaders(403, err.size.toLong())
            exchange.responseBody.use { it.write(err) }
        }
        server.start()

        try {
            val runner = AdminApiDiagnosticRunner(
                cacheDir = tempDir,
                baseUrl = baseUrl,
                apiKeyOverride = "AIzaTestKey123456789",
            )
            val report = runner.runDiagnostics(includeLiveVideoGeneration = true)
            assertFalse(report.overallPassed)
            assertEquals(4, report.checks.size)
            assertTrue(report.checks[0].passed)
            assertTrue(report.checks[1].passed)
            assertTrue(report.checks[2].passed)
            assertFalse(report.checks[3].passed)
            assertEquals(403, report.checks[3].httpCode)
            assertTrue(report.checks[3].detail.contains("billing", ignoreCase = true))
            assertFalse(report.checks[3].detail.contains("AIzaTestKey123456789"))
        } finally {
            server.stop(0)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun placeholderAiMarksSampleOutputAndCreatesScenes() = runTest {
        val ai = PlaceholderAiRepository()
        assertFalse(ai.isLiveAiConfigured)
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
        assertEquals("Generating Video...", DirectGenerationPhase.GENERATING_VIDEO.label)
        assertEquals("Processing Audio & Captions...", DirectGenerationPhase.PROCESSING_AUDIO_CAPTIONS.label)
        assertEquals("Video Ready!", DirectGenerationPhase.VIDEO_READY.label)
    }
}
