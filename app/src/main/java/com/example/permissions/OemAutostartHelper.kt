package com.example.permissions

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

data class OemIntentSpec(
    val packageName: String,
    val className: String,
    val label: String = ""
)

object OemAutostartHelper {

    const val ACTION_MIUI_APP_PERM_EDITOR = "miui.intent.action.APP_PERM_EDITOR"

    val AUTOSTART_CANDIDATES: List<OemIntentSpec> = listOf(
        // Xiaomi / Redmi / POCO (MIUI & HyperOS)
        OemIntentSpec(
            packageName = "com.miui.securitycenter",
            className = "com.miui.permcenter.autostart.AutoStartManagementActivity",
            label = "Xiaomi/MIUI"
        ),
        // Oppo / Realme / OnePlus (ColorOS & OxygenOS)
        OemIntentSpec(
            packageName = "com.coloros.safecenter",
            className = "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            label = "ColorOS"
        ),
        OemIntentSpec(
            packageName = "com.coloros.safecenter",
            className = "com.coloros.safecenter.startupapp.StartupAppListActivity",
            label = "ColorOS"
        ),
        OemIntentSpec(
            packageName = "com.oplus.safecenter",
            className = "com.oplus.safecenter.permission.startup.StartupAppListActivity",
            label = "Oplus"
        ),
        OemIntentSpec(
            packageName = "com.oplus.safecenter",
            className = "com.oplus.safecenter.startupapp.StartupAppListActivity",
            label = "Oplus"
        ),
        OemIntentSpec(
            packageName = "com.oppo.safe",
            className = "com.oppo.safe.permission.startup.StartupAppListActivity",
            label = "OPPO"
        ),
        // Vivo (FuntouchOS / OriginOS)
        OemIntentSpec(
            packageName = "com.iqoo.secure",
            className = "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
            label = "Vivo"
        ),
        OemIntentSpec(
            packageName = "com.iqoo.secure",
            className = "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            label = "Vivo"
        ),
        OemIntentSpec(
            packageName = "com.vivo.permissionmanager",
            className = "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            label = "Vivo"
        ),
        // Huawei / Honor (EMUI / MagicOS)
        OemIntentSpec(
            packageName = "com.huawei.systemmanager",
            className = "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            label = "Huawei/Honor"
        ),
        OemIntentSpec(
            packageName = "com.huawei.systemmanager",
            className = "com.huawei.systemmanager.optimize.process.ProtectActivity",
            label = "Huawei/Honor"
        ),
        // Samsung (One UI)
        OemIntentSpec(
            packageName = "com.samsung.android.lool",
            className = "com.samsung.android.sm.battery.ui.BatteryActivity",
            label = "Samsung"
        ),
        OemIntentSpec(
            packageName = "com.samsung.android.lool",
            className = "com.samsung.android.sm.ui.battery.BatteryActivity",
            label = "Samsung"
        ),
        OemIntentSpec(
            packageName = "com.samsung.android.sm",
            className = "com.samsung.android.sm.ui.battery.BatteryActivity",
            label = "Samsung"
        )
    )

    internal fun resolveFirstAvailableSpec(
        candidates: List<OemIntentSpec>,
        canResolve: (OemIntentSpec) -> Boolean
    ): OemIntentSpec? {
        return candidates.firstOrNull(canResolve)
    }

    internal fun buildAppDetailsIntent(packageName: String): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun isXiaomiOrMiuiDevice(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        fingerprint: String = Build.FINGERPRINT.orEmpty()
    ): Boolean {
        val m = manufacturer.lowercase()
        val b = brand.lowercase()
        val f = fingerprint.lowercase()
        return m.contains("xiaomi") ||
            m.contains("redmi") ||
            m.contains("poco") ||
            b.contains("xiaomi") ||
            b.contains("redmi") ||
            b.contains("poco") ||
            f.contains("miui") ||
            f.contains("hyperos")
    }

    fun isMiuiPermissionEditorAvailable(context: Context): Boolean {
        if (isXiaomiOrMiuiDevice()) return true
        return try {
            val intent = Intent(ACTION_MIUI_APP_PERM_EDITOR).apply {
                putExtra("extra_pkgname", context.packageName)
            }
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
        } catch (_: Exception) {
            false
        }
    }

    fun findAutostartSpec(context: Context): OemIntentSpec? {
        val pm = context.packageManager
        return resolveFirstAvailableSpec(AUTOSTART_CANDIDATES) { spec ->
            try {
                val intent = Intent().apply {
                    component = ComponentName(spec.packageName, spec.className)
                }
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
            } catch (_: Exception) {
                false
            }
        }
    }

    fun hasDedicatedAutostartSettings(context: Context): Boolean {
        return findAutostartSpec(context) != null
    }

    fun resolveAutostartIntent(context: Context): Intent {
        val matched = findAutostartSpec(context)
        return if (matched != null) {
            Intent().apply {
                component = ComponentName(matched.packageName, matched.className)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            buildAppDetailsIntent(context.packageName)
        }
    }

    fun openAutostartSettings(context: Context): Boolean {
        val intent = resolveAutostartIntent(context)
        return if (safeStartActivity(context, intent)) {
            true
        } else {
            safeStartActivity(context, buildAppDetailsIntent(context.packageName))
        }
    }

    fun openMiuiBackgroundPopupSettings(context: Context): Boolean {
        val explicitIntent = Intent(ACTION_MIUI_APP_PERM_EDITOR).apply {
            setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.permissions.PermissionsEditorActivity"
            )
            putExtra("extra_pkgname", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (safeStartActivity(context, explicitIntent)) return true

        val genericIntent = Intent(ACTION_MIUI_APP_PERM_EDITOR).apply {
            putExtra("extra_pkgname", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (safeStartActivity(context, genericIntent)) return true

        return safeStartActivity(context, buildAppDetailsIntent(context.packageName))
    }

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (_: Exception) {
            true
        }
    }

    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val requestIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (safeStartActivity(context, requestIntent)) return true

        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (safeStartActivity(context, listIntent)) return true

        return safeStartActivity(context, buildAppDetailsIntent(context.packageName))
    }

    private fun safeStartActivity(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
