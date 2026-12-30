package com.example.unlock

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
import android.os.Build
import android.os.IBinder
import android.provider.Settings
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
import com.example.data.OfflineQuranDatabase
import com.example.data.local.LocalKhatmaStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UnlockAyahOverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var currentCard: UnlockCardContent? = null
    private var cachedSurahs: List<ResolverSurah> = emptyList()
    private var isUnlockReceiverRegistered = false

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
            val initialCard = withContext(Dispatchers.IO) {
                val surahs = loadResolverSurahs()
                cachedSurahs = surahs
                val storage = LocalKhatmaStorage.getInstance(this@UnlockAyahOverlayService)
                val mainTrack = storage.tracksFlow.value.firstOrNull { it.trackId == "main" }
                    ?: storage.tracksFlow.value.firstOrNull()

                val surahName = mainTrack?.authoritativeSurah ?: "الفاتحة"
                val ayahNum = (mainTrack?.authoritativeAyah ?: 1).coerceAtLeast(1)
                val matchedSurah = surahs.firstOrNull {
                    it.nameAr.trim() == surahName.trim()
                } ?: surahs.firstOrNull()

                if (mainTrack?.isCompleted == true) {
                    UnlockKhatmaCardResolver.resolveCard(surahs, 114, 7)
                } else {
                    val startSurahNumber = matchedSurah?.number ?: 1
                    UnlockKhatmaCardResolver.resolveCard(surahs, startSurahNumber, ayahNum)
                }
            }

            currentCard = initialCard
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

    private fun attachOverlayView(card: UnlockCardContent) {
        val wm = windowManager ?: return
        val dp = { value: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                resources.displayMetrics
            ).toInt()
        }

        val quranFont: Typeface? = try {
            ResourcesCompat.getFont(this, R.font.amiri_quran)
        } catch (_: Exception) {
            null
        }
        val boldFont: Typeface? = try {
            ResourcesCompat.getFont(this, R.font.amiri_bold)
        } catch (_: Exception) {
            Typeface.DEFAULT_BOLD
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FDF8EC"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#C59B27"))
            }
            elevation = dp(10).toFloat()
        }

        // Header Row
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val headerTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleView = TextView(this).apply {
            text = "ورد الختمة الرئيسية"
            textSize = 16f
            setTextColor(Color.parseColor("#0F5257"))
            typeface = boldFont ?: Typeface.DEFAULT_BOLD
        }

        val subtitleView = TextView(this).apply {
            text = card.subtitleAr
            textSize = 12.5f
            setTextColor(Color.parseColor("#8C620A"))
            typeface = boldFont ?: Typeface.DEFAULT_BOLD
        }

        headerTextCol.addView(titleView)
        headerTextCol.addView(subtitleView)

        val closeBtn = TextView(this).apply {
            text = "×"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6B5B45"))
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            setOnClickListener { dismissOverlay(updateCooldown = true) }
        }

        headerRow.addView(headerTextCol)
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
                    bottomMargin = dp(10)
                }
            }
        )

        // Scrollable Body with capped height so bottom buttons are always reachable
        val maxBodyHeightPx = (resources.displayMetrics.heightPixels * 0.42f).toInt().coerceAtLeast(dp(160))
        val bodyScroll = object : ScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cappedHeightSpec = MeasureSpec.makeMeasureSpec(maxBodyHeightPx, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cappedHeightSpec)
            }
        }

        val bodyCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(2), dp(4), dp(6))
        }

        val basmalahView = TextView(this).apply {
            text = UnlockKhatmaCardResolver.BASMALAH_AR
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#0F5257"))
            typeface = quranFont ?: Typeface.DEFAULT_BOLD
            visibility = if (card.showBasmalah) View.VISIBLE else View.GONE
            setPadding(0, 0, 0, dp(8))
        }

        val ayahView = TextView(this).apply {
            text = card.formattedText
            textSize = if (card.isFullShortSurah) 19f else 21f
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1.25f)
            setTextColor(Color.parseColor("#1A110B"))
            typeface = quranFont ?: Typeface.DEFAULT
        }

        bodyCol.addView(basmalahView)
        bodyCol.addView(ayahView)
        bodyScroll.addView(bodyCol)
        root.addView(bodyScroll)

        // Small Inline Next-Ayah Arrow Button
        val nextArrowRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(10)
            }
        }

        val nextAyahBtn = TextView(this).apply {
            text = "التالية ←"
            textSize = 12f
            setTextColor(Color.parseColor("#0F5257"))
            typeface = boldFont ?: Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EBE1C9"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#88C59B27"))
            }
            visibility = if (card.isKhatmaCompleted) View.GONE else View.VISIBLE
            setOnClickListener {
                val active = currentCard ?: return@setOnClickListener
                serviceScope.launch {
                    val next = withContext(Dispatchers.IO) {
                        val surahs = cachedSurahs.ifEmpty { loadResolverSurahs().also { cachedSurahs = it } }
                        UnlockKhatmaCardResolver.resolveNextCard(surahs, active)
                    }
                    currentCard = next
                    subtitleView.text = next.subtitleAr
                    basmalahView.visibility = if (next.showBasmalah) View.VISIBLE else View.GONE
                    ayahView.text = next.formattedText
                    ayahView.textSize = if (next.isFullShortSurah) 19f else 21f
                    visibility = if (next.isKhatmaCompleted) View.GONE else View.VISIBLE
                    bodyScroll.scrollTo(0, 0)
                }
            }
        }
        nextArrowRow.addView(nextAyahBtn)
        root.addView(nextArrowRow)

        // Bottom Action Row (2 prominent buttons >= 48dp)
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val markReadBtn = Button(this).apply {
            text = "✓ تمت القراءة"
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = boldFont ?: Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#16A34A"))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                val shown = currentCard ?: card
                if (!shown.isKhatmaCompleted) {
                    serviceScope.launch {
                        withContext(Dispatchers.IO) {
                            val storage = LocalKhatmaStorage.getInstance(this@UnlockAyahOverlayService)
                            storage.updateTrackCheckpointSilently(
                                trackId = "main",
                                surah = shown.surahNameAr,
                                ayah = shown.endAyahNumber,
                                page = shown.endPageNumber
                            )
                        }
                        Toast.makeText(
                            this@UnlockAyahOverlayService,
                            "تم حفظ التقدم في الختمة",
                            Toast.LENGTH_SHORT
                        ).show()
                        dismissOverlay(updateCooldown = true)
                    }
                } else {
                    dismissOverlay(updateCooldown = true)
                }
            }
        }

        val openMushafBtn = Button(this).apply {
            text = "فتح المصحف"
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = boldFont ?: Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F766E"))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginStart = dp(6)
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

        val ignoreView = TextView(this).apply {
            text = "تجاهل"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6B5B45"))
            setPadding(dp(8), dp(8), dp(8), 0)
            setOnClickListener { dismissOverlay(updateCooldown = true) }
        }
        root.addView(ignoreView)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val widthPx = (resources.displayMetrics.widthPixels * 0.92f).toInt()
        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        try {
            wm.addView(root, params)
            overlayView = root
        } catch (_: Exception) {
            overlayView = null
        }
    }

    private fun dismissOverlay(updateCooldown: Boolean) {
        if (updateCooldown) {
            UnlockAyahPreferences.markShownOrDismissedNow(this)
        }
        val view = overlayView ?: return
        overlayView = null
        try {
            windowManager?.removeView(view)
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val CHANNEL_ID = "mihrabi_unlock_ayah_channel"
        private const val NOTIFICATION_ID = 4401

        const val ACTION_PREVIEW_OVERLAY = "com.example.unlock.ACTION_PREVIEW_OVERLAY"
        const val ACTION_STOP_SERVICE = "com.example.unlock.ACTION_STOP_SERVICE"
        const val EXTRA_OPEN_SURAH = "extra_open_surah"
        const val EXTRA_OPEN_AYAH = "extra_open_ayah"
        const val EXTRA_OPEN_PAGE = "extra_open_page"

        fun startService(context: Context) {
            val intent = Intent(context, UnlockAyahOverlayService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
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
