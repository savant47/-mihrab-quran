package com.example.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesFormatterTest {

    @Test
    fun stripsMarkdownAndFiltersBoilerplate() {
        val raw = """
            ### ✨ الجديد في هذا الإصدار
            - إضافة **شاشة الصلاحيات** الذكية مع `POST_NOTIFICATIONS`
            * دعم نافذة فتح الشاشة
            - debug.keystore.base64 loaded successfully
            - SHA-256: abcdef0123456789abcdef0123456789abcdef0123456789
            ### 🕌 إصدار رسمي لتطبيق محرابي (Release APK) - الإصدار `v1.0.29`
            - **نوع النسخة:** نسخة Release موقعة (`assembleRelease`).
            - **التحميل المباشر:** من قسم Assets أدناه.
        """.trimIndent()

        val bullets = ReleaseNotesFormatter.formatToBullets(raw)
        assertEquals(2, bullets.size)
        assertEquals("إضافة شاشة الصلاحيات الذكية مع POST_NOTIFICATIONS", bullets[0])
        assertEquals("دعم نافذة فتح الشاشة", bullets[1])

        val display = ReleaseNotesFormatter.formatAsDisplayText(raw)
        assertTrue(display.contains("• إضافة شاشة الصلاحيات الذكية"))
        assertFalse(display.contains("debug.keystore"))
        assertFalse(display.contains("###"))
        assertFalse(display.contains("**"))
        assertFalse(display.contains("`"))
    }
}
