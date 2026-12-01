package com.phonetrace.core

import com.phonetrace.core.Fx.WHATSAPP
import com.phonetrace.core.Fx.YOUTUBE
import com.phonetrace.core.Fx.ev
import com.phonetrace.core.Fx.range
import com.phonetrace.core.Fx.t
import com.phonetrace.core.export.EventExporter
import com.phonetrace.core.model.EventType.*
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.model.gapsWithin
import com.phonetrace.core.model.merged
import com.phonetrace.core.stats.ActivityStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StatsAndExportTest {
    private val D = "2026-12-01T"

    @Test fun appDurationsAndScreenTime() {
        val evs = listOf(
            ev(SCREEN_INTERACTIVE, "${D}10:00"),
            ev(APP_FOREGROUND, "${D}10:00:10", WHATSAPP),
            ev(APP_BACKGROUND, "${D}10:05:10", WHATSAPP),
            ev(APP_FOREGROUND, "${D}10:05:10", YOUTUBE),
            ev(SCREEN_NON_INTERACTIVE, "${D}10:20:10"),
        )
        val r = range("${D}09:00", "${D}11:00")
        val apps = ActivityStats.appForegroundMillis(evs, r)
        assertEquals(5 * 60_000L, apps[WHATSAPP])
        assertEquals(15 * 60_000L, apps[YOUTUBE])
        assertEquals(t("${D}10:20:10") - t("${D}10:00"), ActivityStats.screenOnIntervals(evs, r).sumOf { it.duration })
    }

    @Test fun dailyStatsSplitAtMidnight() {
        val evs = listOf(
            ev(SCREEN_INTERACTIVE, "${D}23:50"),
            ev(KEYGUARD_HIDDEN, "${D}23:50:02"),
            ev(SCREEN_NON_INTERACTIVE, "2026-12-02T00:10"),
        )
        val days = ActivityStats.daily(evs, Fx.ZONE, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2))
        assertEquals(2, days.size)
        assertEquals(1, days[0].unlockCount)
        assertTrue(days[0].screenOnMillis in 9 * 60_000L..10 * 60_000L)
        assertEquals(10 * 60_000L, days[1].screenOnMillis)
        assertEquals(days[0].screenOnMillis + days[1].screenOnMillis, ActivityStats.aggregate(days)!!.screenOnMillis)
    }

    @Test fun rangeHelpers() {
        val merged = listOf(TimeRange(0, 10), TimeRange(5, 20), TimeRange(30, 40)).merged()
        assertEquals(listOf(TimeRange(0, 20), TimeRange(30, 40)), merged)
        assertEquals(listOf(TimeRange(20, 30), TimeRange(40, 50)), merged.gapsWithin(TimeRange(0, 50)))
    }

    @Test fun csvEscapingAndFormulaInjection() {
        assertEquals("\"a,b\"", EventExporter.csvCell("a,b"))
        assertEquals("\"x\"\"y\"", EventExporter.csvCell("x\"y"))
        assertEquals("'=SUM(A1)", EventExporter.csvCell("=SUM(A1)"))
        val csv = EventExporter.csv(listOf(ev(APP_FOREGROUND, "${D}10:00", WHATSAPP)), Fx.ZONE) { Fx.LABELS[it] ?: it }
        assertTrue(csv.lines()[1].contains("WhatsApp"))
        assertTrue(csv.startsWith("id,zaman"))
    }

    @Test fun jsonEscaping() {
        assertEquals("\"a\\\"b\\\\c\\n\\u0001\"", EventExporter.jsonString("a\"b\\c\n\u0001"))
        val json = EventExporter.json(listOf(ev(SCREEN_INTERACTIVE, "${D}10:00")), Fx.ZONE, { it }, t("${D}12:00"))
        assertTrue(json.contains("\"type\": \"SCREEN_INTERACTIVE\""))
        assertTrue(json.contains("\"packageName\": null"))
        assertEquals("{\n  \"format\": \"phonetrace-events\"", json.substring(0, json.indexOf(",")))
    }
}
