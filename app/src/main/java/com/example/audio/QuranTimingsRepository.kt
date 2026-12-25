package com.example.audio

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class WordSegment(
    val wordIndex1Based: Int,
    val startMs: Long,
    val endMs: Long
)

data class AyahTimingEntry(
    val ayahNumber: Int,
    val timestampFromMs: Long,
    val timestampToMs: Long,
    val segments: List<WordSegment> = emptyList()
)

data class SurahTimingsData(
    val surahNumber: Int,
    val audioUrl: String = "",
    val ayahs: Map<Int, AyahTimingEntry>
)

/**
 * Fetches, caches, and parses per-Surah ayah timings and word-level segments
 * from Quran.com API v4 (with segments=true) and MP3Quran API v3 (fallback).
 */
object QuranTimingsRepository {
    private const val TAG = "QuranTimingsRepo"
    private const val NETWORK_TIMEOUT_MS = 5000
    private const val TIMINGS_ROOT_DIR = "offline_quran_timings"
    private const val WBW_CACHE_DIR = "wbw_word_cache"

    private val memoryCache = ConcurrentHashMap<String, SurahTimingsData>()

    fun getTimingsFileName(surahNumber: Int): String {
        val surah3 = String.format(Locale.US, "%03d", surahNumber.coerceIn(1, 114))
        return "timings_$surah3.json"
    }

