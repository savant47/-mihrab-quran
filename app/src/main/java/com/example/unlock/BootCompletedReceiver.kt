package com.example.unlock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import com.example.data.local.AppDiagnosticLogger
import com.example.permissions.OemAutostartHelper

data class BootRestartDecision(
    val shouldStart: Boolean,
    val reason: String
)

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val sdk = Build.VERSION.SDK_INT
        val userUnlocked = isUserUnlocked(context)
        if (!userUnlocked) {
            // Do not access credential-encrypted SharedPreferences or filesDir during Direct Boot.
            Log.i(
                TAG,
                "[BOOT] action=$action sdk=$sdk userUnlocked=false result=skipped(locked)"
            )
            return
        }

        val overlayEnabled = UnlockAyahPreferences.isEnabled(context)
        val canDrawOverlays = if (sdk >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
        val ignoringBattery = OemAutostartHelper.isBatteryOptimizationIgnored(context)

        val decision = evaluateRestartEligibility(
            action = action,
            userUnlocked = true,
            overlayEnabled = overlayEnabled,
            canDrawOverlays = canDrawOverlays
        )

        val resultLabel = if (decision.shouldStart) {
            UnlockAyahOverlayService.startServiceFromBoot(context)
        } else {
            "skipped(${decision.reason})"
        }

        val summary = "action=$action sdk=$sdk overlayEnabled=$overlayEnabled " +
            "canDrawOverlays=$canDrawOverlays ignoringBattery=$ignoringBattery result=$resultLabel"

        Log.i(TAG, "[BOOT] $summary")
        AppDiagnosticLogger.logEvent(
            category = "BOOT",
            title = "[BOOT] $action -> $resultLabel",
            details = summary
        )
    }

    private fun isUserUnlocked(context: Context): Boolean {
        return try {
            val um = context.getSystemService(Context.USER_SERVICE) as? UserManager
            um?.isUserUnlocked ?: true
        } catch (_: Exception) {
            true
        }
    }

    companion object {
        private const val TAG = "UnlockBootReceiver"

        const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        const val ACTION_HTC_QUICKBOOT_POWERON = "com.htc.intent.action.QUICKBOOT_POWERON"

        val SUPPORTED_ACTIONS: Set<String> = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_USER_UNLOCKED,
            ACTION_QUICKBOOT_POWERON,
            ACTION_HTC_QUICKBOOT_POWERON,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )

        fun evaluateRestartEligibility(
            action: String?,
            userUnlocked: Boolean,
            overlayEnabled: Boolean,
            canDrawOverlays: Boolean
        ): BootRestartDecision {
            if (action == null || action !in SUPPORTED_ACTIONS) {
                return BootRestartDecision(shouldStart = false, reason = "unsupported_action")
            }
            if (!userUnlocked) {
                return BootRestartDecision(shouldStart = false, reason = "locked")
            }
            if (!overlayEnabled) {
                return BootRestartDecision(shouldStart = false, reason = "overlay_disabled")
            }
            if (!canDrawOverlays) {
                return BootRestartDecision(shouldStart = false, reason = "missing_overlay_permission")
            }
            return BootRestartDecision(shouldStart = true, reason = "eligible")
        }
    }
}
