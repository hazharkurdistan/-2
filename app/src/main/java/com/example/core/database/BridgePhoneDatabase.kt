package com.example.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "paired_devices",
    indices = [Index(value = ["fingerprint"], unique = true)]
)
data class PairedDeviceEntity(
    @PrimaryKey val deviceId: String,
    val displayName: String,
    val role: String,
    val fingerprint: String,
    val publicKeyBase64: String,
    val sealedPsk: String,
    val pairedAtMillis: Long,
    val lastSeenMillis: Long,
    val protocolVersion: Int,
    val capabilitiesCsv: String,
    val preferredTransport: String,
    val revoked: Boolean = false
)

@Entity(
    tableName = "diagnostic_logs",
    indices = [Index(value = ["timestampMillis"])]
)
data class DiagnosticLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMillis: Long,
    val role: String,
    val stage: String,
    val severity: String,
    val taxonomyCode: String,
    val code: String,
    val message: String,
    val gattStatus: Int? = null,
    val durationMs: Long? = null,
    val transport: String? = null
)

@Entity(tableName = "backup_history")
data class BackupHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAtMillis: Long,
    val folderDisplayName: String,
    val categoriesCsv: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val encrypted: Boolean,
    val sha256Hex: String,
    val verified: Boolean,
    val notes: String
)

@Dao
interface PairedDeviceDao {
    @Query("SELECT * FROM paired_devices WHERE revoked = 0 ORDER BY lastSeenMillis DESC")
    fun observeActiveDevices(): Flow<List<PairedDeviceEntity>>

    @Query("SELECT * FROM paired_devices ORDER BY lastSeenMillis DESC")
    fun observeAllDevices(): Flow<List<PairedDeviceEntity>>

    @Query("SELECT * FROM paired_devices WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getById(deviceId: String): PairedDeviceEntity?

    @Query("SELECT COUNT(*) FROM paired_devices WHERE revoked = 0")
    suspend fun countActive(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: PairedDeviceEntity)

    @Query("UPDATE paired_devices SET lastSeenMillis = :seenAt WHERE deviceId = :deviceId")
    suspend fun touchLastSeen(deviceId: String, seenAt: Long)

    @Query("UPDATE paired_devices SET revoked = 1 WHERE deviceId = :deviceId")
    suspend fun markRevoked(deviceId: String)

    @Query("DELETE FROM paired_devices WHERE deviceId = :deviceId")
    suspend fun deleteById(deviceId: String)

    @Query("DELETE FROM paired_devices")
    suspend fun deleteAll()
}

@Dao
interface DiagnosticLogDao {
    @Query("SELECT * FROM diagnostic_logs ORDER BY timestampMillis DESC LIMIT 300")
    fun observeRecent(): Flow<List<DiagnosticLogEntity>>

    @Query("SELECT * FROM diagnostic_logs ORDER BY timestampMillis DESC LIMIT 500")
    suspend fun getRecentSnapshot(): List<DiagnosticLogEntity>

    @Insert
    suspend fun insert(entry: DiagnosticLogEntity): Long

    @Query("DELETE FROM diagnostic_logs WHERE id NOT IN (SELECT id FROM diagnostic_logs ORDER BY timestampMillis DESC LIMIT 500)")
    suspend fun pruneOld()

    @Query("DELETE FROM diagnostic_logs")
    suspend fun clearAll()
}

@Dao
interface BackupHistoryDao {
    @Query("SELECT * FROM backup_history ORDER BY createdAtMillis DESC LIMIT 50")
    fun observeHistory(): Flow<List<BackupHistoryEntity>>

    @Insert
    suspend fun insert(entry: BackupHistoryEntity): Long

    @Query("DELETE FROM backup_history")
    suspend fun clearAll()
}

@Database(
    entities = [
        PairedDeviceEntity::class,
        DiagnosticLogEntity::class,
        BackupHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class BridgePhoneDatabase : RoomDatabase() {
    abstract fun pairedDeviceDao(): PairedDeviceDao
    abstract fun diagnosticLogDao(): DiagnosticLogDao
    abstract fun backupHistoryDao(): BackupHistoryDao

    companion object {
        @Volatile
        private var instance: BridgePhoneDatabase? = null

        fun getInstance(context: Context): BridgePhoneDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BridgePhoneDatabase::class.java,
                    "bridgephone_p1.db"
                ).build().also { instance = it }
            }
        }
    }
}
