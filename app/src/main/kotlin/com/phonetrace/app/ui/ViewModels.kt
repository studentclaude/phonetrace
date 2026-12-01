package com.phonetrace.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phonetrace.app.AppContainer
import com.phonetrace.app.PhoneTraceApp
import com.phonetrace.app.data.SessionEntity
import com.phonetrace.app.data.ThemeMode
import com.phonetrace.app.data.UserSettings
import com.phonetrace.app.export.FileExporter
import com.phonetrace.app.live.LiveMonitorService
import com.phonetrace.core.analysis.Report
import com.phonetrace.core.export.EventExporter
import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.model.merged
import com.phonetrace.core.stats.ActivityStats
import com.phonetrace.core.stats.DayStats
import com.phonetrace.core.stats.PeriodStats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

val Application.container: AppContainer get() = (this as PhoneTraceApp).container

fun dayRange(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): TimeRange =
    TimeRange(date.atStartOfDay(zone).toInstant().toEpochMilli(), date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1)

/** Kullanıcının tanımladığı (yoksa 22.00–08.00) son gece aralığı. */
fun lastNightRange(s: UserSettings, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): TimeRange {
    val startMin = if (s.nightWindowEnabled) s.nightStartMinute else 22 * 60
    val endMin = if (s.nightWindowEnabled) s.nightEndMinute else 8 * 60
    val today = LocalDate.now(zone)
    var end = today.atStartOfDay(zone).plusMinutes(endMin.toLong()).toInstant().toEpochMilli()
    if (end > now) end -= 86_400_000L
    var start = today.atStartOfDay(zone).plusMinutes(startMin.toLong()).toInstant().toEpochMilli()
    while (start >= end) start -= 86_400_000L
    while (end - start > 86_400_000L) start += 86_400_000L
    return TimeRange(start, minOf(end, now))
}

abstract class BaseViewModel(app: Application) : AndroidViewModel(app) {
    protected val c: AppContainer get() = getApplication<Application>().container
    protected val ctx: Context get() = getApplication()
    val message = MutableStateFlow<String?>(null)
    fun clearMessage() { message.value = null }
}

// ---------------- Ana sayfa ----------------
data class HomeUi(
    val permission: Boolean = true,
    val coverageTodayMs: Long = 0,
    val elapsedTodayMs: Long = 0,
    val syncing: Boolean = false,
)

class HomeViewModel(app: Application) : BaseViewModel(app) {
    private val todayStart = dayRange(LocalDate.now()).start
    val ui = MutableStateFlow(HomeUi())
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings(onboardingDone = true))
    val active = c.repository.observeActiveSession().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val latest = c.repository.observeLatest().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val todayCount = c.repository.observeCountSince(todayStart).stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val warnings = c.repository.observeWarningsSince(System.currentTimeMillis() - 86_400_000L)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val liveRunning = LiveMonitorService.running

    fun refresh() = viewModelScope.launch {
        ui.value = ui.value.copy(syncing = true)
        runCatching { c.syncEngine.sync() }
        val now = System.currentTimeMillis()
        val r = TimeRange(todayStart, now)
        val covered = c.repository.coverage(r)
            .mapNotNull { if (it.overlaps(r)) TimeRange(maxOf(it.start, r.start), minOf(it.end, r.end)) else null }
            .merged().sumOf { it.duration }
        ui.value = HomeUi(c.usageSource.isGranted(), covered, now - todayStart, false)
    }

    fun startNight(live: Boolean, onStarted: () -> Unit) = viewModelScope.launch {
        c.sessions.startNight(live); onStarted()
    }

    fun label(pkg: String) = c.appLabel(pkg)
}

// ---------------- Gece modu ----------------
class NightViewModel(app: Application) : BaseViewModel(app) {
    val active = c.repository.observeActiveSession().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())
    val liveRunning = LiveMonitorService.running
    val busy = MutableStateFlow(false)

    @OptIn(ExperimentalCoroutinesApi::class)
    val sessionEventCount: StateFlow<Int> = active.flatMapLatest { s ->
        c.repository.observeCountSince(s?.startTime ?: Long.MAX_VALUE)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun start(live: Boolean) = viewModelScope.launch {
        busy.value = true
        runCatching { c.sessions.startNight(live) }.onFailure { message.value = "Oturum başlatılamadı: ${it.message}" }
        busy.value = false
    }

    fun restartLive() = viewModelScope.launch { c.sessions.restartLive() }

    fun stop(onDone: (SessionEntity) -> Unit) = viewModelScope.launch {
        busy.value = true
        val s = runCatching { c.sessions.stopNight() }.getOrNull()
        busy.value = false
        if (s != null) onDone(s)
    }

    fun setMotion(v: Boolean) = viewModelScope.launch { c.settings.setMotion(v) }
}

