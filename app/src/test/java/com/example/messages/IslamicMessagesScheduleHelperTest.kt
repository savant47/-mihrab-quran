package com.example.messages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class IslamicMessagesScheduleHelperTest {

    private fun calendarFor(dayOfWeek: Int, hourOfDay: Int): Calendar {
        return Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, dayOfWeek)
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }
    }

    @Test
    fun fridayWindowMatchesThursdayEveningThroughFridayEvening() {
        val thursdayNight = calendarFor(Calendar.THURSDAY, 19)
        val fridayNoon = calendarFor(Calendar.FRIDAY, 12)
        val saturdayNoon = calendarFor(Calendar.SATURDAY, 12)
        val wednesdayNoon = calendarFor(Calendar.WEDNESDAY, 12)

        assertTrue(IslamicMessagesScheduleHelper.isFridayWindow(thursdayNight))
        assertEquals(IslamicMessageCategory.FRIDAY, IslamicMessagesScheduleHelper.defaultCategory(thursdayNight))

        assertTrue(IslamicMessagesScheduleHelper.isFridayWindow(fridayNoon))
        assertEquals(IslamicMessageCategory.FRIDAY, IslamicMessagesScheduleHelper.defaultCategory(fridayNoon))

        assertFalse(IslamicMessagesScheduleHelper.isFridayWindow(saturdayNoon))
        assertFalse(IslamicMessagesScheduleHelper.isFridayWindow(wednesdayNoon))
    }

    @Test
    fun mergesAndDeduplicatesOfflineAndRemoteMessagesById() {
        val offline = listOf(
            IslamicMessageItem("m1", IslamicMessageCategory.FRIDAY, "رسالة قديمة"),
            IslamicMessageItem("m2", IslamicMessageCategory.FAMILY, "رسالة عائلية")
        )
        val remote = listOf(
            IslamicMessageItem("m1", IslamicMessageCategory.FRIDAY, "رسالة محدثة", source = "remote"),
            IslamicMessageItem("m3", IslamicMessageCategory.DUAS, "دعاء جديد", source = "remote")
        )

        val merged = IslamicMessagesScheduleHelper.mergeAndDeduplicateMessages(offline, remote)
        assertEquals(3, merged.size)
        assertEquals("رسالة محدثة", merged.first { it.id == "m1" }.text)
        assertEquals("رسالة عائلية", merged.first { it.id == "m2" }.text)
        assertEquals("دعاء جديد", merged.first { it.id == "m3" }.text)
    }
}
