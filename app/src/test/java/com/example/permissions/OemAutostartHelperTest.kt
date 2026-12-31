package com.example.permissions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OemAutostartHelperTest {

    @Test
    fun resolveFirstAvailableSpec_returnsFirstResolvableCandidate() {
        val resolved = OemAutostartHelper.resolveFirstAvailableSpec(
            candidates = OemAutostartHelper.AUTOSTART_CANDIDATES,
            canResolve = { it.packageName == "com.coloros.safecenter" }
        )
        assertEquals("com.coloros.safecenter", resolved?.packageName)
    }

    @Test
    fun resolveFirstAvailableSpec_returnsNullWhenNoneInstalled() {
        val resolved = OemAutostartHelper.resolveFirstAvailableSpec(
            candidates = OemAutostartHelper.AUTOSTART_CANDIDATES,
            canResolve = { false }
        )
        assertNull(resolved)
    }

    @Test
    fun autostartCandidates_includeMajorOems() {
        val packages = OemAutostartHelper.AUTOSTART_CANDIDATES.map { it.packageName }.toSet()
        assertTrue(packages.contains("com.miui.securitycenter"))
        assertTrue(packages.contains("com.coloros.safecenter"))
        assertTrue(packages.contains("com.oplus.safecenter"))
        assertTrue(packages.contains("com.iqoo.secure"))
        assertTrue(packages.contains("com.vivo.permissionmanager"))
        assertTrue(packages.contains("com.huawei.systemmanager"))
        assertTrue(packages.contains("com.samsung.android.lool"))
        assertTrue(packages.contains("com.samsung.android.sm"))
    }

    @Test
    fun isXiaomiOrMiuiDevice_detectsXiaomiRedmiPocoAndHyperOs() {
        assertTrue(OemAutostartHelper.isXiaomiOrMiuiDevice(manufacturer = "Xiaomi", brand = "Redmi", fingerprint = ""))
        assertTrue(OemAutostartHelper.isXiaomiOrMiuiDevice(manufacturer = "Xiaomi", brand = "POCO", fingerprint = ""))
        assertTrue(OemAutostartHelper.isXiaomiOrMiuiDevice(manufacturer = "Other", brand = "Other", fingerprint = "device/hyperos/14"))
        assertFalse(OemAutostartHelper.isXiaomiOrMiuiDevice(manufacturer = "Samsung", brand = "samsung", fingerprint = "oneui/14"))
    }
}
