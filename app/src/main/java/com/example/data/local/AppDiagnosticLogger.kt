package com.example.data.local

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class DiagnosticLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val category: String, // "CLICK", "MUSHAF", "FONT", "AUDIO", "DOWNLOAD", "NAV", "LIFECYCLE", "PERF", "JANK", "ERROR", "CRASH", "SYSTEM"
    val title: String,
    val details: String
) {
    val formattedTime: String
        get() = AppDiagnosticLogger.formatTime(timestampMillis)

    val formattedDateTime: String
        get() = AppDiagnosticLogger.formatDateTime(timestampMillis)
}

object AppDiagnosticLogger {
    private const val LEGACY_PREFS_NAME = "mihrabi_diagnostic_logs_prefs"
    private const val LEGACY_KEY_LOGS_JSON = "diagnostic_logs_json"
    private const val LOG_FILE_NAME = "diagnostic_logs_v2.json"
    private const val MAX_ENTRIES = 600
    private const val FLUSH_DEBOUNCE_MS = 800L
    private const val JANK_THRESHOLD_MS = 100L
    private const val JANK_THROTTLE_MS = 2000L

    private val idCounter = AtomicLong(System.currentTimeMillis())
    private val ringBuffer = ArrayDeque<DiagnosticLogEntry>(MAX_ENTRIES + 8)
    private val bufferLock = Any()

    private val _logs = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val logs: StateFlow<List<DiagnosticLogEntry>> = _logs.asStateFlow()

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingFlushJob: Job? = null

