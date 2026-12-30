package com.example.messages

import java.util.Calendar

/**
 * Pure, unit-testable scheduling & merging helpers for Islamic messages.
 */
object IslamicMessagesScheduleHelper {

    /**
     * Returns true from Thursday 18:00 (مغرب الخميس) through Friday 19:00 (مغرب الجمعة).
     */
    fun isFridayWindow(calendar: Calendar): Boolean {
        val day = calendar.get(Calendar.DAY_OF_WEEK)
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        return when (day) {
            Calendar.THURSDAY -> hour >= 18
            Calendar.FRIDAY -> hour < 19
            else -> false
        }
    }

    /**
     * Returns the default category to highlight on the Home screen.
     */
    fun defaultCategory(calendar: Calendar = Calendar.getInstance()): IslamicMessageCategory {
        return if (isFridayWindow(calendar)) {
            IslamicMessageCategory.FRIDAY
        } else {
            IslamicMessageCategory.FAMILY
        }
    }

    /**
     * Merges offline and remote/online messages, deduplicating by `id`.
     * Remote/online messages with a matching `id` override offline metadata safely;
     * new items are appended while preserving order.
     */
    fun mergeAndDeduplicateMessages(
        offline: List<IslamicMessageItem>,
        remote: List<IslamicMessageItem>
    ): List<IslamicMessageItem> {
        if (remote.isEmpty()) return offline.distinctBy { it.id }
        val byId = LinkedHashMap<String, IslamicMessageItem>()
        for (item in offline) {
            if (item.id.isNotBlank() && item.text.isNotBlank()) {
                byId[item.id] = item
            }
        }
        for (item in remote) {
            if (item.id.isNotBlank() && item.text.isNotBlank()) {
                byId[item.id] = item
            }
        }
        return byId.values.toList()
    }
}
