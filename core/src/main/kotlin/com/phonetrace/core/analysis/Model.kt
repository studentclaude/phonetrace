package com.phonetrace.core.analysis

import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.model.TimeRange
import java.time.ZoneId

enum class Category(val label: String, val description: String) {
    NORMAL("Normal sistem aktivitesi", "Olağan sistem davranışıyla açıklanabilen olaylar."),
    UNCERTAIN("Nedeni belirsiz aktivite", "Kayıtlardan nedeni belirlenemeyen olaylar."),
    POSSIBLE_INTERACTION("Olası kullanıcı etkileşimi", "Kullanıcı etkileşimiyle uyumlu ancak kesin olmayan olaylar."),
    REVIEW("İncelenmesi önerilen aktivite", "Manuel kullanım ihtimali taşıyan olay dizileri."),
}

data class AnalysisContext(
    val zone: ZoneId,
    val appLabel: (String) -> String = { it },
    /** Uygulama geçişi sayılmayan sistem paketleri. */
    val systemPackages: Set<String> = DEFAULT_SYSTEM_PACKAGES,
) {
    companion object {
        val DEFAULT_SYSTEM_PACKAGES = setOf("android", "com.android.systemui")
    }
}

/**
 * [events] aralık öncesindeki olayları da içerebilir; bunlar yalnızca başlangıç durumunu
 * (ekran açık mı, kilit açık mı) belirlemek için kullanılır.
 */
data class AnalysisInput(
    val range: TimeRange,
    val events: List<ActivityEvent>,
    val coverage: List<TimeRange>,
    val context: AnalysisContext,
)

data class Finding(
    val category: Category,
    val start: Long,
    val end: Long,
    val title: String,
    /** Gözlemler: kayıtlarda doğrudan görülen olgular. */
    val observations: List<String>,
    /** Çıkarım: gözlemlerden yapılan yorum. */
    val inference: String,
    val reasoning: String,
    val eventIds: List<String>,
)

data class ReportSummary(
    val totalEvents: Int,
    val screenOnCount: Int,
    val screenOnMillis: Long,
    val keyguardShownCount: Int,
    val keyguardHiddenCount: Int,
    val appTransitionCount: Int,
    val distinctApps: Int,
    val categoryCounts: Map<Category, Int>,
    val coveredMillis: Long,
    val rangeMillis: Long,
)

data class Report(
    val range: TimeRange,
    val engine: String,
    val summary: ReportSummary,
    val findings: List<Finding>,
    val narrative: List<String>,
    val coverageNotes: List<String>,
    val disclaimer: String,
) {
    val narrativeText: String get() = narrative.joinToString(" ")
}

/**
 * Analiz motoru arayüzü. İlk sürüm [RuleBasedAnalyzer] ile tamamen çevrimdışıdır; ileride
 * isteğe bağlı yapay zekâ sağlayıcıları bu arayüzü uygulayarak eklenebilir.
 */
interface ActivityAnalyzer {
    val engineName: String
    fun analyze(input: AnalysisInput): Report
}
