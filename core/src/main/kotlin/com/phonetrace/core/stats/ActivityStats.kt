package com.phonetrace.core.stats

import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.model.EVENT_ORDER
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.TimeRange
import java.time.LocalDate
import java.time.ZoneId

data class DayStats(
    val date: LocalDate,
    val eventCount: Int,
    val screenOnCount: Int,
    val unlockCount: Int,
    val screenOnMillis: Long,
    val appMillis: Map<String, Long>,
)

data class PeriodStats(
    val from: LocalDate,
    val to: LocalDate,
    val eventCount: Int,
    val screenOnCount: Int,
    val unlockCount: Int,
    val screenOnMillis: Long,
    val appMillis: Map<String, Long>,
)

object ActivityStats {

    /** Ekranın açık olduğu aralıklar. Aralık öncesindeki olaylar başlangıç durumu için kullanılır. */
    fun screenOnIntervals(events: List<ActivityEvent>, range: TimeRange): List<TimeRange> {
        val sorted = events.sortedWith(EVENT_ORDER)
        val screenTypes = setOf(EventType.SCREEN_INTERACTIVE, EventType.SCREEN_NON_INTERACTIVE, EventType.DEVICE_SHUTDOWN)
        val before = sorted.lastOrNull { it.timestamp < range.start && it.type in screenTypes }
        val firstIn = sorted.firstOrNull { it.timestamp in range && it.type in screenTypes }
        var onStart: Long? = when {
            before != null -> if (before.type == EventType.SCREEN_INTERACTIVE) range.start else null
            firstIn?.type == EventType.SCREEN_NON_INTERACTIVE -> range.start
            else -> null
        }
        val out = ArrayList<TimeRange>()
        for (e in sorted) {
            if (e.timestamp !in range) continue
            when (e.type) {
                EventType.SCREEN_INTERACTIVE -> if (onStart == null) onStart = e.timestamp
                EventType.SCREEN_NON_INTERACTIVE, EventType.DEVICE_SHUTDOWN ->
                    onStart?.let { out += TimeRange(it, e.timestamp); onStart = null }
                else -> Unit
            }
        }
        onStart?.let { out += TimeRange(it, range.end) }
        return out
    }

    /** Paket başına ön planda geçirilen süre (ms). */
    fun appForegroundMillis(
        events: List<ActivityEvent>,
        range: TimeRange,
        systemPackages: Set<String> = setOf("android", "com.android.systemui"),
    ): Map<String, Long> {
        val out = HashMap<String, Long>()
        var cur: String? = null
        var curStart = 0L
        fun close(at: Long) {
            val p = cur ?: return
            val s = maxOf(curStart, range.start)
            val e = minOf(at, range.end)
            if (e > s && p !in systemPackages) out.merge(p, e - s, Long::plus)
            cur = null
        }
        for (e in events.sortedWith(EVENT_ORDER)) {
            if (e.timestamp > range.end) break
            when (e.type) {
                EventType.APP_FOREGROUND -> if (e.packageName != cur) {
                    close(e.timestamp); cur = e.packageName; curStart = e.timestamp
                }
                EventType.APP_BACKGROUND -> if (e.packageName == cur) close(e.timestamp)
                EventType.SCREEN_NON_INTERACTIVE, EventType.DEVICE_SHUTDOWN -> close(e.timestamp)
                else -> Unit
            }
        }
        close(range.end)
        return out
    }

    fun daily(events: List<ActivityEvent>, zone: ZoneId, from: LocalDate, to: LocalDate): List<DayStats> {
        val sorted = events.sortedWith(EVENT_ORDER)
        val out = ArrayList<DayStats>()
        var d = from
        while (!d.isAfter(to)) {
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
            val r = TimeRange(start, end)
            val inDay = sorted.filter { it.timestamp in r }
            val context = sorted.filter { it.timestamp in (start - 86_400_000L) until start } + inDay
            out += DayStats(
                date = d,
                eventCount = inDay.size,
                screenOnCount = inDay.count { it.type == EventType.SCREEN_INTERACTIVE },
                unlockCount = inDay.count { it.type == EventType.KEYGUARD_HIDDEN },
                screenOnMillis = screenOnIntervals(context, r).sumOf { it.duration },
                appMillis = appForegroundMillis(context, r),
            )
            d = d.plusDays(1)
        }
        return out
    }

    fun aggregate(days: List<DayStats>): PeriodStats? {
        if (days.isEmpty()) return null
        val apps = HashMap<String, Long>()
        days.forEach { day -> day.appMillis.forEach { (k, v) -> apps.merge(k, v, Long::plus) } }
        return PeriodStats(
            from = days.first().date,
            to = days.last().date,
            eventCount = days.sumOf { it.eventCount },
            screenOnCount = days.sumOf { it.screenOnCount },
            unlockCount = days.sumOf { it.unlockCount },
            screenOnMillis = days.sumOf { it.screenOnMillis },
            appMillis = apps,
        )
    }
}
