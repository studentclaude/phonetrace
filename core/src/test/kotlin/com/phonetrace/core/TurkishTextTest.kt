package com.phonetrace.core

import com.phonetrace.core.text.TurkishText
import org.junit.Assert.assertEquals
import org.junit.Test

class TurkishTextTest {
    private fun at(hm: String) = TurkishText.atTime(Fx.t("2026-12-01T$hm"), Fx.ZONE)

    @Test fun locativeSuffixFollowsPronunciation() {
        assertEquals("00.48'de", at("00:48"))
        assertEquals("02.14'te", at("02:14"))
        assertEquals("03.42'de", at("03:42"))
        assertEquals("01.30'da", at("01:30"))
        assertEquals("03.00'te", at("03:00"))
        assertEquals("10.00'da", at("10:00"))
        assertEquals("04.40'ta", at("04:40"))
        assertEquals("05.05'te", at("05:05"))
        assertEquals("06.06'da", at("06:06"))
        assertEquals("00.00'da", at("00:00"))
        assertEquals("23.09'da", at("23:09"))
    }

    @Test fun durationFormatting() {
        assertEquals("40 saniye", TurkishText.duration(40_000))
        assertEquals("1 saat 25 dakika", TurkishText.duration(85 * 60_000L))
        assertEquals("2 saat", TurkishText.duration(2 * 3_600_000L))
    }
}
