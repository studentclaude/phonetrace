package com.phonetrace.core.text

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Türkçe saat/süre biçimlendirme ve ünlü uyumuna göre ek seçimi. */
object TurkishText {
    val TR: Locale = Locale.forLanguageTag("tr-TR")
    private val MONTHS = listOf(
        "Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran",
        "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık",
    )
    private val ONES = listOf("sıfır", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz")
    private val TENS = listOf("", "on", "yirmi", "otuz", "kırk", "elli")
    private const val FRONT = "eiöü"
    private const val BACK = "aıou"
    private const val HARD = "çfhkpsşt"

    /** 0..59 arası sayının okunuşundaki son kelime. */
    fun lastSpokenWord(n: Int): String {
        require(n in 0..59)
        if (n == 0) return ONES[0]
        val ones = n % 10
        return if (ones != 0) ONES[ones] else TENS[n / 10]
    }

    private fun lastVowelFront(word: String): Boolean {
        val v = word.lowercase(TR).lastOrNull { it in FRONT || it in BACK } ?: 'e'
        return v in FRONT
    }

    private fun endsHard(word: String): Boolean = word.lowercase(TR).lastOrNull()?.let { it in HARD } ?: false

    /** Bulunma eki: -de/-da/-te/-ta */
    fun locative(word: String): String = (if (endsHard(word)) "t" else "d") + (if (lastVowelFront(word)) "e" else "a")

    /** Ayrılma eki: -den/-dan/-ten/-tan */
    fun ablative(word: String): String = locative(word) + "n"

    fun hhmm(epochMs: Long, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(epochMs).atZone(zone)
        return "%02d.%02d".format(t.hour, t.minute)
    }

    fun hhmmss(epochMs: Long, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(epochMs).atZone(zone)
        return "%02d.%02d.%02d".format(t.hour, t.minute, t.second)
    }

    private fun spokenTail(epochMs: Long, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(epochMs).atZone(zone)
        return lastSpokenWord(if (t.minute == 0) t.hour else t.minute)
    }

    /** "03.42'de", "02.14'te", "01.30'da" */
    fun atTime(epochMs: Long, zone: ZoneId): String = hhmm(epochMs, zone) + "'" + locative(spokenTail(epochMs, zone))

    fun date(day: LocalDate): String = "${day.dayOfMonth} ${MONTHS[day.monthValue - 1]}"

    fun dateOf(epochMs: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    fun dateTime(epochMs: Long, zone: ZoneId): String = date(dateOf(epochMs, zone)) + " " + hhmm(epochMs, zone)

    /** "1 saat 25 dakika", "40 saniye" */
    fun duration(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return when {
            h > 0 && m > 0 -> "$h saat $m dakika"
            h > 0 -> "$h saat"
            m > 0 -> "$m dakika"
            else -> "$s saniye"
        }
    }

    fun capitalize(s: String): String = s.replaceFirstChar { it.titlecase(TR) }
}
