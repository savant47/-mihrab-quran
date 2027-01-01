package com.example.unlock

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UnlockCardReadingSession(
    val timestampMillis: Long,
    val dateKey: String,
    val startSurah: Int,
    val startAyah: Int,
    val endSurah: Int,
    val endAyah: Int,
    val startSurahName: String,
    val endSurahName: String,
    val ayahCount: Int,
    val startPage: Int = 0,
    val endPage: Int = 0,
    val sourceLabel: String = ""
) {
    val surahName: String
        get() = when {
            startSurah == endSurah || endSurahName.isBlank() -> startSurahName
            startSurahName.isBlank() -> endSurahName
            else -> "$startSurahName ← $endSurahName"
        }

    val rangeLabelAr: String
        get() = when {
            startSurah == endSurah && startAyah == endAyah -> "آية $startAyah"
            startSurah == endSurah -> "آيات $startAyah ← $endAyah"
            else -> "$startSurahName $startAyah ← $endSurahName $endAyah"
        }

    val pageLabelAr: String
        get() = when {
            startPage > 0 && endPage > 0 && startPage != endPage -> "ص $startPage-$endPage"
            startPage > 0 -> "ص $startPage"
            endPage > 0 -> "ص $endPage"
            else -> ""
        }
}

data class UnlockCardDailyTotal(
    val dateKey: String,
    val ayahsCount: Int,
    val sessionsCount: Int
)

data class UnlockCardDayGroup(
    val dateKey: String,
    val total: UnlockCardDailyTotal,
    val sessions: List<UnlockCardReadingSession>
)

data class UnlockCardReadingLogSnapshot(
    val sessions: List<UnlockCardReadingSession> = emptyList(),
    val dailyTotals: Map<String, UnlockCardDailyTotal> = emptyMap(),
    val lifetimeAyahsCount: Int = 0,
    val lifetimeSessionsCount: Int = 0
) {
    fun todayStats(todayDateKey: String): UnlockCardDailyTotal {
        return dailyTotals[todayDateKey] ?: UnlockCardDailyTotal(todayDateKey, 0, 0)
    }

    fun todaySessions(todayDateKey: String): List<UnlockCardReadingSession> {
        return sessions
            .filter { it.dateKey == todayDateKey }
            .sortedByDescending { it.timestampMillis }
    }

    fun previousDays(todayDateKey: String): List<UnlockCardDailyTotal> {
        return dailyTotals.values
            .filter { it.dateKey != todayDateKey && (it.ayahsCount > 0 || it.sessionsCount > 0) }
            .sortedByDescending { it.dateKey }
    }

    /**
     * Groups all recorded sessions and daily totals by dateKey (newest day first),
     * while sorting sessions inside each day chronologically (oldest -> newest)
     * so users can review sequence and spot any missed ayah or jump easily.
     */
    fun groupedDays(todayDateKey: String): List<UnlockCardDayGroup> {
        val sessionsByDay = sessions.groupBy { it.dateKey }
        val allKeys = (dailyTotals.keys + sessionsByDay.keys + todayDateKey)
            .distinct()
            .sortedDescending()

        val result = ArrayList<UnlockCardDayGroup>(allKeys.size)
        for (dateKey in allKeys) {
            val daySessions = (sessionsByDay[dateKey] ?: emptyList())
                .sortedBy { it.timestampMillis }
            val fallbackTotal = UnlockCardDailyTotal(
                dateKey = dateKey,
                ayahsCount = daySessions.sumOf { it.ayahCount },
                sessionsCount = daySessions.size
            )
            val total = dailyTotals[dateKey] ?: fallbackTotal
            if (dateKey != todayDateKey && total.ayahsCount <= 0 && total.sessionsCount <= 0 && daySessions.isEmpty()) {
                continue
            }
            result.add(
                UnlockCardDayGroup(
                    dateKey = dateKey,
                    total = total,
                    sessions = daySessions
                )
            )
        }
        return result
    }
}

object UnlockCardReadingLogStorage {
    const val PREFS_NAME = "mihrabi_unlock_card_reading_log_prefs"
    private const val KEY_LOG_JSON = "unlock_card_reading_log_json"

    const val MAX_SESSIONS = 5000
    const val MAX_DAILY_DAYS = 365

    private val lock = Any()
    private val _snapshotFlow = MutableStateFlow(UnlockCardReadingLogSnapshot())
    @Volatile
    private var isInitialized = false

