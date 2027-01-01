package com.example.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun groupedDays_sortsDaysNewestFirstAndSessionsChronologicallyAndKeepsLegacySummaries() {
        val legacyOnlyDay = UnlockCardDailyTotal(
            dateKey = "2026-12-28",
            ayahsCount = 17,
            sessionsCount = 17
        )
        val prevSessionEarly = UnlockCardReadingSession(
            timestampMillis = 1_700_000_010_000L,
            dateKey = "2026-12-30",
            startSurah = 24,
            startAyah = 55,
            endSurah = 24,
            endAyah = 55,
            startSurahName = "النور",
            endSurahName = "النور",
            ayahCount = 1,
            startPage = 357,
            endPage = 357,
            sourceLabel = "فتح القفل"
        )
        val prevSessionLate = UnlockCardReadingSession(
            timestampMillis = 1_700_000_090_000L,
            dateKey = "2026-12-30",
            startSurah = 24,
            startAyah = 56,
            endSurah = 24,
            endAyah = 56,
            startSurahName = "النور",
            endSurahName = "النور",
            ayahCount = 1,
            startPage = 357,
            endPage = 357,
            sourceLabel = "فتح القفل • التنقل بالزر"
        )

        var snapshot = UnlockCardReadingLogSnapshot(
            dailyTotals = mapOf(legacyOnlyDay.dateKey to legacyOnlyDay)
        )
        snapshot = UnlockCardReadingLogStorage.appendSessionToSnapshot(snapshot, prevSessionLate)
        snapshot = UnlockCardReadingLogStorage.appendSessionToSnapshot(snapshot, prevSessionEarly)

        val groups = snapshot.groupedDays("2026-12-31")
        // Expected order: 2026-12-31 (today, empty), 2026-12-30 (2 detailed sessions), 2026-12-28 (legacy summary)
        assertEquals(3, groups.size)
        assertEquals("2026-12-31", groups[0].dateKey)
        assertTrue(groups[0].sessions.isEmpty())

        assertEquals("2026-12-30", groups[1].dateKey)
        assertEquals(2, groups[1].sessions.size)
        // Inside a day, sessions are chronological (oldest -> newest)
        assertEquals(55, groups[1].sessions[0].startAyah)
        assertEquals(56, groups[1].sessions[1].startAyah)
        assertEquals("ص 357", groups[1].sessions[0].pageLabelAr)
        assertEquals("فتح القفل", groups[1].sessions[0].sourceLabel)

        assertEquals("2026-12-28", groups[2].dateKey)
        assertTrue(groups[2].sessions.isEmpty())
        assertEquals(17, groups[2].total.ayahsCount)
        assertEquals(17, groups[2].total.sessionsCount)
    }

    @Test
    fun duplicateGuard_skipsSameAyahWithoutPreviousButton_andAllowsWhenExplicitlyAllowed() {
        val first = UnlockCardReadingSession(
            timestampMillis = 1_700_000_001_000L,
            dateKey = "2027-01-01",
            startSurah = 25,
            startAyah = 1,
            endSurah = 25,
            endAyah = 1,
            startSurahName = "الفرقان",
            endSurahName = "الفرقان",
            ayahCount = 1,
            startPage = 359,
            endPage = 359,
            sourceLabel = "فتح القفل"
        )
        val duplicate = first.copy(timestampMillis = 1_700_000_060_000L)

        var snapshot = UnlockCardReadingLogSnapshot()
        val (afterFirst, firstSkipped) = UnlockCardReadingLogStorage.appendSessionToSnapshotGuarded(
            snapshot = snapshot,
            session = first,
            skipIfDuplicateOfLast = true
        )
        assertFalse(firstSkipped)
        snapshot = afterFirst
        assertEquals(1, snapshot.todayStats("2027-01-01").ayahsCount)
        assertEquals(1, snapshot.sessions.size)

        // Second identical save without "السابقة" must be skipped
        val (afterDup, dupSkipped) = UnlockCardReadingLogStorage.appendSessionToSnapshotGuarded(
            snapshot = snapshot,
            session = duplicate,
            skipIfDuplicateOfLast = true
        )
        assertTrue(dupSkipped)
        assertEquals(1, afterDup.todayStats("2027-01-01").ayahsCount)
        assertEquals(1, afterDup.sessions.size)

        // When user explicitly navigated with "السابقة" (skipIfDuplicateOfLast = false), it is allowed
        val (afterAllowed, allowedSkipped) = UnlockCardReadingLogStorage.appendSessionToSnapshotGuarded(
            snapshot = afterDup,
            session = duplicate,
            skipIfDuplicateOfLast = false
        )
        assertFalse(allowedSkipped)
        assertEquals(2, afterAllowed.todayStats("2027-01-01").ayahsCount)
        assertEquals(2, afterAllowed.sessions.size)
    }
}