    private fun getLocalTimingsFile(context: Context, reciterId: String, surahNumber: Int): File {
        val dir = File(File(context.filesDir, TIMINGS_ROOT_DIR), reciterId)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, getTimingsFileName(surahNumber))
    }

    fun getWbwCacheFile(context: Context, surahNumber: Int, ayahNumber: Int, wordIndex1Based: Int): File {
        val dir = File(context.filesDir, WBW_CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        val s3 = String.format(Locale.US, "%03d", surahNumber.coerceIn(1, 114))
        val a3 = String.format(Locale.US, "%03d", ayahNumber.coerceAtLeast(1))
        val w3 = String.format(Locale.US, "%03d", wordIndex1Based.coerceAtLeast(1))
        return File(dir, "${s3}_${a3}_${w3}.mp3")
    }

    fun hasOfflineTimings(context: Context, reciterId: String, surahNumber: Int): Boolean {
        val cacheKey = "$reciterId:$surahNumber"
        if (memoryCache.containsKey(cacheKey)) return true
        val fileName = getTimingsFileName(surahNumber)
        if (ExternalSafAudioStorage.hasValidExternalFile(context, reciterId, fileName, minBytes = 32L)) {
            return true
        }
        val local = getLocalTimingsFile(context, reciterId, surahNumber)
        return local.exists() && local.length() > 32L
    }

    fun getCachedSurahTimingsOffline(context: Context, reciterId: String, surahNumber: Int): SurahTimingsData? {
        val cacheKey = "$reciterId:$surahNumber"
        memoryCache[cacheKey]?.let { return it }

        val fileName = getTimingsFileName(surahNumber)
        val safJson = ExternalSafAudioStorage.readExternalTextFile(context, reciterId, fileName)
        if (!safJson.isNullOrBlank()) {
            parseCompactTimingsJson(surahNumber, safJson)?.let {
                memoryCache[cacheKey] = it
                return it
            }
        }

        val local = getLocalTimingsFile(context, reciterId, surahNumber)
        if (local.exists() && local.length() > 32L) {
            try {
                val raw = local.readText()
                parseCompactTimingsJson(surahNumber, raw)?.let {
                    memoryCache[cacheKey] = it
                    return it
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    suspend fun fetchAndSaveSurahTimingsIfMissing(
        context: Context,
        reciter: QuranReciter,
        surahNumber: Int
    ): SurahTimingsData? = withContext(Dispatchers.IO) {
        getCachedSurahTimingsOffline(context, reciter.id, surahNumber)?.let { return@withContext it }

        var parsed: SurahTimingsData? = null
        // 1. Primary: Quran.com API v4 with word-level segments
        val quranComId = reciter.quranComReciterId
        if (quranComId != null) {
            val url = "https://api.quran.com/api/v4/chapter_recitations/$quranComId/$surahNumber?segments=true"
            val body = httpGetStringWithTimeout(url, NETWORK_TIMEOUT_MS)
            if (!body.isNullOrBlank()) {
                parsed = parseQuranComChapterJson(surahNumber, body)
            }
        }

        // 2. Fallback: MP3Quran API v3 ayat_timing
        val readId = reciter.mp3QuranReadId
        if (parsed == null && readId != null) {
            val url = "https://www.mp3quran.net/api/v3/ayat_timing?surah=$surahNumber&read=$readId"
            val body = httpGetStringWithTimeout(url, NETWORK_TIMEOUT_MS)
            if (!body.isNullOrBlank()) {
                parsed = parseMp3QuranTimingsJson(surahNumber, body)
            }
        }

        if (parsed != null && parsed.ayahs.isNotEmpty()) {
            saveTimingsToStorage(context, reciter.id, parsed)
            memoryCache["${reciter.id}:$surahNumber"] = parsed
        }
        parsed
    }

    private fun saveTimingsToStorage(context: Context, reciterId: String, data: SurahTimingsData) {
        val compactJson = serializeCompactTimingsJson(data)
        val fileName = getTimingsFileName(data.surahNumber)
        try {
            val local = getLocalTimingsFile(context, reciterId, data.surahNumber)
            local.writeText(compactJson)
        } catch (_: Exception) {
        }
        if (ExternalSafAudioStorage.getConfiguredTreeUri(context) != null) {
            compactJson.byteInputStream().use { input ->
                ExternalSafAudioStorage.writeStreamToExternalFile(
                    context = context,
                    reciterId = reciterId,
                    fileName = fileName,
                    inputStream = input,
                    mimeType = "application/json",
                    minBytes = 32L
                )
            }
        }
    }

    private fun httpGetStringWithTimeout(urlString: String, timeoutMs: Int): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MihrabiQuranAndroid/1.0")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } catch (e: Exception) {
            Log.w(TAG, "Timings HTTP failed for $urlString: ${e.message}")
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun parseQuranComChapterJson(surahNumber: Int, jsonStr: String): SurahTimingsData? {
        return try {
            val root = JSONObject(jsonStr)
            val audioFile = root.optJSONObject("audio_file") ?: return null
            val audioUrl = audioFile.optString("audio_url", "")
            val timestamps = audioFile.optJSONArray("timestamps") ?: return null
            val ayahs = HashMap<Int, AyahTimingEntry>(timestamps.length())
            for (i in 0 until timestamps.length()) {
                val item = timestamps.optJSONObject(i) ?: continue
                val verseKey = item.optString("verse_key", "")
                val ayahNum = verseKey.substringAfter(':', "").toIntOrNull() ?: continue
                val fromMs = item.optLong("timestamp_from", -1L)
                val toMs = item.optLong("timestamp_to", -1L)
                if (fromMs < 0L || toMs <= fromMs) continue

                val segArray = item.optJSONArray("segments")
                val segments = mutableListOf<WordSegment>()
                if (segArray != null) {
                    for (s in 0 until segArray.length()) {
                        val arr = segArray.optJSONArray(s) ?: continue
                        if (arr.length() >= 3) {
                            val wIdx = arr.optInt(0, -1)
                            val wStart = arr.optLong(1, -1L)
                            val wEnd = arr.optLong(2, -1L)
                            if (wIdx > 0 && wStart >= 0L && wEnd > wStart) {
                                segments.add(WordSegment(wIdx, wStart, wEnd))
                            }
                        }
                    }
                }
                ayahs[ayahNum] = AyahTimingEntry(ayahNum, fromMs, toMs, segments)
            }
            if (ayahs.isEmpty()) null else SurahTimingsData(surahNumber, audioUrl, ayahs)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseMp3QuranTimingsJson(surahNumber: Int, jsonStr: String): SurahTimingsData? {
        return try {
            val arr = JSONArray(jsonStr)
            val ayahs = HashMap<Int, AyahTimingEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val ayahNum = item.optInt("ayah", -1)
                val startMs = item.optLong("start_time", -1L)
                val endMs = item.optLong("end_time", -1L)
                if (ayahNum > 0 && startMs >= 0L && endMs > startMs) {
                    ayahs[ayahNum] = AyahTimingEntry(ayahNum, startMs, endMs, emptyList())
                }
            }
            if (ayahs.isEmpty()) null else SurahTimingsData(surahNumber, "", ayahs)
        } catch (_: Exception) {
            null
        }
    }

    private fun serializeCompactTimingsJson(data: SurahTimingsData): String {
        val root = JSONObject()
        root.put("surah", data.surahNumber)
        if (data.audioUrl.isNotBlank()) root.put("audio_url", data.audioUrl)
        val ayahsArr = JSONArray()
        for (entry in data.ayahs.values.sortedBy { it.ayahNumber }) {
            val obj = JSONObject()
            obj.put("a", entry.ayahNumber)
            obj.put("f", entry.timestampFromMs)
            obj.put("t", entry.timestampToMs)
            if (entry.segments.isNotEmpty()) {
                val segArr = JSONArray()
                for (seg in entry.segments) {
                    segArr.put(JSONArray().apply {
                        put(seg.wordIndex1Based)
                        put(seg.startMs)
                        put(seg.endMs)
                    })
                }
                obj.put("s", segArr)
            }
            ayahsArr.put(obj)
        }
        root.put("ayahs", ayahsArr)
        return root.toString()
    }

    private fun parseCompactTimingsJson(surahNumber: Int, jsonStr: String): SurahTimingsData? {
        return try {
            val root = JSONObject(jsonStr)
            val audioUrl = root.optString("audio_url", "")
            val ayahsArr = root.optJSONArray("ayahs") ?: return null
            val ayahs = HashMap<Int, AyahTimingEntry>(ayahsArr.length())
            for (i in 0 until ayahsArr.length()) {
                val obj = ayahsArr.optJSONObject(i) ?: continue
                val a = obj.optInt("a", -1)
                val f = obj.optLong("f", -1L)
                val t = obj.optLong("t", -1L)
                if (a <= 0 || f < 0L || t <= f) continue
                val segArr = obj.optJSONArray("s")
                val segments = mutableListOf<WordSegment>()
                if (segArr != null) {
                    for (j in 0 until segArr.length()) {
                        val sItem = segArr.optJSONArray(j) ?: continue
                        if (sItem.length() >= 3) {
                            val wIdx = sItem.optInt(0, -1)
                            val wStart = sItem.optLong(1, -1L)
                            val wEnd = sItem.optLong(2, -1L)
                            if (wIdx > 0 && wStart >= 0L && wEnd > wStart) {
                                segments.add(WordSegment(wIdx, wStart, wEnd))
                            }
                        }
                    }
                }
                ayahs[a] = AyahTimingEntry(a, f, t, segments)
            }
            if (ayahs.isEmpty()) null else SurahTimingsData(surahNumber, audioUrl, ayahs)
        } catch (_: Exception) {
            null
        }
    }
}