    fun currentDateKey(timestampMillis: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date(timestampMillis))
    }

    fun formatTimeAr(timestampMillis: Long): String {
        val sdf = SimpleDateFormat("h:mm", Locale.US)
        val hour24 = SimpleDateFormat("HH", Locale.US).format(Date(timestampMillis)).toIntOrNull() ?: 0
        val suffix = if (hour24 < 12) "ص" else "م"
        return "${sdf.format(Date(timestampMillis))} $suffix"
    }

    fun formatExactTimeAr(timestampMillis: Long): String {
        val date = Date(timestampMillis)
        val sdf = SimpleDateFormat("h:mm:ss", Locale.US)
        val hour24 = SimpleDateFormat("HH", Locale.US).format(date).toIntOrNull() ?: 0
        val suffix = if (hour24 < 12) "ص" else "م"
        return "${sdf.format(date)} $suffix"
    }

    /**
     * Computes the exact number of ayahs read between (startSurah:startAyah) and (endSurah:endAyah)
     * inclusive, accurately handling single ayah, same-Surah stepping, full short Surahs, and
     * cross-Surah stepping using [surahVerseCounts].
     */
    fun countAyahsInRange(
        startSurah: Int,
        startAyah: Int,
        endSurah: Int,
        endAyah: Int,
        surahVerseCounts: Map<Int, Int>
    ): Int {
        val sStart = startSurah.coerceIn(1, 114)
        val sEnd = endSurah.coerceIn(1, 114)
        val aStart = startAyah.coerceAtLeast(1)
        val aEnd = endAyah.coerceAtLeast(1)

        if (sEnd < sStart) return 1
        if (sStart == sEnd) {
            return if (aEnd >= aStart) (aEnd - aStart + 1) else 1
        }

        val firstSurahTotal = (surahVerseCounts[sStart] ?: aStart).coerceAtLeast(aStart)
        var total = (firstSurahTotal - aStart + 1)
        for (surahNum in (sStart + 1) until sEnd) {
            total += (surahVerseCounts[surahNum] ?: 0).coerceAtLeast(0)
        }
        total += aEnd
        return total.coerceAtLeast(1)
    }

    /**
     * Checks whether [candidate] represents the exact same ayah/range as the most recently
     * recorded session ([lastSession]). Used by the Loop/Duplicate Guard to prevent silently
     * recording the same ayah repeatedly when the user did not press "السابقة".
     */
    fun isDuplicateOfLastSession(
        lastSession: UnlockCardReadingSession?,
        candidate: UnlockCardReadingSession
    ): Boolean {
        if (lastSession == null) return false
        return lastSession.startSurah == candidate.startSurah &&
            lastSession.startAyah == candidate.startAyah &&
            lastSession.endSurah == candidate.endSurah &&
            lastSession.endAyah == candidate.endAyah
    }

    /**
     * Pure snapshot transition used by both runtime storage and JVM unit tests.
     * - When [skipIfDuplicateOfLast] is true and [session] matches the latest saved session,
     *   returns the unchanged snapshot (Pair<snapshot, wasSkipped=true>).
     */
    fun appendSessionToSnapshotGuarded(
        snapshot: UnlockCardReadingLogSnapshot,
        session: UnlockCardReadingSession,
        skipIfDuplicateOfLast: Boolean,
        maxSessions: Int = MAX_SESSIONS,
        maxDailyDays: Int = MAX_DAILY_DAYS
    ): Pair<UnlockCardReadingLogSnapshot, Boolean> {
        val lastSession = snapshot.sessions.maxByOrNull { it.timestampMillis }
        if (skipIfDuplicateOfLast && isDuplicateOfLastSession(lastSession, session)) {
            return snapshot to true
        }
        return appendSessionToSnapshot(snapshot, session, maxSessions, maxDailyDays) to false
    }

    /**
     * Pure snapshot transition used by both runtime storage and JVM unit tests.
     * - Keeps latest [maxSessions] session entries (newest first).
     * - Keeps latest [maxDailyDays] daily totals entries.
     * - Always preserves lifetime totals permanently even as old records rotate out.
     */
    fun appendSessionToSnapshot(
        snapshot: UnlockCardReadingLogSnapshot,
        session: UnlockCardReadingSession,
        maxSessions: Int = MAX_SESSIONS,
        maxDailyDays: Int = MAX_DAILY_DAYS
    ): UnlockCardReadingLogSnapshot {
        val safeAyahCount = session.ayahCount.coerceAtLeast(1)
        val normalizedSession = if (session.ayahCount == safeAyahCount) session else session.copy(ayahCount = safeAyahCount)

        val updatedSessions = (listOf(normalizedSession) + snapshot.sessions)
            .sortedByDescending { it.timestampMillis }
            .take(maxSessions.coerceAtLeast(1))

        val existingDay = snapshot.dailyTotals[normalizedSession.dateKey]
        val updatedDay = UnlockCardDailyTotal(
            dateKey = normalizedSession.dateKey,
            ayahsCount = (existingDay?.ayahsCount ?: 0) + safeAyahCount,
            sessionsCount = (existingDay?.sessionsCount ?: 0) + 1
        )

        val mergedDaily = snapshot.dailyTotals.toMutableMap()
        mergedDaily[normalizedSession.dateKey] = updatedDay

        val prunedDaily = mergedDaily.entries
            .sortedByDescending { it.key }
            .take(maxDailyDays.coerceAtLeast(1))
            .associate { it.key to it.value }

        return UnlockCardReadingLogSnapshot(
            sessions = updatedSessions,
            dailyTotals = prunedDaily,
            lifetimeAyahsCount = snapshot.lifetimeAyahsCount + safeAyahCount,
            lifetimeSessionsCount = snapshot.lifetimeSessionsCount + 1
        )
    }

    fun observeSnapshot(context: Context): StateFlow<UnlockCardReadingLogSnapshot> {
        ensureLoaded(context)
        return _snapshotFlow.asStateFlow()
    }

    fun getSnapshot(context: Context): UnlockCardReadingLogSnapshot {
        ensureLoaded(context)
        return _snapshotFlow.value
    }

    fun reloadFromDisk(context: Context): UnlockCardReadingLogSnapshot {
        synchronized(lock) {
            val loaded = readFromPrefs(context.applicationContext)
            _snapshotFlow.value = loaded
            isInitialized = true
            return loaded
        }
    }

    fun recordSessionSynchronously(
        context: Context,
        startSurah: Int,
        startAyah: Int,
        startSurahName: String,
        endSurah: Int,
        endAyah: Int,
        endSurahName: String,
        surahVerseCounts: Map<Int, Int>,
        startPage: Int = 0,
        endPage: Int = 0,
        sourceLabel: String = "",
        timestampMillis: Long = System.currentTimeMillis()
    ): UnlockCardReadingLogSnapshot {
        return recordSessionWithGuardSynchronously(
            context = context,
            startSurah = startSurah,
            startAyah = startAyah,
            startSurahName = startSurahName,
            endSurah = endSurah,
            endAyah = endAyah,
            endSurahName = endSurahName,
            surahVerseCounts = surahVerseCounts,
            startPage = startPage,
            endPage = endPage,
            sourceLabel = sourceLabel,
            skipIfDuplicateOfLast = false,
            timestampMillis = timestampMillis
        ).first
    }

    /**
     * Synchronously records a reading session into persistent SharedPreferences.
     * Returns Pair(updatedSnapshot, wasDuplicateSkipped).
     */
    fun recordSessionWithGuardSynchronously(
        context: Context,
        startSurah: Int,
        startAyah: Int,
        startSurahName: String,
        endSurah: Int,
        endAyah: Int,
        endSurahName: String,
        surahVerseCounts: Map<Int, Int>,
        startPage: Int = 0,
        endPage: Int = 0,
        sourceLabel: String = "",
        skipIfDuplicateOfLast: Boolean = true,
        timestampMillis: Long = System.currentTimeMillis()
    ): Pair<UnlockCardReadingLogSnapshot, Boolean> {
        val appCtx = context.applicationContext
        val count = countAyahsInRange(startSurah, startAyah, endSurah, endAyah, surahVerseCounts)
        val entry = UnlockCardReadingSession(
            timestampMillis = timestampMillis,
            dateKey = currentDateKey(timestampMillis),
            startSurah = startSurah,
            startAyah = startAyah,
            endSurah = endSurah,
            endAyah = endAyah,
            startSurahName = startSurahName,
            endSurahName = endSurahName,
            ayahCount = count,
            startPage = startPage.coerceAtLeast(0),
            endPage = endPage.coerceAtLeast(0),
            sourceLabel = sourceLabel.trim()
        )
        synchronized(lock) {
            val current = readFromPrefs(appCtx)
            val (updated, skipped) = appendSessionToSnapshotGuarded(
                snapshot = current,
                session = entry,
                skipIfDuplicateOfLast = skipIfDuplicateOfLast
            )
            if (!skipped) {
                writeToPrefsSynchronously(appCtx, updated)
            }
            _snapshotFlow.value = updated
            isInitialized = true
            return updated to skipped
        }
    }

    fun clearAll(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LOG_JSON)
                .commit()
            _snapshotFlow.value = UnlockCardReadingLogSnapshot()
            isInitialized = true
        }
    }

    private fun ensureLoaded(context: Context) {
        if (isInitialized) return
        reloadFromDisk(context)
    }

    private fun readFromPrefs(context: Context): UnlockCardReadingLogSnapshot {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LOG_JSON, null)
            ?.trim()
        if (raw.isNullOrEmpty()) return UnlockCardReadingLogSnapshot()

        return try {
            val root = JSONObject(raw)
            val lifetimeAyahs = root.optInt("lifetimeAyahsCount", 0).coerceAtLeast(0)
            val lifetimeSessions = root.optInt("lifetimeSessionsCount", 0).coerceAtLeast(0)

            val sessionsArr = root.optJSONArray("sessions") ?: JSONArray()
            val sessions = ArrayList<UnlockCardReadingSession>(sessionsArr.length())
            for (i in 0 until sessionsArr.length()) {
                val obj = sessionsArr.optJSONObject(i) ?: continue
                val startS = obj.optInt("startSurah", 1)
                val endS = obj.optInt("endSurah", startS)
                val startName = obj.optString("startSurahName", obj.optString("surahName", ""))
                val endName = obj.optString("endSurahName", startName)
                val ayahCount = obj.optInt("ayahCount", 1).coerceAtLeast(1)
                val ts = obj.optLong("timestampMillis", 0L)
                val dateKey = obj.optString("dateKey", currentDateKey(ts))
                sessions.add(
                    UnlockCardReadingSession(
                        timestampMillis = ts,
                        dateKey = dateKey,
                        startSurah = startS,
                        startAyah = obj.optInt("startAyah", 1).coerceAtLeast(1),
                        endSurah = endS,
                        endAyah = obj.optInt("endAyah", 1).coerceAtLeast(1),
                        startSurahName = startName,
                        endSurahName = endName,
                        ayahCount = ayahCount,
                        startPage = obj.optInt("startPage", 0).coerceAtLeast(0),
                        endPage = obj.optInt("endPage", 0).coerceAtLeast(0),
                        sourceLabel = obj.optString("sourceLabel", "")
                    )
                )
            }

            val dailyObj = root.optJSONObject("dailyTotals") ?: JSONObject()
            val dailyMap = LinkedHashMap<String, UnlockCardDailyTotal>()
            val keys = dailyObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val item = dailyObj.optJSONObject(key) ?: continue
                dailyMap[key] = UnlockCardDailyTotal(
                    dateKey = key,
                    ayahsCount = item.optInt("ayahsCount", 0).coerceAtLeast(0),
                    sessionsCount = item.optInt("sessionsCount", 0).coerceAtLeast(0)
                )
            }

            UnlockCardReadingLogSnapshot(
                sessions = sessions.sortedByDescending { it.timestampMillis }.take(MAX_SESSIONS),
                dailyTotals = dailyMap.entries
                    .sortedByDescending { it.key }
                    .take(MAX_DAILY_DAYS)
                    .associate { it.key to it.value },
                lifetimeAyahsCount = lifetimeAyahs,
                lifetimeSessionsCount = lifetimeSessions
            )
        } catch (_: Exception) {
            UnlockCardReadingLogSnapshot()
        }
    }

    private fun writeToPrefsSynchronously(context: Context, snapshot: UnlockCardReadingLogSnapshot) {
        val root = JSONObject()
        root.put("lifetimeAyahsCount", snapshot.lifetimeAyahsCount)
        root.put("lifetimeSessionsCount", snapshot.lifetimeSessionsCount)

        val sessionsArr = JSONArray()
        snapshot.sessions.take(MAX_SESSIONS).forEach { s ->
            val obj = JSONObject().apply {
                put("timestampMillis", s.timestampMillis)
                put("dateKey", s.dateKey)
                put("startSurah", s.startSurah)
                put("startAyah", s.startAyah)
                put("endSurah", s.endSurah)
                put("endAyah", s.endAyah)
                put("startSurahName", s.startSurahName)
                put("endSurahName", s.endSurahName)
                put("surahName", s.surahName)
                put("ayahCount", s.ayahCount)
                if (s.startPage > 0) put("startPage", s.startPage)
                if (s.endPage > 0) put("endPage", s.endPage)
                if (s.sourceLabel.isNotBlank()) put("sourceLabel", s.sourceLabel)
            }
            sessionsArr.put(obj)
        }
        root.put("sessions", sessionsArr)

        val dailyObj = JSONObject()
        snapshot.dailyTotals.entries
            .sortedByDescending { it.key }
            .take(MAX_DAILY_DAYS)
            .forEach { (key, total) ->
                dailyObj.put(
                    key,
                    JSONObject().apply {
                        put("ayahsCount", total.ayahsCount)
                        put("sessionsCount", total.sessionsCount)
                    }
                )
            }
        root.put("dailyTotals", dailyObj)

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOG_JSON, root.toString())
            .commit()
    }
}
