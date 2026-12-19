package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.OfflineQuranDatabase
import com.example.data.OfflineVerse
import com.example.data.QuranDataHelper
import com.example.data.local.AppDiagnosticLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class QuranReciter(
    val id: String,
    val nameAr: String,
    val styleAr: String,
    val mp3QuranServerBaseUrl: String,
    val ayahStreamSubfolder: String
) {
    /**
     * Full Surah streaming URL directly from mp3quran.net servers (https://www.mp3quran.net/ar)
     */
    fun getMp3QuranSurahUrl(surahNumber: Int): String {
        val surah3 = String.format(Locale.US, "%03d", surahNumber.coerceIn(1, 114))
        return "$mp3QuranServerBaseUrl/$surah3.mp3"
    }

    /**
     * Exact Ayah online streaming URL
     */
    fun getAyahStreamUrl(surahNumber: Int, ayahNumber: Int): String {
        val surah3 = String.format(Locale.US, "%03d", surahNumber.coerceIn(1, 114))
        val ayah3 = String.format(Locale.US, "%03d", ayahNumber.coerceAtLeast(1))
        return "https://everyayah.com/data/$ayahStreamSubfolder/$surah3$ayah3.mp3"
    }
}

data class QuranAudioPlaybackState(
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val isFullSurahMode: Boolean = false,
    val isPlayingOfflineFile: Boolean = false,
    val currentSurahNumber: Int = 1,
    val currentSurahNameAr: String = "الفاتحة",
    val currentAyahNumber: Int = 1,
    val currentPage: Int = 1,
    val selectedReciter: QuranReciter = QuranAudioPlayerManager.reciters.first(),
    val targetRepeatCount: Int = 1, // 1, 2, 3, 5, 7, or -1 for infinite loop
    val currentRepeatIteration: Int = 1,
    val autoAdvanceNextAyah: Boolean = true,
    val errorMessage: String? = null
)

data class ActiveWordPronunciationState(
    val wordKey: String, // "$surahNumber:$ayahNumber:$wordIndex"
    val surahNumber: Int,
    val ayahNumber: Int,
    val wordIndex: Int,
    val wordText: String,
    val currentIteration: Int = 1,
    val totalIterations: Int = 2,
    val isPlaying: Boolean = true
)

enum class OfflineDownloadScope {
    SINGLE_SURAH,
    JUZ,
    FULL_MUSHAF
}

data class OfflineAudioDownloadState(
    val isDownloading: Boolean = false,
    val activeScope: OfflineDownloadScope? = null,
    val reciterId: String = "",
    val reciterNameAr: String = "",
    val titleAr: String = "",
    val currentItemLabel: String = "",
    val completedFiles: Int = 0,
    val totalFiles: Int = 0,
    val downloadedSurahsCount: Int = 0,
    val downloadedAyahsCount: Int = 0,
    val totalStorageMb: Float = 0f,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalFiles > 0) (completedFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f) else 0f

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

object QuranAudioPlayerManager {
    private const val TAG = "QuranAudioPlayerMgr"
    private const val PREFS_NAME = "mihrabi_quran_audio_prefs"
    private const val KEY_RECITER_ID = "selected_reciter_id"
    private const val KEY_REPEAT_COUNT = "ayah_repeat_count"
    private const val KEY_AUTO_ADVANCE = "auto_advance_next_ayah"
    private const val OFFLINE_ROOT_DIR = "offline_quran_audio"
    private const val MIN_VALID_AUDIO_BYTES = 512L
    const val MP3_QURAN_OFFICIAL_SITE = "https://www.mp3quran.net/ar"

    val reciters: List<QuranReciter> = listOf(
        QuranReciter(
            id = "alafasy",
            nameAr = "مشاري راشد العفاسي",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server8.mp3quran.net/afs",
            ayahStreamSubfolder = "Alafasy_128kbps"
        ),
        QuranReciter(
            id = "husary",
            nameAr = "محمود خليل الحصري",
            styleAr = "مرتل (المصحف المعلم) - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server13.mp3quran.net/husr",
            ayahStreamSubfolder = "Husary_128kbps"
        ),
        QuranReciter(
            id = "abdulbasit",
            nameAr = "عبد الباسط عبد الصمد",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server7.mp3quran.net/basit",
            ayahStreamSubfolder = "Abdul_Basit_Murattal_192kbps"
        ),
        QuranReciter(
            id = "minshawi",
            nameAr = "محمد صديق المنشاوي",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server10.mp3quran.net/minsh",
            ayahStreamSubfolder = "Minshawy_Murattal_128kbps"
        ),
        QuranReciter(
            id = "maher",
            nameAr = "ماهر المعيقلي",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server12.mp3quran.net/maher",
            ayahStreamSubfolder = "MaherAlMuaiqly128kbps"
        ),
        QuranReciter(
            id = "yasser",
            nameAr = "ياسر الدوسري",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server11.mp3quran.net/yasser",
            ayahStreamSubfolder = "Yasser_Ad-Dussary_128kbps"
        ),
        QuranReciter(
            id = "sudais",
            nameAr = "عبد الرحمن السديس",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server11.mp3quran.net/sds",
            ayahStreamSubfolder = "Abdurrahmaan_As-Sudais_192kbps"
        ),
        QuranReciter(
            id = "shuraym",
            nameAr = "سعود الشريم",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server7.mp3quran.net/shur",
            ayahStreamSubfolder = "Saood_ash-Shuraym_128kbps"
        ),
        QuranReciter(
            id = "ajamy",
            nameAr = "أحمد بن علي العجمي",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server10.mp3quran.net/ajm",
            ayahStreamSubfolder = "ahmed_ibn_ali_al_ajamy_128kbps"
        ),
        QuranReciter(
            id = "qatami",
            nameAr = "ناصر القطامي",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server6.mp3quran.net/qtm",
            ayahStreamSubfolder = "Nasser_Alqatami_128kbps"
        )
    )

    private var mediaPlayer: MediaPlayer? = null
    private var wordMediaPlayer: MediaPlayer? = null
    private var arabicTts: TextToSpeech? = null
    private var isTtsReady: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var wordSliceRunnable: Runnable? = null

    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wordPlaybackGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private val wordPlayerLock = Any()
    private var activeDownloadJob: Job? = null

    private val _playbackState = MutableStateFlow(QuranAudioPlaybackState())
    val playbackState: StateFlow<QuranAudioPlaybackState> = _playbackState.asStateFlow()

    private val _activeWordState = MutableStateFlow<ActiveWordPronunciationState?>(null)
    val activeWordState: StateFlow<ActiveWordPronunciationState?> = _activeWordState.asStateFlow()

    private val _downloadState = MutableStateFlow(OfflineAudioDownloadState())
    val downloadState: StateFlow<OfflineAudioDownloadState> = _downloadState.asStateFlow()

