package com.phonetrace.core

import com.phonetrace.core.Fx.CLOCK
import com.phonetrace.core.Fx.LAUNCHER
import com.phonetrace.core.Fx.WHATSAPP
import com.phonetrace.core.Fx.YOUTUBE
import com.phonetrace.core.Fx.analyze
import com.phonetrace.core.Fx.ev
import com.phonetrace.core.Fx.range
import com.phonetrace.core.analysis.Category
import com.phonetrace.core.model.EventType.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyzerTest {
    private val D = "2026-12-01T"
    private val N = "2026-12-02T"

    @Test fun exampleNightNarrativeMatchesSpecification() {
        val r = analyze(
            "${D}00:30", "${D}03:45",
            listOf(
                ev(SCREEN_NON_INTERACTIVE, "${D}00:48"),
                ev(KEYGUARD_SHOWN, "${D}00:48:01"),
                ev(SCREEN_INTERACTIVE, "${D}02:14"),
                ev(SCREEN_NON_INTERACTIVE, "${D}02:14:20"),
                ev(SCREEN_INTERACTIVE, "${D}03:42"),
                ev(KEYGUARD_HIDDEN, "${D}03:42:05"),
                ev(APP_FOREGROUND, "${D}03:42:08", WHATSAPP),
            ),
        )
        assertEquals(
            "00.48'de telefonun ekranı kapandı. 02.14'te ekran yeniden açıldı ancak kilit ekranından çıkış kaydedilmedi. " +
                "03.42'de kilit ekranı gizlendi ve ardından WhatsApp ön plana geldi. Bu olay dizisi manuel kullanım ihtimali taşıyor. " +
                "İşlemi kimin gerçekleştirdiği belirlenemiyor.",
            r.narrative.filterNot { it.contains("yeni bir ekran etkinliği") }.joinToString(" "),
        )
        assertEquals(listOf(Category.NORMAL, Category.UNCERTAIN, Category.REVIEW), r.findings.map { it.category })
        val review = r.findings.last()
        assertEquals(3, review.eventIds.size)
        assertTrue(review.observations.isNotEmpty())
        assertTrue(review.reasoning.contains("otomatik kilit açma"))
    }

    @Test fun screenOnOffOnlyIsNotTreatedAsManualUse() {
        val r = analyze(
            "${D}01:00", "${D}02:00",
            listOf(ev(SCREEN_INTERACTIVE, "${D}01:10"), ev(SCREEN_NON_INTERACTIVE, "${D}01:10:15")),
        )
        assertEquals(listOf(Category.UNCERTAIN), r.findings.map { it.category })
        assertFalse(r.narrativeText.contains("kimin"))
        assertFalse(r.narrativeText.contains("manuel kullanım ihtimali"))
        assertTrue(r.findings[0].reasoning.contains("Tek başına ekran açılması manuel kullanım kanıtı değildir"))
    }

    @Test fun screenActivityWithoutUnlockIsUncertain() {
        val r = analyze(
            "${D}01:00", "${D}02:00",
            listOf(ev(SCREEN_INTERACTIVE, "${D}01:20"), ev(KEYGUARD_SHOWN, "${D}01:20:01"), ev(SCREEN_NON_INTERACTIVE, "${D}01:20:40")),
        )
        assertEquals(Category.UNCERTAIN, r.findings.single().category)
        assertTrue(r.narrativeText.contains("kilit ekranından çıkış kaydedilmedi"))
    }

    @Test fun unlockFollowedByAppSwitchIsReview() {
        val r = analyze(
            "${D}01:00", "${D}02:00",
            listOf(
                ev(SCREEN_INTERACTIVE, "${D}01:30"),
                ev(KEYGUARD_HIDDEN, "${D}01:30:03"),
                ev(APP_FOREGROUND, "${D}01:30:04", LAUNCHER),
                ev(APP_FOREGROUND, "${D}01:30:10", WHATSAPP),
            ),
        )
        assertEquals(listOf(Category.REVIEW, Category.NORMAL), r.findings.map { it.category })
        assertEquals("Ekran uzun süre açık kaldı", r.findings[1].title)
        assertTrue(r.narrativeText.contains("Ana ekran, WhatsApp ön plana geldi"))
        assertEquals(2, r.summary.appTransitionCount)
    }

    @Test fun unlockWithoutAppIsOnlyPossibleInteraction() {
        val r = analyze(
            "${D}01:00", "${D}02:00",
            listOf(ev(SCREEN_INTERACTIVE, "${D}01:30"), ev(KEYGUARD_HIDDEN, "${D}01:30:03"), ev(SCREEN_NON_INTERACTIVE, "${D}01:30:30")),
        )
        assertEquals(Category.POSSIBLE_INTERACTION, r.findings.single().category)
    }

    @Test fun longVideoPlaybackIsPassiveNotInteraction() {
        val r = analyze(
            "${D}23:05", "${N}02:00",
            listOf(
                // Oturumdan önce başlayan video (bağlam olayları)
                ev(SCREEN_INTERACTIVE, "${D}22:58"),
                ev(KEYGUARD_HIDDEN, "${D}22:58:03"),
                ev(APP_FOREGROUND, "${D}22:58:10", YOUTUBE),
                // Oturum içinde yalnızca ekranın kapanması
                ev(APP_BACKGROUND, "${N}01:30", YOUTUBE),
                ev(SCREEN_NON_INTERACTIVE, "${N}01:30"),
            ),
        )
        assertTrue(r.findings.none { it.category == Category.REVIEW || it.category == Category.POSSIBLE_INTERACTION })
        val passive = r.findings.first { it.title == "Ekran uzun süre açık kaldı" }
        assertEquals(Category.NORMAL, passive.category)
        assertTrue(r.narrativeText.contains("pasif kullanımla uyumlu"))
        assertEquals(Fx.t("${N}01:30") - Fx.t("${D}23:05"), r.summary.screenOnMillis)
    }

    @Test fun automaticAppForegroundWithoutUnlockIsUncertain() {
        val r = analyze(
            "${D}05:00", "${D}07:00",
            listOf(
                ev(SCREEN_INTERACTIVE, "${D}06:30"),
                ev(APP_FOREGROUND, "${D}06:30:01", CLOCK),
                ev(APP_BACKGROUND, "${D}06:31", CLOCK),
                ev(SCREEN_NON_INTERACTIVE, "${D}06:31:30"),
            ),
        )
        val f = r.findings.single()
        assertEquals(Category.UNCERTAIN, f.category)
        assertTrue(f.reasoning.contains("kendiliğinden"))
    }

    @Test fun missingCoverageDoesNotClaimPhoneUnused() {
        val r = analyze(
            "${D}00:00", "${D}06:00",
            listOf(ev(SCREEN_NON_INTERACTIVE, "${D}00:10")),
            coverage = listOf(range("${D}00:00", "${D}02:00"), range("${D}05:00", "${D}06:00")),
        )
        assertTrue(r.narrativeText.contains("02.00–05.00 arasında kayıt kapsamı doğrulanamadı"))
        assertTrue(r.narrativeText.contains("kullanılmadığı sonucuna varılamaz"))
        assertEquals(1, r.coverageNotes.size)
        assertFalse(r.narrativeText.contains("yeni bir ekran etkinliği kaydedilmedi"))
    }

    @Test fun noCoverageAtAll() {
        val r = analyze("${D}00:00", "${D}06:00", emptyList(), coverage = emptyList())
        assertTrue(r.narrativeText.contains("kayıt bulunmaması telefonun kullanılmadığı anlamına gelmez"))
        assertFalse(r.narrativeText.contains("bulunmuyor"))
    }

    @Test fun emptyButCoveredRange() {
        val r = analyze("${D}00:00", "${D}06:00", emptyList())
        assertTrue(r.narrativeText.contains("kayıtlı ekran veya uygulama aktivitesi bulunmuyor"))
        assertTrue(r.findings.isEmpty())
    }

    @Test fun rebootWithAndWithoutShutdownRecord() {
        val clean = analyze(
            "${D}01:00", "${D}02:00",
            listOf(ev(DEVICE_SHUTDOWN, "${D}01:10"), ev(DEVICE_STARTUP, "${D}01:11")),
        )
        assertEquals(Category.NORMAL, clean.findings.single().category)
        assertTrue(clean.narrativeText.contains("telefon yeniden başlatıldı"))

        val unexpected = analyze("${D}01:00", "${D}02:00", listOf(ev(DEVICE_STARTUP, "${D}01:11")))
        assertEquals(Category.UNCERTAIN, unexpected.findings.single().category)
        assertTrue(unexpected.narrativeText.contains("öncesinde kapanma kaydı yok"))
    }

    @Test fun timeChangeIsFlaggedAsUncertain() {
        val r = analyze("${D}01:00", "${D}02:00", listOf(ev(TIME_CHANGED, "${D}01:15", detail = "yaklaşık +2 saat")))
        assertEquals(Category.UNCERTAIN, r.findings.single().category)
        assertTrue(r.narrativeText.contains("sistem saati değiştirildi (yaklaşık +2 saat)"))
    }

    @Test fun sessionCrossingMidnightShowsDates() {
        val r = analyze(
            "${D}23:30", "${N}01:30",
            listOf(ev(SCREEN_NON_INTERACTIVE, "${D}23:40"), ev(SCREEN_INTERACTIVE, "${N}00:48"), ev(SCREEN_NON_INTERACTIVE, "${N}00:48:30")),
        )
        assertTrue(r.narrativeText, r.narrativeText.startsWith("1 Aralık 23.40'ta telefonun ekranı kapandı."))
        assertTrue(r.narrativeText, r.narrativeText.contains("23.40 – 2 Aralık 00.48 arasında yeni bir ekran etkinliği kaydedilmedi."))
        assertTrue(r.narrativeText, r.narrativeText.contains("00.48'de ekran yeniden açıldı"))
    }

    @Test fun permissionRevokedIsReported() {
        val r = analyze("${D}01:00", "${D}02:00", listOf(ev(PERMISSION_REVOKED, "${D}01:05")), coverage = listOf(range("${D}01:00", "${D}01:05")))
        assertEquals(Category.UNCERTAIN, r.findings.single().category)
        assertTrue(r.narrativeText.contains("izni kaldırıldı"))
        assertTrue(r.narrativeText.contains("kullanılmadığı sonucuna varılamaz"))
    }

    @Test fun motionAloneNeverEscalates() {
        val r = analyze("${D}01:00", "${D}02:00", listOf(ev(MOTION_DETECTED, "${D}01:05")))
        val f = r.findings.single()
        assertEquals(Category.NORMAL, f.category)
        assertTrue(f.reasoning.contains("fiziksel dokunmanın kanıtı değildir"))
    }

    @Test fun chargerScreenWakeIsNormal() {
        val r = analyze(
            "${D}01:00", "${D}02:00",
            listOf(ev(POWER_CONNECTED, "${D}01:05"), ev(SCREEN_INTERACTIVE, "${D}01:05:01"), ev(SCREEN_NON_INTERACTIVE, "${D}01:05:10")),
        )
        assertEquals(Category.NORMAL, r.findings.single().category)
    }

    @Test fun multipleSwitchesWhileScreenOnArePossibleInteraction() {
        val r = analyze(
            "${D}20:00", "${D}21:00",
            listOf(
                ev(SCREEN_INTERACTIVE, "${D}19:00"),
                ev(APP_FOREGROUND, "${D}20:10", WHATSAPP),
                ev(APP_FOREGROUND, "${D}20:10:20", YOUTUBE),
            ),
        )
        assertEquals(Category.POSSIBLE_INTERACTION, r.findings.first().category)
    }

    @Test fun monitoringStartClusterIsNormal() {
        val r = analyze(
            "${D}23:00", "${D}23:30",
            listOf(ev(MONITORING_STARTED, "${D}23:00"), ev(APP_FOREGROUND, "${D}23:00:20", LAUNCHER), ev(SCREEN_NON_INTERACTIVE, "${D}23:00:40")),
        )
        assertEquals(Category.NORMAL, r.findings.single().category)
        assertTrue(r.narrativeText.startsWith("23.00'te izleme başlatıldı"))
    }

    @Test fun duplicateEventsDoNotDoubleCount() {
        val a = ev(SCREEN_INTERACTIVE, "${D}01:10")
        val r = analyze("${D}01:00", "${D}02:00", listOf(a, a.copy(), ev(SCREEN_NON_INTERACTIVE, "${D}01:10:30")).distinctBy { it.id })
        assertEquals(1, r.summary.screenOnCount)
    }
}
