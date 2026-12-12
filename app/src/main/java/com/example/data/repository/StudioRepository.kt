package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.data.local.CreationEntity
import com.example.data.local.GenerationJobEntity
import com.example.data.local.ModelConfigEntity
import com.example.data.local.ProviderErrorEntity
import com.example.data.local.StudioDao
import com.example.data.local.UserEntity
import com.example.data.preferences.StudioPreferences
import com.example.data.preferences.StudioPrefsSnapshot
import com.example.model.AspectRatioOption
import com.example.model.DurationOption
import com.example.model.GenerationType
import com.example.model.JobStatus
import com.example.model.VideoModelSpec
import com.example.model.VideoStyle
import com.example.video.ImageToVideoRequest
import com.example.video.ProviderJobStatusResult
import com.example.video.ProviderSubmissionResult
import com.example.video.TextToVideoRequest
import com.example.video.VideoProviderRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

class StudioRepository(
    private val context: Context,
    private val dao: StudioDao,
    private val preferences: StudioPreferences,
    val registry: VideoProviderRegistry,
) {
    val prefsFlow: Flow<StudioPrefsSnapshot> = preferences.preferencesFlow
    val modelConfigsFlow: Flow<List<ModelConfigEntity>> = dao.observeModelConfigs()
    val allJobsFlow: Flow<List<GenerationJobEntity>> = dao.observeAllJobs()
    val providerErrorsFlow: Flow<List<ProviderErrorEntity>> = dao.observeProviderErrors()

    suspend fun ensureSeededDefaults() {
        val defaultConfigs = registry.allModels.map { spec ->
            ModelConfigEntity(
                modelId = spec.modelId,
                providerName = spec.providerName,
                modelName = spec.modelName,
                isEnabled = true,
                isApiConfigured = false,
                backendEndpointUrl = "",
            )
        }
        dao.insertDefaultModelConfigs(defaultConfigs)
    }

    fun observeUser(uid: String): Flow<UserEntity?> = dao.observeUserById(uid)

    fun observeCreations(uid: String): Flow<List<CreationEntity>> = dao.observeCreationsForUser(uid)

    fun observeCreation(id: String): Flow<CreationEntity?> = dao.observeCreationById(id)

    fun observeJobsForUser(uid: String): Flow<List<GenerationJobEntity>> = dao.observeJobsForUser(uid)

    fun observeJob(jobId: String): Flow<GenerationJobEntity?> = dao.observeJobById(jobId)

    // --- Authentication (Local Device Accounts & Demo Mode) ---

    private fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun hashPassword(password: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$password".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    suspend fun signUp(
        displayName: String,
        email: String,
        password: String,
        makeAdmin: Boolean = false,
    ): Result<UserEntity> = runCatching {
        val cleanEmail = email.trim().lowercase()
        val cleanName = displayName.trim()
        require(cleanName.length >= 2) { "Display name must be at least 2 characters." }
        require(android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            "Please enter a valid email address."
        }
        require(password.length >= 6) { "Password must be at least 6 characters." }
        require(dao.getUserByEmail(cleanEmail) == null) { "An account with this email already exists." }

        val salt = generateSalt()
        val user = UserEntity(
            uid = UUID.randomUUID().toString(),
            email = cleanEmail,
            displayName = cleanName,
            passwordHash = hashPassword(password, salt),
            salt = salt,
            role = if (makeAdmin) "ADMIN" else "USER",
            isDemo = false,
        )
        dao.upsertUser(user)
        preferences.setCurrentUserId(user.uid)
        user
    }

    suspend fun login(email: String, password: String): Result<UserEntity> = runCatching {
        val cleanEmail = email.trim().lowercase()
        require(cleanEmail.isNotBlank() && password.isNotBlank()) { "Email and password are required." }
        val user = dao.getUserByEmail(cleanEmail) ?: error("No local account found for $cleanEmail.")
        val computed = hashPassword(password, user.salt)
        require(computed == user.passwordHash) { "Incorrect password." }
        preferences.setCurrentUserId(user.uid)
        user
    }

    suspend fun enterDemoMode(asAdmin: Boolean = false): UserEntity {
        val demoUid = if (asAdmin) "demo-admin" else "demo-creator"
        val existing = dao.getUserById(demoUid)
        val user = existing ?: UserEntity(
            uid = demoUid,
            email = if (asAdmin) "admin-demo@toonaistudio.local" else "creator-demo@toonaistudio.local",
            displayName = if (asAdmin) "Demo Studio Admin" else "Demo Creator",
            passwordHash = "",
            salt = "",
            role = if (asAdmin) "ADMIN" else "USER",
            isDemo = true,
        )
        dao.upsertUser(user)
        preferences.setCurrentUserId(user.uid)
        return user
    }

    suspend fun resetPassword(email: String, newPassword: String): Result<Unit> = runCatching {
        val cleanEmail = email.trim().lowercase()
        require(android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            "Enter a valid account email."
        }
        require(newPassword.length >= 6) { "New password must be at least 6 characters." }
        val salt = generateSalt()
        val updated = dao.updatePassword(cleanEmail, hashPassword(newPassword, salt), salt)
        require(updated > 0) { "No local account found for $cleanEmail." }
    }

    suspend fun logout() {
        preferences.setCurrentUserId(null)
    }

    // --- Image Validation & Compression ---

    suspend fun prepareImageUpload(uri: Uri): Result<PreparedImage> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri)?.lowercase().orEmpty()
            val supportedTypes = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
            require(mimeType in supportedTypes) {
                "Unsupported file format ($mimeType). Please choose a JPG, PNG, or WEBP image."
            }

            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read the selected image.")
            val maxBytes = 15 * 1024 * 1024 // 15 MB limit
            require(bytes.size <= maxBytes) {
                "Image exceeds the 15 MB upload limit (${bytes.size / (1024 * 1024)} MB)."
            }

            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: error("Image file appears corrupted or unreadable.")

            // Compress / resize for fast mobile upload on low-end Android devices
            val maxDim = 1280
            val scale = minOf(1f, maxDim.toFloat() / maxOf(decoded.width, decoded.height))
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                decoded
            }

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            val compressedBytes = out.toByteArray()
            if (scaled !== decoded) decoded.recycle()
            scaled.recycle()

            PreparedImage(
                uri = uri.toString(),
                mimeType = "image/jpeg",
                originalSizeBytes = bytes.size,
                compressedSizeBytes = compressedBytes.size,
                base64Data = Base64.encodeToString(compressedBytes, Base64.NO_WRAP),
            )
        }
    }

    // --- Video Generation Jobs ---

    suspend fun submitTextToVideo(
        userId: String,
        title: String,
        prompt: String,
        negativePrompt: String,
        model: VideoModelSpec,
        style: VideoStyle,
        aspectRatio: AspectRatioOption,
        duration: DurationOption,
    ): Result<String> {
        return submitJobInternal(
            userId = userId,
            title = title,
            prompt = prompt,
            negativePrompt = negativePrompt,
            generationType = GenerationType.TEXT_TO_VIDEO,
            model = model,
            style = style,
            aspectRatio = aspectRatio,
            duration = duration,
            thumbnailUri = null,
        ) { config ->
            val provider = registry.findProviderForModel(model.modelId)
                ?: return@submitJobInternal ProviderSubmissionResult.Error("Provider adapter not found.")
            provider.generateTextToVideo(
                TextToVideoRequest(
                    modelId = model.modelId,
                    prompt = prompt,
                    negativePrompt = negativePrompt,
                    style = style,
                    aspectRatio = aspectRatio,
                    duration = duration,
                    backendEndpointUrl = config?.backendEndpointUrl,
                )
            )
        }
    }

    suspend fun submitImageToVideo(
        userId: String,
        title: String,
        animationPrompt: String,
        preparedImage: PreparedImage,
        model: VideoModelSpec,
        duration: DurationOption,
    ): Result<String> {
        return submitJobInternal(
            userId = userId,
            title = title,
            prompt = animationPrompt,
            negativePrompt = "",
            generationType = GenerationType.IMAGE_TO_VIDEO,
            model = model,
            style = VideoStyle.REALISTIC_CINEMATIC,
            aspectRatio = AspectRatioOption.LANDSCAPE_16_9,
            duration = duration,
            thumbnailUri = preparedImage.uri,
        ) { config ->
            val provider = registry.findProviderForModel(model.modelId)
                ?: return@submitJobInternal ProviderSubmissionResult.Error("Provider adapter not found.")
            provider.generateImageToVideo(
                ImageToVideoRequest(
                    modelId = model.modelId,
                    imageBase64 = preparedImage.base64Data,
                    mimeType = preparedImage.mimeType,
                    animationPrompt = animationPrompt,
                    duration = duration,
                    backendEndpointUrl = config?.backendEndpointUrl,
                )
            )
        }
    }

    private suspend fun submitJobInternal(
        userId: String,
        title: String,
        prompt: String,
        negativePrompt: String,
        generationType: GenerationType,
        model: VideoModelSpec,
        style: VideoStyle,
        aspectRatio: AspectRatioOption,
        duration: DurationOption,
        thumbnailUri: String?,
        dispatch: suspend (ModelConfigEntity?) -> ProviderSubmissionResult,
    ): Result<String> {
        val config = dao.getModelConfig(model.modelId)
        if (config != null && !config.isEnabled) {
            return Result.failure(IllegalStateException("${model.modelName} is currently disabled by an administrator."))
        }
        if (config == null || !config.isApiConfigured || config.backendEndpointUrl.isBlank()) {
            val msg = "Model not configured. Please configure the API."
            dao.insertProviderError(
                ProviderErrorEntity(
                    providerName = model.providerName,
                    modelId = model.modelId,
                    errorMessage = msg,
                )
            )
            return Result.failure(IllegalStateException(msg))
        }

        val allowed = preferences.incrementDailyUsage()
        if (!allowed) {
            return Result.failure(IllegalStateException("Free generation limit reached. Please try again later."))
        }

        val jobId = UUID.randomUUID().toString()
        val creationId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        val result = withContext(Dispatchers.IO) { dispatch(config) }
        return when (result) {
            is ProviderSubmissionResult.Submitted -> {
                val job = GenerationJobEntity(
                    jobId = jobId,
                    userId = userId,
                    creationId = creationId,
                    providerName = model.providerName,
                    modelId = model.modelId,
                    modelName = model.modelName,
                    generationType = generationType.name,
                    prompt = prompt,
                    status = result.initialStatus.name,
                    providerJobId = result.providerJobId,
                    createdAt = now,
                    updatedAt = now,
                )
                val creation = CreationEntity(
                    id = creationId,
                    userId = userId,
                    title = title.ifBlank { prompt.take(36) },
                    prompt = prompt,
                    negativePrompt = negativePrompt,
                    generationType = generationType.name,
                    modelId = model.modelId,
                    modelName = model.modelName,
                    style = style.label,
                    aspectRatio = aspectRatio.code,
                    durationSeconds = duration.seconds,
                    thumbnailUri = thumbnailUri,
                    status = result.initialStatus.name,
                    isSavedToLibrary = false,
                    createdAt = now,
                )
                dao.upsertJob(job)
                dao.upsertCreation(creation)
                Result.success(jobId)
            }
            is ProviderSubmissionResult.NotConfigured -> {
                dao.insertProviderError(
                    ProviderErrorEntity(
                        providerName = model.providerName,
                        modelId = model.modelId,
                        errorMessage = result.message,
                    )
                )
                Result.failure(IllegalStateException(result.message))
            }
            is ProviderSubmissionResult.Error -> {
                dao.insertProviderError(
                    ProviderErrorEntity(
                        providerName = model.providerName,
                        modelId = model.modelId,
                        errorMessage = result.message,
                    )
                )
                Result.failure(IllegalStateException(result.message))
            }
        }
    }

    suspend fun refreshJobStatus(jobId: String): Result<GenerationJobEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val job = dao.observeJobById(jobId).first() ?: error("Job not found.")
            val providerJobId = job.providerJobId ?: error("Provider job ID missing.")
            val provider = registry.findProviderForModel(job.modelId) ?: error("Provider not found.")
            val config = dao.getModelConfig(job.modelId)

            when (val statusResult = provider.getGenerationStatus(providerJobId, job.modelId, config?.backendEndpointUrl)) {
                is ProviderJobStatusResult.Status -> {
                    val updated = job.copy(
                        status = statusResult.status.name,
                        outputUrl = statusResult.videoUrl ?: job.outputUrl,
                        errorMessage = statusResult.errorMessage,
                        updatedAt = System.currentTimeMillis(),
                    )
                    dao.upsertJob(updated)
                    job.creationId?.let { cId ->
                        dao.getCreationById(cId)?.let { creation ->
                            dao.upsertCreation(
                                creation.copy(
                                    status = statusResult.status.name,
                                    videoUrl = statusResult.videoUrl ?: creation.videoUrl,
                                )
                            )
                        }
                    }
                    updated
                }
                is ProviderJobStatusResult.Error -> {
                    dao.insertProviderError(
                        ProviderErrorEntity(
                            providerName = job.providerName,
                            modelId = job.modelId,
                            errorMessage = statusResult.message,
                        )
                    )
                    val updated = job.copy(
                        status = JobStatus.FAILED.name,
                        errorMessage = statusResult.message,
                        updatedAt = System.currentTimeMillis(),
                    )
                    dao.upsertJob(updated)
                    updated
                }
            }
        }
    }

    suspend fun cancelJob(jobId: String): Boolean = withContext(Dispatchers.IO) {
        val job = dao.observeJobById(jobId).first() ?: return@withContext false
        val provider = registry.findProviderForModel(job.modelId)
        val config = dao.getModelConfig(job.modelId)
        val remoteCancelled = if (provider != null && job.providerJobId != null) {
            provider.cancelGeneration(job.providerJobId, job.modelId, config?.backendEndpointUrl)
        } else {
            false
        }
        dao.upsertJob(
            job.copy(
                status = JobStatus.CANCELLED.name,
                errorMessage = "Generation cancelled by user.",
                updatedAt = System.currentTimeMillis(),
            )
        )
        remoteCancelled
    }

    // --- Drafts & Creations Library ---

    suspend fun saveProjectDraft(
        userId: String,
        title: String,
        prompt: String,
        negativePrompt: String,
        generationType: GenerationType,
        model: VideoModelSpec,
        style: VideoStyle,
        aspectRatio: AspectRatioOption,
        duration: DurationOption,
        thumbnailUri: String? = null,
    ): String {
        val id = UUID.randomUUID().toString()
        dao.upsertCreation(
            CreationEntity(
                id = id,
                userId = userId,
                title = title.ifBlank { "${generationType.label} Draft" },
                prompt = prompt,
                negativePrompt = negativePrompt,
                generationType = generationType.name,
                modelId = model.modelId,
                modelName = model.modelName,
                style = style.label,
                aspectRatio = aspectRatio.code,
                durationSeconds = duration.seconds,
                thumbnailUri = thumbnailUri,
                status = JobStatus.WAITING.name,
                isSavedToLibrary = true,
                isDraft = true,
            )
        )
        return id
    }

    suspend fun saveCreationToLibrary(creationId: String) {
        dao.getCreationById(creationId)?.let {
            dao.upsertCreation(it.copy(isSavedToLibrary = true, isDraft = false))
        }
    }

    suspend fun saveCompletedDirectVideo(
        userId: String,
        title: String,
        prompt: String,
        model: VideoModelSpec,
        style: VideoStyle,
        aspectRatio: AspectRatioOption,
        duration: DurationOption,
        videoUrl: String,
    ): String {
        val id = UUID.randomUUID().toString()
        dao.upsertCreation(
            CreationEntity(
                id = id,
                userId = userId,
                title = title.ifBlank { "AI Generated Video" },
                prompt = prompt,
                negativePrompt = "",
                generationType = GenerationType.TEXT_TO_VIDEO.name,
                modelId = model.modelId,
                modelName = model.modelName,
                style = style.label,
                aspectRatio = aspectRatio.code,
                durationSeconds = duration.seconds,
                videoUrl = videoUrl,
                status = JobStatus.COMPLETED.name,
                isSavedToLibrary = true,
                isDraft = false,
            )
        )
        return id
    }

    suspend fun deleteCreation(creationId: String) {
        dao.deleteCreationById(creationId)
    }

    // --- Admin Actions (Role-Gated) ---

    suspend fun updateModelConfiguration(
        callerUserId: String,
        modelId: String,
        isEnabled: Boolean,
        backendEndpointUrl: String,
    ): Result<Unit> = runCatching {
        val caller = dao.getUserById(callerUserId) ?: error("User session invalid.")
        require(caller.role == "ADMIN") { "Admin role required to modify provider configuration." }
        val existing = dao.getModelConfig(modelId) ?: error("Model not found.")
        val cleanUrl = backendEndpointUrl.trim()
        val validConfigured = cleanUrl.startsWith("https://")
        require(cleanUrl.isEmpty() || validConfigured) {
            "Backend endpoint must be a secure HTTPS URL."
        }
        dao.upsertModelConfig(
            existing.copy(
                isEnabled = isEnabled,
                backendEndpointUrl = cleanUrl,
                isApiConfigured = validConfigured,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun updateDailyFreeLimit(callerUserId: String, limit: Int): Result<Unit> = runCatching {
        val caller = dao.getUserById(callerUserId) ?: error("User session invalid.")
        require(caller.role == "ADMIN") { "Admin role required." }
        preferences.setDailyFreeLimit(limit)
    }

    suspend fun resetQuotaCounter(callerUserId: String): Result<Unit> = runCatching {
        val caller = dao.getUserById(callerUserId) ?: error("User session invalid.")
        require(caller.role == "ADMIN") { "Admin role required." }
        preferences.resetDailyUsage()
    }

    suspend fun clearProviderErrors(callerUserId: String): Result<Unit> = runCatching {
        val caller = dao.getUserById(callerUserId) ?: error("User session invalid.")
        require(caller.role == "ADMIN") { "Admin role required." }
        dao.clearProviderErrors()
    }

    suspend fun updateAppSettings(
        offlineCacheEnabled: Boolean? = null,
        autoEnhancePrompts: Boolean? = null,
        preferredAspectRatio: String? = null,
    ) {
        preferences.updateSettings(offlineCacheEnabled, autoEnhancePrompts, preferredAspectRatio)
    }
}

data class PreparedImage(
    val uri: String,
    val mimeType: String,
    val originalSizeBytes: Int,
    val compressedSizeBytes: Int,
    val base64Data: String,
)
