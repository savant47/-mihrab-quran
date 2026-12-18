package com.example.audio

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.example.data.local.AppDiagnosticLogger
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

data class PublicAudioEntry(
    val uri: Uri?,
    val file: File?,
    val fileName: String,
    val sizeBytes: Long
)

/**
 * Persistent shared public storage for downloaded Quran audio under:
 * `Music/Mihrabi/<reciterId>/<fileName>`
 *
 * - Android 10+ (API 29+): Uses MediaStore.Audio.Media with RELATIVE_PATH = Music/Mihrabi/<reciterId>
 *   so files survive app updates and uninstall/reinstall.
 * - Android 7-9 (API 24-28): Uses Environment.getExternalStoragePublicDirectory(DIRECTORY_MUSIC)/Mihrabi/<reciterId>.
 */
object PublicQuranAudioStorage {
    private const val ROOT_FOLDER_NAME = "Mihrabi"
    private const val MIN_VALID_AUDIO_BYTES = 512L

    private val publicFilesIndex = ConcurrentHashMap<String, ConcurrentHashMap<String, PublicAudioEntry>>()
    private val writeLock = Any()

    fun getPublicFolderDisplayPath(reciterId: String? = null): String {
        return if (reciterId.isNullOrBlank()) {
            "${Environment.DIRECTORY_MUSIC}/$ROOT_FOLDER_NAME"
        } else {
            "${Environment.DIRECTORY_MUSIC}/$ROOT_FOLDER_NAME/$reciterId"
        }
    }

    fun getRequiredReadPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun hasPublicReadPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            getRequiredReadPermission()
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasPublicWritePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            true // Scoped MediaStore inserts into Music/Mihrabi do not require WRITE_EXTERNAL_STORAGE on API 29+
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun invalidateCache(reciterId: String? = null) {
        if (reciterId == null) {
            publicFilesIndex.clear()
        } else {
            publicFilesIndex.remove(reciterId)
        }
    }

    @Suppress("DEPRECATION")
    private fun getLegacyPublicReciterDir(reciterId: String): File {
        val musicRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        return File(File(musicRoot, ROOT_FOLDER_NAME), reciterId)
    }

    private fun getRelativePath(reciterId: String): String {
        return "${Environment.DIRECTORY_MUSIC}/$ROOT_FOLDER_NAME/$reciterId"
    }

