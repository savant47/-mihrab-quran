package com.example.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockCardReadingLogStorageTest {

    private val sampleVerseCounts = mapOf(
        1 to 7,    // الفاتحة
        22 to 78,  // الحج
        23 to 118, // المؤمنون
        24 to 64   // النور
    )

    @Test
    fun countAyahsInRange_singleAyah_returnsOne() {
        val count = UnlockCardReadingLogStorage.countAyahsInRange(
            startSurah = 23,
            startAyah = 55,
            endSurah = 23,
            endAyah = 55,
            surahVerseCounts = sampleVerseCounts
        )
        assertEquals(1, count)
    }

    @Test
    fun countAyahsInRange_multiStepWithinSameSurah_returnsExactCount() {
        val count = UnlockCardReadingLogStorage.countAyahsInRange(
            startSurah = 23,
            startAyah = 12,
            endSurah = 23,
            endAyah = 44,
            surahVerseCounts = sampleVerseCounts
        )
        assertEquals(33, count)
    }

    @Test
    fun countAyahsInRange_crossSurahStepping_returnsExactCount() {
        // Al-Hajj (78 ayahs): 77, 78 -> 2 ayahs; Al-Mu'minun: 1, 2 -> 2 ayahs; total = 4
        val count = UnlockCardReadingLogStorage.countAyahsInRange(
            startSurah = 22,
            startAyah = 77,
            endSurah = 23,
            endAyah = 2,
            surahVerseCounts = sampleVerseCounts
        )
        assertEquals(4, count)
    }

    @Test
    fun countAyahsInRange_fullShortSurahFatiha_returnsSeven() {
        val count = UnlockCardReadingLogStorage.countAyahsInRange(
            startSurah = 1,
            startAyah = 1,
            endSurah = 1,
            endAyah = 7,
            surahVerseCounts = sampleVerseCounts
        )
        assertEquals(7, count)
    }

    @Test
    fun dailyAggregation_separatesTodayFromPreviousDaysAndPreservesLifetimeTotals() {
        var snapshot = UnlockCardReadingLogSnapshot()

        val prevDay1 = UnlockCardReadingSession(
            timestampMillis = 1_700_000_001_000L,
            dateKey = "2026-12-29",
            startSurah = 23,
            startAyah = 1,
            endSurah = 23,
            endAyah = 10,
            startSurahName = "المؤمنون",
            endSurahName = "المؤمنون",
            ayahCount = 10
        )
        val prevDay2 = UnlockCardReadingSession(
            timestampMillis = 1_700_100_001_000L,
            dateKey = "2026-12-30",
            startSurah = 22,
            startAyah = 77,
            endSurah = 23,
            endAyah = 2,
            startSurahName = "الحج",
            endSurahName = "المؤمنون",
            ayahCount = 4
        )
        val today1 = UnlockCardReadingSession(
            timestampMillis = 1_700_200_001_000L,
            dateKey = "2026-12-31",
            startSurah = 23,
            startAyah = 12,
            endSurah = 23,
            endAyah = 44,
            startSurahName = "المؤمنون",
            endSurahName = "المؤمنون",
            ayahCount = 33
        )
        val today2 = UnlockCardReadingSession(
            timestampMillis = 1_700_200_500_000L,
            dateKey = "2026-12-31",
            startSurah = 1,
            startAyah = 1,
            endSurah = 1,
            endAyah = 7,
            startSurahName = "الفاتحة",
            endSurahName = "الفاتحة",
            ayahCount = 7
        )

        snapshot = UnlockCardReadingLogStorage.appendSessionToSnapshot(snapshot, prevDay1, maxSessions = 2, maxDailyDays = 2)
        snapshot = UnlockCardReadingLogStorage.appendSessionToSnapshot(snapshot, prevDay2, maxSessions = 2, maxDailyDays = 2)
        snapshot = UnlockCardReadingLogStorage.appendSessionToSnapshot(snapshot, today1, maxSessions = 2, maxDailyDays = 2)
        snapshot = UnlockCardReadingLogStorage.appendSessionToSnapshot(snapshot, today2, maxSessions = 2, maxDailyDays = 2)

        val todayStats = snapshot.todayStats("2026-12-31")
        assertEquals(40, todayStats.ayahsCount)
        assertEquals(2, todayStats.sessionsCount)

        val todaySessions = snapshot.todaySessions("2026-12-31")
        assertEquals(2, todaySessions.size)
        assertEquals(7, todaySessions[0].ayahCount)   // newest first
        assertEquals(33, todaySessions[1].ayahCount)

        val previousDays = snapshot.previousDays("2026-12-31")
        assertEquals(1, previousDays.size)           // pruned to maxDailyDays = 2 (today + 2026-12-30)
        assertEquals("2026-12-30", previousDays[0].dateKey)
        assertEquals(4, previousDays[0].ayahsCount)
        assertEquals(1, previousDays[0].sessionsCount)

        // Lifetime totals remain permanently intact even after pruning older sessions/days
        assertEquals(54, snapshot.lifetimeAyahsCount)
        assertEquals(4, snapshot.lifetimeSessionsCount)
        assertTrue(snapshot.sessions.size <= 2)
    }
}
