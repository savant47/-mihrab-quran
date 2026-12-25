package com.example.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.local.AppDiagnosticLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

data class SafAudioDocEntry(
    val documentId: String,
    val fileName: String,
    val sizeBytes: Long
)

data class AudioMigrationState(
    val isMigrating: Boolean = false,
    val completedFiles: Int = 0,
    val totalFiles: Int = 0,
    val migratedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val currentLabel: String = "",
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalFiles > 0) (completedFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f) else 0f

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

object ExternalSafAudioStorage {
    private const val PREFS_NAME = "mihrabi_quran_audio_prefs"
    private const val KEY_TREE_URI = "external_audio_tree_uri"
    private const val KEY_FOLDER_LABEL = "external_audio_folder_label"
    private const val MIN_VALID_AUDIO_BYTES = 512L

    private val reciterDirDocIdCache = ConcurrentHashMap<String, String>()
    private val reciterFilesIndex = ConcurrentHashMap<String, ConcurrentHashMap<String, SafAudioDocEntry>>()
    private val safWriteLock = Any()

    private val _migrationState = MutableStateFlow(AudioMigrationState())
    val migrationState: StateFlow<AudioMigrationState> = _migrationState.asStateFlow()

    fun getConfiguredTreeUri(context: Context): Uri? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TREE_URI, null)
            ?.takeIf { it.isNotBlank() } ?: return null
        return try {
            val uri = Uri.parse(raw)
            val hasGrant = context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && it.isWritePermission
            }
            if (hasGrant) uri else null
        } catch (_: Exception) {
            null
        }
    }

    fun getConfiguredFolderLabel(context: Context): String? {
        val uri = getConfiguredTreeUri(context) ?: return null
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FOLDER_LABEL, null)
        return saved?.takeIf { it.isNotBlank() } ?: queryDisplayName(context, uri)
    }

    fun saveExternalFolderUri(context: Context, treeUri: Uri): Boolean {
        return try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            val label = queryDisplayName(context, treeUri) ?: treeUri.lastPathSegment ?: "مجلد الصوتيات الخارجي"
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TREE_URI, treeUri.toString())
                .putString(KEY_FOLDER_LABEL, label)
                .apply()
            invalidateCache()
            AppDiagnosticLogger.logDownload("تعيين مجلد الصوتيات الخارجي", label)
            true
        } catch (e: Exception) {
            AppDiagnosticLogger.logError("SafFolderPick", e.localizedMessage ?: "Permission failed", e)
            false
        }
    }

    fun clearExternalFolder(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_TREE_URI)
            .remove(KEY_FOLDER_LABEL)
            .apply()
        invalidateCache()
    }

    fun invalidateCache() {
        reciterDirDocIdCache.clear()
        reciterFilesIndex.clear()
    }

    private fun queryDisplayName(context: Context, treeUri: Uri): String? {
        return try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureReciterFolderDocId(
        context: Context,
        treeUri: Uri,
        reciterId: String,
        createIfMissing: Boolean
    ): String? {
        reciterDirDocIdCache[reciterId]?.let { return it }
        synchronized(safWriteLock) {
            reciterDirDocIdCache[reciterId]?.let { return it }
            val rootDocId = try {
                DocumentsContract.getTreeDocumentId(treeUri)
            } catch (_: Exception) {
                return null
            }
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
            try {
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameIdx)
                        val mime = cursor.getString(mimeIdx)
                        if (name == reciterId && mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val docId = cursor.getString(idIdx)
                            reciterDirDocIdCache[reciterId] = docId
                            return docId
                        }
                    }
                }
            } catch (_: Exception) {
            }

            if (!createIfMissing) return null

            return try {
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
                val createdUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    reciterId
                ) ?: return null
                val createdDocId = DocumentsContract.getDocumentId(createdUri)
                reciterDirDocIdCache[reciterId] = createdDocId
                createdDocId
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun ensureReciterFilesIndex(
        context: Context,
        treeUri: Uri,
        reciterId: String,
        forceRefresh: Boolean = false
    ): ConcurrentHashMap<String, SafAudioDocEntry> {
        if (!forceRefresh) {
            reciterFilesIndex[reciterId]?.let { return it }
        }
        val map = ConcurrentHashMap<String, SafAudioDocEntry>()
        val reciterDocId = ensureReciterFolderDocId(context, treeUri, reciterId, createIfMissing = false)
        if (reciterDocId != null) {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, reciterDocId)
            try {
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_SIZE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameIdx) ?: continue
                        val docId = cursor.getString(idIdx) ?: continue
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        if (size > 32L) {
                            map[name] = SafAudioDocEntry(docId, name, size)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        reciterFilesIndex[reciterId] = map
        return map
    }

    fun hasValidExternalFile(
        context: Context,
        reciterId: String,
        fileName: String,
        minBytes: Long = MIN_VALID_AUDIO_BYTES
    ): Boolean {
        val treeUri = getConfiguredTreeUri(context) ?: return false
        val index = ensureReciterFilesIndex(context, treeUri, reciterId)
        val entry = index[fileName] ?: return false
        return entry.sizeBytes > minBytes
    }

    fun getExternalAudioUri(context: Context, reciterId: String, fileName: String): Uri? {
        val treeUri = getConfiguredTreeUri(context) ?: return null
        val index = ensureReciterFilesIndex(context, treeUri, reciterId)
        val entry = index[fileName] ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
    }

    fun readExternalTextFile(context: Context, reciterId: String, fileName: String): String? {
        val uri = getExternalAudioUri(context, reciterId, fileName) ?: return null
        return try {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        } catch (_: Exception) {
            null
        }
    }

    fun scanExternalStats(context: Context, reciterId: String, forceRefresh: Boolean = true): Triple<Int, Int, Long> {
        val treeUri = getConfiguredTreeUri(context) ?: return Triple(0, 0, 0L)
        val index = ensureReciterFilesIndex(context, treeUri, reciterId, forceRefresh = forceRefresh)
        var surahs = 0
        var ayahs = 0
        var bytes = 0L
        for ((name, entry) in index) {
            if (entry.sizeBytes > MIN_VALID_AUDIO_BYTES && name.endsWith(".mp3")) {
                bytes += entry.sizeBytes
                if (name.startsWith("surah_")) surahs++
                else if (name.startsWith("ayah_")) ayahs++
            }
        }
        return Triple(surahs, ayahs, bytes)
    }

    fun writeStreamToExternalFile(
        context: Context,
        reciterId: String,
        fileName: String,
        inputStream: InputStream,
        mimeType: String = "audio/mpeg",
        minBytes: Long = MIN_VALID_AUDIO_BYTES
    ): Boolean {
        val treeUri = getConfiguredTreeUri(context) ?: return false
        val reciterDocId = ensureReciterFolderDocId(context, treeUri, reciterId, createIfMissing = true) ?: return false
        val index = ensureReciterFilesIndex(context, treeUri, reciterId)

        val existingEntry = index[fileName]
        if (existingEntry != null && existingEntry.sizeBytes > minBytes) {
            return true
        }

        return try {
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, reciterDocId)
            val targetDocUri = if (existingEntry != null) {
                DocumentsContract.buildDocumentUriUsingTree(treeUri, existingEntry.documentId)
            } else {
                DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    mimeType,
                    fileName
                ) ?: return false
            }

            var totalWritten = 0L
            context.contentResolver.openOutputStream(targetDocUri, "w")?.use { output ->
                val buf = ByteArray(32 * 1024)
                var read: Int
                while (inputStream.read(buf).also { read = it } != -1) {
                    output.write(buf, 0, read)
                    totalWritten += read
                }
                output.flush()
            } ?: return false

            if (totalWritten > minBytes) {
                val docId = DocumentsContract.getDocumentId(targetDocUri)
                index[fileName] = SafAudioDocEntry(docId, fileName, totalWritten)
                true
            } else {
                try {
                    DocumentsContract.deleteDocument(context.contentResolver, targetDocUri)
                } catch (_: Exception) {
                }
                index.remove(fileName)
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun deleteExternalFileIfExists(context: Context, reciterId: String, fileName: String) {
        val treeUri = getConfiguredTreeUri(context) ?: return
        val index = ensureReciterFilesIndex(context, treeUri, reciterId)
        val entry = index.remove(fileName) ?: return
        try {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
            DocumentsContract.deleteDocument(context.contentResolver, docUri)
        } catch (_: Exception) {
        }
    }

    fun deleteAllExternalFilesForReciter(context: Context, reciterId: String): Int {
        val treeUri = getConfiguredTreeUri(context) ?: return 0
        val index = ensureReciterFilesIndex(context, treeUri, reciterId, forceRefresh = true)
        var deleted = 0
        for ((name, entry) in index.entries.toList()) {
            try {
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId)
                if (DocumentsContract.deleteDocument(context.contentResolver, docUri)) {
                    index.remove(name)
                    deleted++
                }
            } catch (_: Exception) {
            }
        }
        return deleted
    }

    fun inspectInternalAudioSummary(context: Context, internalRootDirName: String = "offline_quran_audio"): Pair<Int, Long> {
        val root = File(context.filesDir, internalRootDirName)
        if (!root.exists()) return 0 to 0L
        var count = 0
        var bytes = 0L
        root.walkTopDown().forEach { f ->
            if (f.isFile && !f.name.endsWith(".tmp") && f.length() > MIN_VALID_AUDIO_BYTES) {
                count++
                bytes += f.length()
            }
        }
        return count to bytes
    }

    suspend fun migrateInternalAudioToExternal(
        context: Context,
        deleteSourceAfterVerify: Boolean = true,
        internalRootDirName: String = "offline_quran_audio"
    ) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val treeUri = getConfiguredTreeUri(appCtx)
        if (treeUri == null) {
            _migrationState.value = AudioMigrationState(
                errorMessage = "يرجى اختيار مجلد خارجي أولاً قبل بدء الترحيل."
            )
            return@withContext
        }

        val root = File(appCtx.filesDir, internalRootDirName)
        if (!root.exists()) {
            _migrationState.value = AudioMigrationState(
                statusMessage = "لا توجد ملفات صوتية داخلية تحتاج إلى ترحيل."
            )
            return@withContext
        }

        val pendingFiles = mutableListOf<Pair<String, File>>()
        var totalBytes = 0L
        root.listFiles()?.forEach { reciterDir ->
            if (reciterDir.isDirectory) {
                val reciterId = reciterDir.name
                reciterDir.listFiles()?.forEach { f ->
                    if (f.isFile && !f.name.endsWith(".tmp") && f.length() > MIN_VALID_AUDIO_BYTES) {
                        pendingFiles.add(reciterId to f)
                        totalBytes += f.length()
                    }
                }
            }
        }

        if (pendingFiles.isEmpty()) {
            _migrationState.value = AudioMigrationState(
                statusMessage = "تم ترحيل جميع الملفات مسبقاً أو لا توجد صوتيات داخلية."
            )
            return@withContext
        }

        _migrationState.value = AudioMigrationState(
            isMigrating = true,
            completedFiles = 0,
            totalFiles = pendingFiles.size,
            migratedBytes = 0L,
            totalBytes = totalBytes,
            currentLabel = "جاري تجهيز نقل ${pendingFiles.size} ملف صوتي..."
        )
        AppDiagnosticLogger.logDownload(
            "بدء ترحيل الصوتيات للمجلد الخارجي",
            "عدد الملفات: ${pendingFiles.size} • الحجم: ${totalBytes / (1024 * 1024)} MB"
        )

        var done = 0
        var copiedBytes = 0L
        var failures = 0

        try {
            pendingFiles.forEachIndexed { idx, (reciterId, file) ->
                ensureActive()
                val alreadyInSaf = hasValidExternalFile(appCtx, reciterId, file.name)
                val success = if (alreadyInSaf) {
                    true
                } else {
                    file.inputStream().use { input ->
                        writeStreamToExternalFile(appCtx, reciterId, file.name, input)
                    }
                }

                if (success) {
                    done++
                    copiedBytes += file.length()
                    if (deleteSourceAfterVerify) {
                        file.delete()
                    }
                } else {
                    failures++
                }

                if (idx % 5 == 0 || idx == pendingFiles.lastIndex) {
                    _migrationState.value = _migrationState.value.copy(
                        isMigrating = true,
                        completedFiles = done,
                        totalFiles = pendingFiles.size,
                        migratedBytes = copiedBytes,
                        totalBytes = totalBytes,
                        currentLabel = "نقل (${idx + 1}/${pendingFiles.size}): $reciterId/${file.name}"
                    )
                }
            }

            QuranAudioPlayerManager.refreshOfflineStorageStats(appCtx)
            val msg = if (failures == 0) {
                "تم ترحيل $done ملف صوتي (${copiedBytes / (1024 * 1024)} MB) إلى المجلد الخارجي بنجاح ✓"
            } else {
                "تم ترحيل $done ملف بنجاح وتعذر نقل $failures ملف (أبقينا الملفات غير المنقولة بأمان)."
            }
            AppDiagnosticLogger.logDownload("انتهاء ترحيل الصوتيات", msg)
            _migrationState.value = AudioMigrationState(
                isMigrating = false,
                completedFiles = done,
                totalFiles = pendingFiles.size,
                migratedBytes = copiedBytes,
                totalBytes = totalBytes,
                statusMessage = msg
            )
        } catch (e: CancellationException) {
            _migrationState.value = AudioMigrationState(
                isMigrating = false,
                completedFiles = done,
                totalFiles = pendingFiles.size,
                migratedBytes = copiedBytes,
                totalBytes = totalBytes,
                statusMessage = "تم إيقاف الترحيل مؤقتاً (نُقل $done ملف حتى الآن)."
            )
        } catch (e: Exception) {
            AppDiagnosticLogger.logError("AudioMigration", e.localizedMessage ?: "Migration error", e)
            _migrationState.value = AudioMigrationState(
                isMigrating = false,
                completedFiles = done,
                totalFiles = pendingFiles.size,
                migratedBytes = copiedBytes,
                totalBytes = totalBytes,
                errorMessage = "حدث خطأ أثناء الترحيل: ${e.localizedMessage ?: "غير معروف"}"
            )
        }
    }
}
