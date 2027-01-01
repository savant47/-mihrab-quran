package com.example.unlock

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.example.MainActivity
import com.example.MihrabiApplication
import com.example.R
import com.example.audio.QuranAudioPlayerManager
import com.example.data.OfflineQuranDatabase
import com.example.data.local.AppDiagnosticLogger
import com.example.data.local.LocalKhatmaStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UnlockAyahOverlayService : Service() {

    private data class OverlaySaveSummary(
        val verifiedSurahNum: Int,
        val verifiedAyah: Int,
        val verifiedPage: Int,
        val nextPos: Pair<Int, Int>?,
        val recordedCount: Int,
        val todayAyahs: Int,
        val wasDuplicateSkipped: Boolean
    )

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var currentCard: UnlockCardContent? = null
    private var sessionStartSurah: Int = 1
    private var sessionStartAyah: Int = 1
    private var sessionStartSurahName: String = "الفاتحة"
    private var sessionEndSurah: Int = 1
    private var sessionEndAyah: Int = 1
    private var sessionEndSurahName: String = "الفاتحة"
    private var sessionStartPage: Int = 1
    private var sessionEndPage: Int = 1
    private var currentSourceLabel: String = "فتح القفل"
    private var didNavigateByButton: Boolean = false
    private var usedPreviousButton: Boolean = false
    private var cachedSurahs: List<ResolverSurah> = emptyList()
    private var isUnlockReceiverRegistered = false
    private var playbackObserverJob: Job? = null

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                handleScreenUnlock()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        ensureNotificationChannel()
        startForegroundSafe()
        registerUnlockReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        registerUnlockReceiver()
        when (intent?.action) {
            ACTION_PREVIEW_OVERLAY -> {
                showOverlayCard(forcePreview = true)
            }
            ACTION_STOP_SERVICE -> {
                dismissOverlay(updateCooldown = false)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (!UnlockAyahPreferences.isEnabled(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterUnlockReceiver()
        dismissOverlay(updateCooldown = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundSafe() {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(this, 1001, openAppIntent, pendingFlags)

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("محرابي • ورد فتح الشاشة مفعّل")
            .setContentText("يعرض آية الختمة الرئيسية عند فتح قفل الشاشة")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            cancelRecoveryNotification(this)
        } catch (e: IllegalStateException) {
            val isFgsBlocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            val errTag = if (isFgsBlocked) "ForegroundServiceStartNotAllowedException" else e.javaClass.simpleName
            AppDiagnosticLogger.logError(
                source = "BOOT",
                error = "تعذّر ترقية خدمة فتح الشاشة ($errTag): ${e.message ?: "unknown"}",
                throwable = e
            )
            postRecoveryNotification(this)
            stopSelf()
        } catch (e: SecurityException) {
            AppDiagnosticLogger.logError(
                source = "BOOT",
                error = "SecurityException في خدمة فتح الشاشة: ${e.message ?: "unknown"}",
                throwable = e
            )
            postRecoveryNotification(this)
            stopSelf()
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "خدمة ورد فتح الشاشة",
                    NotificationManager.IMPORTANCE_MIN
                ).apply {
                    description = "إشعار صامت لتشغيل بطاقة آية الختمة عند فتح الشاشة"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun registerUnlockReceiver() {
        if (isUnlockReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isUnlockReceiverRegistered = true
    }

    private fun unregisterUnlockReceiver() {
        if (!isUnlockReceiverRegistered) return
        try {
            unregisterReceiver(unlockReceiver)
        } catch (_: Exception) {
        }
        isUnlockReceiverRegistered = false
    }

    private fun handleScreenUnlock() {
        if (!UnlockAyahPreferences.isEnabled(this)) return
        if (!canDrawOverlay()) return
        if (MihrabiApplication.isAppInForeground) return
        if (isCallInProgress()) return
        if (overlayView != null) return

        val now = System.currentTimeMillis()
        val lastShown = UnlockAyahPreferences.getLastShownMillis(this)
        val cooldownMs = UnlockAyahPreferences.getCooldownMillis(this)
        if (!UnlockKhatmaCardResolver.shouldTriggerUnlockOverlay(now, lastShown, cooldownMs)) {
            return
        }

        showOverlayCard(forcePreview = false)
    }

    private fun canDrawOverlay(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
    }

    private fun isCallInProgress(): Boolean {
        return try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            when (am.mode) {
                AudioManager.MODE_IN_CALL,
                AudioManager.MODE_IN_COMMUNICATION,
                AudioManager.MODE_RINGTONE -> true
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun showOverlayCard(forcePreview: Boolean) {
        if (!canDrawOverlay()) {
            if (forcePreview) {
                Toast.makeText(
                    this,
                    "يرجى تفعيل إذن «الظهور فوق التطبيقات الأخرى» أولاً",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }
        if (overlayView != null && !forcePreview) return
        if (overlayView != null && forcePreview) {
            dismissOverlay(updateCooldown = false)
        }

        serviceScope.launch {
            val sourceLabel = if (forcePreview) "معاينة" else "فتح القفل"
            val loadOutcome = withContext(Dispatchers.IO) {
                val surahs = loadResolverSurahs()
                cachedSurahs = surahs
                val storage = LocalKhatmaStorage.getInstance(this@UnlockAyahOverlayService)
                val freshTracks = storage.reloadFromDisk()
                val mainTrack = freshTracks.firstOrNull { it.trackId == "main" }
                    ?: freshTracks.firstOrNull()

                val surahName = mainTrack?.authoritativeSurah ?: "الفاتحة"
                val ayahNum = (mainTrack?.authoritativeAyah ?: 1).coerceAtLeast(1)
                val authPage = mainTrack?.authoritativePage ?: 1
                val matchedSurah = surahs.firstOrNull {
                    it.nameAr.trim() == surahName.trim()
                } ?: surahs.firstOrNull()
                val matchedSurahNumber = matchedSurah?.number ?: 1

                val hasReadProgress = mainTrack != null && (
                    mainTrack.khatmahProgressPage > 1 ||
                        mainTrack.khatmahProgressAyah > 1 ||
                        matchedSurahNumber > 1 ||
                        mainTrack.completedRubCount > 0 ||
                        mainTrack.completedKhatmahsCount > 0
                    )

                AppDiagnosticLogger.logEvent(
                    category = "OVERLAY",
                    title = "تحميل موضع الختمة قبل بناء البطاقة",
                    details = "loaded_from_storage=${matchedSurahNumber}:${ayahNum} • surah=$surahName • page=$authPage • hasProgress=$hasReadProgress • source=SharedPreferences"
                )

                UnlockKhatmaCardResolver.resolveNextUnreadCard(
                    surahs = surahs,
                    lastReadSurahNumber = matchedSurahNumber,
                    lastReadAyahNumber = ayahNum,
                    hasReadProgress = hasReadProgress,
                    isCompleted = mainTrack?.isCompleted == true
                )
            }
            val initialCard = loadOutcome

            currentCard = initialCard
            sessionStartSurah = initialCard.surahNumber
            sessionStartAyah = initialCard.startAyahNumber
            sessionStartSurahName = initialCard.surahNameAr
            sessionEndSurah = initialCard.surahNumber
            sessionEndAyah = initialCard.endAyahNumber
            sessionEndSurahName = initialCard.surahNameAr
            sessionStartPage = initialCard.startPageNumber
            sessionEndPage = initialCard.endPageNumber
            currentSourceLabel = sourceLabel
            didNavigateByButton = false
            usedPreviousButton = false
            AppDiagnosticLogger.logEvent(
                category = "OVERLAY",
                title = "عرض بطاقة فتح الشاشة: سورة ${initialCard.surahNameAr} (${initialCard.surahNumber}:${initialCard.startAyahNumber}..${initialCard.endAyahNumber})",
                details = "$currentSourceLabel • page=${initialCard.startPageNumber}"
            )
            attachOverlayView(initialCard)
            if (!forcePreview) {
                UnlockAyahPreferences.markShownOrDismissedNow(this@UnlockAyahOverlayService)
            }
        }
    }

    private fun loadResolverSurahs(): List<ResolverSurah> {
        OfflineQuranDatabase.ensureLoadedSynchronously(this)
        return OfflineQuranDatabase.getAllSurahs(this).map { surah ->
            ResolverSurah(
                number = surah.number,
                nameAr = surah.nameAr,
                versesCount = surah.versesCount,
                verses = surah.verses.map { v ->
                    ResolverVerse(
                        surahNumber = v.surahNumber,
                        surahNameAr = v.surahNameAr,
                        ayahNumber = v.ayahNumber,
                        textAr = v.textAr,
                        page = v.page
                    )
                }
            )
        }
    }

    private fun buildMushafCardSpannable(card: UnlockCardContent): CharSequence {
        if (card.verseSegments.isEmpty()) return card.formattedText
        val markerColor = Color.parseColor("#8A5D00")
        val sb = SpannableStringBuilder()
        card.verseSegments.forEachIndexed { index, seg ->
            if (index > 0) {
                sb.append(" ")
            }
            sb.append(seg.textAr)
            sb.append(UnlockKhatmaCardResolver.NBSP)
            val markerStart = sb.length
            sb.append(seg.markerGlyph)
            val markerEnd = sb.length
            sb.setSpan(
                ForegroundColorSpan(markerColor),
                markerStart,
                markerEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return sb
    }

    private fun attachOverlayView(card: UnlockCardContent) {
        val wm = windowManager ?: return
        val dp = { value: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                resources.displayMetrics
            ).toInt()
        }

        // Reuse Mihrabi's exact Mushaf reader typeface (KFGQPC Uthmanic Hafs)
        val quranFont: Typeface? = try {
            ResourcesCompat.getFont(this, R.font.kfgqpc_uthmanic_hafs)
        } catch (_: Exception) {
            try {
                ResourcesCompat.getFont(this, R.font.amiri_quran)
            } catch (_: Exception) {
                null
            }
        }
        val boldFont: Typeface? = try {
            ResourcesCompat.getFont(this, R.font.amiri_bold)
        } catch (_: Exception) {
            Typeface.DEFAULT_BOLD
        }
        val btnBoldTypeface: Typeface = try {
            if (boldFont != null && boldFont.isBold) {
                boldFont
            } else if (boldFont != null) {
                Typeface.create(boldFont, Typeface.BOLD)
            } else {
                Typeface.DEFAULT_BOLD
            }
        } catch (_: Exception) {
            Typeface.DEFAULT_BOLD
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(12), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FDF8EC"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#C59B27"))
            }
            elevation = dp(10).toFloat()
        }

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val widthPx = (resources.displayMetrics.widthPixels * 0.92f).toInt()
        val windowParams = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        // Header Row (compact)
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val headerTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleView = TextView(this).apply {
            text = "ورد الختمة الرئيسية"
            textSize = 15f
            setTextColor(Color.parseColor("#0F5257"))
            typeface = boldFont ?: Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }

        val subtitleView = TextView(this).apply {
            text = card.subtitleAr
            textSize = 12f
            setTextColor(Color.parseColor("#8C620A"))
            typeface = boldFont ?: Typeface.DEFAULT_BOLD
            includeFontPadding = false
            setPadding(0, dp(2), 0, 0)
        }

        headerTextCol.addView(titleView)
        headerTextCol.addView(subtitleView)

        val prevAyahBtn = TextView(this).apply {
            val isAtStart = card.surahNumber == 1 && card.startAyahNumber == 1
            text = "→ السابقة"
            textSize = 11.5f
            gravity = Gravity.CENTER
            minHeight = dp(32)
            setTextColor(Color.parseColor("#0F5257"))
            typeface = boldFont ?: Typeface.DEFAULT_BOLD
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EBE1C9"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#88C59B27"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(3)
            }
            alpha = if (isAtStart) 0.42f else 1f
            isEnabled = !isAtStart
            visibility = if (card.isKhatmaCompleted) View.GONE else View.VISIBLE
        }

        val nextAyahBtn = TextView(this).apply {
            text = "التالية ←"
            textSize = 11.5f
            gravity = Gravity.CENTER
            minHeight = dp(32)
            setTextColor(Color.parseColor("#0F5257"))
            typeface = boldFont ?: Typeface.DEFAULT_BOLD
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EBE1C9"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#88C59B27"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(3)
            }
            visibility = if (card.isKhatmaCompleted) View.GONE else View.VISIBLE
        }

        val playAudioBtn = TextView(this).apply {
            text = "▶"
            textSize = 13f
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setTextColor(Color.parseColor("#0F5257"))
            typeface = btnBoldTypeface
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EBE1C9"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#88C59B27"))
            }
            contentDescription = "استماع للآية"
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                marginEnd = dp(3)
            }
            visibility = if (card.isKhatmaCompleted) View.GONE else View.VISIBLE
        }

        val closeBtn = TextView(this).apply {
            text = "×"
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6B5B45"))
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(32))
            setOnClickListener { dismissOverlay(updateCooldown = true) }
        }

        headerRow.addView(headerTextCol)
        headerRow.addView(playAudioBtn)
        headerRow.addView(prevAyahBtn)
        headerRow.addView(nextAyahBtn)
        headerRow.addView(closeBtn)
        root.addView(headerRow)

        // Divider
        root.addView(
            View(this).apply {
                setBackgroundColor(Color.parseColor("#44C59B27"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(1)
                ).apply {
                    topMargin = dp(8)
                    bottomMargin = dp(8)
                }
            }
        )

        // Scrollable Body capped at <= 52% of screen height; wraps tightly for short ayahs
        val maxBodyHeightPx = (resources.displayMetrics.heightPixels * 0.52f).toInt().coerceAtLeast(dp(140))
        val bodyScroll = object : ScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cappedHeightSpec = MeasureSpec.makeMeasureSpec(maxBodyHeightPx, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cappedHeightSpec)
            }
        }.apply {
            isVerticalScrollBarEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val bodyCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(2), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val basmalahView = TextView(this).apply {
            text = UnlockKhatmaCardResolver.BASMALAH_AR
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#0F5257"))
            typeface = quranFont ?: Typeface.DEFAULT_BOLD
            includeFontPadding = false
            visibility = if (card.showBasmalah) View.VISIBLE else View.GONE
            setPadding(0, 0, 0, dp(4))
        }

        val ayahView = TextView(this).apply {
            text = buildMushafCardSpannable(card)
            textSize = if (card.isFullShortSurah) 20f else 22f
            gravity = Gravity.CENTER
            // Balanced line spacing for KFGQPC Uthmanic Hafs (font already has generous ascenders/descenders)
            setLineSpacing(0f, 1.12f)
            includeFontPadding = false
            setTextColor(Color.parseColor("#1A110B"))
            typeface = quranFont ?: Typeface.DEFAULT
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        bodyCol.addView(basmalahView)
        bodyCol.addView(ayahView)
        bodyScroll.addView(bodyCol)
        root.addView(bodyScroll)

        val updateAudioBtnIcon: () -> Unit = {
            val active = currentCard ?: card
            val st = QuranAudioPlayerManager.playbackState.value
            val isThisAyahPlaying = st.isPlaying &&
                !st.isFullSurahMode &&
                st.currentSurahNumber == active.surahNumber &&
                st.currentAyahNumber == active.startAyahNumber
            playAudioBtn.text = if (isThisAyahPlaying) "⏸" else "▶"
            playAudioBtn.contentDescription = if (isThisAyahPlaying) "إيقاف مؤقت للآية" else "استماع للآية"
        }

        val openAudioSettingsFallback: (String) -> Unit = { reason ->
            AppDiagnosticLogger.logEvent(
                category = "OVERLAY",
                title = "تعذّر تشغيل صوت الآية: $reason",
                details = "فتح إعدادات الصوتيات"
            )
            Toast.makeText(
                this@UnlockAyahOverlayService,
                AUDIO_UNAVAILABLE_MSG,
                Toast.LENGTH_LONG
            ).show()
            val settingsIntent = Intent(this@UnlockAyahOverlayService, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                val shown = currentCard ?: card
                putExtra(EXTRA_OPEN_SURAH, shown.surahNumber)
                putExtra(EXTRA_OPEN_AYAH, shown.startAyahNumber)
                putExtra(EXTRA_OPEN_PAGE, shown.startPageNumber)
                putExtra(EXTRA_OPEN_AUDIO_SETTINGS, true)
            }
            try {
                startActivity(settingsIntent)
            } catch (_: Exception) {
            }
        }

        playAudioBtn.setOnClickListener {
            val active = currentCard ?: return@setOnClickListener
            if (active.isKhatmaCompleted) return@setOnClickListener
            serviceScope.launch {
                withContext(Dispatchers.IO) {
                    QuranAudioPlayerManager.initPreferences(this@UnlockAyahOverlayService)
                }
                val st = QuranAudioPlayerManager.playbackState.value
                val reciter = st.selectedReciter
                val isSameAyahActive = !st.isFullSurahMode &&
                    st.currentSurahNumber == active.surahNumber &&
                    st.currentAyahNumber == active.startAyahNumber &&
                    (st.isPlaying || st.isPaused)

                if (isSameAyahActive) {
                    QuranAudioPlayerManager.togglePlayPause()
                    AppDiagnosticLogger.logEvent(
                        category = "OVERLAY",
                        title = if (st.isPlaying) "إيقاف مؤقت لصوت الآية: ${active.surahNumber}:${active.startAyahNumber}" else "استئناف صوت الآية: ${active.surahNumber}:${active.startAyahNumber}",
                        details = "القارئ: ${reciter.nameAr}"
                    )
                    updateAudioBtnIcon()
                    return@launch
                }

                // Resolve audio source: (a) offline for current reciter, (b) online stream if network exists, (c) fallback message
                val canPlay = withContext(Dispatchers.IO) {
                    val offlineAyahFile = QuranAudioPlayerManager.getOfflineAyahFile(
                        this@UnlockAyahOverlayService,
                        reciter.id,
                        active.surahNumber,
                        active.startAyahNumber
                    )
                    val hasOfflineAyah = (offlineAyahFile.exists() && offlineAyahFile.length() > 512L) ||
                        QuranAudioPlayerManager.isSurahAyahsDownloadedOffline(
                            this@UnlockAyahOverlayService,
                            reciter.id,
                            active.surahNumber
                        ) ||
                        QuranAudioPlayerManager.isSurahDownloadedOffline(
                            this@UnlockAyahOverlayService,
                            reciter.id,
                            active.surahNumber
                        )
                    val hasOnline = isNetworkAvailable()
                    when {
                        hasOfflineAyah -> "offline"
                        hasOnline -> "online"
                        else -> null
                    }
                }

                if (canPlay == null) {
                    openAudioSettingsFallback("لا يوجد ملف أوفلاين ولا اتصال إنترنت للقارئ ${reciter.nameAr}")
                    return@launch
                }

                AppDiagnosticLogger.logEvent(
                    category = "OVERLAY",
                    title = "تشغيل الآية ($canPlay): ${active.surahNumber}:${active.startAyahNumber}",
                    details = "القارئ: ${reciter.nameAr}"
                )
                QuranAudioPlayerManager.playSingleAyahOnly(
                    context = this@UnlockAyahOverlayService,
                    surahNumber = active.surahNumber,
                    surahNameAr = active.surahNameAr,
                    ayahNumber = active.startAyahNumber,
                    page = active.startPageNumber
                )
                updateAudioBtnIcon()
            }
        }

        playbackObserverJob?.cancel()
        playbackObserverJob = serviceScope.launch {
            var lastReportedError: String? = null
            QuranAudioPlayerManager.playbackState.collectLatest { st ->
                updateAudioBtnIcon()
                val err = st.errorMessage
                if (!err.isNullOrBlank() && err != lastReportedError) {
                    lastReportedError = err
                    AppDiagnosticLogger.logEvent(
                        category = "OVERLAY",
                        title = "خطأ تشغيل صوت الآية: $err",
                        details = "القارئ: ${st.selectedReciter.nameAr}"
                    )
                } else if (err.isNullOrBlank()) {
                    lastReportedError = null
                }
            }
        }

        val renderCardUpdate: (UnlockCardContent) -> Unit = { updated ->
            val isAtStart = updated.surahNumber == 1 && updated.startAyahNumber == 1
            subtitleView.text = updated.subtitleAr
            basmalahView.visibility = if (updated.showBasmalah) View.VISIBLE else View.GONE
            ayahView.text = buildMushafCardSpannable(updated)
            ayahView.textSize = if (updated.isFullShortSurah) 20f else 22f
            playAudioBtn.visibility = if (updated.isKhatmaCompleted) View.GONE else View.VISIBLE
            prevAyahBtn.visibility = if (updated.isKhatmaCompleted) View.GONE else View.VISIBLE
            prevAyahBtn.alpha = if (isAtStart) 0.42f else 1f
            prevAyahBtn.isEnabled = !isAtStart
            nextAyahBtn.visibility = if (updated.isKhatmaCompleted) View.GONE else View.VISIBLE
            updateAudioBtnIcon()
            bodyScroll.scrollTo(0, 0)
            root.requestLayout()
            try {
                windowManager?.updateViewLayout(root, windowParams)
            } catch (_: Exception) {
            }
        }

        // Wire Previous-Ayah stepping button & smoothly resize window to fit new ayah
        prevAyahBtn.setOnClickListener {
            val active = currentCard ?: return@setOnClickListener
            serviceScope.launch {
                val prev = withContext(Dispatchers.IO) {
                    val surahs = cachedSurahs.ifEmpty { loadResolverSurahs().also { cachedSurahs = it } }
                    UnlockKhatmaCardResolver.resolvePreviousCard(surahs, active)
                }
                currentCard = prev
                didNavigateByButton = true
                usedPreviousButton = true
                val isBeforeStart = prev.surahNumber < sessionStartSurah ||
                    (prev.surahNumber == sessionStartSurah && prev.startAyahNumber < sessionStartAyah)
                if (isBeforeStart) {
                    sessionStartSurah = prev.surahNumber
                    sessionStartAyah = prev.startAyahNumber
                    sessionStartSurahName = prev.surahNameAr
                    sessionStartPage = prev.startPageNumber
                }
                sessionEndSurah = prev.surahNumber
                sessionEndAyah = prev.endAyahNumber
                sessionEndSurahName = prev.surahNameAr
                sessionEndPage = prev.endPageNumber
                AppDiagnosticLogger.logEvent(
                    category = "OVERLAY",
                    title = "زر السابقة: ${prev.surahNumber}:${prev.startAyahNumber}",
                    details = "سورة ${prev.surahNameAr}"
                )
                renderCardUpdate(prev)
            }
        }

        // Wire Next-Ayah stepping button & smoothly resize window to fit new ayah
        nextAyahBtn.setOnClickListener {
            val active = currentCard ?: return@setOnClickListener
            serviceScope.launch {
                val next = withContext(Dispatchers.IO) {
                    val surahs = cachedSurahs.ifEmpty { loadResolverSurahs().also { cachedSurahs = it } }
                    UnlockKhatmaCardResolver.resolveNextCard(surahs, active)
                }
                currentCard = next
                didNavigateByButton = true
                sessionEndSurah = next.surahNumber
                sessionEndAyah = next.endAyahNumber
                sessionEndSurahName = next.surahNameAr
                sessionEndPage = next.endPageNumber
                AppDiagnosticLogger.logEvent(
                    category = "OVERLAY",
                    title = "زر التالية: ${next.surahNumber}:${next.endAyahNumber}",
                    details = "سورة ${next.surahNameAr}"
                )
                renderCardUpdate(next)
            }
        }

        // Bottom Action Row (compact spacing, comfortable >= 46dp touch targets)
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }

        var isSavingProgress = false
        val markReadBtn = Button(this).apply {
            text = "✓ تمت القراءة"
            textSize = 14.5f
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isAllCaps = false
            setPadding(dp(8), 0, dp(8), 0)
            includeFontPadding = false
            setTextColor(Color.WHITE)
            typeface = btnBoldTypeface
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#16A34A"))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = dp(5)
            }
            setOnClickListener {
                if (isSavingProgress) return@setOnClickListener
                val shown = currentCard ?: card
                if (shown.isKhatmaCompleted) {
                    dismissOverlay(updateCooldown = true)
                    return@setOnClickListener
                }
                isSavingProgress = true
                isEnabled = false
                text = "جارٍ الحفظ..."

                serviceScope.launch {
                    val saveResult = withContext(NonCancellable + Dispatchers.IO) {
                        runCatching {
                            val storage = LocalKhatmaStorage.getInstance(this@UnlockAyahOverlayService)
                            storage.updateTrackCheckpointSynchronously(
                                trackId = "main",
                                surah = shown.surahNameAr,
                                ayah = shown.endAyahNumber,
                                page = shown.endPageNumber
                            )
                            val surahs = cachedSurahs.ifEmpty { loadResolverSurahs().also { cachedSurahs = it } }
                            // Read back directly from persistent storage immediately after commit to verify
                            val verifiedTracks = storage.reloadFromDisk()
                            val verifiedMain = verifiedTracks.firstOrNull { it.trackId == "main" }
                                ?: verifiedTracks.firstOrNull()
                            val verifiedSurahName = verifiedMain?.authoritativeSurah ?: shown.surahNameAr
                            val verifiedSurahNum = surahs.firstOrNull {
                                it.nameAr.trim() == verifiedSurahName.trim()
                            }?.number ?: shown.surahNumber
                            val verifiedAyah = verifiedMain?.authoritativeAyah ?: shown.endAyahNumber
                            val verifiedPage = verifiedMain?.authoritativePage ?: shown.endPageNumber
                            val verifiedNextPos = UnlockKhatmaCardResolver.computeNextUnreadPosition(
                                surahs,
                                shown.copy(
                                    surahNumber = verifiedSurahNum,
                                    surahNameAr = verifiedSurahName,
                                    endAyahNumber = verifiedAyah,
                                    endPageNumber = verifiedPage
                                )
                            )

                            val didPersistAdvance = verifiedSurahNum == shown.surahNumber &&
                                verifiedAyah == shown.endAyahNumber
                            if (!didPersistAdvance && !usedPreviousButton) {
                                AppDiagnosticLogger.logError(
                                    source = "OVERLAY",
                                    error = "تحذير: موضع التخزين بعد الحفظ (${verifiedSurahNum}:${verifiedAyah} ص ${verifiedPage}) لم يطابق الآية المطلوبة (${shown.surahNumber}:${shown.endAyahNumber} ص ${shown.endPageNumber})"
                                )
                            }

                            val verseCounts = surahs.associate { it.number to it.versesCount.coerceAtLeast(it.verses.size) }
                            val isEndBeforeStart = shown.surahNumber < sessionStartSurah ||
                                (shown.surahNumber == sessionStartSurah && shown.endAyahNumber < sessionStartAyah)
                            val logStartSurah = if (isEndBeforeStart) shown.surahNumber else sessionStartSurah
                            val logStartAyah = if (isEndBeforeStart) shown.startAyahNumber else sessionStartAyah
                            val logStartName = if (isEndBeforeStart) shown.surahNameAr else sessionStartSurahName
                            val logStartPage = if (isEndBeforeStart) shown.startPageNumber else sessionStartPage
                            val logSource = if (didNavigateByButton) {
                                "$currentSourceLabel • التنقل بالزر"
                            } else {
                                currentSourceLabel
                            }
                            val (updatedLog, wasDuplicateSkipped) = UnlockCardReadingLogStorage.recordSessionWithGuardSynchronously(
                                context = this@UnlockAyahOverlayService,
                                startSurah = logStartSurah,
                                startAyah = logStartAyah,
                                startSurahName = logStartName,
                                endSurah = shown.surahNumber,
                                endAyah = shown.endAyahNumber,
                                endSurahName = shown.surahNameAr,
                                surahVerseCounts = verseCounts,
                                startPage = logStartPage,
                                endPage = shown.endPageNumber,
                                sourceLabel = logSource,
                                skipIfDuplicateOfLast = !usedPreviousButton
                            )
                            if (wasDuplicateSkipped) {
                                AppDiagnosticLogger.logError(
                                    source = "OVERLAY",
                                    error = "تحذير Duplicate Guard: تم منع تكرار تسجيل نفس الآية (${logStartSurah}:${logStartAyah}..${shown.surahNumber}:${shown.endAyahNumber}) في سجل الكروت دون استخدام زر «السابقة»"
                                )
                            }
                            val todayKey = UnlockCardReadingLogStorage.currentDateKey()
                            val todayAyahs = updatedLog.todayStats(todayKey).ayahsCount
                            val recordedCount = if (wasDuplicateSkipped) 0 else (updatedLog.sessions.firstOrNull()?.ayahCount ?: 1)
                            OverlaySaveSummary(
                                verifiedSurahNum = verifiedSurahNum,
                                verifiedAyah = verifiedAyah,
                                verifiedPage = verifiedPage,
                                nextPos = verifiedNextPos,
                                recordedCount = recordedCount,
                                todayAyahs = todayAyahs,
                                wasDuplicateSkipped = wasDuplicateSkipped
                            )
                        }
                    }

                    saveResult.onSuccess { summary ->
                        val nextLabel = if (summary.nextPos != null) {
                            "${summary.nextPos.first}:${summary.nextPos.second}"
                        } else {
                            "تمت الختمة"
                        }
                        val dupNote = if (summary.wasDuplicateSkipped) " • duplicate_skipped=true" else ""
                        AppDiagnosticLogger.logEvent(
                            category = "OVERLAY",
                            title = "حفظ تقدم الختمة الرئيسية: سورة ${shown.surahNameAr} (${shown.surahNumber}:${shown.endAyahNumber}) -> التالي $nextLabel",
                            details = "saved_in_storage=${summary.verifiedSurahNum}:${summary.verifiedAyah} • page=${summary.verifiedPage} • جلسة الكروت: +${summary.recordedCount} آية • اليوم: ${summary.todayAyahs} آية$dupNote"
                        )
                        UnlockAyahPreferences.markShownOrDismissedNow(this@UnlockAyahOverlayService)
                        Toast.makeText(
                            this@UnlockAyahOverlayService,
                            "تم حفظ التقدم • آيات اليوم من الكروت: ${summary.todayAyahs} آية",
                            Toast.LENGTH_SHORT
                        ).show()
                        dismissOverlay(updateCooldown = false)
                    }.onFailure { err ->
                        AppDiagnosticLogger.logError(
                            source = "OVERLAY",
                            error = "خطأ في حفظ التقدم: ${err.message ?: err.javaClass.simpleName}",
                            throwable = err
                        )
                        Toast.makeText(
                            this@UnlockAyahOverlayService,
                            "تعذّر حفظ التقدم: ${err.message ?: "خطأ غير متوقع"}",
                            Toast.LENGTH_LONG
                        ).show()
                        isSavingProgress = false
                        isEnabled = true
                        text = "✓ تمت القراءة"
                    }
                }
            }
        }

        val openMushafBtn = Button(this).apply {
            text = "فتح المصحف"
            textSize = 14.5f
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isAllCaps = false
            setPadding(dp(8), 0, dp(8), 0)
            includeFontPadding = false
            setTextColor(Color.WHITE)
            typeface = btnBoldTypeface
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F766E"))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginStart = dp(5)
            }
            setOnClickListener {
                val shown = currentCard ?: card
                val openIntent = Intent(this@UnlockAyahOverlayService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(EXTRA_OPEN_SURAH, shown.surahNumber)
                    putExtra(EXTRA_OPEN_AYAH, shown.startAyahNumber)
                    putExtra(EXTRA_OPEN_PAGE, shown.startPageNumber)
                }
                startActivity(openIntent)
                dismissOverlay(updateCooldown = true)
            }
        }

        actionsRow.addView(markReadBtn)
        actionsRow.addView(openMushafBtn)
        root.addView(actionsRow)

        try {
            wm.addView(root, windowParams)
            overlayView = root
        } catch (_: Exception) {
            overlayView = null
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    private fun dismissOverlay(updateCooldown: Boolean) {
        if (updateCooldown) {
            UnlockAyahPreferences.markShownOrDismissedNow(this)
        }
        // Remove only the UI playback observer; do NOT call stopPlayback() so playing ayah finishes naturally.
        playbackObserverJob?.cancel()
        playbackObserverJob = null
        val view = overlayView ?: return
        overlayView = null
        try {
            windowManager?.removeView(view)
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val CHANNEL_ID = "mihrabi_unlock_ayah_channel"
        private const val RECOVERY_CHANNEL_ID = "mihrabi_unlock_ayah_recovery_channel"
        private const val NOTIFICATION_ID = 4401
        private const val RECOVERY_NOTIFICATION_ID = 4402
        private const val AUDIO_UNAVAILABLE_MSG = "اختر قارئاً أو حمّل التلاوة أوفلاين من إعدادات الصوتيات"

        const val ACTION_PREVIEW_OVERLAY = "com.example.unlock.ACTION_PREVIEW_OVERLAY"
        const val ACTION_STOP_SERVICE = "com.example.unlock.ACTION_STOP_SERVICE"
        const val EXTRA_OPEN_SURAH = "extra_open_surah"
        const val EXTRA_OPEN_AYAH = "extra_open_ayah"
        const val EXTRA_OPEN_PAGE = "extra_open_page"
        const val EXTRA_OPEN_AUDIO_SETTINGS = "extra_open_audio_settings"
        const val EXTRA_RESTART_UNLOCK_OVERLAY = "extra_restart_unlock_overlay"

        fun startService(context: Context) {
            val intent = Intent(context, UnlockAyahOverlayService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                AppDiagnosticLogger.logError(
                    source = "OVERLAY",
                    error = "تعذّر تشغيل خدمة فتح الشاشة (${e.javaClass.simpleName}): ${e.message ?: "unknown"}",
                    throwable = e
                )
            }
        }

        fun startServiceFromBoot(context: Context): String {
            val intent = Intent(context, UnlockAyahOverlayService::class.java)
            return try {
                ContextCompat.startForegroundService(context, intent)
                cancelRecoveryNotification(context)
                "started"
            } catch (e: IllegalStateException) {
                val isFgsNotAllowed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    e is ForegroundServiceStartNotAllowedException
                val label = if (isFgsNotAllowed) {
                    "ForegroundServiceStartNotAllowedException"
                } else {
                    e.javaClass.simpleName
                }
                AppDiagnosticLogger.logError(
                    source = "BOOT",
                    error = "حُظر تشغيل خدمة فتح الشاشة بعد إعادة التشغيل ($label): ${e.message ?: "unknown"}",
                    throwable = e
                )
                postRecoveryNotification(context)
                "blocked($label: ${e.message ?: "unknown"})"
            } catch (e: SecurityException) {
                AppDiagnosticLogger.logError(
                    source = "BOOT",
                    error = "رفض أمني لتشغيل خدمة فتح الشاشة (${e.javaClass.simpleName}): ${e.message ?: "unknown"}",
                    throwable = e
                )
                postRecoveryNotification(context)
                "blocked(${e.javaClass.simpleName}: ${e.message ?: "unknown"})"
            } catch (e: Exception) {
                AppDiagnosticLogger.logError(
                    source = "BOOT",
                    error = "خطأ في تشغيل خدمة فتح الشاشة (${e.javaClass.simpleName}): ${e.message ?: "unknown"}",
                    throwable = e
                )
                postRecoveryNotification(context)
                "blocked(${e.javaClass.simpleName}: ${e.message ?: "unknown"})"
            }
        }

        fun postRecoveryNotification(context: Context) {
            try {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (manager.getNotificationChannel(RECOVERY_CHANNEL_ID) == null) {
                        val channel = NotificationChannel(
                            RECOVERY_CHANNEL_ID,
                            "استعادة ورد فتح الشاشة",
                            NotificationManager.IMPORTANCE_DEFAULT
                        ).apply {
                            description = "تنبيه لطيف عند تعذّر التشغيل التلقائي لورد فتح الشاشة بعد إعادة تشغيل الهاتف"
                            setShowBadge(false)
                        }
                        manager.createNotificationChannel(channel)
                    }
                }
                val tapIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                    )
                    putExtra(EXTRA_RESTART_UNLOCK_OVERLAY, true)
                }
                val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                val pendingIntent = PendingIntent.getActivity(context, 4402, tapIntent, pendingFlags)

                val notification = NotificationCompat.Builder(context, RECOVERY_CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("محرابي • ورد فتح الشاشة")
                    .setContentText("اضغط لإعادة تفعيل ورد فتح الشاشة بعد إعادة تشغيل الهاتف")
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setContentIntent(pendingIntent)
                    .build()

                manager.notify(RECOVERY_NOTIFICATION_ID, notification)
            } catch (_: Exception) {
            }
        }

        fun cancelRecoveryNotification(context: Context) {
            try {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                manager?.cancel(RECOVERY_NOTIFICATION_ID)
            } catch (_: Exception) {
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, UnlockAyahOverlayService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        fun previewNow(context: Context) {
            val intent = Intent(context, UnlockAyahOverlayService::class.java).apply {
                action = ACTION_PREVIEW_OVERLAY
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }
    }
}
