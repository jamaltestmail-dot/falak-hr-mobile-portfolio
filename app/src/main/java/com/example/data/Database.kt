package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

// 1. UserSession Entity & DAO
@Entity(tableName = "user_session")
data class UserSession(
    // Original UI required fields
    @PrimaryKey val userId: String,
    val employeeNameAr: String,
    val employeeNameEn: String,
    val email: String,
    val role: String,
    val jwtToken: String,
    val branchId: String,
    val departmentId: String,
    val lastLoginTimestamp: Long,
    
    // NEW MANDATORY FIELDS
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String,
    val username: String,
    val tenantId: String,
    val branchNo: String,
    val yearNo: String,
    val userDisplayName: String,
    val isEmployee: Boolean,
    val employeeId: String,
    val employeeNumber: String,
    val expiresAt: Long
)

@Dao
interface UserSessionDao {
    @Query("SELECT * FROM user_session LIMIT 1")
    fun getSessionFlow(): Flow<UserSession?>

    @Query("SELECT * FROM user_session LIMIT 1")
    suspend fun getSessionSync(): UserSession?

    @Query("SELECT * FROM user_session LIMIT 1")
    fun getSessionSyncNonSuspend(): UserSession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSession(session: UserSession)

    @Query("DELETE FROM user_session")
    suspend fun clearSession()

    @Query("DELETE FROM user_session")
    fun clearSessionSyncNonSuspend()
}

// 2. CachedShift Entity & DAO
@Entity(tableName = "cached_shifts")
data class CachedShift(
    @PrimaryKey val shiftId: String,
    val shiftNameAr: String,
    val shiftNameEn: String,
    val startTime: String, // e.g. "08:00"
    val endTime: String, // e.g. "17:00"
    val gracePeriodMinutes: Int,
    val allowedGeoLat: Double,
    val allowedGeoLng: Double,
    val allowedRadiusMeters: Double
)

@Dao
interface CachedShiftDao {
    @Query("SELECT * FROM cached_shifts")
    fun getAllShiftsFlow(): Flow<List<CachedShift>>

    @Query("SELECT * FROM cached_shifts WHERE shiftId = :shiftId LIMIT 1")
    suspend fun getShiftById(shiftId: String): CachedShift?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveShifts(shifts: List<CachedShift>)

    @Query("DELETE FROM cached_shifts")
    suspend fun clearShifts()
}

// 3. PendingApproval Entity & DAO
@Entity(tableName = "pending_approvals")
data class PendingApproval(
    @PrimaryKey val instanceId: String,
    val requesterName: String,
    val requestType: String, // "Leave" | "Loan" | "Correction" | etc.
    val requestDate: Long,
    val detailsJson: String,
    val currentStepSequence: Int
)

@Dao
interface PendingApprovalDao {
    @Query("SELECT * FROM pending_approvals ORDER BY requestDate DESC")
    fun getAllPendingFlow(): Flow<List<PendingApproval>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveApprovals(approvals: List<PendingApproval>)

    @Query("DELETE FROM pending_approvals WHERE instanceId = :instanceId")
    suspend fun deleteApprovalById(instanceId: String)

    @Query("DELETE FROM pending_approvals")
    suspend fun clearApprovals()
}

// 4. OfflineRequest Entity & DAO
@Entity(tableName = "offline_request_queue")
data class OfflineRequest(
    @PrimaryKey(autoGenerate = true) val queueId: Int = 0,
    val endpointUrl: String,
    val method: String, // "POST" | "PUT" | "DELETE"
    val payloadJson: String,
    val attachmentLocalPath: String?,
    val createdAt: Long
)

@Dao
interface OfflineRequestDao {
    @Query("SELECT * FROM offline_request_queue ORDER BY createdAt ASC")
    suspend fun getQueuedRequests(): List<OfflineRequest>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun queueRequest(request: OfflineRequest)

    @Query("DELETE FROM offline_request_queue WHERE queueId = :queueId")
    suspend fun deleteRequest(queueId: Int)

    @Query("DELETE FROM offline_request_queue")
    suspend fun clearQueue()
}

// 5. Database Class
@Database(
    entities = [
        UserSession::class,
        CachedShift::class,
        PendingApproval::class,
        OfflineRequest::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userSessionDao(): UserSessionDao
    abstract fun cachedShiftDao(): CachedShiftDao
    abstract fun pendingApprovalDao(): PendingApprovalDao
    abstract fun offlineRequestDao(): OfflineRequestDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: android.content.Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "falak_erp_db"
                ).fallbackToDestructiveMigration()
                .allowMainThreadQueries()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
