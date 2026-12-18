package com.example

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.example.data.OfflineQuranDatabase
import com.example.data.local.AppDiagnosticLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MihrabiApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        AppDiagnosticLogger.init(this)
        AppDiagnosticLogger.logLifecycle("بدء التطبيق (onCreate)")

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

            override fun onActivityStarted(activity: Activity) {
                if (startedActivities == 0) {
                    AppDiagnosticLogger.logLifecycle("الواجهة في المقدمة (Foreground)")
                    AppDiagnosticLogger.startJankMonitor()
                }
                startedActivities++
            }

            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}

            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                if (startedActivities == 0) {
                    AppDiagnosticLogger.stopJankMonitor()
                    AppDiagnosticLogger.logLifecycle("الواجهة في الخلفية (Background)")
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })

        // Pre-warm the unified 6,236-verse offline Quran database in the background
        appScope.launch {
            OfflineQuranDatabase.ensureLoaded(this@MihrabiApplication)
        }
    }
}
