package com.example.unlock

data class ResolverVerse(
    val surahNumber: Int,
    val surahNameAr: String,
    val ayahNumber: Int,
    val textAr: String,
    val page: Int
)

data class ResolverSurah(
    val number: Int,
    val nameAr: String,
    val versesCount: Int,
    val verses: List<ResolverVerse>
)

data class OverlayVerseSegment(
    val ayahNumber: Int,
    val textAr: String,
    val markerGlyph: String
)

data class UnlockCardContent(
    val surahNumber: Int,
    val surahNameAr: String,
    val startAyahNumber: Int,
    val endAyahNumber: Int,
    val startPageNumber: Int,
    val endPageNumber: Int,
    val formattedText: String,
    val showBasmalah: Boolean,
    val isFullShortSurah: Boolean,
    val isKhatmaCompleted: Boolean = false,
    val verseSegments: List<OverlayVerseSegment> = emptyList()
) {
    val subtitleAr: String
        get() = when {
            isKhatmaCompleted -> "تقبّل الله منكم صالح الأعمال"
            isFullShortSurah -> "سورة $surahNameAr كاملة"
            startAyahNumber == endAyahNumber -> "سورة $surahNameAr • الآية $startAyahNumber"
            else -> "سورة $surahNameAr • الآيات $startAyahNumber - $endAyahNumber"
        }
}

object UnlockKhatmaCardResolver {
    const val DEFAULT_COOLDOWN_MINUTES = 30
    const val MIN_CUSTOM_COOLDOWN_MINUTES = 1
    const val MAX_CUSTOM_COOLDOWN_MINUTES = 24 * 60
    const val SHORT_SURAH_MAX_AYAHS = 6
    const val JUZ_30_FIRST_SURAH = 78
    const val BASMALAH_AR = "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ"
    const val NBSP = '\u00A0'

    /**
     * Exact same Mushaf ayah-end rosette glyph helper used in QuranReaderScreen.kt
     * for the bundled KFGQPC Uthmanic Hafs typeface (0xFC00..0xFD1D).
     */
    fun mushafAyahRosetteGlyph(ayahNumber: Int): String {
        return if (ayahNumber in 1..286) {
            Char(0xFC00 + (ayahNumber - 1)).toString()
        } else {
            "\u06DD${toArabicDigits(ayahNumber)}"
        }
    }

    /**
     * Formats a single Ayah with its inline Mushaf rosette marker attached via NBSP
     * so it flows right next to the final word and never wraps onto a standalone line.
     */
    fun formatInlineAyahText(textAr: String, ayahNumber: Int): String {
        return "${textAr.trim()}$NBSP${mushafAyahRosetteGlyph(ayahNumber)}"
    }

    /**
     * Short Surahs that should be displayed in full on the unlock card:
     * Al-Fatiha (surah 1) or any Surah in Juz 30 (surah >= 78) with <= 6 Ayahs.
     */
    fun shouldDisplayFullShortSurah(surahNumber: Int, totalAyahCount: Int): Boolean {
        return surahNumber == 1 || (surahNumber >= JUZ_30_FIRST_SURAH && totalAyahCount in 1..SHORT_SURAH_MAX_AYAHS)
    }

    fun shouldTriggerUnlockOverlay(
        nowMillis: Long,
        lastShownOrDismissedMillis: Long,
        cooldownMillis: Long
    ): Boolean {
        if (cooldownMillis <= 0L) return true
        if (lastShownOrDismissedMillis <= 0L) return true
        return (nowMillis - lastShownOrDismissedMillis) >= cooldownMillis
    }

    fun clampCustomCooldownMinutes(minutes: Int): Int {
        return minutes.coerceIn(MIN_CUSTOM_COOLDOWN_MINUTES, MAX_CUSTOM_COOLDOWN_MINUTES)
    }

