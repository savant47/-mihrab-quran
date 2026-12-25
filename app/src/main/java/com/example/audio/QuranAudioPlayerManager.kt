package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.widget.Toast
import com.example.data.OfflineQuranDatabase
import com.example.data.OfflineVerse
import com.example.data.QuranDataHelper
import com.example.data.local.AppDiagnosticLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class QuranReciter(
    val id: String,
    val nameAr: String,
    val styleAr: String,
    val mp3QuranServerBaseUrl: String,
    val ayahStreamSubfolder: String,
    val quranComReciterId: Int? = null,
    val mp3QuranReadId: Int? = null
) {
    /**
     * True if this reciter's source (Quran.com API v4) provides word-level timing segments
     * inside `timings_XXX.json` for offline word pronunciation.
     */
    val supportsOfflineWordTimings: Boolean
        get() = quranComReciterId != null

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
    val isPaused: Boolean = false,
    val isLoading: Boolean = false,
    val isFullSurahMode: Boolean = false,
    val isSingleAyahOnlySession: Boolean = false,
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
    val isDeleting: Boolean = false,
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
            ayahStreamSubfolder = "Alafasy_128kbps",
            quranComReciterId = 7
        ),
        QuranReciter(
            id = "husary",
            nameAr = "محمود خليل الحصري",
            styleAr = "مرتل (المصحف المعلم) - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server13.mp3quran.net/husr",
            ayahStreamSubfolder = "Husary_128kbps",
            quranComReciterId = 6
        ),
        QuranReciter(
            id = "abdulbasit",
            nameAr = "عبد الباسط عبد الصمد",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server7.mp3quran.net/basit",
            ayahStreamSubfolder = "Abdul_Basit_Murattal_192kbps",
            quranComReciterId = 2,
            mp3QuranReadId = 51
        ),
        QuranReciter(
            id = "minshawi",
            nameAr = "محمد صديق المنشاوي",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server10.mp3quran.net/minsh",
            ayahStreamSubfolder = "Minshawy_Murattal_128kbps",
            quranComReciterId = 9,
            mp3QuranReadId = 112
        ),
        QuranReciter(
            id = "maher",
            nameAr = "ماهر المعيقلي",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server12.mp3quran.net/maher",
            ayahStreamSubfolder = "MaherAlMuaiqly128kbps",
            mp3QuranReadId = 102
        ),
        QuranReciter(
            id = "yasser",
            nameAr = "ياسر الدوسري",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server11.mp3quran.net/yasser",
            ayahStreamSubfolder = "Yasser_Ad-Dussary_128kbps",
            mp3QuranReadId = 92
        ),
        QuranReciter(
            id = "sudais",
            nameAr = "عبد الرحمن السديس",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server11.mp3quran.net/sds",
            ayahStreamSubfolder = "Abdurrahmaan_As-Sudais_192kbps",
            quranComReciterId = 3
        ),
        QuranReciter(
            id = "shuraym",
            nameAr = "سعود الشريم",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server7.mp3quran.net/shur",
            ayahStreamSubfolder = "Saood_ash-Shuraym_128kbps",
            quranComReciterId = 10,
            mp3QuranReadId = 31
        ),
        QuranReciter(
            id = "ajamy",
            nameAr = "أحمد بن علي العجمي",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server10.mp3quran.net/ajm",
            ayahStreamSubfolder = "ahmed_ibn_ali_al_ajamy_128kbps",
            mp3QuranReadId = 5
        ),
        QuranReciter(
            id = "qatami",
            nameAr = "ناصر القطامي",
            styleAr = "مرتل - mp3quran.net",
            mp3QuranServerBaseUrl = "https://server6.mp3quran.net/qtm",
            ayahStreamSubfolder = "Nasser_Alqatami_128kbps",
            mp3QuranReadId = 86
        )
    )

    private const val ONLINE_TIMEOUT_MS = 5000L
    private const val UI_PROGRESS_THROTTLE_MS = 300L
    private const val OFFLINE_MISSING_MSG = "السورة غير محمّلة أوفلاين — يرجى تحميلها أو الاتصال بالإنترنت"

    private var mediaPlayer: MediaPlayer? = null
    private var wordMediaPlayer: MediaPlayer? = null
    private var arabicTts: TextToSpeech? = null
    private var isTtsReady: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var wordSliceRunnable: Runnable? = null

    private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val playbackGeneration = AtomicLong(0L)
    private val wordPlaybackGeneration = AtomicLong(0L)
    private val mainPlayerLock = Any()
    private val wordPlayerLock = Any()
    private var onlinePrepareTimeoutJob: Job? = null
    private var ayahSliceMonitorJob: Job? = null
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
        refreshOfflineStorageStats(context, reciter, forceRefresh = false)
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

    private val storageStatsRefreshLock = Any()

    fun refreshOfflineStorageStats(
        context: Context,
        reciter: QuranReciter = _playbackState.value.selectedReciter,
        forceRefresh: Boolean = true
    ) {
        val appCtx = context.applicationContext
        audioScope.launch {
            synchronized(storageStatsRefreshLock) {
                val (extSurahs, extAyahs, extBytes) = ExternalSafAudioStorage.scanExternalStats(
                    appCtx,
                    reciter.id,
                    forceRefresh = forceRefresh
                )
                val (pubSurahs, pubAyahs, pubBytes) = PublicQuranAudioStorage.scanPublicStats(
                    appCtx,
                    reciter.id,
                    forceRefresh = forceRefresh
                )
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
        }
    }

    /**
     * Downloads a single Surah offline (both its full-surah MP3 and all its ayah-by-ayah MP3s
     * so both full surah playback and individual ayah tap/repeat work offline).
     */
    fun downloadSingleSurahOffline(
        context: Context,
        surahNumber: Int,
        includeAyahByAyah: Boolean = false,
        reciter: QuranReciter = _playbackState.value.selectedReciter
    ) {
        val appCtx = context.applicationContext
        val safeSurah = surahNumber.coerceIn(1, 114)
        val surahMeta = QuranDataHelper.getSurahByNumber(safeSurah)
        val surahName = surahMeta?.nameArabic ?: "سورة رقم $safeSurah"

        cancelActiveDownload(silent = true)

        activeDownloadJob = downloadScope.launch {
            AppDiagnosticLogger.logDownload(
                "بدء تحميل سورة $surahName",
                "القارئ: ${reciter.nameAr}"
            )

            _downloadState.value = _downloadState.value.copy(
                isDownloading = true,
                activeScope = OfflineDownloadScope.SINGLE_SURAH,
                reciterId = reciter.id,
                reciterNameAr = reciter.nameAr,
                titleAr = "تحميل سورة $surahName (${reciter.nameAr})",
                currentItemLabel = "جاري تحميل السورة والتوقيتات...",
                completedFiles = 0,
                totalFiles = 2,
                statusMessage = null,
                errorMessage = null
            )

            try {
                ensureActive()
                val timings = QuranTimingsRepository.fetchAndSaveSurahTimingsIfMissing(appCtx, reciter, safeSurah)
                val surahAudioUrl = timings?.audioUrl?.takeIf { it.isNotBlank() }
                    ?: reciter.getMp3QuranSurahUrl(safeSurah)

                val surahOk = downloadAudioForReciterIfMissing(
                    appCtx,
                    reciter.id,
                    getSurahFileName(safeSurah),
                    surahAudioUrl
                )
                val completed = (if (surahOk) 1 else 0) + (if (timings != null) 1 else 0)
                refreshOfflineStorageStats(appCtx, reciter)
                if (surahOk) {
                    val msg = "تم تحميل سورة $surahName وتوقيتات الآيات بنجاح للعمل بدون إنترنت ✓"
                    AppDiagnosticLogger.logDownload("اكتمال تحميل سورة $surahName", msg)
                    _downloadState.value = _downloadState.value.copy(
                        isDownloading = false,
                        activeScope = null,
                        completedFiles = 2,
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
                        completedFiles = completed,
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
     * Downloads a complete Juz' (1..30) offline: 1 MP3 + 1 timings JSON per surah in the Juz'
     * (keeps SAF fast without thousands of tiny files).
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
            val totalTasks = surahsInJuz.size.coerceAtLeast(1)
            var completed = 0
            var lastUiEmitMs = 0L

            AppDiagnosticLogger.logDownload(
                "بدء تحميل الجزء $safeJuz",
                "القارئ: ${reciter.nameAr} • السور: ${surahsInJuz.size}"
            )

            _downloadState.value = _downloadState.value.copy(
                isDownloading = true,
                activeScope = OfflineDownloadScope.JUZ,
                reciterId = reciter.id,
                reciterNameAr = reciter.nameAr,
                titleAr = "تحميل الجزء $safeJuz كاملاً (${reciter.nameAr})",
                currentItemLabel = "جاري تجهيز سور الجزء $safeJuz...",
                completedFiles = 0,
                totalFiles = totalTasks,
                statusMessage = null,
                errorMessage = null
            )

            try {
                for ((idx, surahNum) in surahsInJuz.withIndex()) {
                    ensureActive()
                    val surahName = QuranDataHelper.getSurahByNumber(surahNum)?.nameArabic ?: "سورة $surahNum"
                    val timings = QuranTimingsRepository.fetchAndSaveSurahTimingsIfMissing(appCtx, reciter, surahNum)
                    val audioUrl = timings?.audioUrl?.takeIf { it.isNotBlank() }
                        ?: reciter.getMp3QuranSurahUrl(surahNum)
                    if (downloadAudioForReciterIfMissing(appCtx, reciter.id, getSurahFileName(surahNum), audioUrl)) {
                        completed++
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastUiEmitMs >= UI_PROGRESS_THROTTLE_MS || idx == surahsInJuz.lastIndex) {
                        lastUiEmitMs = now
                        refreshOfflineStorageStats(appCtx, reciter)
                        val pct = ((completed.toFloat() / totalTasks.toFloat()) * 100f).toInt().coerceIn(0, 100)
                        val mb = String.format(Locale.US, "%.1f", _downloadState.value.totalStorageMb)
                        _downloadState.value = _downloadState.value.copy(
                            completedFiles = completed,
                            currentItemLabel = "الجزء $safeJuz • سورة $surahName ($pct% • $mb MB)"
                        )
                    }
                }

                refreshOfflineStorageStats(appCtx, reciter)
                if (completed > 0) {
                    val msg = "تم تحميل الجزء $safeJuz بصوت ${reciter.nameAr} للعمل أوفلاين ✓"
                    AppDiagnosticLogger.logDownload("اكتمال تحميل الجزء $safeJuz", "تم حفظ $completed سورة")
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
     * Downloads the Full Mushaf (all 114 Surahs + per-surah timings JSON) for offline playback.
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
            var lastUiEmitMs = 0L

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
                    val timings = QuranTimingsRepository.fetchAndSaveSurahTimingsIfMissing(appCtx, reciter, surahNum)
                    val audioUrl = timings?.audioUrl?.takeIf { it.isNotBlank() }
                        ?: reciter.getMp3QuranSurahUrl(surahNum)
                    val ok = downloadAudioForReciterIfMissing(
                        appCtx,
                        reciter.id,
                        getSurahFileName(surahNum),
                        audioUrl
                    )
                    if (ok) {
                        completed++
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastUiEmitMs >= UI_PROGRESS_THROTTLE_MS || surahNum == 114) {
                        lastUiEmitMs = now
                        refreshOfflineStorageStats(appCtx, reciter)
                        val pct = ((completed.toFloat() / totalSurahs.toFloat()) * 100f).toInt().coerceIn(0, 100)
                        val mb = String.format(Locale.US, "%.1f", _downloadState.value.totalStorageMb)
                        _downloadState.value = _downloadState.value.copy(
                            completedFiles = completed,
                            currentItemLabel = "سورة $surahName ($surahNum/114 • $pct% • $mb MB)"
                        )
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
        if (_downloadState.value.isDeleting) return
        val appCtx = context.applicationContext
        cancelActiveDownload(silent = true)
        _downloadState.value = _downloadState.value.copy(
            isDeleting = true,
            statusMessage = "جاري مسح الملفات الصوتية المحملة...",
            errorMessage = null
        )
        downloadScope.launch {
            try {
                val extDeleted = ExternalSafAudioStorage.deleteAllExternalFilesForReciter(appCtx, reciter.id)
                val pubDeleted = PublicQuranAudioStorage.deleteAllPublicFilesForReciter(appCtx, reciter.id)
                val dir = getReciterOfflineDir(appCtx, reciter.id)
                var deletedCount = extDeleted + pubDeleted
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.delete()) {
                        deletedCount++
                    }
                }
                ExternalSafAudioStorage.invalidateCache()
                PublicQuranAudioStorage.invalidateCache(reciter.id)
                AppDiagnosticLogger.logDownload(
                    "حذف الملفات الصوتية الأوفلاين",
                    "القارئ: ${reciter.nameAr} • المحذوف: $deletedCount"
                )
                refreshOfflineStorageStats(appCtx, reciter, forceRefresh = true)
                _downloadState.value = _downloadState.value.copy(
                    isDeleting = false,
                    downloadedSurahsCount = 0,
                    downloadedAyahsCount = 0,
                    totalStorageMb = 0f,
                    statusMessage = "تم حذف الملفات المحملة أوفلاين للقارئ ${reciter.nameAr}",
                    errorMessage = null
                )
            } catch (e: Exception) {
                AppDiagnosticLogger.logError("DeleteOfflineAudio", e.localizedMessage ?: "Error", e)
                _downloadState.value = _downloadState.value.copy(
                    isDeleting = false,
                    errorMessage = "تعذر حذف بعض الملفات الصوتية."
                )
            }
        }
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

    private fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    private fun showNonBlockingToast(context: Context, message: String) {
        mainHandler.post {
            Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun startOnlineTimeoutGuard(context: Context, generation: Long) {
        onlinePrepareTimeoutJob?.cancel()
        onlinePrepareTimeoutJob = audioScope.launch {
            delay(ONLINE_TIMEOUT_MS)
            if (playbackGeneration.get() == generation && _playbackState.value.isLoading) {
                Log.w(TAG, "Online audio prepare timed out after ${ONLINE_TIMEOUT_MS}ms")
                playbackGeneration.incrementAndGet()
                releaseMediaPlayer()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    isLoading = false,
                    errorMessage = OFFLINE_MISSING_MSG
                )
                showNonBlockingToast(context, OFFLINE_MISSING_MSG)
            }
        }
    }

    private fun setPlayerDataSourceFromSurahOffline(
        context: Context,
        mp: MediaPlayer,
        reciterId: String,
        surahFileName: String
    ): Boolean {
        val safUri = ExternalSafAudioStorage.getExternalAudioUri(context, reciterId, surahFileName)
        if (safUri != null) {
            try {
                context.contentResolver.openFileDescriptor(safUri, "r")?.use { descriptor ->
                    mp.setDataSource(descriptor.fileDescriptor)
                }
                return true
            } catch (e: Exception) {
                Log.w(TAG, "SAF surah open failed for $surahFileName: ${e.message}")
            }
        }
        val publicEntry = PublicQuranAudioStorage.getPublicAudioEntry(context, reciterId, surahFileName)
        if (publicEntry != null) {
            try {
                if (publicEntry.uri != null) {
                    context.contentResolver.openFileDescriptor(publicEntry.uri, "r")?.use { descriptor ->
                        mp.setDataSource(descriptor.fileDescriptor)
                    }
                    return true
                } else if (publicEntry.file != null && publicEntry.file.exists() && publicEntry.file.length() > MIN_VALID_AUDIO_BYTES) {
                    mp.setDataSource(publicEntry.file.absolutePath)
                    return true
                }
            } catch (_: Exception) {
            }
        }
        val localFile = File(getReciterOfflineDir(context, reciterId), surahFileName)
        if (localFile.exists() && localFile.length() > MIN_VALID_AUDIO_BYTES) {
            mp.setDataSource(localFile.absolutePath)
            return true
        }
        return false
    }

    /**
     * Plays ONLY the specified Ayah (respecting repeat count), then stops completely
     * and never advances to the next ayah (overrides autoAdvanceNextAyah for this session).
     */
    fun playSingleAyahOnly(
        context: Context,
        surahNumber: Int,
        surahNameAr: String,
        ayahNumber: Int,
        page: Int
    ) {
        playAyahOnline(
            context = context,
            surahNumber = surahNumber,
            surahNameAr = surahNameAr,
            ayahNumber = ayahNumber,
            page = page,
            repeatIteration = 1,
            singleAyahOnlyOverride = true
        )
    }

    /**
     * Starts Surah continuous recitation from the specified Ayah and auto-advances
     * through subsequent ayahs in the Surah.
     */
    fun playSurahFromAyah(
        context: Context,
        surahNumber: Int,
        surahNameAr: String,
        ayahNumber: Int,
        page: Int
    ) {
        playAyahOnline(
            context = context,
            surahNumber = surahNumber,
            surahNameAr = surahNameAr,
            ayahNumber = ayahNumber,
            page = page,
            repeatIteration = 1,
            singleAyahOnlyOverride = false
        )
    }

    /**
     * Plays a specific Ayah with strict Offline-First priority on Dispatchers.IO (zero Main-Thread blocking):
     * 1) Offline `surah_XXX.mp3` + `timings_XXX.json` segment [timestampFromMs, timestampToMs] (gapless repeat & auto-advance).
     * 2) Offline individual `ayah_XXX_YYY.mp3`.
     * 3) Online stream (with explicit 5-second timeout; fails fast with a clear message when offline).
     */
    fun playAyahOnline(
        context: Context,
        surahNumber: Int,
        surahNameAr: String,
        ayahNumber: Int,
        page: Int,
        repeatIteration: Int = 1,
        singleAyahOnlyOverride: Boolean? = null
    ) {
        val gen = playbackGeneration.incrementAndGet()
        onlinePrepareTimeoutJob?.cancel()
        ayahSliceMonitorJob?.cancel()

        val appCtx = context.applicationContext
        val state = _playbackState.value
        val reciter = state.selectedReciter
        val isSingleOnly = singleAyahOnlyOverride ?: state.isSingleAyahOnlySession

        _playbackState.value = state.copy(
            isPlaying = false,
            isPaused = false,
            isLoading = true,
            isFullSurahMode = false,
            isSingleAyahOnlySession = isSingleOnly,
            isPlayingOfflineFile = false,
            currentSurahNumber = surahNumber,
            currentSurahNameAr = surahNameAr,
            currentAyahNumber = ayahNumber,
            currentPage = page,
            currentRepeatIteration = repeatIteration,
            errorMessage = null
        )

        audioScope.launch {
            if (playbackGeneration.get() != gen) return@launch
            releaseMediaPlayer()
            if (playbackGeneration.get() != gen) return@launch

            val surahFileName = getSurahFileName(surahNumber)
            val hasSurahOffline = hasValidOfflineAudio(appCtx, reciter.id, surahFileName)
            var timings = QuranTimingsRepository.getCachedSurahTimingsOffline(appCtx, reciter.id, surahNumber)
            if (hasSurahOffline && timings == null && isNetworkAvailable(appCtx)) {
                timings = QuranTimingsRepository.fetchAndSaveSurahTimingsIfMissing(appCtx, reciter, surahNumber)
            }

            if (playbackGeneration.get() != gen) return@launch
            val ayahTiming = timings?.ayahs?.get(ayahNumber)

            // 1) Offline Full-Surah + Timings slice (preferred for SAF 114-file architecture)
            if (hasSurahOffline && ayahTiming != null && timings != null) {
                playAyahFromOfflineSurahSegment(
                    context = appCtx,
                    reciter = reciter,
                    surahNumber = surahNumber,
                    surahNameAr = surahNameAr,
                    ayahNumber = ayahNumber,
                    page = page,
                    timings = timings,
                    initialTiming = ayahTiming,
                    repeatIteration = repeatIteration,
                    generation = gen
                )
                return@launch
            }

            // 2) Offline individual Ayah file fallback
            val ayahFileName = getAyahFileName(surahNumber, ayahNumber)
            val hasLocalAyah = hasValidOfflineAudio(appCtx, reciter.id, ayahFileName)
            if (!hasLocalAyah && !isNetworkAvailable(appCtx)) {
                if (hasSurahOffline) {
                    // Surah MP3 exists offline without timings: play full surah offline cleanly
                    playFullSurahInternal(appCtx, surahNumber, surahNameAr, page, gen)
                } else {
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = false,
                        isLoading = false,
                        isPlayingOfflineFile = false,
                        errorMessage = OFFLINE_MISSING_MSG
                    )
                    showNonBlockingToast(appCtx, OFFLINE_MISSING_MSG)
                }
                return@launch
            }

            AppDiagnosticLogger.logAudio(
                if (hasLocalAyah) "تشغيل آية (أوفلاين)" else "تشغيل آية (أونلاين)",
                "سورة $surahNameAr ($surahNumber:$ayahNumber) • القارئ: ${reciter.nameAr} • تكرار: $repeatIteration"
            )

            try {
                val mp = MediaPlayer()
                synchronized(mainPlayerLock) {
                    if (playbackGeneration.get() != gen) {
                        try { mp.release() } catch (_: Exception) {}
                        return@launch
                    }
                    mediaPlayer = mp
                }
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
                if (!usedOffline) {
                    startOnlineTimeoutGuard(appCtx, gen)
                }
                mp.setOnPreparedListener { player ->
                    onlinePrepareTimeoutJob?.cancel()
                    if (playbackGeneration.get() != gen) {
                        audioScope.launch { releaseMediaPlayer() }
                        return@setOnPreparedListener
                    }
                    player.start()
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = true,
                        isPaused = false,
                        isLoading = false,
                        isPlayingOfflineFile = usedOffline,
                        errorMessage = null
                    )
                }
                mp.setOnCompletionListener {
                    if (playbackGeneration.get() == gen) {
                        handleAyahPlaybackCompleted(appCtx)
                    }
                }
                mp.setOnErrorListener { _, what, extra ->
                    onlinePrepareTimeoutJob?.cancel()
                    if (playbackGeneration.get() != gen) return@setOnErrorListener true
                    Log.w(TAG, "Ayah playback error ($what/$extra)")
                    if (usedSaf) {
                        ExternalSafAudioStorage.deleteExternalFileIfExists(appCtx, reciter.id, ayahFileName)
                        PublicQuranAudioStorage.deletePublicFileIfExists(appCtx, reciter.id, ayahFileName)
                    } else if (usedOffline) {
                        PublicQuranAudioStorage.deletePublicFileIfExists(appCtx, reciter.id, ayahFileName)
                        getOfflineAyahFile(appCtx, reciter.id, surahNumber, ayahNumber).delete()
                    }
                    if (hasSurahOffline) {
                        audioScope.launch { playFullSurahInternal(appCtx, surahNumber, surahNameAr, page, gen) }
                    } else {
                        _playbackState.value = _playbackState.value.copy(
                            isPlaying = false,
                            isLoading = false,
                            errorMessage = OFFLINE_MISSING_MSG
                        )
                        showNonBlockingToast(appCtx, OFFLINE_MISSING_MSG)
                    }
                    true
                }
                mp.prepareAsync()
            } catch (e: Exception) {
                onlinePrepareTimeoutJob?.cancel()
                Log.e(TAG, "Error playing Ayah", e)
                AppDiagnosticLogger.logError("playAyahOnline", e.localizedMessage ?: "Ayah playback error", e)
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    isLoading = false,
                    errorMessage = OFFLINE_MISSING_MSG
                )
                showNonBlockingToast(appCtx, OFFLINE_MISSING_MSG)
            }
        }
    }

    private fun playAyahFromOfflineSurahSegment(
        context: Context,
        reciter: QuranReciter,
        surahNumber: Int,
        surahNameAr: String,
        ayahNumber: Int,
        page: Int,
        timings: SurahTimingsData,
        initialTiming: AyahTimingEntry,
        repeatIteration: Int,
        generation: Long
    ) {
        val surahFileName = getSurahFileName(surahNumber)
        AppDiagnosticLogger.logAudio(
            "تشغيل آية من السورة (أوفلاين)",
            "سورة $surahNameAr ($surahNumber:$ayahNumber) • [${initialTiming.timestampFromMs}..${initialTiming.timestampToMs}ms]"
        )
        try {
            val mp = MediaPlayer()
            synchronized(mainPlayerLock) {
                if (playbackGeneration.get() != generation) {
                    try { mp.release() } catch (_: Exception) {}
                    return
                }
                mediaPlayer = mp
            }
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            if (!setPlayerDataSourceFromSurahOffline(context, mp, reciter.id, surahFileName)) {
                try { mp.release() } catch (_: Exception) {}
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    isLoading = false,
                    errorMessage = OFFLINE_MISSING_MSG
                )
                return
            }

            mp.setOnPreparedListener { player ->
                if (playbackGeneration.get() != generation) {
                    audioScope.launch { releaseMediaPlayer() }
                    return@setOnPreparedListener
                }
                player.seekTo(initialTiming.timestampFromMs.toInt().coerceAtLeast(0))
                player.start()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = true,
                    isPaused = false,
                    isLoading = false,
                    isFullSurahMode = false,
                    isPlayingOfflineFile = true,
                    currentSurahNumber = surahNumber,
                    currentSurahNameAr = surahNameAr,
                    currentAyahNumber = ayahNumber,
                    currentPage = page,
                    currentRepeatIteration = repeatIteration,
                    errorMessage = null
                )
                startOfflineAyahSliceMonitor(
                    context = context,
                    player = player,
                    surahNumber = surahNumber,
                    surahNameAr = surahNameAr,
                    timings = timings,
                    startAyah = ayahNumber,
                    startTiming = initialTiming,
                    generation = generation
                )
            }
            mp.setOnCompletionListener {
                if (playbackGeneration.get() == generation) {
                    ayahSliceMonitorJob?.cancel()
                    handleAyahPlaybackCompleted(context)
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                if (playbackGeneration.get() != generation) return@setOnErrorListener true
                ayahSliceMonitorJob?.cancel()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    isLoading = false,
                    errorMessage = OFFLINE_MISSING_MSG
                )
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "Offline surah segment error", e)
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                isLoading = false,
                errorMessage = OFFLINE_MISSING_MSG
            )
        }
    }

    private fun startOfflineAyahSliceMonitor(
        context: Context,
        player: MediaPlayer,
        surahNumber: Int,
        surahNameAr: String,
        timings: SurahTimingsData,
        startAyah: Int,
        startTiming: AyahTimingEntry,
        generation: Long
    ) {
        ayahSliceMonitorJob?.cancel()
        ayahSliceMonitorJob = audioScope.launch {
            var activeAyah = startAyah
            var activeTiming = startTiming
            while (isActive && playbackGeneration.get() == generation) {
                delay(40L)
                if (playbackGeneration.get() != generation) break
                val state = _playbackState.value
                if (!state.isPlaying) continue
                val posMs = try {
                    if (mediaPlayer === player) player.currentPosition.toLong() else -1L
                } catch (_: Exception) {
                    -1L
                }
                if (posMs < 0L) break

                if (posMs >= activeTiming.timestampToMs) {
                    val targetRepeats = state.targetRepeatCount
                    val shouldAdvance = !state.isSingleAyahOnlySession && state.autoAdvanceNextAyah
                    if (targetRepeats == -1 || state.currentRepeatIteration < targetRepeats) {
                        val nextIter = state.currentRepeatIteration + 1
                        try {
                            player.seekTo(activeTiming.timestampFromMs.toInt().coerceAtLeast(0))
                            _playbackState.value = _playbackState.value.copy(currentRepeatIteration = nextIter)
                        } catch (_: Exception) {
                            break
                        }
                    } else if (shouldAdvance) {
                        val nextAyahNum = activeAyah + 1
                        val nextTiming = timings.ayahs[nextAyahNum]
                        val nextVerse = OfflineQuranDatabase.getVerse(context, surahNumber, nextAyahNum)
                        if (nextTiming != null && nextVerse != null) {
                            activeAyah = nextAyahNum
                            activeTiming = nextTiming
                            if (kotlin.math.abs(posMs - nextTiming.timestampFromMs) > 250L) {
                                try {
                                    player.seekTo(nextTiming.timestampFromMs.toInt().coerceAtLeast(0))
                                } catch (_: Exception) {
                                    break
                                }
                            }
                            _playbackState.value = _playbackState.value.copy(
                                currentAyahNumber = nextVerse.ayahNumber,
                                currentPage = nextVerse.page,
                                currentRepeatIteration = 1
                            )
                        } else {
                            // End of surah: advance to next surah or stop
                            val nextSurahFirst = if (surahNumber < 114) {
                                OfflineQuranDatabase.getVerse(context, surahNumber + 1, 1)
                            } else null
                            if (nextSurahFirst != null) {
                                playAyahOnline(
                                    context = context,
                                    surahNumber = nextSurahFirst.surahNumber,
                                    surahNameAr = nextSurahFirst.surahNameAr,
                                    ayahNumber = nextSurahFirst.ayahNumber,
                                    page = nextSurahFirst.page,
                                    repeatIteration = 1
                                )
                            } else {
                                stopPlayback()
                            }
                            break
                        }
                    } else {
                        stopPlayback()
                        break
                    }
                }
            }
        }
    }

    /**
     * Plays the full Surah with offline-first priority on Dispatchers.IO.
     */
    fun playFullSurahFromMp3Quran(
        context: Context,
        surahNumber: Int,
        surahNameAr: String,
        page: Int
    ) {
        val gen = playbackGeneration.incrementAndGet()
        onlinePrepareTimeoutJob?.cancel()
        ayahSliceMonitorJob?.cancel()

        val appCtx = context.applicationContext
        val state = _playbackState.value
        _playbackState.value = state.copy(
            isPlaying = false,
            isLoading = true,
            isFullSurahMode = true,
            isPlayingOfflineFile = false,
            currentSurahNumber = surahNumber,
            currentSurahNameAr = surahNameAr,
            currentPage = page,
            currentRepeatIteration = 1,
            errorMessage = null
        )

        audioScope.launch {
            if (playbackGeneration.get() != gen) return@launch
            releaseMediaPlayer()
            if (playbackGeneration.get() != gen) return@launch
            playFullSurahInternal(appCtx, surahNumber, surahNameAr, page, gen)
        }
    }

    private fun playFullSurahInternal(
        appCtx: Context,
        surahNumber: Int,
        surahNameAr: String,
        page: Int,
        gen: Long
    ) {
        val reciter = _playbackState.value.selectedReciter
        val surahFileName = getSurahFileName(surahNumber)
        val hasLocalSurah = hasValidOfflineAudio(appCtx, reciter.id, surahFileName)

        if (!hasLocalSurah && !isNetworkAvailable(appCtx)) {
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                isLoading = false,
                isPlayingOfflineFile = false,
                errorMessage = OFFLINE_MISSING_MSG
            )
            showNonBlockingToast(appCtx, OFFLINE_MISSING_MSG)
            return
        }

        AppDiagnosticLogger.logAudio(
            if (hasLocalSurah) "تشغيل سورة كاملة (أوفلاين)" else "تشغيل سورة كاملة (أونلاين)",
            "سورة $surahNameAr ($surahNumber) • القارئ: ${reciter.nameAr}"
        )

        try {
            val mp = MediaPlayer()
            synchronized(mainPlayerLock) {
                if (playbackGeneration.get() != gen) {
                    try { mp.release() } catch (_: Exception) {}
                    return
                }
                mediaPlayer = mp
            }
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
            if (!usedOffline) {
                startOnlineTimeoutGuard(appCtx, gen)
            }
            mp.setOnPreparedListener { player ->
                onlinePrepareTimeoutJob?.cancel()
                if (playbackGeneration.get() != gen) {
                    audioScope.launch { releaseMediaPlayer() }
                    return@setOnPreparedListener
                }
                player.start()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = true,
                    isPaused = false,
                    isLoading = false,
                    isFullSurahMode = true,
                    isPlayingOfflineFile = usedOffline,
                    errorMessage = null
                )
            }
            mp.setOnCompletionListener {
                if (playbackGeneration.get() != gen) return@setOnCompletionListener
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
                onlinePrepareTimeoutJob?.cancel()
                if (playbackGeneration.get() != gen) return@setOnErrorListener true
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
                    errorMessage = OFFLINE_MISSING_MSG
                )
                showNonBlockingToast(appCtx, OFFLINE_MISSING_MSG)
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            onlinePrepareTimeoutJob?.cancel()
            Log.e(TAG, "Error playing Surah", e)
            AppDiagnosticLogger.logError("playFullSurah", e.localizedMessage ?: "Surah error", e)
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                isLoading = false,
                errorMessage = OFFLINE_MISSING_MSG
            )
            showNonBlockingToast(appCtx, OFFLINE_MISSING_MSG)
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

        // 2. If repeat finished and autoAdvanceNextAyah is enabled (and NOT single-ayah-only session), play next Ayah
        if (!current.isSingleAyahOnlySession && current.autoAdvanceNextAyah) {
            val nextVerse = findNextVerse(context, current.currentSurahNumber, current.currentAyahNumber)
            if (nextVerse != null) {
                playAyahOnline(
                    context = context,
                    surahNumber = nextVerse.surahNumber,
                    surahNameAr = nextVerse.surahNameAr,
                    ayahNumber = nextVerse.ayahNumber,
                    page = nextVerse.page,
                    repeatIteration = 1,
                    singleAyahOnlyOverride = false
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
        val currentlyPlaying = _playbackState.value.isPlaying
        _playbackState.value = _playbackState.value.copy(
            isPlaying = !currentlyPlaying,
            isPaused = currentlyPlaying
        )
        audioScope.launch {
            try {
                val player = synchronized(mainPlayerLock) { mediaPlayer }
                if (player != null) {
                    if (currentlyPlaying && player.isPlaying) {
                        player.pause()
                        AppDiagnosticLogger.logAudio("إيقاف مؤقت للصوت", "")
                    } else if (!currentlyPlaying && !player.isPlaying) {
                        player.start()
                        AppDiagnosticLogger.logAudio("استئناف تشغيل الصوت", "")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error toggling play/pause", e)
            }
        }
    }

    fun stopPlayback() {
        AppDiagnosticLogger.logAudio("إيقاف الصوت", "")
        playbackGeneration.incrementAndGet()
        onlinePrepareTimeoutJob?.cancel()
        ayahSliceMonitorJob?.cancel()
        _playbackState.value = _playbackState.value.copy(
            isPlaying = false,
            isPaused = false,
            isLoading = false,
            isSingleAyahOnlySession = false,
            currentRepeatIteration = 1
        )
        stopWordPronunciation()
        audioScope.launch {
            releaseMediaPlayer()
        }
    }

    /**
     * Pronounces a single Quranic word twice consecutively (2x) with strict Offline-First priority:
     * - For reciters with word-level segments (Quran.com API v4):
     *   1) Offline Surah MP3 + `timings_XXX.json` word segment `[startMs - 40, endMs + 40]` FIRST before any network call.
     *   2) Local WBW cache (`wbw_word_cache/{sss}_{aaa}_{www}.mp3`).
     *   3) Online WBW download -> cache locally for future offline use.
     * - For reciters WITHOUT word-level segments (e.g., أحمد بن علي العجمي):
     *   1) Local WBW cache FIRST.
     *   2) If online: play online WBW and auto-save to local cache.
     *   3) If offline: NEVER play full ayah; show a gentle non-blocking Toast.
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
        val noOfflineWordToast = "نطق هذه الكلمة يتطلب إنترنت لهذا القارئ (أو اختر قارئاً يدعم توقيتات الكلمات أوفلاين)"

        downloadScope.launch {
            if (wordPlaybackGeneration.get() != gen) return@launch
            releaseWordMediaPlayerOnly()
            if (wordPlaybackGeneration.get() != gen) return@launch

            val reciter = _playbackState.value.selectedReciter
            val surahFileName = getSurahFileName(surahNumber)

            // 1) For reciters supporting word-level segments: ALWAYS try offline SAF/local surah segment FIRST before any network call
            if (reciter.supportsOfflineWordTimings) {
                val hasSurahOffline = hasValidOfflineAudio(appCtx, reciter.id, surahFileName)
                val timings = QuranTimingsRepository.getCachedSurahTimingsOffline(appCtx, reciter.id, surahNumber)
                val segment = timings?.ayahs?.get(ayahNumber)?.segments?.find { it.wordIndex1Based == safeWordIdx }
                if (hasSurahOffline && segment != null) {
                    val startMs = (segment.startMs - 40L).coerceAtLeast(0L)
                    val endMs = (segment.endMs + 40L).coerceAtLeast(startMs + 180L)
                    playWordSegmentFromSurahTwice(
                        context = appCtx,
                        reciterId = reciter.id,
                        surahFileName = surahFileName,
                        wordKey = wordKey,
                        startMs = startMs,
                        endMs = endMs,
                        generation = gen
                    )
                    return@launch
                }
            }

            // 2) Check local WBW cache
            val wbwCacheFile = QuranTimingsRepository.getWbwCacheFile(appCtx, surahNumber, ayahNumber, safeWordIdx)
            if (wbwCacheFile.exists() && wbwCacheFile.length() > MIN_VALID_AUDIO_BYTES) {
                playWordFromUrlTwice(
                    context = appCtx,
                    url = wbwCacheFile.absolutePath,
                    fallbackUrl = null,
                    wordKey = wordKey,
                    surahNumber = surahNumber,
                    ayahNumber = ayahNumber,
                    wordIndex1Based = safeWordIdx,
                    totalWordsInAyah = totalWordsInAyah.coerceAtLeast(1),
                    wordText = wordText,
                    generation = gen
                )
                return@launch
            }

            // 3) Online WBW download -> auto-cache locally -> play twice.
            //    If offline: NEVER play full ayah or ayah slice; show gentle non-blocking Toast.
            if (!isNetworkAvailable(appCtx)) {
                if (wordPlaybackGeneration.get() == gen) {
                    stopWordPronunciation()
                    showNonBlockingToast(appCtx, noOfflineWordToast)
                }
                return@launch
            }

            val downloaded = downloadFileWithTimeout(primaryWbwUrl, wbwCacheFile, ONLINE_TIMEOUT_MS.toInt())
            if (wordPlaybackGeneration.get() != gen) return@launch
            if (downloaded && wbwCacheFile.exists() && wbwCacheFile.length() > MIN_VALID_AUDIO_BYTES) {
                playWordFromUrlTwice(
                    context = appCtx,
                    url = wbwCacheFile.absolutePath,
                    fallbackUrl = null,
                    wordKey = wordKey,
                    surahNumber = surahNumber,
                    ayahNumber = ayahNumber,
                    wordIndex1Based = safeWordIdx,
                    totalWordsInAyah = totalWordsInAyah.coerceAtLeast(1),
                    wordText = wordText,
                    generation = gen
                )
            } else {
                stopWordPronunciation()
                showNonBlockingToast(appCtx, noOfflineWordToast)
            }
        }
    }

    private fun downloadFileWithTimeout(urlString: String, destFile: File, timeoutMs: Int): Boolean {
        var conn: HttpURLConnection? = null
        val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MihrabiQuranAndroid/1.0")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { input ->
                    BufferedOutputStream(FileOutputStream(tmp), 16 * 1024).use { out ->
                        input.copyTo(out)
                        out.flush()
                    }
                }
                if (tmp.exists() && tmp.length() > MIN_VALID_AUDIO_BYTES) {
                    if (destFile.exists()) destFile.delete()
                    tmp.renameTo(destFile)
                } else {
                    tmp.delete()
                    false
                }
            } else {
                tmp.delete()
                false
            }
        } catch (_: Exception) {
            tmp.delete()
            false
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun playWordSegmentFromSurahTwice(
        context: Context,
        reciterId: String,
        surahFileName: String,
        wordKey: String,
        startMs: Long,
        endMs: Long,
        generation: Long
    ) {
        if (wordPlaybackGeneration.get() != generation) return
        val sliceDurMs = (endMs - startMs).coerceIn(180L, 3500L)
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
            if (!setPlayerDataSourceFromSurahOffline(context, mp, reciterId, surahFileName)) {
                stopWordPronunciation()
                return
            }
            mp.setOnPreparedListener { player ->
                if (wordPlaybackGeneration.get() != generation || _activeWordState.value?.wordKey != wordKey) {
                    downloadScope.launch { releaseWordMediaPlayerOnly() }
                    return@setOnPreparedListener
                }
                _activeWordState.value = _activeWordState.value?.copy(currentIteration = 1, isPlaying = true)
                player.seekTo(startMs.toInt())
                player.start()
                downloadScope.launch {
                    delay(sliceDurMs)
                    if (wordPlaybackGeneration.get() != generation || _activeWordState.value?.wordKey != wordKey) return@launch
                    try {
                        if (player.isPlaying) player.pause()
                        delay(260L)
                        if (wordPlaybackGeneration.get() != generation || _activeWordState.value?.wordKey != wordKey) return@launch
                        _activeWordState.value = _activeWordState.value?.copy(currentIteration = 2, isPlaying = true)
                        player.seekTo(startMs.toInt())
                        player.start()
                        delay(sliceDurMs)
                    } catch (_: Exception) {
                    }
                    if (wordPlaybackGeneration.get() == generation && _activeWordState.value?.wordKey == wordKey) {
                        stopWordPronunciation()
                    }
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                if (wordPlaybackGeneration.get() == generation) stopWordPronunciation()
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            stopWordPronunciation()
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
                        stopWordPronunciation()
                        showNonBlockingToast(
                            context,
                            "نطق هذه الكلمة يتطلب إنترنت لهذا القارئ (أو اختر قارئاً يدعم توقيتات الكلمات أوفلاين)"
                        )
                    }
                }
                true
            }

            mp.prepareAsync()
        } catch (_: Exception) {
            stopWordPronunciation()
            showNonBlockingToast(
                context,
                "نطق هذه الكلمة يتطلب إنترنت لهذا القارئ (أو اختر قارئاً يدعم توقيتات الكلمات أوفلاين)"
            )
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
        val mpToRelease = synchronized(mainPlayerLock) {
            val existing = mediaPlayer
            mediaPlayer = null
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
}
