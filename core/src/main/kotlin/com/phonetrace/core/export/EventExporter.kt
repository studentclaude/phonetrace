package com.phonetrace.core.export

import com.phonetrace.core.analysis.Report
import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.text.TurkishText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Kullanıcı kontrollü dışa aktarma için CSV, JSON ve düz metin üretimi. */
object EventExporter {
    private val ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    private fun local(ts: Long, zone: ZoneId) = ISO.format(Instant.ofEpochMilli(ts).atZone(zone))

    fun csv(events: List<ActivityEvent>, zone: ZoneId, appLabel: (String) -> String): String {
        val sb = StringBuilder()
        sb.append("id,zaman,zaman_epoch_ms,tur_kodu,tur,kaynak,paket,uygulama,oturum,dogrulama,ayrinti\r\n")
        for (e in events) {
            listOf(
                e.id, local(e.timestamp, zone), e.timestamp.toString(), e.type.name, e.type.label,
                e.source.label, e.packageName.orEmpty(), e.packageName?.let(appLabel).orEmpty(),
                e.sessionId.orEmpty(), e.verification.label, e.detail.orEmpty(),
            ).joinTo(sb, ",") { csvCell(it) }
            sb.append("\r\n")
        }
        return sb.toString()
    }

    fun csvCell(v: String): String {
        // Elektronik tablolarda formül yorumlanmasını önle.
        val safe = if (v.isNotEmpty() && v[0] in "=+-@\t\r") "'$v" else v
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    fun json(events: List<ActivityEvent>, zone: ZoneId, appLabel: (String) -> String, exportedAt: Long): String {
        val sb = StringBuilder()
        sb.append("{\n  \"format\": \"phonetrace-events\",\n  \"version\": 1,\n")
        sb.append("  \"exportedAt\": ").append(jsonString(local(exportedAt, zone))).append(",\n")
        sb.append("  \"timeZone\": ").append(jsonString(zone.id)).append(",\n")
        sb.append("  \"events\": [")
        events.forEachIndexed { i, e ->
            sb.append(if (i == 0) "\n" else ",\n")
            sb.append("    {")
            val fields = listOf(
                "id" to jsonString(e.id),
                "time" to jsonString(local(e.timestamp, zone)),
                "epochMs" to e.timestamp.toString(),
                "seq" to e.seq.toString(),
                "type" to jsonString(e.type.name),
                "typeLabel" to jsonString(e.type.label),
                "source" to jsonString(e.source.name),
                "packageName" to (e.packageName?.let(::jsonString) ?: "null"),
                "appLabel" to (e.packageName?.let { jsonString(appLabel(it)) } ?: "null"),
                "sessionId" to (e.sessionId?.let(::jsonString) ?: "null"),
                "verification" to jsonString(e.verification.name),
                "detail" to (e.detail?.let(::jsonString) ?: "null"),
            )
            fields.joinTo(sb, ", ") { (k, v) -> "\"$k\": $v" }
            sb.append("}")
        }
        sb.append(if (events.isEmpty()) "]\n}\n" else "\n  ]\n}\n")
        return sb.toString()
    }

    fun jsonString(s: String): String {
        val sb = StringBuilder("\"")
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        return sb.append('"').toString()
    }

    /** PDF ve paylaşım için rapor satırları. */
    fun reportLines(report: Report, zone: ZoneId): List<String> {
        val s = report.summary
        val lines = ArrayList<String>()
        lines += "PhoneTrace Aktivite Raporu"
        lines += "Aralık: ${TurkishText.dateTime(report.range.start, zone)} – ${TurkishText.dateTime(report.range.end, zone)}"
        lines += "Analiz: ${report.engine}"
        lines += ""
        lines += "ÖZET"
        lines += "Olay sayısı: ${s.totalEvents}"
        lines += "Ekran açılma: ${s.screenOnCount} (toplam ${TurkishText.duration(s.screenOnMillis)})"
        lines += "Kilit ekranı gösterildi/gizlendi: ${s.keyguardShownCount}/${s.keyguardHiddenCount}"
        lines += "Uygulama geçişi: ${s.appTransitionCount} (${s.distinctApps} farklı uygulama)"
        lines += "Doğrulanmış kayıt kapsamı: ${TurkishText.duration(s.coveredMillis)} / ${TurkishText.duration(s.rangeMillis)}"
        s.categoryCounts.forEach { (c, n) -> lines += "${c.label}: $n" }
        lines += ""
        lines += "ANLATIM"
        lines += report.narrative
        if (report.coverageNotes.isNotEmpty()) {
            lines += ""
            lines += "KAYIT KAPSAMI"
            lines += report.coverageNotes
        }
        lines += ""
        lines += "BULGULAR"
        report.findings.forEach { f ->
            lines += "[${f.category.label}] ${TurkishText.hhmm(f.start, zone)} ${f.title}"
            f.observations.forEach { lines += "  Gözlem: $it" }
            lines += "  Çıkarım: ${f.inference}"
            lines += "  Gerekçe: ${f.reasoning}"
        }
        lines += ""
        lines += report.disclaimer
        return lines
    }
}
