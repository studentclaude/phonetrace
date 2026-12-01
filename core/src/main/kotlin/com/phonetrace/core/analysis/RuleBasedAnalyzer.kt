package com.phonetrace.core.analysis

import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.model.EVENT_ORDER
import com.phonetrace.core.model.EventType
import com.phonetrace.core.model.EventType.*
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.model.gapsWithin
import com.phonetrace.core.model.merged
import com.phonetrace.core.stats.ActivityStats
import com.phonetrace.core.text.TurkishText
import java.time.LocalDate
import java.time.ZoneId

/**
 * Deterministik, kural tabanlı ve tamamen çevrimdışı analiz motoru.
 *
 * Olaylar zaman yakınlığına göre kümelere ayrılır ve her küme olayların sırasına göre
 * sınıflandırılır. Tek başına ekran açılması veya bir uygulamanın ön plana gelmesi manuel
 * kullanım kanıtı sayılmaz. Güven yüzdesi üretilmez.
 */
class RuleBasedAnalyzer(
    private val clusterGapMs: Long = 90_000L,
    private val passiveScreenMs: Long = 20 * 60_000L,
    private val quietGapMs: Long = 60 * 60_000L,
    private val minCoverageGapMs: Long = 5 * 60_000L,
) : ActivityAnalyzer {

    override val engineName: String = "Kural tabanlı çevrimdışı analiz v1"

    private class State {
        var screenOn: Boolean? = null
        var unlocked: Boolean? = null
        var fgPkg: String? = null
        var sawShutdown = false
    }

    private class Cluster(val screenOnAtStart: Boolean?, val unlockedAtStart: Boolean?) {
        val events = ArrayList<ActivityEvent>()
        val transitions = ArrayList<ActivityEvent>()
        val transitionsAfterHidden = ArrayList<ActivityEvent>()
        var hiddenSeen = false
        var startupWithoutShutdown = false
        val start: Long get() = events.first().timestamp
        val end: Long get() = events.last().timestamp
        fun has(t: EventType) = events.any { it.type == t }
    }

    private sealed interface Segment {
        val time: Long
    }

    private class ClusterSeg(val c: Cluster) : Segment { override val time get() = c.start }
    private class GapSeg(val range: TimeRange, val screenOn: Boolean?) : Segment { override val time get() = range.start }
    private class CoverageSeg(val range: TimeRange, val whole: Boolean) : Segment { override val time get() = range.start }

    private class Fmt(val zone: ZoneId, val multiDay: Boolean) {
        private var lastDay: LocalDate? = null
        var screenMentioned = false

        private fun dayPrefix(ts: Long): String {
            if (!multiDay) return ""
            val d = TurkishText.dateOf(ts, zone)
            if (d == lastDay) return ""
            lastDay = d
            return TurkishText.date(d) + " "
        }

        fun at(ts: Long) = dayPrefix(ts) + TurkishText.atTime(ts, zone)

        fun span(r: TimeRange): String {
            val a = dayPrefix(r.start) + TurkishText.hhmm(r.start, zone)
            val bPrefix = dayPrefix(r.end)
            val b = bPrefix + TurkishText.hhmm(r.end, zone)
            return (if (bPrefix.isEmpty()) "$a–$b" else "$a – $b") + " arasında"
        }

        fun screen(): String = if (!screenMentioned) { screenMentioned = true; "telefonun ekranı" } else "ekran"
    }

    private val ignoredForClusters = setOf(APP_BACKGROUND, BATTERY_STATUS)

    override fun analyze(input: AnalysisInput): Report {
        val range = input.range
        val ctx = input.context
        val all = input.events.sortedWith(EVENT_ORDER)
        val pre = all.filter { it.timestamp < range.start }
        val inRange = all.filter { it.timestamp in range }
        val coverage = input.coverage.merged().mapNotNull { r ->
            if (!r.overlaps(range)) null else TimeRange(maxOf(r.start, range.start), minOf(r.end, range.end))
        }
        val coverageGaps = coverage.gapsWithin(range).filter { it.duration >= minCoverageGapMs }

        // 1) Başlangıç durumu
        val st = State()
        pre.forEach { apply(st, it, null, ctx) }
        if (st.screenOn == null) {
            when (inRange.firstOrNull { it.type == SCREEN_INTERACTIVE || it.type == SCREEN_NON_INTERACTIVE }?.type) {
                SCREEN_NON_INTERACTIVE -> st.screenOn = true
                SCREEN_INTERACTIVE -> st.screenOn = false
                else -> Unit
            }
        }

        // 2) Kümeler ve aralar
        val segments = ArrayList<Segment>()
        var current: Cluster? = null
        var lastEnd = range.start
        for (e in inRange) {
            if (e.type !in ignoredForClusters) {
                if (current == null || e.timestamp - current.end > clusterGapMs) {
                    if (e.timestamp > lastEnd) segments += GapSeg(TimeRange(lastEnd, e.timestamp), st.screenOn)
                    current = Cluster(st.screenOn, st.unlocked).also { segments += ClusterSeg(it) }
                }
                current.events += e
                lastEnd = e.timestamp
            }
            apply(st, e, current?.takeIf { e.type !in ignoredForClusters }, ctx)
        }
        if (range.end > lastEnd) segments += GapSeg(TimeRange(lastEnd, range.end), st.screenOn)
        coverageGaps.forEach { segments += CoverageSeg(it, whole = coverage.isEmpty()) }

        // 3) Metin ve bulgular
        val multiDay = TurkishText.dateOf(range.start, ctx.zone) != TurkishText.dateOf(range.end, ctx.zone)
        val fmt = Fmt(ctx.zone, multiDay)
        val narrative = ArrayList<String>()
        val findings = ArrayList<Finding>()
        val label: (ActivityEvent) -> String = { e -> e.packageName?.let(ctx.appLabel) ?: "" }

        for (seg in segments.sortedBy { it.time }) {
            when (seg) {
                is ClusterSeg -> {
                    val c = seg.c
                    val (sentence, title) = describe(c, fmt, label) ?: continue
                    val verdict = classify(c)
                    narrative += sentence
                    when (verdict.category) {
                        Category.REVIEW -> narrative += "Bu olay dizisi manuel kullanım ihtimali taşıyor."
                        Category.POSSIBLE_INTERACTION -> narrative += "Bu olay olası bir kullanıcı etkileşimine işaret ediyor ancak kesin değil."
                        else -> Unit
                    }
                    findings += Finding(
                        category = verdict.category,
                        start = c.start,
                        end = c.end,
                        title = title,
                        observations = c.events.map { observation(it, ctx, label) },
                        inference = verdict.inference,
                        reasoning = verdict.reasoning + if (c.has(MOTION_DETECTED)) " Hareket kaydı fiziksel dokunmanın kanıtı değildir." else "",
                        eventIds = c.events.map { it.id },
                    )
                }
                is GapSeg -> {
                    val r = seg.range
                    val fullyCovered = coverage.isNotEmpty() && coverage.gapsWithin(r).isEmpty()
                    if (!fullyCovered) continue
                    if (seg.screenOn == true && r.duration >= passiveScreenMs) {
                        narrative += TurkishText.capitalize(fmt.span(r)) +
                            " ekran açık kaldı ancak yeni bir uygulama geçişi veya kilit olayı kaydedilmedi; bu durum video oynatma gibi pasif kullanımla uyumlu."
                        findings += Finding(
                            category = Category.NORMAL,
                            start = r.start,
                            end = r.end,
                            title = "Ekran uzun süre açık kaldı",
                            observations = listOf(
                                "${TurkishText.hhmm(r.start, ctx.zone)}–${TurkishText.hhmm(r.end, ctx.zone)}: ekran açık (${TurkishText.duration(r.duration)}), yeni uygulama geçişi veya kilit olayı yok",
                            ),
                            inference = "Pasif kullanım (ör. video oynatma) veya uzun ekran zaman aşımı ile uyumlu.",
                            reasoning = "Ekran uzun süre açık kaldı ancak bu sürede yeni bir uygulama geçişi veya kilit olayı kaydedilmedi. Ekranın açık kalması tek başına etkileşim kanıtı değildir.",
                            eventIds = emptyList(),
                        )
                    } else if (seg.screenOn == false && r.duration >= quietGapMs) {
                        narrative += TurkishText.capitalize(fmt.span(r)) + " yeni bir ekran etkinliği kaydedilmedi."
                    }
                }
                is CoverageSeg -> {
                    narrative += if (seg.whole) {
                        "Bu aralık için kayıt kapsamı doğrulanamadı; kayıt bulunmaması telefonun kullanılmadığı anlamına gelmez."
                    } else {
                        TurkishText.capitalize(fmt.span(seg.range)) +
                            " kayıt kapsamı doğrulanamadı; bu aralıkta telefonun kullanılmadığı sonucuna varılamaz."
                    }
                }
            }
        }

        if (inRange.none { it.type !in ignoredForClusters } && coverage.isNotEmpty()) {
            narrative += "Bu aralıkta kayıtlı ekran veya uygulama aktivitesi bulunmuyor."
        }
        if (findings.any { it.category == Category.REVIEW || it.category == Category.POSSIBLE_INTERACTION }) {
            narrative += "İşlemi kimin gerçekleştirdiği belirlenemiyor."
        }

        val coverageNotes = when {
            coverage.isEmpty() -> listOf("Bu aralık için kayıt kapsamı doğrulanamadı. Kayıt bulunmaması telefonun kullanılmadığı anlamına gelmez.")
            else -> coverageGaps.map {
                "${TurkishText.dateTime(it.start, ctx.zone)} – ${TurkishText.dateTime(it.end, ctx.zone)} arasında kayıt kapsamı doğrulanamadı (${TurkishText.duration(it.duration)})."
            }
        }

        val allTransitions = segments.filterIsInstance<ClusterSeg>().flatMap { it.c.transitions }
        val summary = ReportSummary(
            totalEvents = inRange.size,
            screenOnCount = inRange.count { it.type == SCREEN_INTERACTIVE },
            screenOnMillis = ActivityStats.screenOnIntervals(all, range).sumOf { it.duration },
            keyguardShownCount = inRange.count { it.type == KEYGUARD_SHOWN },
            keyguardHiddenCount = inRange.count { it.type == KEYGUARD_HIDDEN },
            appTransitionCount = allTransitions.size,
            distinctApps = allTransitions.mapNotNull { it.packageName }.distinct().size,
            categoryCounts = Category.entries.associateWith { cat -> findings.count { it.category == cat } },
            coveredMillis = coverage.sumOf { it.duration },
            rangeMillis = range.duration,
        )
        return Report(
            range = range,
            engine = engineName,
            summary = summary,
            findings = findings,
            narrative = narrative,
            coverageNotes = coverageNotes,
            disclaimer = DISCLAIMER,
        )
    }

    private fun apply(st: State, e: ActivityEvent, c: Cluster?, ctx: AnalysisContext) {
        when (e.type) {
            SCREEN_INTERACTIVE -> st.screenOn = true
            SCREEN_NON_INTERACTIVE -> { st.screenOn = false; st.fgPkg = null }
            KEYGUARD_SHOWN -> st.unlocked = false
            KEYGUARD_HIDDEN -> { st.unlocked = true; c?.hiddenSeen = true }
            APP_FOREGROUND -> {
                val pkg = e.packageName
                if (pkg != null && pkg !in ctx.systemPackages && pkg != st.fgPkg) {
                    if (c != null) {
                        c.transitions += e
                        if (c.hiddenSeen) c.transitionsAfterHidden += e
                    }
                    st.fgPkg = pkg
                }
            }
            DEVICE_SHUTDOWN -> {
                st.sawShutdown = true; st.screenOn = false; st.unlocked = false; st.fgPkg = null
            }
            DEVICE_STARTUP, BOOT_DETECTED -> {
                if (!st.sawShutdown) c?.startupWithoutShutdown = true
                st.sawShutdown = false; st.unlocked = false; st.fgPkg = null
            }
            else -> Unit
        }
    }

    private data class Verdict(val category: Category, val inference: String, val reasoning: String)

    private fun classify(c: Cluster): Verdict {
        val hidden = c.has(KEYGUARD_HIDDEN)
        val screenOn = c.has(SCREEN_INTERACTIVE)
        val power = c.has(POWER_CONNECTED) || c.has(POWER_DISCONNECTED)
        return when {
            c.has(MONITORING_STARTED) || c.has(MONITORING_STOPPED) -> Verdict(
                Category.NORMAL,
                "İzleme oturumunun başlatılması veya durdurulmasıyla ilgili etkileşim.",
                "Bu kümede izleme oturumu kullanıcı tarafından başlatıldı veya durduruldu. Aynı anda kaydedilen olaylar oturum yönetimine ait olabilir.",
            )
            hidden && c.transitionsAfterHidden.isNotEmpty() -> Verdict(
                Category.REVIEW,
                "Manuel kullanım ihtimali var; işlemi kimin gerçekleştirdiği belirlenemez.",
                "Kilit ekranının gizlenmesinin ardından uygulama ön plana geldi. Bu sıra, cihazın kilidinin açılıp bir uygulamanın kullanıldığı durumlarla uyumludur. Ancak yüz tanıma, Smart Lock gibi otomatik kilit açma yöntemleri veya uygulamanın kendiliğinden açılması da benzer kayıt üretebilir.",
            )
            hidden -> Verdict(
                Category.POSSIBLE_INTERACTION,
                "Kilit ekranı gizlendi; kilit açma manuel olabilir ancak kesin değil.",
                "Kilit ekranı gizlendi ancak ardından uygulama geçişi kaydedilmedi. Kilit açma manuel olabileceği gibi yüz tanıma veya güvenilir cihaz (Smart Lock) gibi otomatik yöntemlerle de gerçekleşebilir.",
            )
            c.transitions.size >= 2 -> Verdict(
                Category.POSSIBLE_INTERACTION,
                "Ardışık uygulama geçişleri kullanıcı etkileşimiyle uyumlu ancak kesin değil.",
                "Kısa süre içinde birden fazla uygulama ön plana geldi. Ardışık geçişler kullanıcı etkileşimiyle uyumludur ancak tek başına kanıt değildir.",
            )
            c.transitions.size == 1 && c.unlockedAtStart == true && c.screenOnAtStart == true -> Verdict(
                Category.POSSIBLE_INTERACTION,
                "Kilit açıkken uygulama değişti; kullanıcı eylemi olabilir.",
                "Cihazın kilidi açık ve ekran açıkken bir uygulama ön plana geldi. Bu bir kullanıcı eylemi olabileceği gibi uygulamanın kendi davranışı da olabilir.",
            )
            c.transitions.size == 1 -> Verdict(
                Category.UNCERTAIN,
                "Uygulamanın kim tarafından açıldığı belirlenemiyor.",
                "Uygulama, kilit ekranından çıkış kaydedilmeden ön plana geldi. Alarm, gelen arama veya tam ekran bildirimler uygulamaları kendiliğinden ön plana getirebilir.",
            )
            screenOn && power -> Verdict(
                Category.NORMAL,
                "Ekranın açılması şarj olayıyla açıklanabilir.",
                "Ekran, şarj bağlantısındaki değişiklikle aynı zaman diliminde açıldı. Şarj bağlanması veya çıkarılması ekranı kendiliğinden açabilir.",
            )
            screenOn -> Verdict(
                Category.UNCERTAIN,
                "Ekranın neden açıldığı belirlenemiyor.",
                "Ekran açıldı ancak kilit ekranından çıkış veya uygulama geçişi kaydedilmedi. Bildirimler, gelen aramalar veya kaldırınca uyandırma gibi özellikler ekranı kendiliğinden açabilir. Tek başına ekran açılması manuel kullanım kanıtı değildir.",
            )
            c.has(TIME_CHANGED) || c.has(TIMEZONE_CHANGED) -> Verdict(
                Category.UNCERTAIN,
                "Saat değişikliğinin nedeni belirlenemiyor.",
                "Sistem saati veya saat dilimi değişti. Bu otomatik ağ saati eşitlemesi, seyahat veya manuel ayar değişikliği olabilir. Değişiklik anına yakın zaman damgaları tutarsız olabilir.",
            )
            c.startupWithoutShutdown -> Verdict(
                Category.UNCERTAIN,
                "Kapanmanın nedeni belirlenemiyor.",
                "Cihazın açılış kaydından önce kapanma kaydı bulunmuyor. Pil bitmesi, sistem çökmesi veya eksik kayıt olabilir.",
            )
            c.has(PERMISSION_REVOKED) || c.has(MONITORING_INTERRUPTED) -> Verdict(
                Category.UNCERTAIN,
                "Bu noktadan sonra kayıt kapsamı eksik olabilir.",
                "İzleme kapsamı bu noktada daraldı. Sonraki aralıkta olaylar kaydedilmemiş olabilir; kayıt yokluğu kullanım olmadığı anlamına gelmez.",
            )
            else -> Verdict(
                Category.NORMAL,
                "Olağan sistem davranışı.",
                "Ekranın kapanması, kilit ekranının gösterilmesi, şarj ve açılış/kapanış gibi olaylar olağan sistem davranışıdır." +
                    if (c.has(MOTION_DETECTED)) " Hareket algılanması tek başına telefonun kullanıldığını göstermez." else "",
            )
        }
    }

    private fun describe(c: Cluster, fmt: Fmt, label: (ActivityEvent) -> String): Pair<String, String>? {
        val parts = ArrayList<String>()
        fun apps(list: List<ActivityEvent>) = list.map(label).filter { it.isNotEmpty() }.distinct().joinToString(", ")

        if (c.has(MONITORING_STARTED)) parts += "izleme başlatıldı"
        if (c.has(DEVICE_STARTUP) || c.has(BOOT_DETECTED)) {
            parts += if (c.startupWithoutShutdown) "telefon açıldı (öncesinde kapanma kaydı yok)" else "telefon yeniden başlatıldı"
        }
        if (c.has(POWER_CONNECTED)) parts += "şarj bağlandı"
        if (c.has(POWER_DISCONNECTED)) parts += "şarj çıkarıldı"

        val hidden = c.has(KEYGUARD_HIDDEN)
        val screenOn = c.has(SCREEN_INTERACTIVE)
        if (hidden) {
            val before = c.transitions - c.transitionsAfterHidden.toSet()
            if (before.isNotEmpty()) parts += "${apps(before)} ön plana geldi"
            parts += if (c.transitionsAfterHidden.isNotEmpty()) {
                "kilit ekranı gizlendi ve ardından ${apps(c.transitionsAfterHidden)} ön plana geldi"
            } else {
                "kilit ekranı gizlendi"
            }
        } else if (screenOn) {
            val again = fmt.screenMentioned
            val base = "${fmt.screen()} ${if (again) "yeniden " else ""}açıldı"
            parts += if (c.transitions.isNotEmpty()) {
                "$base ve ${apps(c.transitions)} ön plana geldi; kilit ekranından çıkış kaydedilmedi"
            } else {
                "$base ancak kilit ekranından çıkış kaydedilmedi"
            }
        } else if (c.transitions.isNotEmpty()) {
            parts += "${apps(c.transitions)} ön plana geldi"
        }
        if (!screenOn && c.has(SCREEN_NON_INTERACTIVE)) parts += "${fmt.screen()} kapandı"
        if (parts.isEmpty() && c.has(KEYGUARD_SHOWN)) parts += "kilit ekranı gösterildi"
        if (c.has(MOTION_DETECTED)) parts += "hareket algılandı"
        c.events.firstOrNull { it.type == TIME_CHANGED }?.let { parts += "sistem saati değiştirildi" + (it.detail?.let { d -> " ($d)" } ?: "") }
        if (c.has(TIMEZONE_CHANGED)) parts += "saat dilimi değişti"
        if (c.has(PERMISSION_REVOKED)) parts += "kullanım erişimi izni kaldırıldı; sonraki sistem kayıtları alınamadı"
        if (c.has(PERMISSION_GRANTED)) parts += "kullanım erişimi izni yeniden verildi"
        if (c.has(MONITORING_INTERRUPTED)) parts += "izlemede kesinti kaydedildi"
        if (c.has(DEVICE_SHUTDOWN)) parts += "telefon kapatıldı"
        if (c.has(MONITORING_STOPPED)) parts += "izleme durduruldu"
        if (parts.isEmpty()) return null
        val sentence = fmt.at(c.start) + " " + parts.joinToString(", ") + "."
        return sentence to TurkishText.capitalize(parts.first())
    }

    private fun observation(e: ActivityEvent, ctx: AnalysisContext, label: (ActivityEvent) -> String): String {
        val app = label(e).takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""
        val detail = e.detail?.let { " — $it" } ?: ""
        return "${TurkishText.hhmmss(e.timestamp, ctx.zone)} — ${e.type.label}$app$detail"
    }

    companion object {
        const val DISCLAIMER =
            "Bu rapor Android sistem kayıtlarına dayanan kural tabanlı bir değerlendirmedir. " +
                "Olayları kimin gerçekleştirdiğini, fiziksel dokunma olup olmadığını veya yetkisiz erişimi kanıtlayamaz. " +
                "Gözlemler kayıtlarda görülen olgulardır; çıkarımlar olasılık belirtir."
    }
}