    fun initPreferences(context: Context) {
        AppDiagnosticLogger.init(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val reciterId = prefs.getString(KEY_RECITER_ID, reciters.first().id) ?: reciters.first().id
        val repeatCount = prefs.getInt(KEY_REPEAT_COUNT, 1)
        val autoAdvance = prefs.getBoolean(KEY_AUTO_ADVANCE, true)
        val reciter = reciters.find { it.id == reciterId } ?: reciters.first()

        _playbackState.value = _playbackState.value.copy(
            selectedReciter = reciter,
            targetRepeatCount = repeatCount,
            autoAdvanceNextAyah = autoAdvance
        )
        refreshOfflineStorageStats(context, reciter)
    }

    fun selectReciter(context: Context, reciter: QuranReciter) {
        AppDiagnosticLogger.logAudio("تغيير القارئ", "القارئ الجديد: ${reciter.nameAr} (${reciter.id})")
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECITER_ID, reciter.id)
            .apply()
        val current = _playbackState.value
        _playbackState.value = current.copy(selectedReciter = reciter, errorMessage = null)
        refreshOfflineStorageStats(context, reciter)

        // If currently playing or loading, restart with the newly chosen reciter
        if (current.isPlaying || current.isLoading) {
            if (current.isFullSurahMode) {
                playFullSurahFromMp3Quran(
                    context = context,
                    surahNumber = current.currentSurahNumber,
                    surahNameAr = current.currentSurahNameAr,
                    page = current.currentPage
                )
            } else {
                playAyahOnline(
                    context = context,
                    surahNumber = current.currentSurahNumber,
                    surahNameAr = current.currentSurahNameAr,
                    ayahNumber = current.currentAyahNumber,
                    page = current.currentPage
                )
            }
        }
    }