    fun toArabicDigits(number: Int): String {
        val raw = number.toString()
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch in '0'..'9') {
                sb.append(('٠'.code + (ch - '0')).toChar())
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Resolves the NEXT UNREAD card given the Primary Khatma's last-read position.
     * - When [hasReadProgress] is false (brand new Khatma at 1:1 with no pages read), starts at 1:1.
     * - Otherwise advances one Ayah past ([lastReadSurahNumber], [lastReadAyahNumber]) so
     *   marking 22:62 as read causes the next unlock to open at 22:63 (never 22:62 again).
     */
    fun resolveNextUnreadCard(
        surahs: List<ResolverSurah>,
        lastReadSurahNumber: Int,
        lastReadAyahNumber: Int,
        hasReadProgress: Boolean,
        isCompleted: Boolean = false
    ): UnlockCardContent {
        if (isCompleted) return completedCard()
        if (!hasReadProgress) {
            return resolveCard(surahs, lastReadSurahNumber, lastReadAyahNumber)
        }
        val sortedSurahs = surahs.sortedBy { it.number }
        val idx = sortedSurahs.indexOfFirst { it.number == lastReadSurahNumber }
        if (idx < 0) return completedCard()
        val surah = sortedSurahs[idx]
        val nextAyah = lastReadAyahNumber.coerceAtLeast(1) + 1
        return if (nextAyah <= surah.verses.size) {
            resolveCard(sortedSurahs, surah.number, nextAyah)
        } else {
            val nextSurah = sortedSurahs.getOrNull(idx + 1) ?: return completedCard()
            resolveCard(sortedSurahs, nextSurah.number, 1)
        }
    }

    fun resolveCard(
        surahs: List<ResolverSurah>,
        startSurahNumber: Int,
        startAyahNumber: Int
    ): UnlockCardContent {
        if (surahs.isEmpty()) {
            return UnlockCardContent(
                surahNumber = 1,
                surahNameAr = "الفاتحة",
                startAyahNumber = 1,
                endAyahNumber = 1,
                startPageNumber = 1,
                endPageNumber = 1,
                formattedText = "",
                showBasmalah = false,
                isFullShortSurah = false,
                isKhatmaCompleted = false
            )
        }

        val sortedSurahs = surahs.sortedBy { it.number }
        val targetSurahIndex = sortedSurahs.indexOfFirst { it.number == startSurahNumber }
        if (targetSurahIndex < 0) {
            return completedCard()
        }

        val targetSurah = sortedSurahs[targetSurahIndex]
        val clampedAyahStart = startAyahNumber.coerceAtLeast(1)

        // If start ayah is past the end of this surah, roll over to the next surah ayah 1
        val effectiveSurah: ResolverSurah
        val effectiveAyahStart: Int
        if (clampedAyahStart > targetSurah.verses.size) {
            val nextIndex = targetSurahIndex + 1
            if (nextIndex >= sortedSurahs.size) {
                return completedCard()
            }
            effectiveSurah = sortedSurahs[nextIndex]
            effectiveAyahStart = 1
        } else {
            effectiveSurah = targetSurah
            effectiveAyahStart = clampedAyahStart
        }

        val totalAyahs = effectiveSurah.versesCount.coerceAtLeast(effectiveSurah.verses.size)
        val fullShort = shouldDisplayFullShortSurah(effectiveSurah.number, totalAyahs)

        return if (fullShort) {
            val versesToShow = effectiveSurah.verses.filter { it.ayahNumber >= effectiveAyahStart }
                .ifEmpty { effectiveSurah.verses }
            val firstVerse = versesToShow.first()
            val lastVerse = versesToShow.last()
            val segments = versesToShow.map { v ->
                OverlayVerseSegment(
                    ayahNumber = v.ayahNumber,
                    textAr = v.textAr.trim(),
                    markerGlyph = mushafAyahRosetteGlyph(v.ayahNumber)
                )
            }
            val text = versesToShow.joinToString(" ") { v ->
                formatInlineAyahText(v.textAr, v.ayahNumber)
            }
            val showBasmalah = effectiveSurah.number != 1 && effectiveSurah.number != 9 && firstVerse.ayahNumber == 1
            UnlockCardContent(
                surahNumber = effectiveSurah.number,
                surahNameAr = effectiveSurah.nameAr,
                startAyahNumber = firstVerse.ayahNumber,
                endAyahNumber = lastVerse.ayahNumber,
                startPageNumber = firstVerse.page.coerceIn(1, 604),
                endPageNumber = lastVerse.page.coerceIn(1, 604),
                formattedText = text,
                showBasmalah = showBasmalah,
                isFullShortSurah = true,
                isKhatmaCompleted = false,
                verseSegments = segments
            )
        } else {
            val verse = effectiveSurah.verses.firstOrNull { it.ayahNumber == effectiveAyahStart }
                ?: effectiveSurah.verses.firstOrNull()
                ?: return completedCard()
            val segment = OverlayVerseSegment(
                ayahNumber = verse.ayahNumber,
                textAr = verse.textAr.trim(),
                markerGlyph = mushafAyahRosetteGlyph(verse.ayahNumber)
            )
            UnlockCardContent(
                surahNumber = effectiveSurah.number,
                surahNameAr = effectiveSurah.nameAr,
                startAyahNumber = verse.ayahNumber,
                endAyahNumber = verse.ayahNumber,
                startPageNumber = verse.page.coerceIn(1, 604),
                endPageNumber = verse.page.coerceIn(1, 604),
                formattedText = formatInlineAyahText(verse.textAr, verse.ayahNumber),
                showBasmalah = false,
                isFullShortSurah = false,
                isKhatmaCompleted = false,
                verseSegments = listOf(segment)
            )
        }
    }

    /**
     * Advances from the currently displayed card to the next Ayah (or next full short Surah).
     */
    fun resolveNextCard(
        surahs: List<ResolverSurah>,
        currentCard: UnlockCardContent
    ): UnlockCardContent {
        if (currentCard.isKhatmaCompleted) return currentCard
        val (nextSurah, nextAyah) = computeNextUnreadPosition(surahs, currentCard)
            ?: return completedCard()
        return resolveCard(surahs, nextSurah, nextAyah)
    }

    /**
     * Moves backward from the currently displayed card to the previous Ayah
     * (or previous full short Surah / last Ayah of previous Surah across boundaries).
     */
    fun resolvePreviousCard(
        surahs: List<ResolverSurah>,
        currentCard: UnlockCardContent
    ): UnlockCardContent {
        if (surahs.isEmpty()) return currentCard
        val sortedSurahs = surahs.sortedBy { it.number }

        if (currentCard.isKhatmaCompleted) {
            val lastSurah = sortedSurahs.last()
            val lastTotal = lastSurah.versesCount.coerceAtLeast(lastSurah.verses.size)
            return if (shouldDisplayFullShortSurah(lastSurah.number, lastTotal)) {
                resolveCard(sortedSurahs, lastSurah.number, 1)
            } else {
                resolveCard(sortedSurahs, lastSurah.number, lastSurah.verses.size.coerceAtLeast(1))
            }
        }

        val (prevSurah, prevAyah) = computePreviousPosition(sortedSurahs, currentCard)
            ?: return resolveCard(sortedSurahs, sortedSurahs.first().number, 1)
        return resolveCard(sortedSurahs, prevSurah, prevAyah)
    }

    /**
     * Computes the (surahNumber, ayahNumber) immediately preceding [card].
     * Returns null when already at the very beginning of Surah Al-Fatiha (1:1).
     */
    fun computePreviousPosition(
        surahs: List<ResolverSurah>,
        card: UnlockCardContent
    ): Pair<Int, Int>? {
        if (surahs.isEmpty()) return null
        val sortedSurahs = surahs.sortedBy { it.number }
        val idx = sortedSurahs.indexOfFirst { it.number == card.surahNumber }
        if (idx < 0) return null
        val startAyah = card.startAyahNumber.coerceAtLeast(1)
        return if (startAyah > 1) {
            card.surahNumber to (startAyah - 1)
        } else {
            val prevSurah = sortedSurahs.getOrNull(idx - 1) ?: return null
            val prevTotal = prevSurah.versesCount.coerceAtLeast(prevSurah.verses.size)
            if (shouldDisplayFullShortSurah(prevSurah.number, prevTotal)) {
                prevSurah.number to 1
            } else {
                prevSurah.number to prevSurah.verses.size.coerceAtLeast(1)
            }
        }
    }

    /**
     * Computes the (surahNumber, ayahNumber) immediately following [card].
     * Returns null when the end of Surah An-Nas (114) has been reached.
     */
    fun computeNextUnreadPosition(
        surahs: List<ResolverSurah>,
        card: UnlockCardContent
    ): Pair<Int, Int>? {
        val sortedSurahs = surahs.sortedBy { it.number }
        val idx = sortedSurahs.indexOfFirst { it.number == card.surahNumber }
        if (idx < 0) return null
        val surah = sortedSurahs[idx]
        val nextAyah = card.endAyahNumber + 1
        return if (nextAyah <= surah.verses.size) {
            surah.number to nextAyah
        } else {
            val nextSurah = sortedSurahs.getOrNull(idx + 1) ?: return null
            nextSurah.number to 1
        }
    }

    private fun completedCard(): UnlockCardContent {
        return UnlockCardContent(
            surahNumber = 114,
            surahNameAr = "الناس",
            startAyahNumber = 6,
            endAyahNumber = 6,
            startPageNumber = 604,
            endPageNumber = 604,
            formattedText = "مبارك! أتممت الختمة الرئيسية للقرآن الكريم. تقبّل الله منك وجعله شفيعاً لك يوم القيامة.",
            showBasmalah = false,
            isFullShortSurah = false,
            isKhatmaCompleted = true
        )
    }
}
