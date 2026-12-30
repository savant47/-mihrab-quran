package com.example.messages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.update.GitHubAppUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

object IslamicMessagesRepository {
    private const val ASSET_FILE = "islamic_messages.json"
    private const val PREFS_NAME = "mihrabi_islamic_messages_prefs"
    private const val KEY_FAVORITE_IDS = "favorite_message_ids"
    private const val KEY_LAST_REMOTE_SYNC_MS = "last_remote_sync_millis"
    private const val KEY_LAST_HADEETH_SYNC_MS = "last_hadeeth_sync_millis"
    private const val REMOTE_CACHE_FILE = "islamic_messages_remote_cache.json"
    private const val HADEETH_CACHE_FILE = "islamic_messages_hadeeth_cache.json"
    private const val SYNC_INTERVAL_MS = 24L * 60L * 60L * 1000L

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun loadAllMessages(context: Context): List<IslamicMessageItem> = withContext(Dispatchers.IO) {
        val offline = loadOfflineAsset(context)
        val remoteCached = loadCachedJsonArray(File(context.cacheDir, REMOTE_CACHE_FILE), "remote")
        val hadeethCached = loadCachedJsonArray(File(context.cacheDir, HADEETH_CACHE_FILE), "hadeethenc")
        val merged = IslamicMessagesScheduleHelper.mergeAndDeduplicateMessages(offline, remoteCached)
        IslamicMessagesScheduleHelper.mergeAndDeduplicateMessages(merged, hadeethCached)
    }

    suspend fun refreshRemoteSilentlyIfNeeded(context: Context): List<IslamicMessageItem>? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        var updatedAny = false

        val lastRemoteSync = prefs.getLong(KEY_LAST_REMOTE_SYNC_MS, 0L)
        if (now - lastRemoteSync >= SYNC_INTERVAL_MS) {
            try {
                val repoSlug = GitHubAppUpdateManager.getConfiguredRepo(context)
                val url = "https://raw.githubusercontent.com/$repoSlug/main/messages_remote.json"
                val req = Request.Builder().url(url).build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val parsed = parseMessagesJsonArray(body, "remote")
                        if (parsed.isNotEmpty()) {
                            File(context.cacheDir, REMOTE_CACHE_FILE).writeText(body, Charsets.UTF_8)
                            prefs.edit().putLong(KEY_LAST_REMOTE_SYNC_MS, now).apply()
                            updatedAny = true
                        }
                    }
                }
            } catch (_: Exception) {
                // Silent failure when offline
            }
        }

        val lastHadeethSync = prefs.getLong(KEY_LAST_HADEETH_SYNC_MS, 0L)
        if (now - lastHadeethSync >= SYNC_INTERVAL_MS) {
            try {
                val hadeethItems = fetchHadeethEncBatch()
                if (hadeethItems.isNotEmpty()) {
                    val arr = JSONArray()
                    hadeethItems.forEach { item ->
                        arr.put(
                            JSONObject().apply {
                                put("id", item.id)
                                put("category", item.category.id)
                                put("text", item.text)
                                put("attribution", item.attribution)
                            }
                        )
                    }
                    File(context.cacheDir, HADEETH_CACHE_FILE).writeText(arr.toString(), Charsets.UTF_8)
                    prefs.edit().putLong(KEY_LAST_HADEETH_SYNC_MS, now).apply()
                    updatedAny = true
                }
            } catch (_: Exception) {
                // Silent failure when offline
            }
        }

        if (updatedAny) loadAllMessages(context) else null
    }

    private fun fetchHadeethEncBatch(): List<IslamicMessageItem> {
        val listUrl = "https://hadeethenc.com/api/v1/hadeeths/list/?language=ar&category_id=1&page=1&per_page=6"
        val req = Request.Builder().url(listUrl).build()
        val ids = ArrayList<String>()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            val dataArr = JSONObject(body).optJSONArray("data") ?: return emptyList()
            for (i in 0 until dataArr.length().coerceAtMost(5)) {
                val id = dataArr.optJSONObject(i)?.optString("id").orEmpty()
                if (id.isNotBlank()) ids.add(id)
            }
        }

        val items = ArrayList<IslamicMessageItem>()
        for (id in ids) {
            try {
                val oneUrl = "https://hadeethenc.com/api/v1/hadeeths/one/?language=ar&id=$id"
                val oneReq = Request.Builder().url(oneUrl).build()
                httpClient.newCall(oneReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val text = obj.optString("hadeeth").trim()
                    if (text.isNotBlank() && text.length <= 420) {
                        val attribution = obj.optString("attribution").trim()
                        val grade = obj.optString("grade").trim()
                        val fullAttr = listOf(attribution, grade).filter { it.isNotBlank() }.joinToString(" • ")
                        items.add(
                            IslamicMessageItem(
                                id = "hadeethenc_$id",
                                category = IslamicMessageCategory.AUTHENTIC_HADITH,
                                text = text,
                                attribution = fullAttr,
                                source = "hadeethenc"
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                // Skip individual failed item silently
            }
        }
        return items
    }

    private fun loadOfflineAsset(context: Context): List<IslamicMessageItem> {
        return try {
            val raw = context.assets.open(ASSET_FILE).bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseMessagesJsonArray(raw, "offline")
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadCachedJsonArray(file: File, source: String): List<IslamicMessageItem> {
        return try {
            if (!file.exists()) return emptyList()
            parseMessagesJsonArray(file.readText(Charsets.UTF_8), source)
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseMessagesJsonArray(rawJson: String, source: String): List<IslamicMessageItem> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(rawJson)
            val list = ArrayList<IslamicMessageItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val text = obj.optString("text").trim()
                if (id.isBlank() || text.isBlank()) continue
                val category = IslamicMessageCategory.fromId(obj.optString("category"))
                val attribution = obj.optString("attribution").trim()
                list.add(
                    IslamicMessageItem(
                        id = id,
                        category = category,
                        text = text,
                        attribution = attribution,
                        source = source
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getFavoriteIds(context: Context): Set<String> {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_FAVORITE_IDS, emptySet())
            ?.toSet()
            ?: emptySet()
    }

    fun toggleFavorite(context: Context, messageId: String): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_FAVORITE_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (!current.add(messageId)) {
            current.remove(messageId)
        }
        prefs.edit().putStringSet(KEY_FAVORITE_IDS, current).apply()
        return current.toSet()
    }

    fun copyMessageToClipboard(context: Context, message: IslamicMessageItem) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText("رسالة إسلامية", message.toShareableText())
        cm.setPrimaryClip(clip)
        Toast.makeText(context, "تم نسخ الرسالة", Toast.LENGTH_SHORT).show()
    }

    fun shareToWhatsApp(context: Context, message: IslamicMessageItem) {
        val shareText = message.toShareableText()
        val packagesToTry = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in packagesToTry) {
            try {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage(pkg)
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                // Try next package or chooser
            }
        }
        val fallback = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        try {
            context.startActivity(Intent.createChooser(fallback, "مشاركة الرسالة"))
        } catch (_: Exception) {
            Toast.makeText(context, "تعذر فتح تطبيق المشاركة", Toast.LENGTH_SHORT).show()
        }
    }
}
