package com.example.data.model

data class KhatmaTrack(
    val trackId: String = "main",
    val trackName: String = "الختمة الرئيسية",
    val khatmaNumber: Int = 1,
    val currentSurah: String = "الفاتحة",
    val currentAyah: Int = 1,
    val currentPage: Int = 1,
    val completedRubCount: Int = 0,
    val progressPercentage: Double = 0.0,
    val isCompleted: Boolean = false,
    val isFixedSurahWerd: Boolean = false,
    val fixedSurahName: String = "",
    val fixedSurahStartPage: Int = 1,
    val khatmahProgressPage: Int = currentPage,
    val khatmahProgressSurah: String = currentSurah,
    val khatmahProgressAyah: Int = currentAyah,
    val completedKhatmahsCount: Int = 0
) {
    val authoritativePage: Int
        get() = when {
            isFixedSurahWerd -> fixedSurahStartPage.coerceIn(1, 604)
            isCompleted -> 604
            else -> khatmahProgressPage.coerceIn(1, 604)
        }

    val authoritativeSurah: String
        get() = when {
            isFixedSurahWerd -> fixedSurahName.ifBlank { currentSurah.ifBlank { "الفاتحة" } }
            else -> khatmahProgressSurah.ifBlank { currentSurah.ifBlank { "الفاتحة" } }
        }

    val authoritativeAyah: Int
        get() = when {
            isFixedSurahWerd -> 1
            else -> khatmahProgressAyah.coerceAtLeast(1)
        }
}