// ---------------- Zaman çizelgesi ----------------
enum class EventGroup(val label: String, val types: Set<EventType>) {
    SCREEN("Ekran", setOf(EventType.SCREEN_INTERACTIVE, EventType.SCREEN_NON_INTERACTIVE)),
    LOCK("Kilit", setOf(EventType.KEYGUARD_SHOWN, EventType.KEYGUARD_HIDDEN)),
    APP("Uygulama", setOf(EventType.APP_FOREGROUND, EventType.APP_BACKGROUND)),
    SYSTEM(
        "Sistem",
        setOf(
            EventType.DEVICE_STARTUP, EventType.DEVICE_SHUTDOWN, EventType.BOOT_DETECTED, EventType.POWER_CONNECTED,
            EventType.POWER_DISCONNECTED, EventType.BATTERY_STATUS, EventType.TIME_CHANGED, EventType.TIMEZONE_CHANGED,
        ),
    ),
    MONITORING(
        "İzleme",
        setOf(
            EventType.MONITORING_STARTED, EventType.MONITORING_STOPPED, EventType.MONITORING_INTERRUPTED,
            EventType.PERMISSION_GRANTED, EventType.PERMISSION_REVOKED, EventType.MOTION_DETECTED,
        ),
    ),
}

data class TimelineFilter(
    val date: LocalDate = LocalDate.now(),
    val groups: Set<EventGroup> = EventGroup.entries.toSet(),
    val app: String? = null,
    val fromHour: Int = 0,
    val toHour: Int = 24,
)

class TimelineViewModel(app: Application) : BaseViewModel(app) {
    val filter = MutableStateFlow(TimelineFilter())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dayEvents = filter.flatMapLatest { f -> dayRange(f.date).let { c.repository.observeBetween(it.start, it.end) } }

