package com.example.unlock

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootCompletedReceiverTest {

    @Test
    fun eligibleActions_startOnlyWhenUnlockedEnabledAndOverlayGranted() {
        val eligibleActions = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_USER_UNLOCKED,
            BootCompletedReceiver.ACTION_QUICKBOOT_POWERON,
            BootCompletedReceiver.ACTION_HTC_QUICKBOOT_POWERON,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )

        for (action in eligibleActions) {
            val decision = BootCompletedReceiver.evaluateRestartEligibility(
                action = action,
                userUnlocked = true,
                overlayEnabled = true,
                canDrawOverlays = true
            )
            assertTrue("Expected start for $action", decision.shouldStart)
            assertEquals("eligible", decision.reason)
        }
    }

    @Test
    fun skipsWhenLockedBeforeFirstUnlock() {
        val decision = BootCompletedReceiver.evaluateRestartEligibility(
            action = Intent.ACTION_LOCKED_BOOT_COMPLETED,
            userUnlocked = false,
            overlayEnabled = true,
            canDrawOverlays = true
        )
        assertFalse(decision.shouldStart)
        assertEquals("locked", decision.reason)
    }

    @Test
    fun skipsWhenOverlayDisabled() {
        val decision = BootCompletedReceiver.evaluateRestartEligibility(
            action = Intent.ACTION_BOOT_COMPLETED,
            userUnlocked = true,
            overlayEnabled = false,
            canDrawOverlays = true
        )
        assertFalse(decision.shouldStart)
        assertEquals("overlay_disabled", decision.reason)
    }

    @Test
    fun skipsWhenOverlayPermissionMissing() {
        val decision = BootCompletedReceiver.evaluateRestartEligibility(
            action = Intent.ACTION_MY_PACKAGE_REPLACED,
            userUnlocked = true,
            overlayEnabled = true,
            canDrawOverlays = false
        )
        assertFalse(decision.shouldStart)
        assertEquals("missing_overlay_permission", decision.reason)
    }

    @Test
    fun skipsUnsupportedOrNullAction() {
        val nullDecision = BootCompletedReceiver.evaluateRestartEligibility(
            action = null,
            userUnlocked = true,
            overlayEnabled = true,
            canDrawOverlays = true
        )
        assertFalse(nullDecision.shouldStart)
        assertEquals("unsupported_action", nullDecision.reason)

        val unknownDecision = BootCompletedReceiver.evaluateRestartEligibility(
            action = "com.example.UNRELATED_ACTION",
            userUnlocked = true,
            overlayEnabled = true,
            canDrawOverlays = true
        )
        assertFalse(unknownDecision.shouldStart)
        assertEquals("unsupported_action", unknownDecision.reason)
    }
}
