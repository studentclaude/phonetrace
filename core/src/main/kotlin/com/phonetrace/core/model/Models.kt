package com.phonetrace.core.model

/** Kaydedilen olay türleri. Etiketler arayüzde ve raporlarda kullanılır. */
enum class EventType(val label: String) {
    SCREEN_INTERACTIVE("Ekran açıldı"),
    SCREEN_NON_INTERACTIVE("Ekran kapandı"),
    KEYGUARD_SHOWN("Kilit ekranı gösterildi"),
    KEYGUARD_HIDDEN("Kilit ekranı gizlendi"),
    APP_FOREGROUND("Uygulama ön plana geldi"),
    APP_BACKGROUND("Uygulama ön plandan ayrıldı"),
    DEVICE_STARTUP("Cihaz başlatıldı"),
    DEVICE_SHUTDOWN("Cihaz kapatıldı"),
    BOOT_DETECTED("Yeniden başlatma algılandı"),
    POWER_CONNECTED("Şarj bağlandı"),
    POWER_DISCONNECTED("Şarj çıkarıldı"),
    BATTERY_STATUS("Pil durumu"),
    MONITORING_STARTED("İzleme başladı"),
    MONITORING_STOPPED("İzleme durdu"),
    MONITORING_INTERRUPTED("İzleme kesintisi"),
    PERMISSION_REVOKED("İzin kaldırıldı"),
    PERMISSION_GRANTED("İzin verildi"),
    TIME_CHANGED("Sistem saati değişti"),
    TIMEZONE_CHANGED("Saat dilimi değişti"),
    MOTION_DETECTED("Hareket algılandı"),
}

enum class EventSource(val label: String) {
    SYSTEM_USAGE_EVENTS("Android kullanım geçmişi (UsageEvents)"),
    SYSTEM_BROADCAST("Android sistem yayını"),
    APP("PhoneTrace"),
    SENSOR("İvmeölçer"),
}

enum class Verification(val label: String) {
    /** Android sisteminin kendi kaydından alındı. */
    SYSTEM_RECORD("Sistem kaydı"),
    /** Uygulama çalışırken canlı olarak gözlendi. */
    LIVE_OBSERVED("Canlı gözlem"),
    /** Diğer verilerden türetildi (ör. açılış sayacı farkı). */
    DERIVED("Türetilmiş"),
}

/**
 * Tek bir aktivite olayı. [timestamp] UTC epoch milisaniyedir; [seq] aynı milisaniyedeki
 * olayların kaynakta gözlenen sırasını korur.
 */
data class ActivityEvent(
    val id: String,
    val timestamp: Long,
    val seq: Int = 0,
    val type: EventType,
    val source: EventSource,
    val packageName: String? = null,
    val className: String? = null,
    val sessionId: String? = null,
    val verification: Verification,
    val detail: String? = null,
)

val EVENT_ORDER: Comparator<ActivityEvent> = compareBy<ActivityEvent>({ it.timestamp }, { it.seq })

data class TimeRange(val start: Long, val end: Long) {
    init { require(end >= start) { "end < start" } }
    val duration: Long get() = end - start
    operator fun contains(t: Long): Boolean = t in start..end
    fun overlaps(o: TimeRange): Boolean = start < o.end && o.start < end
}

/** Kesişen aralıkları birleştirir. */
fun List<TimeRange>.merged(): List<TimeRange> {
    if (isEmpty()) return emptyList()
    val sorted = sortedBy { it.start }
    val out = ArrayList<TimeRange>()
    var cur = sorted.first()
    for (r in sorted.drop(1)) {
        cur = if (r.start <= cur.end) TimeRange(cur.start, maxOf(cur.end, r.end)) else { out += cur; r }
    }
    out += cur
    return out
}

/** [range] içinde bu listenin kapsamadığı alt aralıklar. */
fun List<TimeRange>.gapsWithin(range: TimeRange): List<TimeRange> {
    val gaps = ArrayList<TimeRange>()
    var cursor = range.start
    for (r in merged()) {
        if (r.end <= range.start || r.start >= range.end) continue
        if (r.start > cursor) gaps += TimeRange(cursor, r.start)
        cursor = maxOf(cursor, r.end)
    }
    if (cursor < range.end) gaps += TimeRange(cursor, range.end)
    return gaps
}

enum class SessionMode(val label: String) { NIGHT("Gece modu"), RANGE("Zaman aralığı analizi") }

enum class SessionStatus(val label: String) {
    ACTIVE("Devam ediyor"),
    COMPLETED("Tamamlandı"),
    INTERRUPTED("Kesintiye uğradı"),
}
