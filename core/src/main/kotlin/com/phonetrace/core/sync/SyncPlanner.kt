package com.phonetrace.core.sync

import com.phonetrace.core.model.TimeRange

/**
 * Artımlı UsageEvents sorgu penceresini planlar.
 *
 * - Normal durumda son imleçten [overlapMs] geriye giderek gecikmeli kaydedilen olayları yakalar.
 * - Saat geriye alındıysa (imleç gelecekte) veya saat değişikliği bildirildiyse geniş pencere kullanır.
 * - Kapsam (coverage) yalnızca kesintisiz devam eden sorgularda pencerenin başından itibaren
 *   doğrulanmış sayılır; ilk/uzun aradan sonraki sorgularda sistemin geçmişi ne kadar sakladığı
 *   bilinmediği için kapsam, dönen ilk olaydan başlatılır.
 */
object SyncPlanner {
    const val OVERLAP_MS = 10 * 60_000L
    const val INITIAL_BACKFILL_MS = 24 * 3_600_000L
    const val CLOCK_RESYNC_MS = 26 * 3_600_000L
    const val CONTINUITY_LIMIT_MS = 48 * 3_600_000L
    private const val FUTURE_TOLERANCE_MS = 60_000L

    enum class Reason { INITIAL, INCREMENTAL, CLOCK_ANOMALY, LONG_GAP }

    data class Plan(val window: TimeRange, val reason: Reason) {
        /** Kapsam pencerenin başından itibaren doğrulanabilir mi? */
        val continuous: Boolean get() = reason == Reason.INCREMENTAL
    }

    fun plan(now: Long, cursor: Long?, clockChangedSinceLastSync: Boolean = false): Plan {
        if (cursor == null) return Plan(TimeRange(now - INITIAL_BACKFILL_MS, now), Reason.INITIAL)
        if (clockChangedSinceLastSync || cursor > now + FUTURE_TOLERANCE_MS) {
            val start = minOf(now, cursor) - CLOCK_RESYNC_MS
            return Plan(TimeRange(start, now), Reason.CLOCK_ANOMALY)
        }
        val start = cursor - OVERLAP_MS
        val reason = if (now - cursor > CONTINUITY_LIMIT_MS) Reason.LONG_GAP else Reason.INCREMENTAL
        return Plan(TimeRange(minOf(start, now), now), reason)
    }

    /** Sorgu sonucu doğrulanmış kapsam aralığı; doğrulanamıyorsa null. */
    fun coverageFor(plan: Plan, firstEventTs: Long?): TimeRange? = when {
        plan.continuous -> plan.window
        firstEventTs != null && firstEventTs <= plan.window.end -> TimeRange(maxOf(firstEventTs, plan.window.start), plan.window.end)
        else -> null
    }

    /** Ad-hoc geçmiş aralık sorgusu için kapsam: ilk olaydan bitişe. */
    fun coverageForHistoricalQuery(window: TimeRange, firstEventTs: Long?): TimeRange? =
        firstEventTs?.takeIf { it <= window.end }?.let { TimeRange(maxOf(it, window.start), window.end) }

    /**
     * Saat değişikliği tahmini: son senkronda kaydedilen duvar saati ve monotonik saat
     * çiftine göre beklenen zamandan sapma (ms). Yeniden başlatma olduysa hesaplanamaz.
     */
    fun clockDelta(lastWall: Long, lastElapsed: Long, nowWall: Long, nowElapsed: Long): Long? {
        if (nowElapsed < lastElapsed) return null
        return nowWall - (lastWall + (nowElapsed - lastElapsed))
    }
}