    val apps: StateFlow<List<Pair<String, String>>> = dayEvents.combine(filter) { evs, _ ->
        evs.mapNotNull { it.packageName }.distinct().map { it to c.appLabel(it) }.sortedBy { it.second.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val events: StateFlow<List<ActivityEvent>> = dayEvents.combine(filter) { evs, f ->
        val zone = ZoneId.systemDefault()
        val types = f.groups.flatMap { it.types }.toSet()
        evs.filter { e ->
            val h = java.time.Instant.ofEpochMilli(e.timestamp).atZone(zone).hour
            e.type in types && (f.app == null || e.packageName == f.app) && h >= f.fromHour && h < f.toHour
        }.reversed()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun update(f: TimelineFilter) { filter.value = f }
    fun label(pkg: String) = c.appLabel(pkg)
    fun refresh() = viewModelScope.launch { runCatching { c.syncEngine.sync() } }
}

// ---------------- Olay detayı ----------------
class EventDetailViewModel(app: Application) : BaseViewModel(app) {
    val event = MutableStateFlow<ActivityEvent?>(null)
    val loaded = MutableStateFlow(false)
    fun load(id: String) = viewModelScope.launch { event.value = c.repository.event(id); loaded.value = true }
    fun label(pkg: String) = c.appLabel(pkg)
}

// ---------------- Rapor ----------------
class ReportViewModel(app: Application) : BaseViewModel(app) {
    private val _report = MutableStateFlow<Report?>(null)
    val report = _report.asStateFlow()
    val session = MutableStateFlow<SessionEntity?>(null)
    private var range: TimeRange? = null

    fun load(start: Long, end: Long, sessionId: String?) {
        if (range == TimeRange(start, end) && _report.value != null) return
        range = TimeRange(start, end)
        viewModelScope.launch {
            session.value = sessionId?.let { c.repository.session(it) }
            // Sistem geçmişinde bulunan olayları önce içe aktar (tekrarlar yok sayılır).
            runCatching { c.syncEngine.importRange(TimeRange(start, end)) }
            _report.value = c.buildReport(TimeRange(start, end))
        }
    }

    fun exportPdf(uri: Uri) = viewModelScope.launch {
        val r = _report.value ?: return@launch
        message.value = runCatching { FileExporter.writePdf(ctx, uri, EventExporter.reportLines(r, ZoneId.systemDefault())) }
            .fold({ "PDF kaydedildi." }, { "PDF kaydedilemedi: ${it.message}" })
    }
}

// ---------------- Oturum geçmişi ----------------
data class SessionSummary(val session: SessionEntity, val report: Report)

class SessionsViewModel(app: Application) : BaseViewModel(app) {
    val sessions = c.repository.observeSessions().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val selected = MutableStateFlow<List<String>>(emptyList())
    val comparison = MutableStateFlow<List<SessionSummary>>(emptyList())

    fun toggle(id: String) {
        val cur = selected.value
        selected.value = when {
            id in cur -> cur - id
            cur.size >= 2 -> listOf(cur.last(), id)
            else -> cur + id
        }
        comparison.value = emptyList()
    }

    fun compare() = viewModelScope.launch {
        comparison.value = selected.value.mapNotNull { id ->
            val s = c.repository.session(id) ?: return@mapNotNull null
            SessionSummary(s, c.buildReport(TimeRange(s.startTime, s.endTime ?: System.currentTimeMillis())))
        }
    }

    fun analyzeRange(range: TimeRange, onReady: (SessionEntity) -> Unit) = viewModelScope.launch {
        if (!c.usageSource.isGranted()) {
            message.value = "Kullanım erişimi izni olmadan geçmiş sorgulanamaz."
            return@launch
        }
        onReady(c.sessions.analyzeRange(range))
    }
}

// ---------------- İstatistikler ----------------
data class StatsUi(
    val days: List<DayStats> = emptyList(),
    val week: PeriodStats? = null,
    val weeks: List<PeriodStats> = emptyList(),
    val loading: Boolean = true,
)

class StatsViewModel(app: Application) : BaseViewModel(app) {
    val ui = MutableStateFlow(StatsUi())

    fun load() = viewModelScope.launch {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val from = today.minusDays(27)
        val events = c.repository.eventsBetween(dayRange(from.minusDays(1)).start, System.currentTimeMillis())
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val days = ActivityStats.daily(events, zone, from, today)
            val weeks = days.chunked(7).mapNotNull { ActivityStats.aggregate(it) }
            StatsUi(days.takeLast(7), ActivityStats.aggregate(days.takeLast(7)), weeks, false)
        }
        ui.value = result
    }

    fun label(pkg: String) = c.appLabel(pkg)
}

// ---------------- Ayarlar ----------------
class SettingsViewModel(app: Application) : BaseViewModel(app) {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings(onboardingDone = true))
    val permission = MutableStateFlow(true)
    val eventCount = MutableStateFlow(0)

    fun refresh() = viewModelScope.launch {
        permission.value = c.usageSource.isGranted()
        eventCount.value = c.repository.eventCount()
    }

    fun setDaily(v: Boolean) = viewModelScope.launch {
        if (v) runCatching { c.syncEngine.sync() }
        c.settings.setDailyMode(v)
        c.refreshSchedule()
    }

    fun setTheme(v: ThemeMode) = viewModelScope.launch { c.settings.setTheme(v) }
    fun setRetention(d: Int) = viewModelScope.launch {
        c.settings.setRetention(d)
        c.repository.applyRetention(System.currentTimeMillis(), d)
        refresh()
    }
    fun setBiometric(v: Boolean) = viewModelScope.launch { c.settings.setBiometric(v) }
    fun setMotion(v: Boolean) = viewModelScope.launch { c.settings.setMotion(v) }
    fun setNightWindow(enabled: Boolean, start: Int, end: Int) = viewModelScope.launch { c.settings.setNightWindow(enabled, start, end) }

    fun deleteAll() = viewModelScope.launch {
        if (LiveMonitorService.running.value) LiveMonitorService.stop(ctx)
        c.syncEngine.deleteAll()
        c.refreshSchedule()
        refresh()
        message.value = "Tüm kayıtlar silindi."
    }

    fun exportCsv(uri: Uri) = export(uri, "CSV") { evs -> EventExporter.csv(evs, ZoneId.systemDefault(), c::appLabel) }
    fun exportJson(uri: Uri) = export(uri, "JSON") { evs -> EventExporter.json(evs, ZoneId.systemDefault(), c::appLabel, System.currentTimeMillis()) }

    private fun export(uri: Uri, name: String, render: (List<ActivityEvent>) -> String) = viewModelScope.launch {
        message.value = runCatching {
            val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { render(c.repository.allEvents()) }
            FileExporter.writeText(ctx, uri, text)
        }.fold({ "$name dosyası kaydedildi." }, { "$name kaydedilemedi: ${it.message}" })
    }

    fun exportLast24hPdf(uri: Uri) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        message.value = runCatching {
            val r = c.buildReport(TimeRange(now - 86_400_000L, now))
            FileExporter.writePdf(ctx, uri, EventExporter.reportLines(r, ZoneId.systemDefault()))
        }.fold({ "PDF raporu kaydedildi." }, { "PDF kaydedilemedi: ${it.message}" })
    }
}

// ---------------- Onboarding ----------------
class OnboardingViewModel(app: Application) : BaseViewModel(app) {
    val permission = MutableStateFlow(false)
    fun refresh() { permission.value = c.usageSource.isGranted() }
    fun finish(daily: Boolean, onDone: () -> Unit) = viewModelScope.launch {
        c.settings.setOnboardingDone()
        c.settings.setDailyMode(daily)
        runCatching { c.syncEngine.sync() }
        c.refreshSchedule()
        onDone()
    }
}
