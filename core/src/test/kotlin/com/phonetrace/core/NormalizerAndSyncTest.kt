package com.phonetrace.core

import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.sync.RawUsageEvent
import com.phonetrace.core.sync.SyncPlanner
import com.phonetrace.core.sync.UsageEventCodes as C
import com.phonetrace.core.sync.UsageEventNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizerAndSyncTest {
    private val base = 1_764_540_000_000L

    @Test fun overlappingQueriesProduceSameIds() {
        val a = listOf(
            RawUsageEvent(base, C.SCREEN_INTERACTIVE, "android", null),
            RawUsageEvent(base + 1000, C.KEYGUARD_HIDDEN, "android", null),
        )
        val b = a + RawUsageEvent(base + 5000, C.ACTIVITY_RESUMED, "com.whatsapp", "Main")
        val idsA = UsageEventNormalizer.normalize(a).map { it.id }
        val idsB = UsageEventNormalizer.normalize(b).map { it.id }
        assertTrue(idsB.containsAll(idsA))
        assertEquals(3, (idsA + idsB).toSet().size)
    }

    @Test fun sameTimestampDifferentEventsStayDistinctAndOrdered() {
        val raw = listOf(
            RawUsageEvent(base, C.ACTIVITY_PAUSED, "com.a", "A"),
            RawUsageEvent(base, C.ACTIVITY_RESUMED, "com.b", "B"),
            RawUsageEvent(base, C.ACTIVITY_RESUMED, "com.b", "B"),
        )
        val out = UsageEventNormalizer.normalize(raw)
        assertEquals(3, out.map { it.id }.toSet().size)
        assertEquals(listOf(0, 1, 2), out.map { it.seq })
        assertEquals(EventType.APP_BACKGROUND, out[0].type)
        // Tekrar sorgulandığında aynı kimlikler
        assertEquals(out.map { it.id }, UsageEventNormalizer.normalize(raw).map { it.id })
    }

    @Test fun unknownCodesIgnoredAndScreenEventsHaveNoPackage() {
        val out = UsageEventNormalizer.normalize(
            listOf(RawUsageEvent(base, 12, "com.x", null), RawUsageEvent(base, C.SCREEN_INTERACTIVE, "android", null)),
        )
        assertEquals(1, out.size)
        assertNull(out[0].packageName)
    }

    @Test fun initialSyncIsBackfillWithUnverifiedStart() {
        val p = SyncPlanner.plan(now = base, cursor = null)
        assertEquals(SyncPlanner.Reason.INITIAL, p.reason)
        assertNull(SyncPlanner.coverageFor(p, null))
        assertEquals(TimeRange(base - 1000, base), SyncPlanner.coverageFor(p, base - 1000))
    }

    @Test fun incrementalSyncOverlapsForLateEvents() {
        val p = SyncPlanner.plan(now = base, cursor = base - 3_600_000)
        assertEquals(SyncPlanner.Reason.INCREMENTAL, p.reason)
        assertEquals(base - 3_600_000 - SyncPlanner.OVERLAP_MS, p.window.start)
        assertEquals(p.window, SyncPlanner.coverageFor(p, null))
    }

    @Test fun clockMovedBackwardWidensWindow() {
        val p = SyncPlanner.plan(now = base, cursor = base + 3 * 3_600_000)
        assertEquals(SyncPlanner.Reason.CLOCK_ANOMALY, p.reason)
        assertTrue(p.window.start <= base - SyncPlanner.CLOCK_RESYNC_MS)
        val q = SyncPlanner.plan(now = base, cursor = base - 60_000, clockChangedSinceLastSync = true)
        assertEquals(SyncPlanner.Reason.CLOCK_ANOMALY, q.reason)
    }

    @Test fun longGapCoverageNotAssumed() {
        val p = SyncPlanner.plan(now = base, cursor = base - 5 * 86_400_000L)
        assertEquals(SyncPlanner.Reason.LONG_GAP, p.reason)
        assertNull(SyncPlanner.coverageFor(p, null))
    }

    @Test fun clockDeltaDetectsManualChangeButNotAcrossReboot() {
        assertEquals(7_200_000L, SyncPlanner.clockDelta(base, 1_000, base + 60_000 + 7_200_000, 61_000))
        assertNull(SyncPlanner.clockDelta(base, 50_000, base + 60_000, 10_000))
    }
}
