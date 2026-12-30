package com.example.messages

enum class IslamicMessageCategory(
    val id: String,
    val titleAr: String
) {
    FRIDAY("friday", "الجمعة"),
    FAMILY("family", "العائلة والأصدقاء"),
    MORNING_EVENING("morning_evening", "صباح ومساء"),
    DUAS("duas", "أدعية ومواعظ"),
    AUTHENTIC_HADITH("authentic_hadith", "أحاديث صحيحة");

    companion object {
        fun fromId(rawId: String?): IslamicMessageCategory {
            return entries.firstOrNull { it.id == rawId } ?: DUAS
        }
    }
}

data class IslamicMessageItem(
    val id: String,
    val category: IslamicMessageCategory,
    val text: String,
    val attribution: String = "",
    val source: String = "offline"
) {
    fun toShareableText(): String {
        val cleanText = text.trim()
        return if (attribution.isNotBlank()) {
            "$cleanText\n— $attribution\n\n(مشاركة من تطبيق محرابي)"
        } else {
            "$cleanText\n\n(مشاركة من تطبيق محرابي)"
        }
    }
}
