package com.phonetrace.app.sync

import com.phonetrace.app.data.EventRepository
import com.phonetrace.app.data.SettingsStore
import com.phonetrace.app.system.DeviceClock
import com.phonetrace.app.system.DeviceInfo
import com.phonetrace.app.system.UsageSource
import com.phonetrace.core.model.EventSource
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.model.Verification
import com.phonetrace.core.sync.SyncPlanner
import com.phonetrace.core.sync.UsageEventNormalizer
import com.phonetrace.core.text.TurkishText
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

/**
 * UsageEvents geçmişini artımlı olarak içe aktarır ve izleme kesintilerini kaydeder.
 * Sürekli çalışan servis gerektirmez; uygulama açıldığında, WorkManager ile ve oturum
 * başlangıç/bitişinde çağrılır.
 */
class SyncEngine(
    private val repo: EventRepository,
    private val settings: SettingsStore,
    private val usage: UsageSource,
    private val device: DeviceInfo,
    private val clock: DeviceClock,
) {
    private val mutex = Mutex()

    data class Result(val permissionGranted: Boolean, val inserted: Int, val window: TimeRange?)

    suspend fun sync(): Result = mutex.withLock {
        val now = clock.now()
        val elapsed = clock.elapsed()
        var st = settings.syncState()
        val prefs = settings.current()
        val active = repo.activeSession()
        val periodicExpected = prefs.dailyMode || active != null

        // 1) İzin değişiklikleri
        val granted = usage.isGranted()
        if (st.usageAccessKnown == true && !granted) {
            repo.record(EventType.PERMISSION_REVOKED, now, detail = "Kullanım erişimi izni kaldırıldı; veri toplama durduruldu.", sessionId = active?.id)
        } else if (st.usageAccessKnown == false && granted) {
            repo.record(EventType.PERMISSION_GRANTED, now, detail = "Kullanım erişimi izni yeniden verildi.", sessionId = active?.id)
        }
        st = st.copy(usageAccessKnown = granted)

        // 2) Saat değişikliği (yayın kaçırıldıysa monotonik saat farkıyla)
        if (!st.clockChanged && st.lastWall != null && st.lastElapsed != null) {
            val delta = SyncPlanner.clockDelta(st.lastWall!!, st.lastElapsed!!, now, elapsed)
            if (delta != null && abs(delta) > CLOCK_TOLERANCE_MS) {
                repo.record(EventType.TIME_CHANGED, now, verification = Verification.DERIVED, detail = describeDelta(delta), sessionId = active?.id)
                st = st.copy(clockChanged = true)
            }
        }

        // 3) Uzun çalışmama (zorla durdurma, pil kısıtı, cihaz kapalı)
        val lastWall = st.lastWall
        if (periodicExpected && lastWall != null && now - lastWall > INTERRUPTION_MS && lastWall < now) {
            repo.record(
                EventType.MONITORING_INTERRUPTED, lastWall, verification = Verification.DERIVED,
                detail = "PhoneTrace ${TurkishText.duration(now - lastWall)} boyunca çalışmadı (zorla durdurma, pil kısıtlaması veya cihazın kapalı olması). " +
                    "Sistem geçmişinde bulunan olaylar sonradan eklendi; şarj ve hareket olayları eksik olabilir.",
                sessionId = active?.id,
            )
        }

        // 4) Geçmiş olayları içe aktar
        var inserted = 0
        var window: TimeRange? = null
        if (granted) {
            val plan = SyncPlanner.plan(now, st.cursor, st.clockChanged)
            val floor = st.importFloor
            val events = UsageEventNormalizer.normalize(usage.query(plan.window))
                .filter { floor == null || it.timestamp >= floor }
            inserted = repo.insert(events)
            SyncPlanner.coverageFor(plan, events.firstOrNull()?.timestamp)?.let { repo.addCoverage(it, plan.reason.name, now) }
            window = plan.window
            st = st.copy(cursor = now, clockChanged = false)
        }

        // 5) Yeniden başlatma (sistem açılış kaydı yoksa açılış sayacından türet)
        val boot = device.bootCount()
        val prevBoot = st.lastBootCount
        if (boot != null && prevBoot != null && boot != prevBoot) {
            val bootTime = now - elapsed
            val hasStartup = repo.countType(EventType.DEVICE_STARTUP, bootTime - BOOT_MATCH_MS, now) > 0
            if (!hasStartup) {
                repo.record(EventType.BOOT_DETECTED, bootTime, EventSource.SYSTEM_BROADCAST, Verification.DERIVED, "Açılış sayacı ${boot - prevBoot} arttı.", active?.id)
            }
        }
        if (boot != null) st = st.copy(lastBootCount = boot)

        // 6) Pil anlık görüntüsü (yalnızca izleme etkinken)
        if (periodicExpected) {
            device.battery()?.let { b ->
                val text = listOfNotNull(b.levelPercent?.let { "%$it" }, if (b.charging) "şarjda" else "şarjda değil").joinToString(", ")
                repo.record(EventType.BATTERY_STATUS, now, EventSource.SYSTEM_BROADCAST, Verification.LIVE_OBSERVED, text, active?.id)
            }
        }

        active?.let { repo.assignSession(it.id, it.startTime, now) }

        if (now - st.lastCleanup > 86_400_000L) {
            repo.applyRetention(now, prefs.retentionDays)
            st = st.copy(lastCleanup = now)
        }

        settings.saveSyncState(st.copy(lastWall = now, lastElapsed = elapsed))
        Result(granted, inserted, window)
    }

    /** Tüm kayıtları siler; silinen geçmiş otomatik senkronla geri getirilmez. */
    suspend fun deleteAll() = mutex.withLock {
        repo.deleteAll()
        val now = clock.now()
        val st = settings.syncState()
        settings.saveSyncState(st.copy(cursor = now, importFloor = now, lastWall = now, lastElapsed = clock.elapsed()))
    }

    /** Kullanıcının seçtiği geçmiş aralığı doğrudan sistemden sorgular. */
    suspend fun importRange(range: TimeRange): Int = mutex.withLock {
        if (!usage.isGranted()) return@withLock 0
        val events = UsageEventNormalizer.normalize(usage.query(range))
        val n = repo.insert(events)
        SyncPlanner.coverageForHistoricalQuery(range, events.firstOrNull()?.timestamp)?.let { repo.addCoverage(it, "HISTORICAL", clock.now()) }
        n
    }

    /** TIME_SET yayını: farkı hesapla, kaydet ve sonraki senkronu genişlet. */
    suspend fun onTimeSet() {
        val st = settings.syncState()
        val now = clock.now()
        val delta = if (st.lastWall != null && st.lastElapsed != null) SyncPlanner.clockDelta(st.lastWall, st.lastElapsed, now, clock.elapsed()) else null
        if (delta != null && abs(delta) < CLOCK_TOLERANCE_MS) return
        repo.record(EventType.TIME_CHANGED, now, EventSource.SYSTEM_BROADCAST, Verification.LIVE_OBSERVED, delta?.let(::describeDelta), repo.activeSession()?.id)
        settings.markClockChanged()
    }

    companion object {
        const val CLOCK_TOLERANCE_MS = 2 * 60_000L
        const val INTERRUPTION_MS = 3 * 3_600_000L
        const val BOOT_MATCH_MS = 10 * 60_000L

        fun describeDelta(delta: Long): String =
            "yaklaşık ${if (delta > 0) "+" else "−"}${TurkishText.duration(abs(delta))}"
    }
}
