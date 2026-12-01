package com.phonetrace.app.data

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
import androidx.room.Update
import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.model.EventSource
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.model.Verification
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "events",
    indices = [Index("timestamp"), Index("packageName"), Index("type"), Index("sessionId")],
)
data class EventEntity(
    @PrimaryKey val id: String,
    val timestamp: Long,
    val seq: Int,
    val type: String,
    val source: String,
    val packageName: String?,
    val className: String?,
    val sessionId: String?,
    val verification: String,
    val detail: String?,
)

@Entity(tableName = "sessions", indices = [Index("startTime"), Index("status")])
data class SessionEntity(
    @PrimaryKey val id: String,
    val mode: String,
    val startTime: Long,
    val endTime: Long?,
    val status: String,
    val liveMonitoring: Boolean,
    val motionEnabled: Boolean,
    val createdAt: Long,
)

@Entity(tableName = "coverage", indices = [Index("startMs"), Index("endMs")])
data class CoverageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startMs: Long,
    val endMs: Long,
    val kind: String,
    val createdAt: Long,
)

fun EventEntity.toModel() = ActivityEvent(
    id = id,
    timestamp = timestamp,
    seq = seq,
    type = runCatching { EventType.valueOf(type) }.getOrDefault(EventType.MONITORING_INTERRUPTED),
    source = runCatching { EventSource.valueOf(source) }.getOrDefault(EventSource.APP),
    packageName = packageName,
    className = className,
    sessionId = sessionId,
    verification = runCatching { Verification.valueOf(verification) }.getOrDefault(Verification.DERIVED),
    detail = detail,
)

fun ActivityEvent.toEntity() = EventEntity(
    id = id, timestamp = timestamp, seq = seq, type = type.name, source = source.name,
    packageName = packageName, className = className, sessionId = sessionId,
    verification = verification.name, detail = detail,
)

fun CoverageEntity.toRange() = TimeRange(startMs, maxOf(startMs, endMs))

@Dao
interface EventDao {
    /** Aynı ID'ye sahip olaylar (çakışan sorgular) sessizce yok sayılır. -1 = zaten vardı. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(events: List<EventEntity>): List<Long>

    @Query("SELECT * FROM events WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp, seq")
    suspend fun between(from: Long, to: Long): List<EventEntity>

    @Query("SELECT * FROM events WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp, seq")
    fun observeBetween(from: Long, to: Long): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun byId(id: String): EventEntity?

    @Query("SELECT * FROM events WHERE type NOT IN ('BATTERY_STATUS') ORDER BY timestamp DESC, seq DESC LIMIT 1")
    fun observeLatest(): Flow<EventEntity?>

    @Query("SELECT COUNT(*) FROM events WHERE timestamp >= :from")
    fun observeCountSince(from: Long): Flow<Int>

    @Query("SELECT * FROM events WHERE type IN (:types) AND timestamp >= :from ORDER BY timestamp DESC")
    fun observeTypesSince(types: List<String>, from: Long): Flow<List<EventEntity>>

    @Query("SELECT COUNT(*) FROM events WHERE type = :type AND timestamp BETWEEN :from AND :to")
    suspend fun countType(type: String, from: Long, to: Long): Int

    @Query("SELECT * FROM events ORDER BY timestamp, seq")
    suspend fun all(): List<EventEntity>

    @Query("UPDATE events SET sessionId = :sessionId WHERE timestamp BETWEEN :from AND :to AND sessionId IS NULL")
    suspend fun assignSession(sessionId: String, from: Long, to: Long): Int

    @Query("DELETE FROM events WHERE timestamp < :before")
    suspend fun deleteBefore(before: Long): Int

    @Query("DELETE FROM events")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM events")
    suspend fun count(): Int
}

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(s: SessionEntity)

    @Update
    suspend fun update(s: SessionEntity)

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun byId(id: String): SessionEntity?

    @Query("SELECT * FROM sessions WHERE status = 'ACTIVE' ORDER BY startTime DESC LIMIT 1")
    fun observeActive(): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE status = 'ACTIVE' ORDER BY startTime DESC LIMIT 1")
    suspend fun active(): SessionEntity?

    @Query("SELECT * FROM sessions ORDER BY startTime DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("DELETE FROM sessions WHERE status != 'ACTIVE' AND startTime < :before")
    suspend fun deleteBefore(before: Long): Int

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()
}

@Dao
interface CoverageDao {
    @Insert
    suspend fun insert(c: CoverageEntity)

    @Query("SELECT * FROM coverage WHERE endMs >= :from AND startMs <= :to ORDER BY startMs")
    suspend fun overlapping(from: Long, to: Long): List<CoverageEntity>

    @Query("DELETE FROM coverage WHERE endMs < :before")
    suspend fun deleteBefore(before: Long): Int

    @Query("DELETE FROM coverage")
    suspend fun deleteAll()
}

@Database(
    entities = [EventEntity::class, SessionEntity::class, CoverageEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun events(): EventDao
    abstract fun sessions(): SessionDao
    abstract fun coverage(): CoverageDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "phonetrace.db").build()
    }
}
