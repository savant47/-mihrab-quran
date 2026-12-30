package com.example

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.example.data.local.AppDiagnosticLogger

class MihrabiApplication : Application() {

    companion object {
        @Volatile
        var isAppInForeground: Boolean = false
    }

    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        AppDiagnosticLogger.init(this)
        AppDiagnosticLogger.logLifecycle("بدء التطبيق (onCreate)")

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

            override fun onActivityStarted(activity: Activity) {
                if (startedActivities == 0) {
                    isAppInForeground = true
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
                    isAppInForeground = false
                    AppDiagnosticLogger.stopJankMonitor()
                    AppDiagnosticLogger.logLifecycle("الواجهة في الخلفية (Background)")
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })

        // Keep startup fast and memory usage lean: OfflineQuranDatabase is loaded lazily
        // on Dispatchers.IO when the user opens the Mushaf, Search, Camera, or Reflections.
    }
}
