package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val uid: String,
    val email: String,
    val displayName: String,
    val passwordHash: String,
    val salt: String,
    val role: String = "USER",
    val isDemo: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "creations")
data class CreationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val prompt: String,
    val negativePrompt: String = "",
    val generationType: String,
    val modelId: String,
    val modelName: String,
    val style: String,
    val aspectRatio: String,
    val durationSeconds: Int,
    val videoUrl: String? = null,
    val localFilePath: String? = null,
    val thumbnailUri: String? = null,
    val status: String,
    val isSavedToLibrary: Boolean = true,
    val isDraft: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "generation_jobs")
data class GenerationJobEntity(
    @PrimaryKey val jobId: String,
    val userId: String,
    val creationId: String?,
    val providerName: String,
    val modelId: String,
    val modelName: String,
    val generationType: String,
    val prompt: String,
    val status: String,
    val providerJobId: String? = null,
    val errorMessage: String? = null,
    val outputUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "model_configs")
data class ModelConfigEntity(
    @PrimaryKey val modelId: String,
    val providerName: String,
    val modelName: String,
    val isEnabled: Boolean = true,
    val isApiConfigured: Boolean = false,
    val backendEndpointUrl: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "provider_errors")
data class ProviderErrorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val providerName: String,
    val modelId: String,
    val errorMessage: String,
    val timestamp: Long = System.currentTimeMillis(),
)

@Dao
interface StudioDao {
    // Users
    @Query("SELECT * FROM users WHERE email = :email LIMIT 1")
    suspend fun getUserByEmail(email: String): UserEntity?

    @Query("SELECT * FROM users WHERE uid = :uid LIMIT 1")
    fun observeUserById(uid: String): Flow<UserEntity?>

    @Query("SELECT * FROM users WHERE uid = :uid LIMIT 1")
    suspend fun getUserById(uid: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserEntity)

    @Query("UPDATE users SET passwordHash = :hash, salt = :salt WHERE email = :email")
    suspend fun updatePassword(email: String, hash: String, salt: String): Int

    // Creations
    @Query("SELECT * FROM creations WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeCreationsForUser(userId: String): Flow<List<CreationEntity>>

    @Query("SELECT * FROM creations WHERE id = :id LIMIT 1")
    fun observeCreationById(id: String): Flow<CreationEntity?>

    @Query("SELECT * FROM creations WHERE id = :id LIMIT 1")
    suspend fun getCreationById(id: String): CreationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCreation(creation: CreationEntity)

    @Query("DELETE FROM creations WHERE id = :id")
    suspend fun deleteCreationById(id: String)

    // Generation Jobs
    @Query("SELECT * FROM generation_jobs WHERE userId = :userId ORDER BY updatedAt DESC")
    fun observeJobsForUser(userId: String): Flow<List<GenerationJobEntity>>

    @Query("SELECT * FROM generation_jobs ORDER BY updatedAt DESC LIMIT 50")
    fun observeAllJobs(): Flow<List<GenerationJobEntity>>

    @Query("SELECT * FROM generation_jobs WHERE jobId = :jobId LIMIT 1")
    fun observeJobById(jobId: String): Flow<GenerationJobEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(job: GenerationJobEntity)

    // Model Configs
    @Query("SELECT * FROM model_configs ORDER BY providerName ASC, modelName ASC")
    fun observeModelConfigs(): Flow<List<ModelConfigEntity>>

    @Query("SELECT * FROM model_configs WHERE modelId = :modelId LIMIT 1")
    suspend fun getModelConfig(modelId: String): ModelConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModelConfig(config: ModelConfigEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDefaultModelConfigs(configs: List<ModelConfigEntity>)

    @Query("DELETE FROM model_configs WHERE modelId = :modelId")
    suspend fun deleteModelConfigById(modelId: String)

    // Provider Errors
    @Query("SELECT * FROM provider_errors ORDER BY timestamp DESC LIMIT 50")
    fun observeProviderErrors(): Flow<List<ProviderErrorEntity>>

    @Insert
    suspend fun insertProviderError(error: ProviderErrorEntity)

    @Query("DELETE FROM provider_errors")
    suspend fun clearProviderErrors()
}

@Database(
    entities = [
        UserEntity::class,
        CreationEntity::class,
        GenerationJobEntity::class,
        ModelConfigEntity::class,
        ProviderErrorEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class StudioDatabase : RoomDatabase() {
    abstract fun studioDao(): StudioDao

    companion object {
        @Volatile
        private var INSTANCE: StudioDatabase? = null

        fun getInstance(context: Context): StudioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudioDatabase::class.java,
                    "toon_ai_studio.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
