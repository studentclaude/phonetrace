package com.phonetrace.app

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.phonetrace.app.data.AppDatabase
import com.phonetrace.app.data.EventRepository
import com.phonetrace.app.data.SettingsStore
import com.phonetrace.app.sync.SyncEngine
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.SessionMode
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.sync.RawUsageEvent
import com.phonetrace.core.sync.UsageEventCodes as C
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SyncEngineTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: EventRepository
    private lateinit var settings: SettingsStore
    private lateinit var scope: CoroutineScope
    private val usage = FakeUsageSource()
    private val base = 1_764_540_000_000L
    private val clock = FakeClock(base)
    private val device = FakeDevice()
    private lateinit var engine: SyncEngine

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = EventRepository(db)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(ctx.cacheDir, "test-${UUID.randomUUID()}.preferences_pb")
        settings = SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { file })
        engine = SyncEngine(repo, settings, usage, device, clock)
    }

    @After fun tearDown() {
        db.close(); scope.cancel()
    }

    private fun raw(offsetMs: Long, code: Int, pkg: String = "android") = RawUsageEvent(base + offsetMs, code, pkg, null)

    @Test fun repeatedAndOverlappingSyncsDoNotDuplicate() = runBlocking {
        usage.events += raw(-60_000, C.SCREEN_INTERACTIVE)
        usage.events += raw(-50_000, C.KEYGUARD_HIDDEN)
        engine.sync()
        clock.advance(60_000)
        usage.events += raw(30_000, C.ACTIVITY_RESUMED, "com.whatsapp")
        engine.sync()
        engine.sync()
        val evs = repo.eventsBetween(0, Long.MAX_VALUE).filter { it.type != EventType.BATTERY_STATUS }
        assertEquals(3, evs.size)
        // İkinci sorgu önceki imleçten geriye örtüşmeli (gecikmeli olaylar için).
        assertTrue(usage.queries[1].start < base)
    }

    @Test fun lateArrivingEventInsideOverlapIsCaptured() = runBlocking {
        engine.sync()
        clock.advance(30 * 60_000L)
        // Önceki senkrondan 2 dakika önce gerçekleşmiş ama sonradan görünen olay
        usage.events += raw(-2 * 60_000L, C.SCREEN_NON_INTERACTIVE)
        engine.sync()
        assertEquals(1, repo.eventsBetween(0, Long.MAX_VALUE).count { it.type == EventType.SCREEN_NON_INTERACTIVE })
    }

    @Test fun permissionRevokedStopsCollectionAndIsRecorded() = runBlocking {
        engine.sync()
        usage.granted = false
        usage.events += raw(1_000, C.SCREEN_INTERACTIVE)
        clock.advance(60_000)
        val r = engine.sync()
        assertEquals(false, r.permissionGranted)
        val evs = repo.eventsBetween(0, Long.MAX_VALUE)
        assertEquals(1, evs.count { it.type == EventType.PERMISSION_REVOKED })
        assertEquals(0, evs.count { it.type == EventType.SCREEN_INTERACTIVE })
        // Tekrar senkronda yeniden kaydedilmez
        engine.sync()
        assertEquals(1, repo.eventsBetween(0, Long.MAX_VALUE).count { it.type == EventType.PERMISSION_REVOKED })
        // İzin geri verilince kaçırılan olaylar içe aktarılır
        usage.granted = true
        clock.advance(60_000)
        engine.sync()
        val after = repo.eventsBetween(0, Long.MAX_VALUE)
        assertEquals(1, after.count { it.type == EventType.PERMISSION_GRANTED })
        assertEquals(1, after.count { it.type == EventType.SCREEN_INTERACTIVE })
    }

    @Test fun clockChangeIsDetectedAndWidensWindow() = runBlocking {
        engine.sync()
        // Duvar saati 2 saat ileri alındı, monotonik saat yalnızca 1 dk ilerledi
        clock.elapsed += 60_000
        clock.now += 60_000 + 2 * 3_600_000L
        engine.sync()
        val tc = repo.eventsBetween(0, Long.MAX_VALUE).filter { it.type == EventType.TIME_CHANGED }
        assertEquals(1, tc.size)
        assertTrue(tc[0].detail!!.contains("+2 saat"))
        assertTrue(usage.queries.last().duration > 24 * 3_600_000L)
    }

    @Test fun rebootDetectedFromBootCountWhenNoStartupEvent() = runBlocking {
        engine.sync()
        device.boot = 6
        clock.now += 3_600_000L
        clock.elapsed = 120_000L
        engine.sync()
        val boots = repo.eventsBetween(0, Long.MAX_VALUE).filter { it.type == EventType.BOOT_DETECTED }
        assertEquals(1, boots.size)
        assertEquals(clock.now - 120_000L, boots[0].timestamp)
    }

    @Test fun rebootNotDuplicatedWhenSystemStartupExists() = runBlocking {
        engine.sync()
        device.boot = 6
        clock.now += 3_600_000L
        clock.elapsed = 120_000L
        usage.events += RawUsageEvent(clock.now - 110_000L, C.DEVICE_STARTUP, "android", null)
        engine.sync()
        val evs = repo.eventsBetween(0, Long.MAX_VALUE)
        assertEquals(0, evs.count { it.type == EventType.BOOT_DETECTED })
        assertEquals(1, evs.count { it.type == EventType.DEVICE_STARTUP })
    }

    @Test fun interruptionRecordedWhenAppDidNotRunDuringSession() = runBlocking {
        engine.sync()
        repo.createSession(SessionMode.NIGHT, clock.now, null, false, false, clock.now)
        clock.advance(5 * 3_600_000L)
        engine.sync()
        assertEquals(1, repo.eventsBetween(0, Long.MAX_VALUE).count { it.type == EventType.MONITORING_INTERRUPTED })
    }

    @Test fun coverageIsContinuousForIncrementalSyncs() = runBlocking {
        usage.events += raw(-3_600_000L, C.SCREEN_INTERACTIVE)
        engine.sync()
        clock.advance(3_600_000L)
        engine.sync()
        val cov = repo.coverage(TimeRange(base - 3_600_000L, clock.now))
        // İlk senkronda kapsam ilk olaydan başlar (sistem saklama süresi bilinmez)
        assertEquals(base - 3_600_000L, cov.minOf { it.start })
        assertEquals(clock.now, cov.maxOf { it.end })
    }

    @Test fun deleteAllRemovesEverything() = runBlocking {
        usage.events += raw(-1000, C.SCREEN_INTERACTIVE)
        engine.sync()
        repo.createSession(SessionMode.NIGHT, base, base + 1, false, false, base)
        engine.deleteAll()
        assertEquals(0, repo.eventCount())
        assertTrue(repo.coverage(TimeRange(0, Long.MAX_VALUE / 2)).isEmpty())
        assertEquals(null, repo.activeSession())
        // Silinen geçmiş sonraki senkronda geri gelmez (imleç korunur)
        clock.advance(60_000)
        engine.sync()
        assertEquals(0, repo.eventsBetween(0, Long.MAX_VALUE).count { it.type == EventType.SCREEN_INTERACTIVE })
    }

    @Test fun sessionIdsAssignedToEventsInsideActiveSession() = runBlocking {
        val s = repo.createSession(SessionMode.NIGHT, base - 10 * 60_000L, null, false, false, base)
        usage.events += raw(-60_000, C.SCREEN_INTERACTIVE)
        engine.sync()
        val ev = repo.eventsBetween(0, Long.MAX_VALUE).first { it.type == EventType.SCREEN_INTERACTIVE }
        assertEquals(s.id, ev.sessionId)
    }

    @Test fun retentionDeletesOldRecords() = runBlocking {
        repo.record(EventType.MONITORING_STARTED, base - 40 * 86_400_000L)
        repo.record(EventType.MONITORING_STARTED, base - 1000)
        repo.applyRetention(base, 30)
        assertEquals(1, repo.eventCount())
    }
}
