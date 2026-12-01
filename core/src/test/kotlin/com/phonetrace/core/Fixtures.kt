package com.phonetrace.core

import com.phonetrace.core.analysis.AnalysisContext
import com.phonetrace.core.analysis.AnalysisInput
import com.phonetrace.core.analysis.Report
import com.phonetrace.core.analysis.RuleBasedAnalyzer
import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.model.EventSource
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.model.Verification
import java.time.LocalDateTime
import java.time.ZoneId

/** Yalnızca testlerde kullanılan örnek veri üreticisi. Üretim koduna dahil edilmez. */
object Fx {
    val ZONE: ZoneId = ZoneId.of("Europe/Istanbul")
    const val WHATSAPP = "com.whatsapp"
    const val YOUTUBE = "com.google.android.youtube"
    const val CLOCK = "com.google.android.deskclock"
    const val LAUNCHER = "com.google.android.apps.nexuslauncher"
    val LABELS = mapOf(WHATSAPP to "WhatsApp", YOUTUBE to "YouTube", CLOCK to "Saat", LAUNCHER to "Ana ekran")

    private var counter = 0

    fun t(iso: String): Long = LocalDateTime.parse(iso).atZone(ZONE).toInstant().toEpochMilli()

    fun ev(type: EventType, iso: String, pkg: String? = null, detail: String? = null, plusMs: Long = 0): ActivityEvent =
        ActivityEvent(
            id = "fx-${counter++}",
            timestamp = t(iso) + plusMs,
            type = type,
            source = EventSource.SYSTEM_USAGE_EVENTS,
            packageName = pkg,
            verification = Verification.SYSTEM_RECORD,
            detail = detail,
        )

    fun range(from: String, to: String) = TimeRange(t(from), t(to))

    fun analyze(
        from: String,
        to: String,
        events: List<ActivityEvent>,
        coverage: List<TimeRange>? = null,
    ): Report {
        val r = range(from, to)
        return RuleBasedAnalyzer().analyze(
            AnalysisInput(
                range = r,
                events = events,
                coverage = coverage ?: listOf(r),
                context = AnalysisContext(ZONE, appLabel = { LABELS[it] ?: it }),
            ),
        )
    }
}
