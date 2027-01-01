package com.example.unlock

import com.example.data.local.LocalKhatmaStorage
import com.example.data.model.KhatmaTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockKhatmaCardResolverTest {

    private fun makeSurah(number: Int, nameAr: String, count: Int, startPage: Int = 1): ResolverSurah {
        val verses = (1..count).map { ayah ->
            ResolverVerse(
                surahNumber = number,
                surahNameAr = nameAr,
                ayahNumber = ayah,
                textAr = "آية $ayah من $nameAr",
                page = startPage
            )
        }
        return ResolverSurah(
            number = number,
            nameAr = nameAr,
            versesCount = count,
            verses = verses
        )
    }

    @Test
    fun shortSurahsInJuz30AndFatiha_displayFullSurah() {
        val surahs = listOf(
            makeSurah(1, "الفاتحة", 7, 1),
            makeSurah(103, "العصر", 3, 601),
            makeSurah(108, "الكوثر", 3, 602),
            makeSurah(110, "النصر", 3, 603),
            makeSurah(112, "الإخلاص", 4, 604),
            makeSurah(113, "الفلق", 5, 604),
            makeSurah(114, "الناس", 6, 604)
        )

        for (surah in surahs) {
            val card = UnlockKhatmaCardResolver.resolveCard(surahs, surah.number, 1)
            assertTrue("Expected full short surah for ${surah.nameAr}", card.isFullShortSurah)
            assertEquals(1, card.startAyahNumber)
            assertEquals(surah.versesCount, card.endAyahNumber)
            assertFalse(card.isKhatmaCompleted)
        }
    }

    @Test
    fun longerSurahs_displaySingleAyahAndAdvanceByOne() {
        val surahs = listOf(
            makeSurah(2, "البقرة", 286, 2),
            makeSurah(36, "يس", 83, 440),
            makeSurah(78, "النبأ", 40, 582)
        )

        for (surah in surahs) {
            val card = UnlockKhatmaCardResolver.resolveCard(surahs, surah.number, 1)
            assertFalse("Expected single ayah for ${surah.nameAr}", card.isFullShortSurah)
            assertEquals(1, card.startAyahNumber)
            assertEquals(1, card.endAyahNumber)

            val next = UnlockKhatmaCardResolver.resolveNextCard(surahs, card)
            assertEquals(surah.number, next.surahNumber)
            assertEquals(2, next.startAyahNumber)
            assertEquals(2, next.endAyahNumber)
        }
    }

    @Test
    fun surahBoundaryRolloverAndInlineNextArrow() {
        val surahs = listOf(
            makeSurah(111, "المسد", 5, 603),
            makeSurah(112, "الإخلاص", 4, 604),
            makeSurah(113, "الفلق", 5, 604)
        )

        val masadCard = UnlockKhatmaCardResolver.resolveCard(surahs, 111, 1)
        assertTrue(masadCard.isFullShortSurah)
        assertEquals(5, masadCard.endAyahNumber)

        val ikhlasCard = UnlockKhatmaCardResolver.resolveNextCard(surahs, masadCard)
        assertEquals(112, ikhlasCard.surahNumber)
        assertTrue(ikhlasCard.isFullShortSurah)
        assertEquals(1, ikhlasCard.startAyahNumber)
        assertEquals(4, ikhlasCard.endAyahNumber)

        val falaqCard = UnlockKhatmaCardResolver.resolveNextCard(surahs, ikhlasCard)
        assertEquals(113, falaqCard.surahNumber)
        assertEquals(5, falaqCard.endAyahNumber)

        val completed = UnlockKhatmaCardResolver.resolveNextCard(surahs, falaqCard)
        assertTrue(completed.isKhatmaCompleted)
    }

    @Test
    fun cooldownThrottlingRespectsDefaultAndCustomDurations() {
        val base = 1_000_000_000L
        val thirtyMinMs = 30L * 60_000L
        val oneHourMs = 60L * 60_000L
        val threeHoursMs = 180L * 60_000L
        val sixHoursMs = 360L * 60_000L
        val twelveHoursMs = 720L * 60_000L

        assertFalse(UnlockKhatmaCardResolver.shouldTriggerUnlockOverlay(base + 29L * 60_000L, base, thirtyMinMs))
        assertTrue(UnlockKhatmaCardResolver.shouldTriggerUnlockOverlay(base + thirtyMinMs, base, thirtyMinMs))
        assertFalse(UnlockKhatmaCardResolver.shouldTriggerUnlockOverlay(base + 59L * 60_000L, base, oneHourMs))
        assertTrue(UnlockKhatmaCardResolver.shouldTriggerUnlockOverlay(base + oneHourMs, base, oneHourMs))
        assertTrue(UnlockKhatmaCardResolver.shouldTriggerUnlockOverlay(base + threeHoursMs, base, threeHoursMs))
        assertTrue(UnlockKhatmaCardResolver.shouldTriggerUnlockOverlay(base + sixHoursMs, base, sixHoursMs))
        assertTrue(UnlockKhatmaCardResolver.shouldTriggerUnlockOverlay(base + twelveHoursMs, base, twelveHoursMs))
        assertTrue(UnlockKhatmaCardResolver.shouldTriggerUnlockOverlay(base + 1_000L, base, 0L))
    }

    @Test
    fun primaryKhatmaPersistence_alHajj61To62To63To64To65_neverRepeatsMarkedAyah() {
        val surahs = listOf(
            makeSurah(22, "الحج", 78, 339)
        )

        // Starting from Al-Hajj 22:61 read -> resolver returns 22:62
        val card62 = UnlockKhatmaCardResolver.resolveNextUnreadCard(
            surahs = surahs,
            lastReadSurahNumber = 22,
            lastReadAyahNumber = 61,
            hasReadProgress = true
        )
        assertEquals(22, card62.surahNumber)
        assertEquals(62, card62.startAyahNumber)
        assertEquals(62, card62.endAyahNumber)

        // Marking 22:62 as read -> fresh resolver read returns 22:63 (never 22:62 again)
        val card63 = UnlockKhatmaCardResolver.resolveNextUnreadCard(
            surahs = surahs,
            lastReadSurahNumber = card62.surahNumber,
            lastReadAyahNumber = card62.endAyahNumber,
            hasReadProgress = true
        )
        assertEquals(22, card63.surahNumber)
        assertEquals(63, card63.startAyahNumber)
        assertEquals(63, card63.endAyahNumber)

        // Stepping 22:63 -> 22:64 via التالية and marking read -> fresh resolver read returns 22:65
        val card64 = UnlockKhatmaCardResolver.resolveNextCard(surahs, card63)
        assertEquals(22, card64.surahNumber)
        assertEquals(64, card64.endAyahNumber)

        val card65 = UnlockKhatmaCardResolver.resolveNextUnreadCard(
            surahs = surahs,
            lastReadSurahNumber = card64.surahNumber,
            lastReadAyahNumber = card64.endAyahNumber,
            hasReadProgress = true
        )
        assertEquals(22, card65.surahNumber)
        assertEquals(65, card65.startAyahNumber)
        assertEquals(65, card65.endAyahNumber)
    }

    @Test
    fun inlineAyahFormatting_attachesRosetteMarkerInlineWithNbspNoNewline() {
        val text = "ذَٰلِكَ بِأَنَّ اللَّهَ هُوَ الْحَقُّ"
        val formatted = UnlockKhatmaCardResolver.formatInlineAyahText(text, 62)

        assertFalse("Inline ayah must not contain newline before marker", formatted.contains('\n'))
        val expectedMarker = UnlockKhatmaCardResolver.mushafAyahRosetteGlyph(62)
        assertTrue(
            "Expected NBSP + Mushaf rosette glyph inline at end",
            formatted.endsWith("${UnlockKhatmaCardResolver.NBSP}$expectedMarker")
        )

        val surahs = listOf(makeSurah(22, "الحج", 78, 339))
        val card = UnlockKhatmaCardResolver.resolveCard(surahs, 22, 62)
        assertEquals(1, card.verseSegments.size)
        assertEquals(expectedMarker, card.verseSegments.first().markerGlyph)
        assertFalse(card.formattedText.contains('\n'))
    }

    @Test
    fun resolvePreviousCard_handlesSameSurahCrossSurahShortSurahAndStartClamp() {
        val surahs = listOf(
            makeSurah(1, "الفاتحة", 7, 1),
            makeSurah(2, "البقرة", 5, 2),
            makeSurah(23, "المؤمنون", 118, 342),
            makeSurah(24, "النور", 64, 350),
            makeSurah(111, "المسد", 5, 603),
            makeSurah(112, "الإخلاص", 4, 604)
        )

        // Same surah backward step: 24:57 -> 24:56
        val card24_57 = UnlockKhatmaCardResolver.resolveCard(surahs, 24, 57)
        val prev24_56 = UnlockKhatmaCardResolver.resolvePreviousCard(surahs, card24_57)
        assertEquals(24, prev24_56.surahNumber)
        assertEquals(56, prev24_56.startAyahNumber)
        assertEquals(56, prev24_56.endAyahNumber)

        // Cross-surah rollover backward: 24:1 -> 23:118
        val card24_1 = UnlockKhatmaCardResolver.resolveCard(surahs, 24, 1)
        val prev23_118 = UnlockKhatmaCardResolver.resolvePreviousCard(surahs, card24_1)
        assertEquals(23, prev23_118.surahNumber)
        assertEquals(118, prev23_118.startAyahNumber)
        assertEquals(118, prev23_118.endAyahNumber)

        // Short surah backward: Al-Ikhlas (112) -> Al-Masad (111 full)
        val ikhlas = UnlockKhatmaCardResolver.resolveCard(surahs, 112, 1)
        val prevMasad = UnlockKhatmaCardResolver.resolvePreviousCard(surahs, ikhlas)
        assertEquals(111, prevMasad.surahNumber)
        assertTrue(prevMasad.isFullShortSurah)
        assertEquals(1, prevMasad.startAyahNumber)
        assertEquals(5, prevMasad.endAyahNumber)

        // Clamping at start of Quran (1:1 stays at 1:1)
        val fatiha = UnlockKhatmaCardResolver.resolveCard(surahs, 1, 1)
        val prevFatiha = UnlockKhatmaCardResolver.resolvePreviousCard(surahs, fatiha)
        assertEquals(1, prevFatiha.surahNumber)
        assertEquals(1, prevFatiha.startAyahNumber)
        assertTrue(prevFatiha.isFullShortSurah)
    }

    @Test
    fun samePageSurahBoundary_anNur24_64_to_alFurqan25_1_to_25_2_neverLoops() {
        val surahs = listOf(
            makeSurah(24, "النور", 64, 359),
            makeSurah(25, "الفرقان", 77, 359)
        )

        // Saved checkpoint at An-Nur 24:64 (page 359)
        var track = KhatmaTrack(
            trackId = "main",
            trackName = "الختمة الرئيسية",
            currentSurah = "النور",
            currentAyah = 64,
            currentPage = 359,
            khatmahProgressPage = 359,
            khatmahProgressSurah = "النور",
            khatmahProgressAyah = 64
        )

        // Unlock #1 shows Al-Furqan 25:1 (page 359)
        val card25_1 = UnlockKhatmaCardResolver.resolveNextUnreadCard(
            surahs = surahs,
            lastReadSurahNumber = 24,
            lastReadAyahNumber = 64,
            hasReadProgress = true
        )
        assertEquals(25, card25_1.surahNumber)
        assertEquals(1, card25_1.startAyahNumber)
        assertEquals(1, card25_1.endAyahNumber)
        assertEquals(359, card25_1.endPageNumber)

        // User presses "تمت القراءة" on 25:1 (page 359)
        track = LocalKhatmaStorage.applyForwardOnlyProgress(
            existing = track,
            surah = card25_1.surahNameAr,
            ayah = card25_1.endAyahNumber,
            page = card25_1.endPageNumber
        )
        assertEquals("الفرقان", track.authoritativeSurah)
        assertEquals(1, track.authoritativeAyah)
        assertEquals(359, track.authoritativePage)

        // Unlock #2 MUST show Al-Furqan 25:2 (page 359) — NEVER 25:1 again
        val card25_2 = UnlockKhatmaCardResolver.resolveNextUnreadCard(
            surahs = surahs,
            lastReadSurahNumber = 25,
            lastReadAyahNumber = track.authoritativeAyah,
            hasReadProgress = true
        )
        assertEquals(25, card25_2.surahNumber)
        assertEquals(2, card25_2.startAyahNumber)
        assertEquals(2, card25_2.endAyahNumber)
        assertEquals(359, card25_2.endPageNumber)

        // User presses "تمت القراءة" on 25:2 (page 359)
        track = LocalKhatmaStorage.applyForwardOnlyProgress(
            existing = track,
            surah = card25_2.surahNameAr,
            ayah = card25_2.endAyahNumber,
            page = card25_2.endPageNumber
        )
        assertEquals("الفرقان", track.authoritativeSurah)
        assertEquals(2, track.authoritativeAyah)
        assertEquals(359, track.authoritativePage)

        // Backward regression guard on same page (25:2 -> 24:64 and 25:2 -> 25:1 must NOT regress)
        val afterBackwardSurah = LocalKhatmaStorage.applyForwardOnlyProgress(
            existing = track,
            surah = "النور",
            ayah = 64,
            page = 359
        )
        assertEquals("الفرقان", afterBackwardSurah.authoritativeSurah)
        assertEquals(2, afterBackwardSurah.authoritativeAyah)

        val afterBackwardAyah = LocalKhatmaStorage.applyForwardOnlyProgress(
            existing = track,
            surah = "الفرقان",
            ayah = 1,
            page = 359
        )
        assertEquals("الفرقان", afterBackwardAyah.authoritativeSurah)
        assertEquals(2, afterBackwardAyah.authoritativeAyah)
    }
}