    fun setRepeatCount(context: Context, repeatCount: Int) {
        AppDiagnosticLogger.logAudio("تغيير تكرار الآية", "عدد التكرار: $repeatCount")
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_REPEAT_COUNT, repeatCount)
            .apply()
        _playbackState.value = _playbackState.value.copy(
            targetRepeatCount = repeatCount,
            currentRepeatIteration = 1
        )
    }

    fun setAutoAdvanceNextAyah(context: Context, autoAdvance: Boolean) {
        AppDiagnosticLogger.logAudio("الانتقال التلقائي للآية التالية", "الحالة: $autoAdvance")
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_ADVANCE, autoAdvance)
            .apply()
        _playbackState.value = _playbackState.value.copy(autoAdvanceNextAyah = autoAdvance)
    }

    // =========================================================================
    // OFFLINE AUDIO STORAGE & DOWNLOAD MANAGER (SURAH / JUZ / FULL MUSHAF)
    // =========================================================================

    private fun getReciterOfflineDir(context: Context, reciterId: String): File {
        val dir = File(File(context.filesDir, OFFLINE_ROOT_DIR), reciterId)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun getSurahFileName(surahNumber: Int): String {
        val surah3 = String.format(Locale.US, "%03d", surahNumber.coerceIn(1, 114))
        return "surah_$surah3.mp3"
    }

    private fun getAyahFileName(surahNumber: Int, ayahNumber: Int): String {
        val surah3 = String.format(Locale.US, "%03d", surahNumber.coerceIn(1, 114))
        val ayah3 = String.format(Locale.US, "%03d", ayahNumber.coerceAtLeast(1))
        return "ayah_${surah3}_${ayah3}.mp3"
    }

    fun getOfflineSurahFile(context: Context, reciterId: String, surahNumber: Int): File {
        return File(getReciterOfflineDir(context, reciterId), getSurahFileName(surahNumber))
    }

    fun getOfflineAyahFile(context: Context, reciterId: String, surahNumber: Int, ayahNumber: Int): File {
        return File(getReciterOfflineDir(context, reciterId), getAyahFileName(surahNumber, ayahNumber))
    }

    private fun hasValidOfflineAudio(context: Context, reciterId: String, fileName: String): Boolean {
        if (ExternalSafAudioStorage.hasValidExternalFile(context, reciterId, fileName)) {
            return true
        }
        if (PublicQuranAudioStorage.hasValidPublicFile(context, reciterId, fileName)) {
            return true
        }
        val f = File(getReciterOfflineDir(context, reciterId), fileName)
        return f.exists() && f.length() > MIN_VALID_AUDIO_BYTES
    }

    fun isSurahDownloadedOffline(context: Context, reciterId: String, surahNumber: Int): Boolean {
        if (hasValidOfflineAudio(context, reciterId, getSurahFileName(surahNumber))) return true
        val verses = OfflineQuranDatabase.getVersesForSurah(context, surahNumber)
        if (verses.isEmpty()) return false
        return verses.all { v ->
            hasValidOfflineAudio(context, reciterId, getAyahFileName(surahNumber, v.ayahNumber))
        }
    }

    fun isSurahAyahsDownloadedOffline(context: Context, reciterId: String, surahNumber: Int): Boolean {
        val verses = OfflineQuranDatabase.getVersesForSurah(context, surahNumber)
        if (verses.isEmpty()) return false
        return verses.all { v ->
            hasValidOfflineAudio(context, reciterId, getAyahFileName(surahNumber, v.ayahNumber))
        }
    }

    fun isJuzDownloadedOffline(context: Context, reciterId: String, juzNumber: Int): Boolean {
        val juzVerses = OfflineQuranDatabase.getAllVerses(context).filter { it.juz == juzNumber }
        if (juzVerses.isEmpty()) return false
        val allAyahsPresent = juzVerses.all { v ->
            hasValidOfflineAudio(context, reciterId, getAyahFileName(v.surahNumber, v.ayahNumber))
        }
        if (allAyahsPresent) return true
        val surahsInJuz = juzVerses.map { it.surahNumber }.distinct()
        return surahsInJuz.isNotEmpty() && surahsInJuz.all { s ->
            hasValidOfflineAudio(context, reciterId, getSurahFileName(s))
        }
    }

    fun isFullMushafDownloadedOffline(context: Context, reciterId: String): Boolean {
        return (1..114).all { s ->
            isSurahDownloadedOffline(context, reciterId, s)
        }
    }

    fun refreshOfflineStorageStats(context: Context, reciter: QuranReciter = _playbackState.value.selectedReciter) {
        val appCtx = context.applicationContext
        val (extSurahs, extAyahs, extBytes) = ExternalSafAudioStorage.scanExternalStats(appCtx, reciter.id, forceRefresh = true)
        val (pubSurahs, pubAyahs, pubBytes) = PublicQuranAudioStorage.scanPublicStats(appCtx, reciter.id, forceRefresh = true)
        val dir = getReciterOfflineDir(appCtx, reciter.id)
        val files = dir.listFiles().orEmpty()
        var totalBytes = extBytes + pubBytes
        var surahsCount = extSurahs + pubSurahs
        var ayahsCount = extAyahs + pubAyahs
        for (f in files) {
            if (f.isFile && !f.name.endsWith(".tmp") && f.length() > MIN_VALID_AUDIO_BYTES) {
                val inExt = ExternalSafAudioStorage.hasValidExternalFile(appCtx, reciter.id, f.name)
                val inPub = PublicQuranAudioStorage.hasValidPublicFile(appCtx, reciter.id, f.name)
                if (!inExt && !inPub) {
                    totalBytes += f.length()
                    if (f.name.startsWith("surah_")) surahsCount++
                    else if (f.name.startsWith("ayah_")) ayahsCount++
                }
            }
        }
        val sizeMb = (totalBytes.toFloat() / (1024f * 1024f))
        _downloadState.value = _downloadState.value.copy(
            reciterId = reciter.id,
            reciterNameAr = reciter.nameAr,
            downloadedSurahsCount = surahsCount,
            downloadedAyahsCount = ayahsCount,
            totalStorageMb = sizeMb
        )
    }

    /**
     * Downloads a single Surah offline (both its full-surah MP3 and all its ayah-by-ayah MP3s
     * so both full surah playback and individual ayah tap/repeat work offline).
     */
    fun downloadSingleSurahOffline(
        context: Context,
        surahNumber: Int,
        includeAyahByAyah: Boolean = true,
        reciter: QuranReciter = _playbackState.value.selectedReciter
    ) {
        val appCtx = context.applicationContext
        val safeSurah = surahNumber.coerceIn(1, 114)
        val surahMeta = QuranDataHelper.getSurahByNumber(safeSurah)
        val surahName = surahMeta?.nameArabic ?: "سورة رقم $safeSurah"

        cancelActiveDownload(silent = true)

        activeDownloadJob = downloadScope.launch {
            val verses = if (includeAyahByAyah) {
                OfflineQuranDatabase.getVersesForSurah(appCtx, safeSurah)
            } else {
                emptyList()
            }
            // Total tasks = 1 full surah file + verses.size ayah files
            val totalTasks = 1 + verses.size
            var completed = 0
            var failed = 0

            AppDiagnosticLogger.logDownload(
                "بدء تحميل سورة $surahName",
                "القارئ: ${reciter.nameAr} • عدد الملفات: $totalTasks"
            )

            _downloadState.value = _downloadState.value.copy(
                isDownloading = true,
                activeScope = OfflineDownloadScope.SINGLE_SURAH,
                reciterId = reciter.id,
                reciterNameAr = reciter.nameAr,
                titleAr = "تحميل سورة $surahName (${reciter.nameAr})",
                currentItemLabel = "جاري تحميل السورة كاملة...",
                completedFiles = 0,
                totalFiles = totalTasks,
                statusMessage = null,
                errorMessage = null
            )

            try {
                // 1. Download Full Surah MP3
                ensureActive()
                val surahOk = downloadAudioForReciterIfMissing(
                    appCtx,
                    reciter.id,
                    getSurahFileName(safeSurah),
                    reciter.getMp3QuranSurahUrl(safeSurah)
                )
                if (surahOk) completed++ else failed++
                _downloadState.value = _downloadState.value.copy(
                    completedFiles = completed,
                    currentItemLabel = "تم تحميل ملف السورة ($surahName)"
                )

                // 2. Download each Ayah MP3 for ayah-by-ayah offline reading & repeat
                for (verse in verses) {
                    ensureActive()
                    _downloadState.value = _downloadState.value.copy(
                        currentItemLabel = "سورة $surahName • الآية ${verse.ayahNumber} من ${verses.size}"
                    )
                    val ok = downloadAudioForReciterIfMissing(
                        appCtx,
                        reciter.id,
                        getAyahFileName(safeSurah, verse.ayahNumber),
                        reciter.getAyahStreamUrl(safeSurah, verse.ayahNumber)
                    )
                    if (ok) completed++ else failed++
                    _downloadState.value = _downloadState.value.copy(completedFiles = completed)
                }

                refreshOfflineStorageStats(appCtx, reciter)
                if (completed > 0) {
                    val msg = "تم تحميل سورة $surahName بنجاح للعمل بدون إنترنت ✓"
                    AppDiagnosticLogger.logDownload("اكتمال تحميل سورة $surahName", "تم تحميل $completed ملف بنجاح")
                    _downloadState.value = _downloadState.value.copy(
                        isDownloading = false,
                        activeScope = null,
                        currentItemLabel = "",
                        statusMessage = msg,
                        errorMessage = null
                    )
                } else {
                    val err = "تعذر تحميل سورة $surahName. تحقق من اتصال الإنترنت."
                    AppDiagnosticLogger.logError("OfflineDownloadSurah", err)
                    _downloadState.value = _downloadState.value.copy(
                        isDownloading = false,
                        activeScope = null,
                        currentItemLabel = "",
                        errorMessage = err
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                refreshOfflineStorageStats(appCtx, reciter)
                _downloadState.value = _downloadState.value.copy(
                    isDownloading = false,
                    activeScope = null,
                    currentItemLabel = "",
                    statusMessage = "تم إيقاف التحميل مؤقتاً (الملفات المحملة محفوظة)"
                )
            } catch (e: Exception) {
                AppDiagnosticLogger.logError("OfflineDownloadSurah", e.localizedMessage ?: "Error", e)
                refreshOfflineStorageStats(appCtx, reciter)
                _downloadState.value = _downloadState.value.copy(
                    isDownloading = false,
                    activeScope = null,
                    currentItemLabel = "",
                    errorMessage = "حدث خطأ أثناء تحميل سورة $surahName: تحقق من الإنترنت"
                )
            }
        }
    }

    /**
     * Downloads a complete Juz' (1..30) offline: all ayahs in the selected Juz' + full surah MP3s
     * for the surahs touched by that Juz'.
     */
    fun downloadJuzOffline(
        context: Context,
        juzNumber: Int,
        reciter: QuranReciter = _playbackState.value.selectedReciter
    ) {
        val appCtx = context.applicationContext
        val safeJuz = juzNumber.coerceIn(1, 30)
        cancelActiveDownload(silent = true)

        activeDownloadJob = downloadScope.launch {
            val juzVerses = OfflineQuranDatabase.getAllVerses(appCtx).filter { it.juz == safeJuz }
            val surahsInJuz = juzVerses.map { it.surahNumber }.distinct()
            val totalTasks = surahsInJuz.size + juzVerses.size
            var completed = 0

            AppDiagnosticLogger.logDownload(
                "بدء تحميل الجزء $safeJuz",
                "القارئ: ${reciter.nameAr} • السور: ${surahsInJuz.size} • الآيات: ${juzVerses.size}"
            )

            _downloadState.value = _downloadState.value.copy(
                isDownloading = true,
                activeScope = OfflineDownloadScope.JUZ,
                reciterId = reciter.id,
                reciterNameAr = reciter.nameAr,
                titleAr = "تحميل الجزء $safeJuz كاملاً (${reciter.nameAr})",
                currentItemLabel = "جاري تجهيز ملفات الجزء $safeJuz...",
                completedFiles = 0,
                totalFiles = totalTasks.coerceAtLeast(1),
                statusMessage = null,
                errorMessage = null
            )

            try {
                // 1. Download full surah files for surahs in this Juz'
                for (surahNum in surahsInJuz) {
                    ensureActive()
                    val surahName = QuranDataHelper.getSurahByNumber(surahNum)?.nameArabic ?: "سورة $surahNum"
                    _downloadState.value = _downloadState.value.copy(
                        currentItemLabel = "الجزء $safeJuz • تحميل سورة $surahName"
                    )
                    if (downloadAudioForReciterIfMissing(
                            appCtx,
                            reciter.id,
                            getSurahFileName(surahNum),
                            reciter.getMp3QuranSurahUrl(surahNum)
                        )
                    ) {
                        completed++
                    }
                    _downloadState.value = _downloadState.value.copy(completedFiles = completed)
                }

                // 2. Download all Ayah files in this Juz'
                for ((idx, verse) in juzVerses.withIndex()) {
                    ensureActive()
                    _downloadState.value = _downloadState.value.copy(
                        currentItemLabel = "الجزء $safeJuz • سورة ${verse.surahNameAr} آية ${verse.ayahNumber} (${idx + 1}/${juzVerses.size})"
                    )
                    if (downloadAudioForReciterIfMissing(
                            appCtx,
                            reciter.id,
                            getAyahFileName(verse.surahNumber, verse.ayahNumber),
                            reciter.getAyahStreamUrl(verse.surahNumber, verse.ayahNumber)
                        )
                    ) {
                        completed++
                    }
                    if (idx % 3 == 0 || idx == juzVerses.lastIndex) {
                        _downloadState.value = _downloadState.value.copy(completedFiles = completed)
                    }
                }

                refreshOfflineStorageStats(appCtx, reciter)
                if (completed > 0) {
                    val msg = "تم تحميل الجزء $safeJuz بصوت ${reciter.nameAr} للعمل أوفلاين ✓"
                    AppDiagnosticLogger.logDownload("اكتمال تحميل الجزء $safeJuz", "تم حفظ $completed ملف")
                    _downloadState.value = _downloadState.value.copy(
                        isDownloading = false,
                        activeScope = null,
                        currentItemLabel = "",
                        statusMessage = msg,
                        errorMessage = null
                    )
                } else {
                    _downloadState.value = _downloadState.value.copy(
                        isDownloading = false,
                        activeScope = null,
                        currentItemLabel = "",
                        errorMessage = "تعذر تحميل الجزء $safeJuz. تحقق من الاتصال بالإنترنت."
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                refreshOfflineStorageStats(appCtx, reciter)
                _downloadState.value = _downloadState.value.copy(
                    isDownloading = false,
                    activeScope = null,
                    currentItemLabel = "",
                    statusMessage = "تم إيقاف تحميل الجزء $safeJuz (الملفات المحملة محفوظة)"
                )
            } catch (e: Exception) {
                AppDiagnosticLogger.logError("OfflineDownloadJuz", e.localizedMessage ?: "Error", e)
                refreshOfflineStorageStats(appCtx, reciter)
                _downloadState.value = _downloadState.value.copy(
                    isDownloading = false,
                    activeScope = null,
                    currentItemLabel = "",
                    errorMessage = "حدث خطأ أثناء تحميل الجزء $safeJuz"
                )
            }
        }
    }

    /**
     * Downloads the Full Mushaf (all 114 Surahs) for the selected reciter for offline playback.
     */
    fun downloadFullMushafOffline(
        context: Context,
        reciter: QuranReciter = _playbackState.value.selectedReciter
    ) {
        val appCtx = context.applicationContext
        cancelActiveDownload(silent = true)

        activeDownloadJob = downloadScope.launch {
            val totalSurahs = 114
            var completed = 0

            val targetPathDesc = if (ExternalSafAudioStorage.getConfiguredTreeUri(appCtx) != null) {
                "SAF External Folder"
            } else {
                PublicQuranAudioStorage.getPublicFolderDisplayPath(reciter.id)
            }
            AppDiagnosticLogger.logDownload(
                "بدء تحميل المصحف كاملاً (114 سورة)",
                "القارئ: ${reciter.nameAr} • المسار الدائم: $targetPathDesc"
            )

            _downloadState.value = _downloadState.value.copy(
                isDownloading = true,
                activeScope = OfflineDownloadScope.FULL_MUSHAF,
                reciterId = reciter.id,
                reciterNameAr = reciter.nameAr,
                titleAr = "تحميل المصحف كاملاً — 114 سورة (${reciter.nameAr})",
                currentItemLabel = "جاري بدء تحميل سور المصحف الشريف...",
                completedFiles = 0,
                totalFiles = totalSurahs,
                statusMessage = null,
                errorMessage = null
            )

            try {
                for (surahNum in 1..114) {
                    ensureActive()
                    val surahName = QuranDataHelper.getSurahByNumber(surahNum)?.nameArabic ?: "سورة $surahNum"
                    _downloadState.value = _downloadState.value.copy(
                        currentItemLabel = "جاري تحميل سورة $surahName ($surahNum / 114)"
                    )
                    val ok = downloadAudioForReciterIfMissing(
                        appCtx,
                        reciter.id,
                        getSurahFileName(surahNum),
                        reciter.getMp3QuranSurahUrl(surahNum)
                    )
                    if (ok) {
                        completed++
                    }
                    _downloadState.value = _downloadState.value.copy(completedFiles = completed)
                    if (surahNum % 5 == 0) {
                        refreshOfflineStorageStats(appCtx, reciter)
                    }
                }

                refreshOfflineStorageStats(appCtx, reciter)
                if (completed > 0) {
                    val msg = "تم تحميل المصحف كاملاً ($completed سورة) بصوت ${reciter.nameAr} للعمل أوفلاين ✓"
                    AppDiagnosticLogger.logDownload("اكتمال تحميل المصحف كاملاً", "تم تحميل $completed سورة")
                    _downloadState.value = _downloadState.value.copy(
                        isDownloading = false,
                        activeScope = null,
                        currentItemLabel = "",
                        statusMessage = msg,
                        errorMessage = null
                    )
                } else {
                    _downloadState.value = _downloadState.value.copy(
                        isDownloading = false,
                        activeScope = null,
                        currentItemLabel = "",
                        errorMessage = "تعذر تحميل المصحف كاملاً. تحقق من اتصالك بالإنترنت."
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                refreshOfflineStorageStats(appCtx, reciter)
                _downloadState.value = _downloadState.value.copy(
                    isDownloading = false,
                    activeScope = null,
                    currentItemLabel = "",
                    statusMessage = "تم إيقاف تحميل المصحف مؤقتاً (تم حفظ $completed سورة أوفلاين)"
                )
            } catch (e: Exception) {
                AppDiagnosticLogger.logError("OfflineDownloadFullMushaf", e.localizedMessage ?: "Error", e)
                refreshOfflineStorageStats(appCtx, reciter)
                _downloadState.value = _downloadState.value.copy(
                    isDownloading = false,
                    activeScope = null,
                    currentItemLabel = "",
                    errorMessage = "حدث خطأ أثناء تحميل المصحف كاملاً (تم حفظ $completed سورة)"
                )
            }
        }
    }

    fun cancelActiveDownload(silent: Boolean = false) {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        if (!silent) {
            AppDiagnosticLogger.logDownload("إلغاء التحميل الجاري", "بواسطة المستخدم")
            _downloadState.value = _downloadState.value.copy(
                isDownloading = false,
                activeScope = null,
                currentItemLabel = "",
                statusMessage = "تم إيقاف التحميل."
            )
        }
    }

    fun deleteOfflineAudioForReciter(context: Context, reciter: QuranReciter = _playbackState.value.selectedReciter) {
        val appCtx = context.applicationContext
        cancelActiveDownload(silent = true)
        val extDeleted = ExternalSafAudioStorage.deleteAllExternalFilesForReciter(appCtx, reciter.id)
        val pubDeleted = PublicQuranAudioStorage.deleteAllPublicFilesForReciter(appCtx, reciter.id)
        val dir = getReciterOfflineDir(appCtx, reciter.id)
        var deletedCount = extDeleted + pubDeleted
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.delete()) {
                deletedCount++
            }
        }
        AppDiagnosticLogger.logDownload("حذف الملفات الصوتية الأوفلاين", "القارئ: ${reciter.nameAr} • المحذوف: $deletedCount")
        refreshOfflineStorageStats(appCtx, reciter)
        _downloadState.value = _downloadState.value.copy(
            statusMessage = "تم حذف الملفات المحملة أوفلاين للقارئ ${reciter.nameAr}",
            errorMessage = null
        )
    }

    private fun downloadAudioForReciterIfMissing(
        context: Context,
        reciterId: String,
        fileName: String,
        urlString: String
    ): Boolean {
        if (hasValidOfflineAudio(context, reciterId, fileName)) {
            return true
        }
        val useExternalSaf = ExternalSafAudioStorage.getConfiguredTreeUri(context) != null
        val targetFile = File(getReciterOfflineDir(context, reciterId), fileName)
        val tempDir = File(context.cacheDir, "audio_dl_tmp").apply { if (!exists()) mkdirs() }
        val tempFile = File(tempDir, "${reciterId}_${fileName}.tmp")
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "MihrabiQuranAndroid/1.0")
                setRequestProperty("Accept-Encoding", "identity")
            }
            connection.connect()
            val code = connection.responseCode
            if (code in 200..299) {
                connection.inputStream.use { input ->
                    BufferedOutputStream(FileOutputStream(tempFile), 64 * 1024).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var bytesRead: Int
                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                        }
                        output.flush()
                    }
                }
                if (tempFile.exists() && tempFile.length() > MIN_VALID_AUDIO_BYTES) {
                    if (useExternalSaf) {
                        val writtenToSaf = tempFile.inputStream().use { input ->
                            ExternalSafAudioStorage.writeStreamToExternalFile(context, reciterId, fileName, input)
                        }
                        tempFile.delete()
                        writtenToSaf
                    } else {
                        val writtenToPublic = tempFile.inputStream().use { input ->
                            PublicQuranAudioStorage.writeStreamToPublicAudio(context, reciterId, fileName, input)
                        }
                        if (writtenToPublic) {
                            tempFile.delete()
                            true
                        } else {
                            // Fallback to internal storage only if public storage write is unavailable
                            if (targetFile.exists()) targetFile.delete()
                            val moved = tempFile.renameTo(targetFile)
                            if (!moved) {
                                tempFile.copyTo(targetFile, overwrite = true)
                                tempFile.delete()
                            }
                            targetFile.exists() && targetFile.length() > MIN_VALID_AUDIO_BYTES
                        }
                    }
                } else {
                    tempFile.delete()
                    false
                }
            } else {
                tempFile.delete()
                false
            }
        } catch (e: Exception) {
            tempFile.delete()
            Log.w(TAG, "Failed downloading $urlString: ${e.message}")
            false
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    // =========================================================================
    // AUDIO PLAYBACK (OFFLINE-FIRST WITH ONLINE STREAM FALLBACK)
    // =========================================================================

    private fun setPlayerDataSourceOfflineFirst(
        context: Context,
        mp: MediaPlayer,
        reciterId: String,
        fileName: String,
        onlineUrl: String
    ): Pair<Boolean, Boolean> {
        // Returns Pair(isPlayingOffline, isExternalOrPublicContentUri)
        val safUri = ExternalSafAudioStorage.getExternalAudioUri(context, reciterId, fileName)
        if (safUri != null) {
            try {
                val pfd = context.contentResolver.openFileDescriptor(safUri, "r")
                if (pfd != null) {
                    pfd.use { descriptor ->
                        mp.setDataSource(descriptor.fileDescriptor)
                    }
                    return true to true
                }
            } catch (e: Exception) {
                Log.w(TAG, "SAF audio open failed for $fileName: ${e.message}")
            }
        }

        val publicEntry = PublicQuranAudioStorage.getPublicAudioEntry(context, reciterId, fileName)
        if (publicEntry != null) {
            try {
                if (publicEntry.uri != null) {
                    val pfd = context.contentResolver.openFileDescriptor(publicEntry.uri, "r")
                    if (pfd != null) {
                        pfd.use { descriptor ->
                            mp.setDataSource(descriptor.fileDescriptor)
                        }
                        return true to true
                    }
                } else if (publicEntry.file != null && publicEntry.file.exists() && publicEntry.file.length() > MIN_VALID_AUDIO_BYTES) {
                    mp.setDataSource(publicEntry.file.absolutePath)
                    return true to false
                }
            } catch (e: Exception) {
                Log.w(TAG, "Public audio open failed for $fileName: ${e.message}")
            }
        }

        val localFile = File(getReciterOfflineDir(context, reciterId), fileName)
        if (localFile.exists() && localFile.length() > MIN_VALID_AUDIO_BYTES) {
            mp.setDataSource(localFile.absolutePath)
            return true to false
        }

        mp.setDataSource(onlineUrl)
        return false to false
    }

    /**
     * Plays a specific Ayah with offline-first priority:
     * 1) Checks external SAF audio folder (`ayah_XXX_YYY.mp3`), then internal offline file.
     * 2) Otherwise streams online from everyayah.com.
     * 3) If online stream fails, falls back to local or online Full Surah MP3.
     */
    fun playAyahOnline(
        context: Context,
        surahNumber: Int,
        surahNameAr: String,
        ayahNumber: Int,
        page: Int,
        repeatIteration: Int = 1
    ) {
        releaseMediaPlayer()
        val appCtx = context.applicationContext
        val state = _playbackState.value
        val reciter = state.selectedReciter
        val ayahFileName = getAyahFileName(surahNumber, ayahNumber)
        val hasLocalAyah = hasValidOfflineAudio(appCtx, reciter.id, ayahFileName)

        AppDiagnosticLogger.logAudio(
            if (hasLocalAyah) "تشغيل آية (أوفلاين)" else "تشغيل آية (أونلاين)",
            "سورة $surahNameAr ($surahNumber:$ayahNumber) • القارئ: ${reciter.nameAr} • تكرار: $repeatIteration"
        )

        _playbackState.value = state.copy(
            isPlaying = false,
            isLoading = true,
            isFullSurahMode = false,
            isPlayingOfflineFile = hasLocalAyah,
            currentSurahNumber = surahNumber,
            currentSurahNameAr = surahNameAr,
            currentAyahNumber = ayahNumber,
            currentPage = page,
            currentRepeatIteration = repeatIteration,
            errorMessage = null
        )

        try {
            val mp = MediaPlayer()
            mediaPlayer = mp
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            val (usedOffline, usedSaf) = setPlayerDataSourceOfflineFirst(
                context = appCtx,
                mp = mp,
                reciterId = reciter.id,
                fileName = ayahFileName,
                onlineUrl = reciter.getAyahStreamUrl(surahNumber, ayahNumber)
            )
            mp.setOnPreparedListener { player ->
                player.start()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = true,
                    isLoading = false,
                    isPlayingOfflineFile = usedOffline,
                    errorMessage = null
                )
            }
            mp.setOnCompletionListener {
                handleAyahPlaybackCompleted(appCtx)
            }
            mp.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Ayah playback error ($what/$extra), falling back to full surah")
                if (usedSaf) {
                    ExternalSafAudioStorage.deleteExternalFileIfExists(appCtx, reciter.id, ayahFileName)
                    PublicQuranAudioStorage.deletePublicFileIfExists(appCtx, reciter.id, ayahFileName)
                } else if (usedOffline) {
                    PublicQuranAudioStorage.deletePublicFileIfExists(appCtx, reciter.id, ayahFileName)
                    getOfflineAyahFile(appCtx, reciter.id, surahNumber, ayahNumber).delete()
                }
                playFullSurahFromMp3Quran(appCtx, surahNumber, surahNameAr, page)
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "Error playing Ayah", e)
            AppDiagnosticLogger.logError("playAyahOnline", e.localizedMessage ?: "Ayah playback error", e)
            // If offline full-surah exists, fallback to it
            if (hasValidOfflineAudio(appCtx, reciter.id, getSurahFileName(surahNumber))) {
                playFullSurahFromMp3Quran(appCtx, surahNumber, surahNameAr, page)
            } else {
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    isLoading = false,
                    errorMessage = "تعذر تشغيل الآية. يمكنك تحميل السورة أو الجزء أوفلاين من إعدادات الصوت."
                )
            }
        }
    }

    /**
     * Plays the full Surah with offline-first priority:
     * 1) Checks external SAF audio folder (`surah_XXX.mp3`), then internal offline Surah MP3.
     * 2) Otherwise streams directly from mp3quran.net official server.
     */
    fun playFullSurahFromMp3Quran(
        context: Context,
        surahNumber: Int,
        surahNameAr: String,
        page: Int
    ) {
        releaseMediaPlayer()
        val appCtx = context.applicationContext
        val state = _playbackState.value
        val reciter = state.selectedReciter
        val surahFileName = getSurahFileName(surahNumber)
        val hasLocalSurah = hasValidOfflineAudio(appCtx, reciter.id, surahFileName)

        AppDiagnosticLogger.logAudio(
            if (hasLocalSurah) "تشغيل سورة كاملة (أوفلاين)" else "تشغيل سورة كاملة (أونلاين)",
            "سورة $surahNameAr ($surahNumber) • القارئ: ${reciter.nameAr}"
        )

        _playbackState.value = state.copy(
            isPlaying = false,
            isLoading = true,
            isFullSurahMode = true,
            isPlayingOfflineFile = hasLocalSurah,
            currentSurahNumber = surahNumber,
            currentSurahNameAr = surahNameAr,
            currentPage = page,
            currentRepeatIteration = 1,
            errorMessage = null
        )

        try {
            val mp = MediaPlayer()
            mediaPlayer = mp
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            val (usedOffline, usedSaf) = setPlayerDataSourceOfflineFirst(
                context = appCtx,
                mp = mp,
                reciterId = reciter.id,
                fileName = surahFileName,
                onlineUrl = reciter.getMp3QuranSurahUrl(surahNumber)
            )
            mp.setOnPreparedListener { player ->
                player.start()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = true,
                    isLoading = false,
                    isPlayingOfflineFile = usedOffline,
                    errorMessage = null
                )
            }
            mp.setOnCompletionListener {
                val cur = _playbackState.value
                if (cur.targetRepeatCount == -1 || cur.currentRepeatIteration < cur.targetRepeatCount) {
                    val nextIter = cur.currentRepeatIteration + 1
                    playFullSurahFromMp3Quran(appCtx, surahNumber, surahNameAr, page)
                    _playbackState.value = _playbackState.value.copy(currentRepeatIteration = nextIter)
                } else {
                    stopPlayback()
                }
            }
            mp.setOnErrorListener { _, what, extra ->
                if (usedSaf) {
                    ExternalSafAudioStorage.deleteExternalFileIfExists(appCtx, reciter.id, surahFileName)
                    PublicQuranAudioStorage.deletePublicFileIfExists(appCtx, reciter.id, surahFileName)
                } else if (usedOffline) {
                    PublicQuranAudioStorage.deletePublicFileIfExists(appCtx, reciter.id, surahFileName)
                    getOfflineSurahFile(appCtx, reciter.id, surahNumber).delete()
                }
                AppDiagnosticLogger.logError(
                    "playFullSurah",
                    "فشل تشغيل السورة ($surahNameAr) كود: $what/$extra"
                )
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    isLoading = false,
                    errorMessage = "تعذر تشغيل السورة. قم بتحميل السورة أو المصحف أوفلاين للعمل بدون إنترنت."
                )
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "Error playing Surah", e)
            AppDiagnosticLogger.logError("playFullSurah", e.localizedMessage ?: "Surah error", e)
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                isLoading = false,
                errorMessage = "تعذر تشغيل السورة"
            )
        }
    }

    private fun handleAyahPlaybackCompleted(context: Context) {
        val current = _playbackState.value
        val targetRepeats = current.targetRepeatCount

        // 1. Check if we should repeat the same Ayah again
        if (targetRepeats == -1 || current.currentRepeatIteration < targetRepeats) {
            playAyahOnline(
                context = context,
                surahNumber = current.currentSurahNumber,
                surahNameAr = current.currentSurahNameAr,
                ayahNumber = current.currentAyahNumber,
                page = current.currentPage,
                repeatIteration = current.currentRepeatIteration + 1
            )
            return
        }

        // 2. If repeat finished and autoAdvanceNextAyah is enabled, play next Ayah
        if (current.autoAdvanceNextAyah) {
            val nextVerse = findNextVerse(context, current.currentSurahNumber, current.currentAyahNumber)
            if (nextVerse != null) {
                playAyahOnline(
                    context = context,
                    surahNumber = nextVerse.surahNumber,
                    surahNameAr = nextVerse.surahNameAr,
                    ayahNumber = nextVerse.ayahNumber,
                    page = nextVerse.page,
                    repeatIteration = 1
                )
                return
            }
        }

        // Otherwise stop cleanly
        stopPlayback()
    }

    fun playNextAyah(context: Context) {
        val current = _playbackState.value
        val nextVerse = findNextVerse(context, current.currentSurahNumber, current.currentAyahNumber)
        if (nextVerse != null) {
            playAyahOnline(
                context = context,
                surahNumber = nextVerse.surahNumber,
                surahNameAr = nextVerse.surahNameAr,
                ayahNumber = nextVerse.ayahNumber,
                page = nextVerse.page,
                repeatIteration = 1
            )
        }
    }

    fun playPreviousAyah(context: Context) {
        val current = _playbackState.value
        val prevVerse = findPreviousVerse(context, current.currentSurahNumber, current.currentAyahNumber)
        if (prevVerse != null) {
            playAyahOnline(
                context = context,
                surahNumber = prevVerse.surahNumber,
                surahNameAr = prevVerse.surahNameAr,
                ayahNumber = prevVerse.ayahNumber,
                page = prevVerse.page,
                repeatIteration = 1
            )
        }
    }

    private fun findNextVerse(context: Context, surahNumber: Int, ayahNumber: Int): OfflineVerse? {
        val sameSurahNext = OfflineQuranDatabase.getVerse(context, surahNumber, ayahNumber + 1)
        if (sameSurahNext != null) return sameSurahNext
        if (surahNumber < 114) {
            return OfflineQuranDatabase.getVerse(context, surahNumber + 1, 1)
        }
        return null
    }

    private fun findPreviousVerse(context: Context, surahNumber: Int, ayahNumber: Int): OfflineVerse? {
        if (ayahNumber > 1) {
            return OfflineQuranDatabase.getVerse(context, surahNumber, ayahNumber - 1)
        }
        if (surahNumber > 1) {
            val prevSurahVerses = OfflineQuranDatabase.getVersesForSurah(context, surahNumber - 1)
            return prevSurahVerses.lastOrNull()
        }
        return null
    }

    fun togglePlayPause() {
        try {
            val player = mediaPlayer
            if (player != null) {
                if (player.isPlaying) {
                    player.pause()
                    AppDiagnosticLogger.logAudio("إيقاف مؤقت للصوت", "")
                    _playbackState.value = _playbackState.value.copy(isPlaying = false)
                } else {
                    player.start()
                    AppDiagnosticLogger.logAudio("استئناف تشغيل الصوت", "")
                    _playbackState.value = _playbackState.value.copy(isPlaying = true)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error toggling play/pause", e)
        }
    }

    fun stopPlayback() {
        AppDiagnosticLogger.logAudio("إيقاف الصوت", "")
        releaseMediaPlayer()
        stopWordPronunciation()
        _playbackState.value = _playbackState.value.copy(
            isPlaying = false,
            isLoading = false,
            currentRepeatIteration = 1
        )
    }

    /**
     * Pronounces a single Quranic word twice consecutively (2x) when the user long-presses
     * that specific word in the Mushaf, highlighting the word without opening any popup menu.
     */
    fun playSingleWordTwice(
        context: Context,
        surahNumber: Int,
        ayahNumber: Int,
        wordIndex1Based: Int,
        wordText: String,
        totalWordsInAyah: Int = 1
    ) {
        if (_playbackState.value.isPlaying) {
            togglePlayPause()
        }

        val gen = wordPlaybackGeneration.incrementAndGet()
        val safeWordIdx = wordIndex1Based.coerceAtLeast(1)
        val wordKey = "$surahNumber:$ayahNumber:$safeWordIdx"
        val appCtx = context.applicationContext

        // Immediately reflect inline word highlight on UI thread (zero reflow, zero banner)
        _activeWordState.value = ActiveWordPronunciationState(
            wordKey = wordKey,
            surahNumber = surahNumber,
            ayahNumber = ayahNumber,
            wordIndex = safeWordIdx,
            wordText = wordText,
            currentIteration = 1,
            totalIterations = 2,
            isPlaying = true
        )

        AppDiagnosticLogger.logAudio(
            "نطق كلمة (ضغطة مطولة)",
            "الكلمة: $wordText ($surahNumber:$ayahNumber كلمة #$safeWordIdx)"
        )

        val surah3 = String.format(Locale.US, "%03d", surahNumber.coerceIn(1, 114))
        val ayah3 = String.format(Locale.US, "%03d", ayahNumber.coerceAtLeast(1))
        val word3 = String.format(Locale.US, "%03d", safeWordIdx)
        val primaryWbwUrl = "https://audio.qurancdn.com/wbw/${surah3}_${ayah3}_${word3}.mp3"
        val backupWbwUrl = "https://verses.quran.com/wbw/${surah3}_${ayah3}_${word3}.mp3"

        // Strictly offload player teardown, URL/file resolution, and MediaPlayer preparation to Dispatchers.IO
        downloadScope.launch {
            if (wordPlaybackGeneration.get() != gen) return@launch
            releaseWordMediaPlayerOnly()
            if (wordPlaybackGeneration.get() != gen) return@launch
            playWordFromUrlTwice(
                context = appCtx,
                url = primaryWbwUrl,
                fallbackUrl = backupWbwUrl,
                wordKey = wordKey,
                surahNumber = surahNumber,
                ayahNumber = ayahNumber,
                wordIndex1Based = safeWordIdx,
                totalWordsInAyah = totalWordsInAyah.coerceAtLeast(1),
                wordText = wordText,
                generation = gen
            )
        }
    }

    private fun playWordFromUrlTwice(
        context: Context,
        url: String,
        fallbackUrl: String?,
        wordKey: String,
        surahNumber: Int,
        ayahNumber: Int,
        wordIndex1Based: Int,
        totalWordsInAyah: Int,
        wordText: String,
        generation: Long = wordPlaybackGeneration.get()
    ) {
        if (wordPlaybackGeneration.get() != generation) return
        try {
            val mp = MediaPlayer()
            synchronized(wordPlayerLock) {
                if (wordPlaybackGeneration.get() != generation) {
                    try { mp.release() } catch (_: Exception) {}
                    return
                }
                wordMediaPlayer = mp
            }
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(url)
            var currentIter = 1

            mp.setOnPreparedListener { player ->
                if (wordPlaybackGeneration.get() != generation || _activeWordState.value?.wordKey != wordKey) {
                    downloadScope.launch { releaseWordMediaPlayerOnly() }
                    return@setOnPreparedListener
                }
                _activeWordState.value = _activeWordState.value?.copy(
                    currentIteration = 1,
                    isPlaying = true
                )
                player.start()
            }

            mp.setOnCompletionListener { player ->
                if (wordPlaybackGeneration.get() != generation || _activeWordState.value?.wordKey != wordKey) {
                    downloadScope.launch { releaseWordMediaPlayerOnly() }
                    return@setOnCompletionListener
                }
                if (currentIter < 2) {
                    currentIter = 2
                    val replayTask = Runnable {
                        if (wordPlaybackGeneration.get() == generation && _activeWordState.value?.wordKey == wordKey && wordMediaPlayer === player) {
                            try {
                                _activeWordState.value = _activeWordState.value?.copy(
                                    currentIteration = 2,
                                    isPlaying = true
                                )
                                player.seekTo(0)
                                player.start()
                            } catch (_: Exception) {
                                stopWordPronunciation()
                            }
                        }
                    }
                    wordSliceRunnable = replayTask
                    mainHandler.postDelayed(replayTask, 280L)
                } else {
                    val clearTask = Runnable {
                        if (wordPlaybackGeneration.get() == generation && _activeWordState.value?.wordKey == wordKey) {
                            stopWordPronunciation()
                        }
                    }
                    wordSliceRunnable = clearTask
                    mainHandler.postDelayed(clearTask, 180L)
                }
            }

            mp.setOnErrorListener { _, _, _ ->
                if (wordPlaybackGeneration.get() != generation) return@setOnErrorListener true
                downloadScope.launch {
                    releaseWordMediaPlayerOnly()
                    if (wordPlaybackGeneration.get() != generation) return@launch
                    if (fallbackUrl != null) {
                        playWordFromUrlTwice(
                            context = context,
                            url = fallbackUrl,
                            fallbackUrl = null,
                            wordKey = wordKey,
                            surahNumber = surahNumber,
                            ayahNumber = ayahNumber,
                            wordIndex1Based = wordIndex1Based,
                            totalWordsInAyah = totalWordsInAyah,
                            wordText = wordText,
                            generation = generation
                        )
                    } else {
                        playWordFromReciterAyahSliceOrTts(
                            context = context,
                            wordKey = wordKey,
                            surahNumber = surahNumber,
                            ayahNumber = ayahNumber,
                            wordIndex1Based = wordIndex1Based,
                            totalWordsInAyah = totalWordsInAyah,
                            wordText = wordText,
                            generation = generation
                        )
                    }
                }
                true
            }

            mp.prepareAsync()
        } catch (_: Exception) {
            downloadScope.launch {
                if (wordPlaybackGeneration.get() != generation) return@launch
                playWordFromReciterAyahSliceOrTts(
                    context = context,
                    wordKey = wordKey,
                    surahNumber = surahNumber,
                    ayahNumber = ayahNumber,
                    wordIndex1Based = wordIndex1Based,
                    totalWordsInAyah = totalWordsInAyah,
                    wordText = wordText,
                    generation = generation
                )
            }
        }
    }

    private fun playWordFromReciterAyahSliceOrTts(
        context: Context,
        wordKey: String,
        surahNumber: Int,
        ayahNumber: Int,
        wordIndex1Based: Int,
        totalWordsInAyah: Int,
        wordText: String,
        generation: Long = wordPlaybackGeneration.get()
    ) {
        if (wordPlaybackGeneration.get() != generation) return
        try {
            val reciter = _playbackState.value.selectedReciter
            val mp = MediaPlayer()
            synchronized(wordPlayerLock) {
                if (wordPlaybackGeneration.get() != generation) {
                    try { mp.release() } catch (_: Exception) {}
                    return
                }
                wordMediaPlayer = mp
            }
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            setPlayerDataSourceOfflineFirst(
                context = context,
                mp = mp,
                reciterId = reciter.id,
                fileName = getAyahFileName(surahNumber, ayahNumber),
                onlineUrl = reciter.getAyahStreamUrl(surahNumber, ayahNumber)
            )
            mp.setOnPreparedListener { player ->
                if (wordPlaybackGeneration.get() != generation || _activeWordState.value?.wordKey != wordKey) {
                    downloadScope.launch { releaseWordMediaPlayerOnly() }
                    return@setOnPreparedListener
                }
                val totalDur = player.duration.coerceAtLeast(1200)
                val safeTotalWords = totalWordsInAyah.coerceAtLeast(1)
                val sliceDuration = (totalDur.toFloat() / safeTotalWords.toFloat()).toInt().coerceIn(650, 2600)
                val startMs = (((wordIndex1Based - 1).coerceAtLeast(0).toFloat() / safeTotalWords.toFloat()) * totalDur)
                    .toInt()
                    .coerceIn(0, (totalDur - 400).coerceAtLeast(0))

                _activeWordState.value = _activeWordState.value?.copy(currentIteration = 1, isPlaying = true)
                player.seekTo(startMs)
                player.start()

                val firstStopRunnable = Runnable {
                    if (wordPlaybackGeneration.get() == generation && _activeWordState.value?.wordKey == wordKey && wordMediaPlayer === player) {
                        try {
                            if (player.isPlaying) player.pause()
                            val secondPlayRunnable = Runnable {
                                if (wordPlaybackGeneration.get() == generation && _activeWordState.value?.wordKey == wordKey && wordMediaPlayer === player) {
                                    try {
                                        _activeWordState.value = _activeWordState.value?.copy(
                                            currentIteration = 2,
                                            isPlaying = true
                                        )
                                        player.seekTo(startMs)
                                        player.start()
                                        val finalStopRunnable = Runnable {
                                            if (wordPlaybackGeneration.get() == generation && _activeWordState.value?.wordKey == wordKey) {
                                                stopWordPronunciation()
                                            }
                                        }
                                        wordSliceRunnable = finalStopRunnable
                                        mainHandler.postDelayed(finalStopRunnable, sliceDuration.toLong())
                                    } catch (_: Exception) {
                                        stopWordPronunciation()
                                    }
                                }
                            }
                            wordSliceRunnable = secondPlayRunnable
                            mainHandler.postDelayed(secondPlayRunnable, 280L)
                        } catch (_: Exception) {
                            stopWordPronunciation()
                        }
                    }
                }
                wordSliceRunnable = firstStopRunnable
                mainHandler.postDelayed(firstStopRunnable, sliceDuration.toLong())
            }
            mp.setOnErrorListener { _, _, _ ->
                if (wordPlaybackGeneration.get() != generation) return@setOnErrorListener true
                downloadScope.launch {
                    releaseWordMediaPlayerOnly()
                    if (wordPlaybackGeneration.get() == generation) {
                        speakWordTwiceViaTts(context, wordKey, wordText)
                    }
                }
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            speakWordTwiceViaTts(context, wordKey, wordText)
        }
    }

    private fun speakWordTwiceViaTts(context: Context, wordKey: String, wordText: String) {
        val invokeSpeak = {
            val tts = arabicTts
            if (tts != null && _activeWordState.value?.wordKey == wordKey) {
                tts.setSpeechRate(0.82f)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        if (utteranceId == "WORD_2") {
                            _activeWordState.value = _activeWordState.value?.copy(
                                currentIteration = 2,
                                isPlaying = true
                            )
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == "WORD_2" && _activeWordState.value?.wordKey == wordKey) {
                            mainHandler.postDelayed({
                                if (_activeWordState.value?.wordKey == wordKey) {
                                    stopWordPronunciation()
                                }
                            }, 200L)
                        }
                    }

                    override fun onError(utteranceId: String?) {
                        if (_activeWordState.value?.wordKey == wordKey) {
                            stopWordPronunciation()
                        }
                    }
                })
                tts.speak(wordText, TextToSpeech.QUEUE_FLUSH, null, "WORD_1")
                tts.playSilentUtterance(300L, TextToSpeech.QUEUE_ADD, "WORD_PAUSE")
                tts.speak(wordText, TextToSpeech.QUEUE_ADD, null, "WORD_2")
            } else {
                mainHandler.postDelayed({
                    if (_activeWordState.value?.wordKey == wordKey) {
                        stopWordPronunciation()
                    }
                }, 1500L)
            }
        }

        if (arabicTts != null && isTtsReady) {
            invokeSpeak()
        } else {
            arabicTts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    arabicTts?.language = Locale("ar")
                    isTtsReady = true
                    invokeSpeak()
                } else {
                    mainHandler.postDelayed({
                        if (_activeWordState.value?.wordKey == wordKey) {
                            stopWordPronunciation()
                        }
                    }, 1500L)
                }
            }
        }
    }

    fun stopWordPronunciation() {
        wordPlaybackGeneration.incrementAndGet()
        if (_activeWordState.value != null) {
            _activeWordState.value = null
        }
        wordSliceRunnable?.let { mainHandler.removeCallbacks(it) }
        wordSliceRunnable = null
        val hadActivePlayerOrTts = (wordMediaPlayer != null || arabicTts != null)
        if (hadActivePlayerOrTts) {
            downloadScope.launch {
                releaseWordMediaPlayerOnly()
                try {
                    arabicTts?.stop()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun releaseWordMediaPlayerOnly() {
        wordSliceRunnable?.let { mainHandler.removeCallbacks(it) }
        wordSliceRunnable = null
        val mpToRelease = synchronized(wordPlayerLock) {
            val existing = wordMediaPlayer
            wordMediaPlayer = null
            existing
        } ?: return
        try {
            if (mpToRelease.isPlaying) {
                mpToRelease.stop()
            }
            mpToRelease.reset()
            mpToRelease.release()
        } catch (_: Exception) {
        }
    }

    private fun releaseMediaPlayer() {
        try {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    mp.stop()
                }
                mp.reset()
                mp.release()
            }
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }
    }
}