    private val timeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }
    private val dateTimeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }
    private val exportDateFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    }

    internal fun formatTime(timestampMillis: Long): String {
        return timeFormatter.get()?.format(Date(timestampMillis)) ?: ""
    }

    internal fun formatDateTime(timestampMillis: Long): String {
        return dateTimeFormatter.get()?.format(Date(timestampMillis)) ?: ""
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var activeScreenName: String = "الرئيسية"

    @Volatile
    private var isJankMonitorRunning = false

    private var lastFrameNanos: Long = 0L
    private var lastJankLoggedAtMs: Long = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isJankMonitorRunning) return
            val prev = lastFrameNanos
            lastFrameNanos = frameTimeNanos
            if (prev > 0L) {
                val frameDurationMs = (frameTimeNanos - prev) / 1_000_000L
                if (frameDurationMs > JANK_THRESHOLD_MS) {
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastJankLoggedAtMs >= JANK_THROTTLE_MS) {
                        lastJankLoggedAtMs = nowMs
                        logJank(
                            screen = activeScreenName,
                            durationMs = frameDurationMs,
                            details = "تباطؤ إطار UI (${frameDurationMs}ms) • الذاكرة: ${getHeapSummary()}"
                        )
                    }
                }
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            installUncaughtExceptionLogger()
            initialized = true
        }
        // Load persisted logs strictly off the main thread
        ioScope.launch {
            loadPersistedLogsFromDisk()
        }
        logEvent(
            category = "SYSTEM",
            title = "بدء تشغيل سجل التشخيص",
            details = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • ${getHeapSummary()}"
        )
    }

    fun setActiveScreen(screenName: String) {
        activeScreenName = screenName
    }

    fun startJankMonitor() {
        Handler(Looper.getMainLooper()).post {
            if (isJankMonitorRunning) return@post
            isJankMonitorRunning = true
            lastFrameNanos = 0L
            try {
                Choreographer.getInstance().postFrameCallback(frameCallback)
            } catch (_: Exception) {
                isJankMonitorRunning = false
            }
        }
    }

    fun stopJankMonitor() {
        Handler(Looper.getMainLooper()).post {
            isJankMonitorRunning = false
            lastFrameNanos = 0L
            try {
                Choreographer.getInstance().removeFrameCallback(frameCallback)
            } catch (_: Exception) {
            }
        }
    }

    fun getHeapSummary(): String {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val maxMb = rt.maxMemory() / (1024L * 1024L)
        return "${usedMb}/${maxMb} MB"
    }

    private fun installUncaughtExceptionLogger() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                logCrash(thread.name, throwable)
                // Flush synchronously only when process is about to terminate
                flushSyncInternal()
            } catch (_: Exception) {
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun logClick(screen: String, element: String, details: String = "") {
        appendEntry(
            category = "CLICK",
            title = "نقرة [$screen]: $element",
            details = details
        )
    }

    fun logMushaf(action: String, details: String = "") {
        appendEntry(
            category = "MUSHAF",
            title = "المصحف: $action",
            details = details
        )
    }

    fun logFont(action: String, details: String = "") {
        appendEntry(
            category = "FONT",
            title = "حجم الخط: $action",
            details = details
        )
    }

    fun logAudio(action: String, details: String = "") {
        appendEntry(
            category = "AUDIO",
            title = "الصوت: $action",
            details = details
        )
    }

    fun logDownload(action: String, details: String = "") {
        appendEntry(
            category = "DOWNLOAD",
            title = "التحميل: $action",
            details = details
        )
    }

    fun logNav(screen: String, details: String = "") {
        activeScreenName = screen
        appendEntry(
            category = "NAV",
            title = "انتقال إلى [$screen]",
            details = if (details.isBlank()) "الذاكرة: ${getHeapSummary()}" else "$details • الذاكرة: ${getHeapSummary()}"
        )
    }

    fun logLifecycle(event: String, details: String = "") {
        appendEntry(
            category = "LIFECYCLE",
            title = "دورة التطبيق: $event",
            details = if (details.isBlank()) "الذاكرة: ${getHeapSummary()}" else "$details • الذاكرة: ${getHeapSummary()}"
        )
    }

    fun logPerf(metric: String, details: String = "") {
        appendEntry(
            category = "PERF",
            title = "أداء: $metric",
            details = details
        )
    }

    fun logJank(screen: String, durationMs: Long, details: String = "") {
        appendEntry(
            category = "JANK",
            title = "تقطيع إطار [$screen]: ${durationMs}ms",
            details = details
        )
    }

    fun logCrash(threadName: String, throwable: Throwable) {
        val stackSnippet = throwable.stackTrace.take(12).joinToString("\n") {
            "at ${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})"
        }
        val details = buildString {
            append("Thread: $threadName • ")
            append(throwable.javaClass.name)
            append(": ")
            append(throwable.localizedMessage ?: "No message")
            if (stackSnippet.isNotBlank()) {
                append("\n")
                append(stackSnippet)
            }
        }
        appendEntry(
            category = "CRASH",
            title = "انهيار غير متوقع [${throwable.javaClass.simpleName}]",
            details = details
        )
    }

    fun logEvent(category: String, title: String, details: String = "") {
        appendEntry(
            category = category,
            title = title,
            details = details
        )
    }

    fun logError(source: String, error: String, throwable: Throwable? = null) {
        val stackSnippet = throwable?.stackTrace?.take(6)?.joinToString("\n") {
            "at ${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})"
        }.orEmpty()
        val combinedDetails = buildString {
            append(error)
            if (stackSnippet.isNotBlank()) {
                append("\n")
                append(stackSnippet)
            }
        }
        appendEntry(
            category = "ERROR",
            title = "خطأ [$source]",
            details = combinedDetails
        )
    }

    private fun appendEntry(category: String, title: String, details: String) {
        val entry = DiagnosticLogEntry(
            id = idCounter.incrementAndGet(),
            timestampMillis = System.currentTimeMillis(),
            category = category,
            title = title,
            details = details
        )
        val snapshot = synchronized(bufferLock) {
            ringBuffer.addFirst(entry)
            while (ringBuffer.size > MAX_ENTRIES) {
                ringBuffer.removeLast()
            }
            ringBuffer.toList()
        }
        _logs.value = snapshot
        scheduleAsyncFlush()
    }

    private fun scheduleAsyncFlush() {
        pendingFlushJob?.cancel()
        pendingFlushJob = ioScope.launch {
            delay(FLUSH_DEBOUNCE_MS)
            flushSyncInternal()
        }
    }

    fun clearLogs(context: Context? = null) {
        if (context != null && appContext == null) {
            appContext = context.applicationContext
        }
        synchronized(bufferLock) {
            ringBuffer.clear()
        }
        _logs.value = emptyList()
        ioScope.launch {
            try {
                val ctx = appContext
                if (ctx != null) {
                    File(ctx.filesDir, LOG_FILE_NAME).delete()
                    ctx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .remove(LEGACY_KEY_LOGS_JSON)
                        .apply()
                }
            } catch (_: Exception) {
            }
        }
        logEvent("SYSTEM", "تم مسح السجل", "تم تصفير سجل التشخيص والأداء يدوياً")
    }

    fun exportLogsAsText(): String {
        val current = _logs.value
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val maxMb = rt.maxMemory() / (1024L * 1024L)
        return buildString {
            appendLine("=== سجل التشخيص والأداء الشامل (تطبيق محرابي) ===")
            appendLine("الإصدار: v${BuildConfig.VERSION_NAME} (versionCode=${BuildConfig.VERSION_CODE}) • ${BuildConfig.APPLICATION_ID}")
            appendLine("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("الذاكرة (Heap): ${usedMb} MB / ${maxMb} MB")
            appendLine("الشاشة النشطة: $activeScreenName")
            appendLine("عدد الأحداث المسجلة: ${current.size}")
            appendLine("وقت التصدير: ${exportDateFormatter.get()?.format(Date()) ?: ""}")
            appendLine("------------------------------------------------")
            if (current.isEmpty()) {
                appendLine("لا توجد سجلات محفوظة حالياً.")
            } else {
                current.forEach { item ->
                    appendLine("[${item.formattedDateTime}] [${item.category}] ${item.title}")
                    if (item.details.isNotBlank()) {
                        appendLine("   التفاصيل: ${item.details}")
                    }
                }
            }
        }
    }

    private fun loadPersistedLogsFromDisk() {
        val ctx = appContext ?: return
        try {
            val file = File(ctx.filesDir, LOG_FILE_NAME)
            val raw = when {
                file.exists() && file.length() > 2L -> file.readText(Charsets.UTF_8)
                else -> ctx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(LEGACY_KEY_LOGS_JSON, null)
            } ?: return

            val arr = JSONArray(raw)
            val parsed = ArrayList<DiagnosticLogEntry>(minOf(arr.length(), MAX_ENTRIES))
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parsed.add(
                    DiagnosticLogEntry(
                        id = obj.optLong("id", idCounter.incrementAndGet()),
                        timestampMillis = obj.optLong("ts", System.currentTimeMillis()),
                        category = obj.optString("cat", "INFO"),
                        title = obj.optString("title", ""),
                        details = obj.optString("details", "")
                    )
                )
            }
            val merged = synchronized(bufferLock) {
                val currentLive = ringBuffer.toList()
                val existingIds = currentLive.map { it.id }.toHashSet()
                for (old in parsed) {
                    if (ringBuffer.size >= MAX_ENTRIES) break
                    if (existingIds.add(old.id)) {
                        ringBuffer.addLast(old)
                    }
                }
                ringBuffer.toList()
            }
            _logs.value = merged
        } catch (_: Exception) {
        }
    }

    private fun flushSyncInternal() {
        val ctx = appContext ?: return
        val entries = synchronized(bufferLock) {
            ringBuffer.toList()
        }
        try {
            val arr = JSONArray()
            for (entry in entries) {
                val obj = JSONObject()
                obj.put("id", entry.id)
                obj.put("ts", entry.timestampMillis)
                obj.put("cat", entry.category)
                obj.put("title", entry.title)
                obj.put("details", entry.details)
                arr.put(obj)
            }
            val target = File(ctx.filesDir, LOG_FILE_NAME)
            val tmp = File(ctx.filesDir, "$LOG_FILE_NAME.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }
}
