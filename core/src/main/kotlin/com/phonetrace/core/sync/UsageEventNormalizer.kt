package com.phonetrace.core.sync

import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.model.EventSource
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.Verification
import java.util.UUID

/** android.app.usage.UsageEvents.Event'ten platformdan bağımsız kopya. */
data class RawUsageEvent(
    val timestamp: Long,
    val eventType: Int,
    val packageName: String?,
    val className: String?,
)

/** UsageEvents.Event sabitleri (resmi API değerleri). */
object UsageEventCodes {
    const val ACTIVITY_RESUMED = 1
    const val ACTIVITY_PAUSED = 2
    const val SCREEN_INTERACTIVE = 15
    const val SCREEN_NON_INTERACTIVE = 16
    const val KEYGUARD_SHOWN = 17
    const val KEYGUARD_HIDDEN = 18
    const val DEVICE_SHUTDOWN = 26
    const val DEVICE_STARTUP = 27
}

/**
 * Ham UsageEvents kayıtlarını uygulama olaylarına dönüştürür.
 *
 * Kimlikler deterministiktir: kaynak, tür, zaman, paket, sınıf ve aynı anahtarın o
 * milisaniyedeki tekrar sırası. Böylece çakışan sorgu aralıklarında aynı olay aynı ID'yi
 * alır ve veritabanında yok sayılır; aynı zaman damgasına sahip farklı olaylar ayrı kalır.
 */
object UsageEventNormalizer {

    fun map(code: Int): EventType? = when (code) {
        UsageEventCodes.ACTIVITY_RESUMED -> EventType.APP_FOREGROUND
        UsageEventCodes.ACTIVITY_PAUSED -> EventType.APP_BACKGROUND
        UsageEventCodes.SCREEN_INTERACTIVE -> EventType.SCREEN_INTERACTIVE
        UsageEventCodes.SCREEN_NON_INTERACTIVE -> EventType.SCREEN_NON_INTERACTIVE
        UsageEventCodes.KEYGUARD_SHOWN -> EventType.KEYGUARD_SHOWN
        UsageEventCodes.KEYGUARD_HIDDEN -> EventType.KEYGUARD_HIDDEN
        UsageEventCodes.DEVICE_SHUTDOWN -> EventType.DEVICE_SHUTDOWN
        UsageEventCodes.DEVICE_STARTUP -> EventType.DEVICE_STARTUP
        else -> null
    }

    fun normalize(raw: List<RawUsageEvent>): List<ActivityEvent> {
        val occurrences = HashMap<String, Int>()
        val seqInMs = HashMap<Long, Int>()
        val out = ArrayList<ActivityEvent>(raw.size)
        // Sistem sırasını koru; yalnızca zamana göre kararlı sırala.
        for (e in raw.sortedBy { it.timestamp }) {
            val type = map(e.eventType) ?: continue
            val keyBase = listOf(
                EventSource.SYSTEM_USAGE_EVENTS.name, type.name, e.timestamp,
                e.packageName.orEmpty(), e.className.orEmpty(),
            ).joinToString("|")
            val n = occurrences.merge(keyBase, 1, Int::plus)!! - 1
            val seq = seqInMs.merge(e.timestamp, 1, Int::plus)!! - 1
            out += ActivityEvent(
                id = stableId("$keyBase|$n"),
                timestamp = e.timestamp,
                seq = seq,
                type = type,
                source = EventSource.SYSTEM_USAGE_EVENTS,
                packageName = e.packageName?.takeIf { type == EventType.APP_FOREGROUND || type == EventType.APP_BACKGROUND },
                className = e.className?.takeIf { type == EventType.APP_FOREGROUND || type == EventType.APP_BACKGROUND },
                verification = Verification.SYSTEM_RECORD,
            )
        }
        return out
    }

    fun stableId(key: String): String = UUID.nameUUIDFromBytes(key.toByteArray(Charsets.UTF_8)).toString()
}