    private fun ensureReciterIndex(
        context: Context,
        reciterId: String,
        forceRefresh: Boolean = false
    ): ConcurrentHashMap<String, PublicAudioEntry> {
        if (!forceRefresh) {
            publicFilesIndex[reciterId]?.let { return it }
        }
        val map = ConcurrentHashMap<String, PublicAudioEntry>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val relPath = getRelativePath(reciterId)
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.IS_PENDING
            )
            val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} IN (?, ?)"
            val selectionArgs = arrayOf(relPath, "$relPath/")
            try {
                context.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    selectionArgs,
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                    val nameIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                    val pendingIdx = cursor.getColumnIndex(MediaStore.Audio.Media.IS_PENDING)
                    while (cursor.moveToNext()) {
                        val isPending = if (pendingIdx >= 0) cursor.getInt(pendingIdx) else 0
                        if (isPending != 0) continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        val id = if (idIdx >= 0) cursor.getLong(idIdx) else -1L
                        if (!name.isNullOrBlank() && id >= 0L && size > MIN_VALID_AUDIO_BYTES) {
                            val itemUri = ContentUris.withAppendedId(collection, id)
                            map[name] = PublicAudioEntry(
                                uri = itemUri,
                                file = null,
                                fileName = name,
                                sizeBytes = size
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            }
        } else {
            val dir = getLegacyPublicReciterDir(reciterId)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && !f.name.endsWith(".tmp") && f.length() > MIN_VALID_AUDIO_BYTES) {
                        map[f.name] = PublicAudioEntry(
                            uri = null,
                            file = f,
                            fileName = f.name,
                            sizeBytes = f.length()
                        )
                    }
                }
            }
        }
        publicFilesIndex[reciterId] = map
        return map
    }

    fun hasValidPublicFile(context: Context, reciterId: String, fileName: String): Boolean {
        val entry = ensureReciterIndex(context, reciterId)[fileName] ?: return false
        return entry.sizeBytes > MIN_VALID_AUDIO_BYTES
    }

    fun getPublicAudioEntry(context: Context, reciterId: String, fileName: String): PublicAudioEntry? {
        return ensureReciterIndex(context, reciterId)[fileName]
    }

    fun scanPublicStats(context: Context, reciterId: String, forceRefresh: Boolean = true): Triple<Int, Int, Long> {
        val index = ensureReciterIndex(context, reciterId, forceRefresh = forceRefresh)
        var surahs = 0
        var ayahs = 0
        var bytes = 0L
        for ((name, entry) in index) {
            if (entry.sizeBytes > MIN_VALID_AUDIO_BYTES) {
                bytes += entry.sizeBytes
                if (name.startsWith("surah_")) surahs++
                else if (name.startsWith("ayah_")) ayahs++
            }
        }
        return Triple(surahs, ayahs, bytes)
    }

    fun writeStreamToPublicAudio(
        context: Context,
        reciterId: String,
        fileName: String,
        inputStream: InputStream
    ): Boolean {
        val index = ensureReciterIndex(context, reciterId)
        val existing = index[fileName]
        if (existing != null && existing.sizeBytes > MIN_VALID_AUDIO_BYTES) {
            return true
        }

        synchronized(writeLock) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val relPath = "${getRelativePath(reciterId)}/"
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, relPath)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }

                var insertedUri: Uri? = null
                return try {
                    insertedUri = context.contentResolver.insert(collection, values) ?: return false
                    var totalWritten = 0L
                    context.contentResolver.openOutputStream(insertedUri, "w")?.use { rawOut ->
                        BufferedOutputStream(rawOut, 64 * 1024).use { output ->
                            val buf = ByteArray(64 * 1024)
                            var read: Int
                            while (inputStream.read(buf).also { read = it } != -1) {
                                output.write(buf, 0, read)
                                totalWritten += read
                            }
                            output.flush()
                        }
                    } ?: run {
                        try {
                            context.contentResolver.delete(insertedUri, null, null)
                        } catch (_: Exception) {
                        }
                        return false
                    }

                    if (totalWritten > MIN_VALID_AUDIO_BYTES) {
                        val publishValues = ContentValues().apply {
                            put(MediaStore.Audio.Media.IS_PENDING, 0)
                        }
                        context.contentResolver.update(insertedUri, publishValues, null, null)
                        index[fileName] = PublicAudioEntry(
                            uri = insertedUri,
                            file = null,
                            fileName = fileName,
                            sizeBytes = totalWritten
                        )
                        true
                    } else {
                        try {
                            context.contentResolver.delete(insertedUri, null, null)
                        } catch (_: Exception) {
                        }
                        false
                    }
                } catch (e: Exception) {
                    if (insertedUri != null) {
                        try {
                            context.contentResolver.delete(insertedUri, null, null)
                        } catch (_: Exception) {
                        }
                    }
                    AppDiagnosticLogger.logError("PublicAudioWrite", e.localizedMessage ?: "MediaStore write error")
                    false
                }
            } else {
                if (!hasPublicWritePermission(context)) return false
                val dir = getLegacyPublicReciterDir(reciterId)
                if (!dir.exists() && !dir.mkdirs()) return false
                val targetFile = File(dir, fileName)
                val tmpFile = File(dir, "$fileName.tmp")
                return try {
                    var totalWritten = 0L
                    BufferedOutputStream(FileOutputStream(tmpFile), 64 * 1024).use { output ->
                        val buf = ByteArray(64 * 1024)
                        var read: Int
                        while (inputStream.read(buf).also { read = it } != -1) {
                            output.write(buf, 0, read)
                            totalWritten += read
                        }
                        output.flush()
                    }
                    if (totalWritten > MIN_VALID_AUDIO_BYTES) {
                        if (targetFile.exists()) targetFile.delete()
                        if (tmpFile.renameTo(targetFile)) {
                            index[fileName] = PublicAudioEntry(
                                uri = null,
                                file = targetFile,
                                fileName = fileName,
                                sizeBytes = targetFile.length()
                            )
                            true
                        } else {
                            tmpFile.delete()
                            false
                        }
                    } else {
                        tmpFile.delete()
                        false
                    }
                } catch (_: Exception) {
                    tmpFile.delete()
                    false
                }
            }
        }
    }

    fun deletePublicFileIfExists(context: Context, reciterId: String, fileName: String): Boolean {
        val index = ensureReciterIndex(context, reciterId)
        val entry = index.remove(fileName) ?: return false
        return try {
            when {
                entry.uri != null -> context.contentResolver.delete(entry.uri, null, null) > 0
                entry.file != null -> entry.file.delete()
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun deleteAllPublicFilesForReciter(context: Context, reciterId: String): Int {
        val index = ensureReciterIndex(context, reciterId, forceRefresh = true)
        var deleted = 0
        for ((name, entry) in index.entries.toList()) {
            try {
                val ok = when {
                    entry.uri != null -> context.contentResolver.delete(entry.uri, null, null) > 0
                    entry.file != null -> entry.file.delete()
                    else -> false
                }
                if (ok) {
                    index.remove(name)
                    deleted++
                }
            } catch (_: Exception) {
            }
        }
        return deleted
    }
}
