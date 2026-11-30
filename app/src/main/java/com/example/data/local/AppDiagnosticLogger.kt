package com.example.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class DiagnosticLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val category: String, // "CLICK", "MUSHAF", "FONT", "AUDIO", "DOWNLOAD", "NAV", "ERROR"
    val title: String,
    val details: String
) {
    val formattedTime: String
        get() = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(timestampMillis))

    val formattedDateTime: String
        get() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(timestampMillis))
}

object AppDiagnosticLogger {
    private const val PREFS_NAME = "mihrabi_diagnostic_logs_prefs"
    private const val KEY_LOGS_JSON = "diagnostic_logs_json"
    private const val MAX_ENTRIES = 300

    private val idCounter = AtomicLong(System.currentTimeMillis())
    private val _logs = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val logs: StateFlow<List<DiagnosticLogEntry>> = _logs.asStateFlow()

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            loadPersistedLogs()
            installUncaughtExceptionLogger()
            initialized = true
            logEvent("SYSTEM", "بدء تشغيل سجل التشخيص", "تم تفعيل رصد النقرات والأعطال داخل التطبيق")
        }
    }

    private fun installUncaughtExceptionLogger() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                logError(
                    source = "UncaughtException (${thread.name})",
                    error = throwable.localizedMessage ?: throwable.javaClass.simpleName,
                    throwable = throwable
                )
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
            title = "التحميل أوفلاين: $action",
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
        val stackSnippet = throwable?.stackTrace?.take(5)?.joinToString("\n") {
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

    @Synchronized
    private fun appendEntry(category: String, title: String, details: String) {
        val entry = DiagnosticLogEntry(
            id = idCounter.incrementAndGet(),
            timestampMillis = System.currentTimeMillis(),
            category = category,
            title = title,
            details = details
        )
        val updated = listOf(entry) + _logs.value.take(MAX_ENTRIES - 1)
        _logs.value = updated
        persistLogs(updated)
    }

    @Synchronized
    fun clearLogs(context: Context? = null) {
        if (context != null && appContext == null) {
            appContext = context.applicationContext
        }
        _logs.value = emptyList()
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.remove(KEY_LOGS_JSON)
            ?.apply()
        logEvent("SYSTEM", "تم مسح السجل", "تم تصفير سجل النقرات والأعطال يدوياً")
    }

    fun exportLogsAsText(): String {
        val current = _logs.value
        if (current.isEmpty()) return "لا توجد سجلات محفوظة حالياً."
        return buildString {
            appendLine("=== سجل رصد النقرات والأعطال (تطبيق محرابي) ===")
            appendLine("عدد الأحداث المسجلة: ${current.size}")
            appendLine("وقت التصدير: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine("------------------------------------------------")
            current.forEach { item ->
                appendLine("[${item.formattedDateTime}] [${item.category}] ${item.title}")
                if (item.details.isNotBlank()) {
                    appendLine("   التفاصيل: ${item.details}")
                }
            }
        }
    }

    private fun loadPersistedLogs() {
        val ctx = appContext ?: return
        try {
            val raw = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LOGS_JSON, null) ?: return
            val arr = JSONArray(raw)
            val parsed = mutableListOf<DiagnosticLogEntry>()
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
            _logs.value = parsed.take(MAX_ENTRIES)
        } catch (_: Exception) {
        }
    }

    private fun persistLogs(entries: List<DiagnosticLogEntry>) {
        val ctx = appContext ?: return
        try {
            val arr = JSONArray()
            entries.take(MAX_ENTRIES).forEach { entry ->
                val obj = JSONObject()
                obj.put("id", entry.id)
                obj.put("ts", entry.timestampMillis)
                obj.put("cat", entry.category)
                obj.put("title", entry.title)
                obj.put("details", entry.details)
                arr.put(obj)
            }
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LOGS_JSON, arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }
}
