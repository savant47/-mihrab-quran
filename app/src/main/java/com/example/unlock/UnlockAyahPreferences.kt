package com.example.unlock

import android.content.Context

object UnlockAyahPreferences {
    private const val PREFS_NAME = "mihrabi_unlock_ayah_prefs"
    private const val KEY_ENABLED = "unlock_ayah_enabled"
    private const val KEY_COOLDOWN_MINUTES = "unlock_ayah_cooldown_minutes"
    private const val KEY_LAST_SHOWN_MILLIS = "unlock_ayah_last_shown_millis"
    private const val KEY_USE_CUSTOM_INTERVAL = "unlock_ayah_use_custom_interval"

    val presetCooldownMinutes = listOf(
        0 to "كل فتح",
        15 to "15 دقيقة",
        30 to "30 دقيقة",
        60 to "ساعة",
        180 to "3 ساعات",
        360 to "6 ساعات",
        720 to "12 ساعة"
    )

    fun isEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun getCooldownMinutes(context: Context): Int {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_COOLDOWN_MINUTES, UnlockKhatmaCardResolver.DEFAULT_COOLDOWN_MINUTES)
    }

    fun getCooldownMillis(context: Context): Long {
        return getCooldownMinutes(context).toLong() * 60_000L
    }

    fun setCooldownMinutes(context: Context, minutes: Int, isCustom: Boolean = false) {
        val safeMinutes = if (isCustom) {
            UnlockKhatmaCardResolver.clampCustomCooldownMinutes(minutes)
        } else {
            minutes.coerceIn(0, UnlockKhatmaCardResolver.MAX_CUSTOM_COOLDOWN_MINUTES)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_COOLDOWN_MINUTES, safeMinutes)
            .putBoolean(KEY_USE_CUSTOM_INTERVAL, isCustom)
            .apply()
    }

    fun isCustomInterval(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_USE_CUSTOM_INTERVAL, false)
    }

    fun getLastShownMillis(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_SHOWN_MILLIS, 0L)
    }

    fun markShownOrDismissedNow(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SHOWN_MILLIS, nowMillis)
            .commit()
    }

    fun formatCooldownLabel(minutes: Int): String {
        return when {
            minutes <= 0 -> "كل فتح"
            minutes < 60 -> "$minutes دقيقة"
            minutes % 60 == 0 -> {
                val hours = minutes / 60
                when (hours) {
                    1 -> "ساعة"
                    2 -> "ساعتان"
                    in 3..10 -> "$hours ساعات"
                    else -> "$hours ساعة"
                }
            }
            else -> {
                val h = minutes / 60
                val m = minutes % 60
                "$h س و$m د"
            }
        }
    }
}
