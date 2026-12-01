package com.phonetrace.app.sync

import android.content.Context
import com.phonetrace.app.AppContainer
import com.phonetrace.app.data.SessionEntity
import com.phonetrace.app.live.LiveMonitorService
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.SessionMode
import com.phonetrace.core.model.SessionStatus
import com.phonetrace.core.model.TimeRange

/** Gece oturumu ve zaman aralığı analizinin yaşam döngüsü. */
class SessionController(private val context: Context, private val c: AppContainer) {

    suspend fun startNight(live: Boolean): SessionEntity {
        c.syncEngine.sync()
        val now = System.currentTimeMillis()
        val motion = live && c.settings.current().motionEnabled
        val s = c.repository.createSession(SessionMode.NIGHT, now, null, live, motion, now)
        c.repository.record(EventType.MONITORING_STARTED, now, detail = "Gece oturumu başlatıldı", sessionId = s.id)
        c.refreshSchedule()
        if (live) LiveMonitorService.start(context, s.id, motion)
        return s
    }

    suspend fun restartLive() {
        val s = c.repository.activeSession() ?: return
        val motion = c.settings.current().motionEnabled
        c.repository.updateSession(s.copy(liveMonitoring = true, motionEnabled = motion))
        LiveMonitorService.start(context, s.id, motion)
    }

    suspend fun stopNight(): SessionEntity? {
        val s = c.repository.activeSession() ?: return null
        if (LiveMonitorService.running.value) LiveMonitorService.stop(context)
        c.syncEngine.sync()
        val now = System.currentTimeMillis()
        c.repository.record(EventType.MONITORING_STOPPED, now, detail = "Gece oturumu bitirildi", sessionId = s.id)
        c.repository.assignSession(s.id, s.startTime, now)
        val done = s.copy(endTime = now, status = SessionStatus.COMPLETED.name)
        c.repository.updateSession(done)
        c.refreshSchedule()
        return done
    }

    /** Geçmiş aralık: sistemden içe aktarır ve oturum geçmişine kaydeder. */
    suspend fun analyzeRange(range: TimeRange): SessionEntity {
        c.syncEngine.importRange(range)
        return c.repository.createSession(SessionMode.RANGE, range.start, range.end, false, false, System.currentTimeMillis())
    }
}
