package com.phonetrace.app.data

import androidx.room.withTransaction
import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.model.EventSource
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.SessionMode
import com.phonetrace.core.model.SessionStatus
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.model.Verification
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class EventRepository(private val db: AppDatabase) {
    private val events = db.events()
    private val sessions = db.sessions()
    private val coverage = db.coverage()

    /** Toplu yazma; tekrar eden ID'ler yok sayılır. Yeni eklenen olay sayısını döndürür. */
    suspend fun insert(list: List<ActivityEvent>): Int {
        if (list.isEmpty()) return 0
        var inserted = 0
        db.withTransaction {
            list.chunked(500).forEach { chunk ->
                inserted += events.insertAll(chunk.map { it.toEntity() }).count { it != -1L }
            }
        }
        return inserted
    }

    suspend fun record(
        type: EventType,
        timestamp: Long,
        source: EventSource = EventSource.APP,
        verification: Verification = Verification.LIVE_OBSERVED,
        detail: String? = null,
        sessionId: String? = null,
    ) {
        insert(
            listOf(
                ActivityEvent(
                    id = UUID.randomUUID().toString(), timestamp = timestamp, type = type, source = source,
                    verification = verification, detail = detail, sessionId = sessionId,
                ),
            ),
        )
    }

    suspend fun addCoverage(range: TimeRange, kind: String, now: Long) =
        coverage.insert(CoverageEntity(startMs = range.start, endMs = range.end, kind = kind, createdAt = now))

    suspend fun coverage(range: TimeRange): List<TimeRange> = coverage.overlapping(range.start, range.end).map { it.toRange() }

    suspend fun eventsBetween(from: Long, to: Long): List<ActivityEvent> = events.between(from, to).map { it.toModel() }

    fun observeBetween(from: Long, to: Long): Flow<List<ActivityEvent>> =
        events.observeBetween(from, to).map { l -> l.map { it.toModel() } }

    suspend fun event(id: String): ActivityEvent? = events.byId(id)?.toModel()

    fun observeLatest(): Flow<ActivityEvent?> = events.observeLatest().map { it?.toModel() }

    fun observeCountSince(from: Long): Flow<Int> = events.observeCountSince(from)

    fun observeWarningsSince(from: Long): Flow<List<ActivityEvent>> = events.observeTypesSince(
        listOf(EventType.MONITORING_INTERRUPTED.name, EventType.PERMISSION_REVOKED.name, EventType.TIME_CHANGED.name),
        from,
    ).map { l -> l.map { it.toModel() } }

    suspend fun countType(type: EventType, from: Long, to: Long) = events.countType(type.name, from, to)

    suspend fun allEvents(): List<ActivityEvent> = events.all().map { it.toModel() }

    suspend fun assignSession(sessionId: String, from: Long, to: Long) = events.assignSession(sessionId, from, to)

    // Oturumlar
    fun observeActiveSession(): Flow<SessionEntity?> = sessions.observeActive()
    suspend fun activeSession(): SessionEntity? = sessions.active()
    fun observeSessions(): Flow<List<SessionEntity>> = sessions.observeAll()
    suspend fun session(id: String): SessionEntity? = sessions.byId(id)
    suspend fun updateSession(s: SessionEntity) = sessions.update(s)

    suspend fun createSession(mode: SessionMode, start: Long, end: Long?, live: Boolean, motion: Boolean, now: Long): SessionEntity {
        val s = SessionEntity(
            id = UUID.randomUUID().toString(), mode = mode.name, startTime = start, endTime = end,
            status = if (end == null) SessionStatus.ACTIVE.name else SessionStatus.COMPLETED.name,
            liveMonitoring = live, motionEnabled = motion, createdAt = now,
        )
        sessions.insert(s)
        return s
    }

    suspend fun applyRetention(now: Long, days: Int) {
        val before = now - days * 86_400_000L
        db.withTransaction {
            events.deleteBefore(before)
            sessions.deleteBefore(before)
            coverage.deleteBefore(before)
        }
    }

    suspend fun deleteAll() {
        db.withTransaction {
            events.deleteAll()
            sessions.deleteAll()
            coverage.deleteAll()
        }
    }

    suspend fun eventCount() = events.count()
}
