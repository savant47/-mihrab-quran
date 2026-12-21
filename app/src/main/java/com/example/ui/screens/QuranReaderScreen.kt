package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.TypedValue
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.audio.ExternalSafAudioStorage
import com.example.audio.OfflineDownloadScope
import com.example.audio.QuranAudioPlayerManager
import com.example.audio.QuranReciter
import com.example.data.OfflineQuranDatabase
import com.example.data.OfflineVerse
import com.example.data.QuranDataHelper
import com.example.data.QuranSearchResult
import com.example.data.local.AppDiagnosticLogger
import com.example.ui.components.MushafIndexDialog
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBorder
import com.example.ui.theme.MushafQuranFontFamily
import com.example.ui.theme.RoyalNavyDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.Locale

// Keep helper for URL compatibility if needed by tests
fun parsePageFromUrl(url: String?): Int? {
    if (url.isNullOrBlank()) return null
    val pageRegex = Regex("""/page/(\d+)""", RegexOption.IGNORE_CASE)
    val pageMatch = pageRegex.find(url)
    if (pageMatch != null) {
        val p = pageMatch.groupValues[1].toIntOrNull()
        if (p != null && p in 1..604) return p
    }
    return null
}

private fun toArabicIndicDigits(number: Int): String {
    val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    return number.toString().map { ch ->
        if (ch in '0'..'9') arabicDigits[ch - '0'] else ch
    }.joinToString("")
}

internal fun mushafAyahRosetteGlyph(ayahNumber: Int): String {
    return if (ayahNumber in 1..286) {
        Char(0xFC00 + (ayahNumber - 1)).toString()
    } else {
        "\u06DD${toArabicIndicDigits(ayahNumber)}"
    }
}

private fun isAyahRosetteStartChar(ch: Char): Boolean {
    return ch == '\u06DD' || ch in '\uFC00'..'\uFD1D'
}

private fun stripBackgroundsForStrokeOverlay(source: AnnotatedString): AnnotatedString {
    if (source.isEmpty()) return source
    return buildAnnotatedString {
        append(source)
        addStyle(SpanStyle(background = Color.Transparent), 0, source.length)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuranReaderScreen(
    activeTrackId: String = "main",
    activeTrackName: String,
    initialPage: Int,
    externalJumpNonce: Int = 0,
    externalFocusVerseKey: String? = null,
    isFixedSurahWerd: Boolean = false,
    khatmahProgressPage: Int = initialPage,
    isKhatmahCompleted: Boolean = false,
    isFullScreen: Boolean = false,
    onToggleFullScreen: (Boolean) -> Unit = {},
    onAutoSaveStopBookmark: (surahName: String, ayahNumber: Int, pageNumber: Int) -> Unit = { _, _, _ -> },
    onSetKhatmahMarker: (surahName: String, ayahNumber: Int, pageNumber: Int) -> Unit = { _, _, _ -> },
    onSaveStopBookmark: (surahName: String, ayahNumber: Int, pageNumber: Int) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val quranPrefs = remember { context.getSharedPreferences("quran_reader_prefs", Context.MODE_PRIVATE) }
    val backupVersion by remember {
        com.example.data.local.LocalKhatmaStorage.getInstance(context).backupRestoreVersionFlow
    }.collectAsState()

    val haptic = LocalHapticFeedback.current
    val audioPlaybackState by QuranAudioPlayerManager.playbackState.collectAsState()
    val activeWordPronunciation by QuranAudioPlayerManager.activeWordState.collectAsState()

    LaunchedEffect(backupVersion) {
        withContext(Dispatchers.IO) {
            QuranAudioPlayerManager.initPreferences(context)
        }
    }

    val savedLastPage = remember(activeTrackId, backupVersion, isFixedSurahWerd, initialPage) {
        if (isFixedSurahWerd) {
            initialPage.coerceIn(1, 604)
        } else if (initialPage in 1..604) {
            initialPage
        } else {
            quranPrefs.getInt("last_viewed_page_$activeTrackId", 1).coerceIn(1, 604)
        }
    }

    var isDatabaseReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        OfflineQuranDatabase.ensureLoaded(context)
        isDatabaseReady = true
    }

    val startPage = remember(activeTrackId, initialPage, backupVersion, isFixedSurahWerd) {
        if (isFixedSurahWerd) {
            initialPage.coerceIn(1, 604)
        } else if (initialPage in 1..604) {
            initialPage
        } else {
            savedLastPage
        }
    }

    val pagerState = key(activeTrackId) {
        rememberPagerState(
            initialPage = (startPage - 1).coerceIn(0, 603),
            pageCount = { 604 }
        )
    }

    val currentPage by remember(pagerState) { derivedStateOf { pagerState.currentPage + 1 } }
    var hasSettledInitialPage by remember(activeTrackId) { mutableStateOf(false) }
    var lastPerfLoggedPage by remember(activeTrackId) { mutableIntStateOf(-1) }
    var mushafViewportWidthPx by remember { mutableIntStateOf(0) }
    var mushafViewportHeightPx by remember { mutableIntStateOf(0) }

    // Reader customization states
    var isNightMushafMode by remember(backupVersion) {
        mutableStateOf(quranPrefs.getBoolean("night_mushaf_mode", false))
    }
    var isAyahByAyahMode by remember(backupVersion) {
        mutableStateOf(quranPrefs.getBoolean("ayah_by_ayah_mode", false))
    }
    var fontScaleSp by remember(backupVersion) {
        mutableFloatStateOf(quranPrefs.getFloat("mushaf_font_size_sp_v2", 26f).coerceIn(18f, 34f))
    }
    var fontSliderOffsetSp by remember(backupVersion) {
        mutableFloatStateOf(quranPrefs.getFloat("mushaf_font_slider_offset_sp_v3", 0f).coerceIn(-6f, 14f))
    }
    var showFontSizeSlider by remember { mutableStateOf(false) }
    var fontZoomStep by remember(backupVersion) {
        mutableIntStateOf(quranPrefs.getInt("mushaf_font_zoom_step", 0).coerceIn(0, 4))
    }

    // Single-tap reading focus state (strong light-gray highlight) + double-tap detector
    var focusedReadingVerseKey by remember(activeTrackId, backupVersion) {
        mutableStateOf(
            if (externalJumpNonce > 0 && !externalFocusVerseKey.isNullOrBlank()) {
                externalFocusVerseKey
            } else {
                quranPrefs.getString("focused_verse_key_$activeTrackId", null)
            }
        )
    }
    var lastTappedVerseKey by remember { mutableStateOf<String?>(null) }
    var lastTapTimestampMs by remember { mutableLongStateOf(0L) }

    // Exit Full-Screen mode when user presses Back button
    BackHandler(enabled = isFullScreen) {
        onToggleFullScreen(false)
    }

    // Track current stop bookmark (Surah & Ayah)
    var bookmarkedSurah by remember(activeTrackId, backupVersion) {
        mutableStateOf(quranPrefs.getString("last_read_surah_$activeTrackId", "الفاتحة") ?: "الفاتحة")
    }
    var bookmarkedAyah by remember(activeTrackId, backupVersion) {
        mutableIntStateOf(quranPrefs.getInt("last_read_ayah_$activeTrackId", 1))
    }
    var bookmarkedPage by remember(activeTrackId, backupVersion) {
        mutableIntStateOf(quranPrefs.getInt("last_read_page_$activeTrackId", startPage))
    }

    // Hifz (Memorized / Saved Ayahs) set stored in SharedPreferences
    var memorizedAyahKeys by remember(backupVersion) {
        mutableStateOf(
            quranPrefs.getStringSet("memorized_ayahs_set", emptySet())?.toSet() ?: emptySet()
        )
    }

    fun toggleMemorizedAyah(surahNum: Int, ayahNum: Int): Boolean {
        val key = "$surahNum:$ayahNum"
        val updated = memorizedAyahKeys.toMutableSet()
        val added = if (updated.contains(key)) {
            updated.remove(key)
            false
        } else {
            updated.add(key)
            true
        }
        memorizedAyahKeys = updated
        val immutableSnapshot = updated.toSet()
        coroutineScope.launch(Dispatchers.IO) {
            quranPrefs.edit().putStringSet("memorized_ayahs_set", immutableSnapshot).apply()
        }
        return added
    }

    // Floating Mini Popover above tapped Ayah (Play ▶️, Tafsir 🔎, Reciter/Repeat ⚙️, Stop Bookmark 🔖)
    var floatingPopoverVerse by remember { mutableStateOf<OfflineVerse?>(null) }
    // Full Tafsir Al-Muyassar Bottom Sheet (opened when user clicks 🔎 in the floating popover)
    var selectedVerseForSheet by remember { mutableStateOf<OfflineVerse?>(null) }
    var showAudioSettingsDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showSurahIndexDialog by remember { mutableStateOf(false) }
    var pendingManualKhatmahTarget by remember { mutableStateOf<Triple<String, Int, Int>?>(null) }

    // Synchronize only on track change or explicit external jump (avoids snapping back during rapid swipes)
    LaunchedEffect(activeTrackId, externalJumpNonce) {
        if (externalJumpNonce > 0) {
            if (!externalFocusVerseKey.isNullOrBlank()) {
                focusedReadingVerseKey = externalFocusVerseKey
            }
            if (initialPage in 1..604 && initialPage != pagerState.currentPage + 1) {
                pagerState.scrollToPage(initialPage - 1)
            }
        }
        hasSettledInitialPage = true
    }

    // Pre-build lightweight Mushaf page data & exact 15-line Canvas layout strictly off the main thread
    LaunchedEffect(
        currentPage,
        isDatabaseReady,
        isNightMushafMode,
        mushafViewportWidthPx,
        mushafViewportHeightPx,
        fontSliderOffsetSp,
        pagerState.isScrollInProgress
    ) {
        if (isDatabaseReady && !pagerState.isScrollInProgress) {
            val paletteForPrewarm = buildMushafColorPalette(isNightMushafMode)
            val vpW = mushafViewportWidthPx
            val vpH = mushafViewportHeightPx
            val fontSteps = (fontSliderOffsetSp * 2f).toInt()
            val appCtx = context.applicationContext
            withContext(Dispatchers.Default) {
                for (offset in listOf(0, 1, -1, 2, -2)) {
                    val targetP = (currentPage + offset).coerceIn(1, 604)
                    val verses = OfflineQuranDatabase.getVersesForPage(appCtx, targetP)
                    getOrBuildLightweightMushafPage(
                        pageNumber = targetP,
                        verses = verses,
                        palette = paletteForPrewarm
                    )
                    if (offset in -1..1 && vpW > 0 && vpH > 0) {
                        computeAndCacheMushafCanvasLayout(
                            context = appCtx,
                            pageNumber = targetP,
                            verses = verses,
                            widthPx = vpW,
                            heightPx = vpH,
                            fontOffsetHalfSteps = fontSteps
                        )
                    }
                }
            }
        }
    }

    // When audio player advances to an Ayah on a different page, scroll pager automatically
    LaunchedEffect(audioPlaybackState.currentPage, audioPlaybackState.isPlaying) {
        if (audioPlaybackState.isPlaying && !audioPlaybackState.isFullSurahMode) {
            val targetP = audioPlaybackState.currentPage.coerceIn(1, 604)
            if (targetP != currentPage) {
                pagerState.animateScrollToPage(targetP - 1)
            }
        }
    }

    val currentPageVerses = remember(currentPage, isDatabaseReady) {
        if (isDatabaseReady) OfflineQuranDatabase.getVersesForPage(context, currentPage) else emptyList()
    }

    val currentSurahInfo = remember(currentPage, currentPageVerses) {
        val firstVerse = currentPageVerses.firstOrNull()
        if (firstVerse != null) {
            QuranDataHelper.surahs.find { it.number == firstVerse.surahNumber }
                ?: QuranDataHelper.pageToSurahAndAyahEstimate(currentPage).first
        } else {
            QuranDataHelper.pageToSurahAndAyahEstimate(currentPage).first
        }
    }

    val currentJuz = remember(currentPage, currentPageVerses) {
        currentPageVerses.firstOrNull()?.juz ?: (((currentPage - 1) / 20) + 1).coerceIn(1, 30)
    }

    // Helper that silently saves the current reading stop-point automatically off the main thread
    fun persistAutoStopPoint(surahName: String, ayahNumber: Int, pageNumber: Int) {
        if (isFixedSurahWerd) {
            val lockedStartPage = initialPage.coerceIn(1, 604)
            bookmarkedPage = lockedStartPage
            coroutineScope.launch(Dispatchers.IO) {
                quranPrefs.edit()
                    .putInt("last_viewed_page_$activeTrackId", lockedStartPage)
                    .putInt("last_read_page_$activeTrackId", lockedStartPage)
                    .apply()
            }
            return
        }
        bookmarkedSurah = surahName
        bookmarkedAyah = ayahNumber
        bookmarkedPage = pageNumber
        coroutineScope.launch(Dispatchers.IO) {
            quranPrefs.edit()
                .putInt("last_viewed_page_$activeTrackId", pageNumber)
                .putInt("last_viewed_page", pageNumber)
                .putInt("last_read_page_$activeTrackId", pageNumber)
                .putString("last_read_surah_$activeTrackId", surahName)
                .putInt("last_read_ayah_$activeTrackId", ayahNumber)
                .putInt("last_read_page", pageNumber)
                .putString("last_read_surah", surahName)
                .putInt("last_read_ayah", ayahNumber)
                .apply()
        }
        onAutoSaveStopBookmark(surahName, ayahNumber, pageNumber)
    }

    // Automatically save stop-point and log page performance once pager settles (never mid-swipe)
    LaunchedEffect(
        pagerState.settledPage,
        pagerState.isScrollInProgress,
        floatingPopoverVerse,
        activeTrackId,
        hasSettledInitialPage,
        isDatabaseReady
    ) {
        if (isDatabaseReady && hasSettledInitialPage && !pagerState.isScrollInProgress) {
            val settledPageNum = (pagerState.settledPage + 1).coerceIn(1, 604)
            AppDiagnosticLogger.setActiveScreen("المصحف الشريف (ص $settledPageNum)")
            val settledVerses = OfflineQuranDatabase.getVersesForPage(context, settledPageNum)
            if (lastPerfLoggedPage != settledPageNum) {
                lastPerfLoggedPage = settledPageNum
                val fontSteps = (fontSliderOffsetSp * 2f).toInt()
                val vpW = mushafViewportWidthPx
                val vpH = mushafViewportHeightPx
                val wasCached = getCachedLightweightMushafPageIfPresent(settledPageNum, isNightMushafMode) != null &&
                    (vpW <= 0 || vpH <= 0 || getCachedMushafCanvasLayoutIfPresent(settledPageNum, vpW, vpH, fontSteps) != null)
                val t0 = System.nanoTime()
                if (!wasCached) {
                    val paletteForSettle = buildMushafColorPalette(isNightMushafMode)
                    val appCtx = context.applicationContext
                    withContext(Dispatchers.Default) {
                        getOrBuildLightweightMushafPage(
                            pageNumber = settledPageNum,
                            verses = settledVerses,
                            palette = paletteForSettle
                        )
                        if (vpW > 0 && vpH > 0) {
                            computeAndCacheMushafCanvasLayout(
                                context = appCtx,
                                pageNumber = settledPageNum,
                                verses = settledVerses,
                                widthPx = vpW,
                                heightPx = vpH,
                                fontOffsetHalfSteps = fontSteps
                            )
                        }
                    }
                }
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
                AppDiagnosticLogger.logPerf(
                    metric = "استقرار صفحة المصحف $settledPageNum",
                    details = "الحالة: ${if (wasCached) "CACHE_HIT" else "CACHE_MISS"} • البناء: ${String.format(Locale.US, "%.2f", elapsedMs)} ms • الآيات: ${settledVerses.size}"
                )
            }
            val targetVerse = floatingPopoverVerse?.takeIf { it.page == settledPageNum }
                ?: settledVerses.firstOrNull { it.surahNameAr == bookmarkedSurah && it.ayahNumber == bookmarkedAyah }
                ?: settledVerses.firstOrNull()
            val sName = targetVerse?.surahNameAr ?: currentSurahInfo.nameArabic
            val aNum = targetVerse?.ayahNumber ?: 1
            persistAutoStopPoint(sName, aNum, settledPageNum)
        }
    }

    // Also guarantee auto-save when the user exits the Mushaf screen without pressing Save
    val latestPageRef by rememberUpdatedState(currentPage)
    val latestSurahRef by rememberUpdatedState(
        floatingPopoverVerse?.takeIf { it.page == currentPage }?.surahNameAr
            ?: currentPageVerses.firstOrNull { it.surahNameAr == bookmarkedSurah && it.ayahNumber == bookmarkedAyah }?.surahNameAr
            ?: currentSurahInfo.nameArabic
    )
    val latestAyahRef by rememberUpdatedState(
        floatingPopoverVerse?.takeIf { it.page == currentPage }?.ayahNumber
            ?: currentPageVerses.firstOrNull { it.surahNameAr == bookmarkedSurah && it.ayahNumber == bookmarkedAyah }?.ayahNumber
            ?: (currentPageVerses.firstOrNull()?.ayahNumber ?: 1)
    )
    val settledRef by rememberUpdatedState(hasSettledInitialPage)

    DisposableEffect(activeTrackId) {
        onDispose {
            if (settledRef) {
                persistAutoStopPoint(latestSurahRef, latestAyahRef, latestPageRef)
            }
        }
    }

    val palette = remember(isNightMushafMode) { buildMushafColorPalette(isNightMushafMode) }
    val pageBgColor = palette.pageBg
    val pageCardColor = palette.pageCard
    val textColor = palette.quranInk
    val secondaryTextColor = palette.secondaryInk

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBgColor)
            .then(
                if (isFullScreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
                else Modifier
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Control Bar (Collapsible in Full Screen Mode)
            AnimatedVisibility(
                visible = !isFullScreen,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150))
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .border(1.dp, palette.borderAccent, RoundedCornerShape(14.dp)),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.chromeSurface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        // Row 1: Page Navigation, Track Badge & Save Stop Point Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        if (currentPage > 1) {
                                            coroutineScope.launch {
                                                pagerState.animateScrollToPage(currentPage - 2)
                                            }
                                        }
                                    },
                                    enabled = currentPage > 1,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.NavigateNext,
                                        contentDescription = "الصفحة السابقة",
                                        tint = if (currentPage > 1) palette.iconTint else palette.iconTint.copy(alpha = 0.35f)
                                    )
                                }

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showSurahIndexDialog = true }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "سورة ${currentSurahInfo.nameArabic}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.accent,
                                        fontSize = 15.sp
                                    )
                                    Text(
                                        text = "صفحة $currentPage من 604 • الجزء $currentJuz (حفظ تلقائي ✓)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.waqfMark,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        if (currentPage < 604) {
                                            coroutineScope.launch {
                                                pagerState.animateScrollToPage(currentPage)
                                            }
                                        }
                                    },
                                    enabled = currentPage < 604,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.NavigateBefore,
                                        contentDescription = "الصفحة التالية",
                                        tint = if (currentPage < 604) palette.iconTint else palette.iconTint.copy(alpha = 0.35f)
                                    )
                                }
                            }

                            // Save Stop Bookmark Button (also logs reflection)
                            Button(
                                onClick = {
                                    val targetVerse = floatingPopoverVerse
                                        ?: selectedVerseForSheet
                                        ?: currentPageVerses.lastOrNull()
                                    val sName = targetVerse?.surahNameAr ?: currentSurahInfo.nameArabic
                                    val aNum = targetVerse?.ayahNumber ?: 1
                                    persistAutoStopPoint(sName, aNum, currentPage)
                                    onSaveStopBookmark(sName, aNum, currentPage)
                                    Toast.makeText(
                                        context,
                                        "تم حفظ علامة الوقف: سورة $sName آية $aNum (صفحة $currentPage)",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldGreen,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 38.dp)
                                    .testTag("save_bookmark_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "حفظ الوقف",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Row 2: Quick Action Toolbar (Index, Search, Audio Reciter Settings, Display Mode, Font, Theme)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                // Surah Index Button
                                OutlinedButton(
                                    onClick = { showSurahIndexDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, palette.borderAccent),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.List,
                                        contentDescription = "فهرس السور",
                                        tint = palette.iconTint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "الفهرس",
                                        fontSize = 11.5.sp,
                                        color = palette.accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Search Ayahs Offline Button
                                OutlinedButton(
                                    onClick = { showSearchDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = palette.accent.copy(alpha = 0.12f)
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("open_quran_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "بحث في المصحف",
                                        tint = palette.iconTint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "بحث",
                                        fontSize = 11.5.sp,
                                        color = palette.accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Audio & Reciter + Offline Download Settings Button (mp3quran.net)
                                OutlinedButton(
                                    onClick = {
                                        AppDiagnosticLogger.logClick("المصحف", "زر القارئ والتحميل أوفلاين", "صفحة $currentPage")
                                        showAudioSettingsDialog = true
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, palette.waqfMark.copy(alpha = 0.7f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = palette.waqfMark.copy(alpha = 0.12f)
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("open_quran_audio_settings_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Headphones,
                                        contentDescription = "إعدادات القارئ والتحميل أوفلاين",
                                        tint = palette.iconTint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "القارئ / تحميل",
                                        fontSize = 11.5.sp,
                                        color = palette.accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Toggle Page Mode vs Ayah-by-Ayah Mode
                                IconButton(
                                    onClick = {
                                        isAyahByAyahMode = !isAyahByAyahMode
                                        AppDiagnosticLogger.logClick(
                                            "المصحف",
                                            "تبديل طريقة العرض",
                                            if (isAyahByAyahMode) "وضع آية بآية" else "وضع صفحة المصحف"
                                        )
                                        quranPrefs.edit().putBoolean("ayah_by_ayah_mode", isAyahByAyahMode).apply()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isAyahByAyahMode) Icons.Default.MenuBook else Icons.Default.ViewAgenda,
                                        contentDescription = "تبديل طريقة العرض",
                                        tint = palette.iconTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                // Font Size Slider Toggle Button (44dp icon-only button)
                                IconButton(
                                    onClick = {
                                        showFontSizeSlider = !showFontSizeSlider
                                        if (showFontSizeSlider) {
                                            AppDiagnosticLogger.logFont("فتح شريط حجم الخط", "الإزاحة الحالية: $fontSliderOffsetSp sp")
                                        } else {
                                            AppDiagnosticLogger.logFont("إخفاء شريط حجم الخط", "الإزاحة المحفوظة: $fontSliderOffsetSp sp")
                                        }
                                    },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("mushaf_font_size_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FormatSize,
                                        contentDescription = "حجم الخط",
                                        tint = if (showFontSizeSlider || fontSliderOffsetSp != 0f) palette.activeTint else palette.iconTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                // Night / Parchment Mode Toggle
                                IconButton(
                                    onClick = {
                                        isNightMushafMode = !isNightMushafMode
                                        AppDiagnosticLogger.logClick("المصحف", "تبديل الوضع الليلي", "ليلي=$isNightMushafMode")
                                        quranPrefs.edit().putBoolean("night_mushaf_mode", isNightMushafMode).apply()
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isNightMushafMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = "الوضع الليلي للمصحف",
                                        tint = palette.iconTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Row 3: Concise Dedicated Full-Screen Mushaf Button
                        Button(
                            onClick = {
                                AppDiagnosticLogger.logClick("المصحف", "تفعيل وضع ملء الشاشة", "صفحة $currentPage")
                                onToggleFullScreen(true)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isNightMushafMode) Color(0xFF1A2B38) else RoyalNavyDark,
                                contentColor = palette.accent
                            ),
                            border = BorderStroke(1.dp, palette.borderAccent),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 32.dp)
                                .testTag("toggle_fullscreen_mushaf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "ملء الشاشة",
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "وضع ملء الشاشة",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent
                            )
                        }
                    }
                }
            }

            // Active Online/Offline Audio Player Control Bar (shown only when streaming or loading or error)
            AnimatedVisibility(
                visible = audioPlaybackState.isPlaying || audioPlaybackState.isLoading || audioPlaybackState.errorMessage != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    color = palette.chromeSurface,
                    border = BorderStroke(1.dp, palette.waqfMark),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val modeTag = if (audioPlaybackState.isPlayingOfflineFile) "أوفلاين ✓" else "أونلاين"
                                Text(
                                    text = if (audioPlaybackState.isFullSurahMode)
                                        "تلاوة السورة كاملة ($modeTag): سورة ${audioPlaybackState.currentSurahNameAr}"
                                    else
                                        "سورة ${audioPlaybackState.currentSurahNameAr} • الآية ${toArabicIndicDigits(audioPlaybackState.currentAyahNumber)} ($modeTag)",
                                    color = palette.accent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val repeatInfo = if (audioPlaybackState.targetRepeatCount == -1) {
                                    "تكرار مستمر (${audioPlaybackState.currentRepeatIteration})"
                                } else {
                                    "تكرار ${audioPlaybackState.currentRepeatIteration}/${audioPlaybackState.targetRepeatCount}"
                                }
                                Text(
                                    text = "القارئ: ${audioPlaybackState.selectedReciter.nameAr} • $repeatInfo",
                                    color = palette.waqfMark,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { QuranAudioPlayerManager.playPreviousAyah(context) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.SkipNext, contentDescription = "الآية السابقة", tint = palette.iconTint)
                                }

                                IconButton(
                                    onClick = { QuranAudioPlayerManager.togglePlayPause() },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    if (audioPlaybackState.isLoading) {
                                        CircularProgressIndicator(
                                            color = palette.accent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (audioPlaybackState.isPlaying) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled,
                                            contentDescription = "تشغيل / إيقاف مؤقت",
                                            tint = palette.activeTint,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { QuranAudioPlayerManager.playNextAyah(context) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = "الآية التالية", tint = palette.iconTint)
                                }

                                IconButton(
                                    onClick = { showAudioSettingsDialog = true },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.Settings, contentDescription = "إعدادات الصوت", tint = palette.iconTint, modifier = Modifier.size(17.dp))
                                }

                                IconButton(
                                    onClick = { QuranAudioPlayerManager.stopPlayback() },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.StopCircle, contentDescription = "إيقاف المشغل", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
                                }
                            }
                        }

                        if (!audioPlaybackState.errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = audioPlaybackState.errorMessage!!,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Main Offline Mushaf Viewport (604 Pages Horizontal Pager)
            if (!isDatabaseReady) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = GoldAccent)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "جاري تجهيز المصحف الشريف والتفسير الميسر (أوفلاين بالكامل)...",
                            color = GoldAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    key = { it },
                    beyondViewportPageCount = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("offline_mushaf_pager")
                ) { pageIndex ->
                    val pageNum = pageIndex + 1
                    val versesOnThisPage = remember(pageNum, isDatabaseReady) {
                        OfflineQuranDatabase.getVersesForPage(context, pageNum)
                    }

                    val activePlayingVerse = if (
                        audioPlaybackState.isPlaying &&
                        !audioPlaybackState.isFullSurahMode &&
                        audioPlaybackState.currentPage == pageNum
                    ) {
                        versesOnThisPage.find {
                            it.surahNumber == audioPlaybackState.currentSurahNumber &&
                                    it.ayahNumber == audioPlaybackState.currentAyahNumber
                        }
                    } else null

                    val pageSelectedVerse = (floatingPopoverVerse ?: activePlayingVerse ?: selectedVerseForSheet)
                        ?.takeIf { it.page == pageNum }

                    val pageFocusedKey = remember(focusedReadingVerseKey, versesOnThisPage) {
                        focusedReadingVerseKey?.takeIf { key ->
                            versesOnThisPage.any { "${it.surahNumber}:${it.ayahNumber}" == key }
                        }
                    }

                    val pageActiveWordKey = if (activeWordPronunciation?.wordKey != null) {
                        val candidateKey = activeWordPronunciation!!.wordKey
                        if (versesOnThisPage.any { candidateKey.startsWith("${it.surahNumber}:${it.ayahNumber}:") }) {
                            candidateKey
                        } else null
                    } else null

                    val pageBookmarkedAyah = remember(bookmarkedSurah, bookmarkedAyah, versesOnThisPage) {
                        if (versesOnThisPage.any { it.surahNameAr == bookmarkedSurah && it.ayahNumber == bookmarkedAyah }) {
                            bookmarkedAyah
                        } else -1
                    }

                    val activeWordHighlightColor = palette.activeWordBg

                    MushafPageContent(
                        pageNumber = pageNum,
                        verses = versesOnThisPage,
                        isAyahByAyahMode = isAyahByAyahMode,
                        fontScaleSp = fontScaleSp,
                        fontSliderOffsetSp = fontSliderOffsetSp,
                        showFontSizeSlider = showFontSizeSlider,
                        onViewportMeasured = { wPx, hPx ->
                            if (wPx > 0 && hPx > 0 && !pagerState.isScrollInProgress &&
                                (wPx != mushafViewportWidthPx || hPx != mushafViewportHeightPx)
                            ) {
                                mushafViewportWidthPx = wPx
                                mushafViewportHeightPx = hPx
                            }
                        },
                        onToggleFontSizeSlider = {
                            showFontSizeSlider = !showFontSizeSlider
                            if (showFontSizeSlider) {
                                AppDiagnosticLogger.logFont("إظهار شريط حجم الخط", "الإزاحة الحالية: $fontSliderOffsetSp sp")
                            } else {
                                AppDiagnosticLogger.logFont("إخفاء شريط حجم الخط", "الإزاحة المحفوظة: $fontSliderOffsetSp sp")
                            }
                        },
                        onFontSliderOffsetChange = { newOffset ->
                            val quantized = ((newOffset * 2f).toInt() / 2f).coerceIn(-6f, 14f)
                            fontSliderOffsetSp = quantized
                            fontScaleSp = (26f + quantized).coerceIn(14f, 44f)
                            val savedScale = fontScaleSp
                            coroutineScope.launch(Dispatchers.IO) {
                                quranPrefs.edit()
                                    .putFloat("mushaf_font_slider_offset_sp_v3", quantized)
                                    .putFloat("mushaf_font_size_sp_v2", savedScale)
                                    .apply()
                            }
                            AppDiagnosticLogger.logFont("تعديل حجم خط المصحف", "الإزاحة: $quantized sp • الحجم الأساسي: $fontScaleSp sp")
                        },
                        fontZoomStep = fontZoomStep,
                        pageCardColor = pageCardColor,
                        textColor = textColor,
                        secondaryTextColor = secondaryTextColor,
                        isNightMode = isNightMushafMode,
                        isFullScreen = isFullScreen,
                        onExitFullScreen = {
                            AppDiagnosticLogger.logClick("المصحف", "خروج من ملء الشاشة", "صفحة $pageNum")
                            onToggleFullScreen(false)
                        },
                        onToggleFullScreen = {
                            AppDiagnosticLogger.logClick("المصحف", "تبديل ملء الشاشة", "الحالة الجديدة: ${!isFullScreen}")
                            onToggleFullScreen(!isFullScreen)
                        },
                        onOpenSearch = {
                            AppDiagnosticLogger.logClick("المصحف", "فتح البحث", "صفحة $pageNum")
                            showSearchDialog = true
                        },
                        onPreviousPage = {
                            if (pageNum > 1) {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(pageNum - 2)
                                }
                            }
                        },
                        onNextPage = {
                            if (pageNum < 604) {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(pageNum)
                                }
                            }
                        },
                        bookmarkedSurah = if (pageBookmarkedAyah > 0) bookmarkedSurah else "",
                        bookmarkedAyah = pageBookmarkedAyah,
                        memorizedAyahKeys = memorizedAyahKeys,
                        focusedReadingVerseKey = pageFocusedKey,
                        activeWordKey = pageActiveWordKey,
                        activeWordHighlightColor = activeWordHighlightColor,
                        selectedVerse = pageSelectedVerse,
                        onVerseClicked = { clickedVerse ->
                            QuranAudioPlayerManager.stopWordPronunciation()
                            val clickedKey = "${clickedVerse.surahNumber}:${clickedVerse.ayahNumber}"
                            val nowMs = System.currentTimeMillis()
                            focusedReadingVerseKey = clickedKey
                            coroutineScope.launch(Dispatchers.IO) {
                                quranPrefs.edit()
                                    .putString("focused_verse_key_$activeTrackId", clickedKey)
                                    .apply()
                            }
                            persistAutoStopPoint(clickedVerse.surahNameAr, clickedVerse.ayahNumber, clickedVerse.page)

                            if (lastTappedVerseKey == clickedKey && (nowMs - lastTapTimestampMs) <= 550L) {
                                // Double tap (ضغطتان متتاليتان): Open the floating Ayah action menu
                                AppDiagnosticLogger.logMushaf("ضغطتان على آية (فتح القائمة)", "سورة ${clickedVerse.surahNameAr} آية ${clickedVerse.ayahNumber}")
                                floatingPopoverVerse = clickedVerse
                                lastTapTimestampMs = 0L
                            } else {
                                // Single tap (ضغطة واحدة): Highlight Ayah with reading focus only
                                AppDiagnosticLogger.logMushaf("تحديد آية للقراءة", "سورة ${clickedVerse.surahNameAr} آية ${clickedVerse.ayahNumber}")
                                lastTappedVerseKey = clickedKey
                                lastTapTimestampMs = nowMs
                            }
                        },
                        onVerseDoubleTapped = { doubleTappedVerse ->
                            QuranAudioPlayerManager.stopWordPronunciation()
                            val clickedKey = "${doubleTappedVerse.surahNumber}:${doubleTappedVerse.ayahNumber}"
                            focusedReadingVerseKey = clickedKey
                            coroutineScope.launch(Dispatchers.IO) {
                                quranPrefs.edit()
                                    .putString("focused_verse_key_$activeTrackId", clickedKey)
                                    .apply()
                            }
                            persistAutoStopPoint(doubleTappedVerse.surahNameAr, doubleTappedVerse.ayahNumber, doubleTappedVerse.page)
                            AppDiagnosticLogger.logMushaf("ضغط مزدوج على آية", "سورة ${doubleTappedVerse.surahNameAr} آية ${doubleTappedVerse.ayahNumber}")
                            floatingPopoverVerse = doubleTappedVerse
                        },
                        onWordLongPressed = { surahNum, ayahNum, wordIdx1Based, totalWordsInAyah, wordText ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            AppDiagnosticLogger.logMushaf("ضغطة مطولة على كلمة لنطقها", "الكلمة: $wordText ($surahNum:$ayahNum)")
                            QuranAudioPlayerManager.playSingleWordTwice(
                                context = context,
                                surahNumber = surahNum,
                                ayahNumber = ayahNum,
                                wordIndex1Based = wordIdx1Based,
                                wordText = wordText,
                                totalWordsInAyah = totalWordsInAyah
                            )
                        }
                    )
                }
            }
        }
    }

    // TRUE FLOATING POPUP CARD WHEN USER DOUBLE-TAPS ANY AYAH
    floatingPopoverVerse?.let { tappedVerse ->
        val isThisVersePlaying = audioPlaybackState.isPlaying &&
                audioPlaybackState.currentSurahNumber == tappedVerse.surahNumber &&
                audioPlaybackState.currentAyahNumber == tappedVerse.ayahNumber &&
                !audioPlaybackState.isFullSurahMode
        val isThisVerseLoading = audioPlaybackState.isLoading &&
                audioPlaybackState.currentSurahNumber == tappedVerse.surahNumber &&
                audioPlaybackState.currentAyahNumber == tappedVerse.ayahNumber
        val isMemorized = memorizedAyahKeys.contains("${tappedVerse.surahNumber}:${tappedVerse.ayahNumber}")
        val isStopBookmark = (bookmarkedSurah == tappedVerse.surahNameAr && bookmarkedAyah == tappedVerse.ayahNumber)

        Dialog(
            onDismissRequest = { floatingPopoverVerse = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .border(2.dp, GoldAccent, RoundedCornerShape(22.dp))
                    .testTag("floating_ayah_popover_box"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFDF8EC)),
                elevation = CardDefaults.cardElevation(defaultElevation = 14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. Header Row: Surah + Ayah Number + Page Number + Close Button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = GoldAccent
                            ) {
                                Text(
                                    text = "سورة ${tappedVerse.surahNameAr} • الآية ${toArabicIndicDigits(tappedVerse.ayahNumber)}",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = EmeraldGreen.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, EmeraldGreen)
                            ) {
                                Text(
                                    text = "صفحة ${toArabicIndicDigits(tappedVerse.page)}",
                                    color = EmeraldGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = { floatingPopoverVerse = null },
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(RoyalNavyDark)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "إغلاق المربع العائم",
                                tint = GoldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // 2. Vocalized Ayah Text Preview Box
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFF3E9D2),
                        border = BorderStroke(1.dp, GoldBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                appendShamarlyColoredQuranText(
                                    rawText = tappedVerse.textAr,
                                    baseTextColor = Color(0xFF1A110B),
                                    divineNameColor = Color(0xFFC41E3A),
                                    waqfColor = Color(0xFF047857),
                                    bgHighlight = Color.Transparent,
                                    fontSizeSp = 21f,
                                    rubInHizb = tappedVerse.rubInHizb,
                                    endsJuz = false,
                                    juzNumber = tappedVerse.juz
                                )
                            },
                            inlineContent = mushafInlineContent(
                                fontSizeSp = 21f,
                                isNightMode = false,
                                rubInHizb = tappedVerse.rubInHizb,
                                juzNumber = tappedVerse.juz
                            ),
                            fontFamily = MushafQuranFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 21.sp,
                            lineHeight = 35.sp,
                            color = Color(0xFF1A110B),
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }

                    // 3. Row 1: Audio Playback (تشغيل صوتي) + Reciter/Repeat Settings
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (isThisVersePlaying) {
                                    QuranAudioPlayerManager.togglePlayPause()
                                } else {
                                    QuranAudioPlayerManager.playAyahOnline(
                                        context = context,
                                        surahNumber = tappedVerse.surahNumber,
                                        surahNameAr = tappedVerse.surahNameAr,
                                        ayahNumber = tappedVerse.ayahNumber,
                                        page = tappedVerse.page
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldGreen,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1.3f)
                                .height(44.dp)
                                .testTag("popover_play_ayah_button")
                        ) {
                            if (isThisVerseLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = if (isThisVersePlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "تشغيل الآية صوتياً",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isThisVersePlaying) "إيقاف مؤقت" else "تشغيل صوتي للآية",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        OutlinedButton(
                            onClick = { showAudioSettingsDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, GoldAccent),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("popover_audio_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Headphones,
                                contentDescription = "القارئ والتكرار",
                                tint = GoldAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "القارئ / تكرار",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // 4. Row 2: Khatmah Reading Position (توقف الختمة) & Hifz Memorization (حفظ للمراجعة)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    persistAutoStopPoint(tappedVerse.surahNameAr, tappedVerse.ayahNumber, tappedVerse.page)
                                    onSaveStopBookmark(tappedVerse.surahNameAr, tappedVerse.ayahNumber, tappedVerse.page)
                                    Toast.makeText(
                                        context,
                                        "تم تثبيت توقف الختمة عند سورة ${tappedVerse.surahNameAr} آية ${tappedVerse.ayahNumber}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    floatingPopoverVerse = null
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isStopBookmark) GoldAccent else RoyalNavyDark,
                                    contentColor = if (isStopBookmark) Color.White else GoldAccent
                                ),
                                border = BorderStroke(1.dp, GoldAccent),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                            ) {
                                Icon(
                                    imageVector = if (isStopBookmark) Icons.Default.BookmarkAdded else Icons.Default.Bookmark,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (isStopBookmark) "توقف الختمة ✓" else "تحديد للختمة",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Button(
                                onClick = {
                                    val added = toggleMemorizedAyah(tappedVerse.surahNumber, tappedVerse.ayahNumber)
                                    Toast.makeText(
                                        context,
                                        if (added) "تم تمييز الآية كمحفوظة للمراجعة ✓" else "تمت إزالة علامة الحفظ عن الآية",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    floatingPopoverVerse = null
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isMemorized) EmeraldGreen else RoyalNavyDark,
                                    contentColor = if (isMemorized) Color.White else EmeraldGreen
                                ),
                                border = BorderStroke(1.dp, if (isMemorized) EmeraldGreen else GoldBorder),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                            ) {
                                Icon(
                                    imageVector = if (isMemorized) Icons.Default.CheckCircle else Icons.Default.BookmarkBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (isMemorized) "آية محفوظة ✓" else "حفظ للمراجعة",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Text(
                            text = "التصفح للخلف لا ينقص تقدم الختمة • حفظ للمراجعة: تتبع الآيات المحفوظة",
                            fontSize = 10.sp,
                            color = Color(0xFF5F4B32),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (!isFixedSurahWerd) {
                            OutlinedButton(
                                onClick = {
                                    val s = tappedVerse.surahNameAr
                                    val a = tappedVerse.ayahNumber
                                    val p = tappedVerse.page
                                    floatingPopoverVerse = null
                                    if (isKhatmahCompleted || p < khatmahProgressPage) {
                                        pendingManualKhatmahTarget = Triple(s, a, p)
                                    } else {
                                        persistAutoStopPoint(s, a, p)
                                        onSetKhatmahMarker(s, a, p)
                                        Toast.makeText(
                                            context,
                                            "تم تعيين موضع الختمة عند سورة $s آية $a (ص $p)",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, GoldAccent),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = null,
                                    tint = GoldAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "تعيين موضع الختمة هنا",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF7A5900),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // 5. Row 3: Copy Ayah & Share Ayah as Full Text (نسخ الآية + مشاركة الآية مع اسم السورة ورقم الآية)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val formattedAyah = "﴿ ${tappedVerse.textAr} ﴾\n[سورة ${tappedVerse.surahNameAr} - الآية ${toArabicIndicDigits(tappedVerse.ayahNumber)}]"
                                clipboard.setPrimaryClip(ClipData.newPlainText("آية كريمة", formattedAyah))
                                Toast.makeText(
                                    context,
                                    "تم نسخ الآية الكريمة (سورة ${tappedVerse.surahNameAr} - آية ${tappedVerse.ayahNumber})",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.2.dp, GoldAccent),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("popover_copy_ayah_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "نسخ الآية",
                                tint = GoldAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "نسخ الآية",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val shareBody = buildString {
                                    append("﴿ ${tappedVerse.textAr} ﴾\n\n")
                                    append("📖 سورة ${tappedVerse.surahNameAr} - الآية ${toArabicIndicDigits(tappedVerse.ayahNumber)} (صفحة ${toArabicIndicDigits(tappedVerse.page)})\n")
                                    append("— تطبيق محرابي")
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareBody)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "مشاركة الآية الكريمة"))
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.2.dp, EmeraldGreen),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = EmeraldGreen.copy(alpha = 0.12f),
                                contentColor = EmeraldGreen
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("popover_share_ayah_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "مشاركة الآية",
                                tint = EmeraldGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "مشاركة الآية",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // 6. Row 4: Offline Tafsir Al-Muyassar Button (+ Exit Fullscreen if in Fullscreen)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                val v = tappedVerse
                                floatingPopoverVerse = null
                                selectedVerseForSheet = v
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldAccent,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .testTag("popover_tafsir_muyassar_button")
                        ) {
                            Text(
                                text = "🔎 عرض التفسير الميسر للآية",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        if (isFullScreen) {
                            OutlinedIconButton(
                                onClick = {
                                    floatingPopoverVerse = null
                                    onToggleFullScreen(false)
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, GoldAccent),
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("exit_fullscreen_mushaf_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FullscreenExit,
                                    contentDescription = "خروج من ملء الشاشة",
                                    tint = GoldAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Audio & Reciter Settings Dialog (mp3quran.net Reciter Selection & Ayah Repeat Settings)
    if (showAudioSettingsDialog) {
        QuranAudioSettingsDialog(
            currentSurahNumber = floatingPopoverVerse?.surahNumber ?: currentSurahInfo.number,
            currentSurahNameAr = floatingPopoverVerse?.surahNameAr ?: currentSurahInfo.nameArabic,
            currentPage = currentPage,
            onDismiss = { showAudioSettingsDialog = false }
        )
    }

    // Interactive Offline Tafsir Al-Muyassar Bottom Sheet (when user clicks 🔎 التفسير الميسر)
    selectedVerseForSheet?.let { verse ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val isStopBookmark = (bookmarkedSurah == verse.surahNameAr && bookmarkedAyah == verse.ayahNumber)
        val isMemorized = memorizedAyahKeys.contains("${verse.surahNumber}:${verse.ayahNumber}")
        val asbabNuzul = remember(verse.surahNameAr) {
            OfflineQuranDatabase.getSurahAsbabAlNuzul(context, verse.surahNameAr)
        }

        ModalBottomSheet(
            onDismissRequest = { selectedVerseForSheet = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                // Header Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = RoyalNavyDark,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, GoldAccent)
                        ) {
                            Text(
                                text = "سورة ${verse.surahNameAr} • آية ${toArabicIndicDigits(verse.ayahNumber)}",
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "صفحة ${verse.page} • الجزء ${verse.juz}",
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(onClick = { selectedVerseForSheet = null }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق",
                            tint = GoldAccent
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Selected Ayah Uthmani Box
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, GoldBorder, RoundedCornerShape(14.dp)),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFF3E9D2)
                    )
                ) {
                    Text(
                        text = buildAnnotatedString {
                            appendShamarlyColoredQuranText(
                                rawText = verse.textAr,
                                baseTextColor = Color(0xFF1A110B),
                                divineNameColor = Color(0xFFC41E3A),
                                waqfColor = Color(0xFF047857),
                                bgHighlight = Color.Transparent,
                                fontSizeSp = 24f,
                                rubInHizb = verse.rubInHizb,
                                endsJuz = false,
                                juzNumber = verse.juz
                            )
                        },
                        inlineContent = mushafInlineContent(
                            fontSizeSp = 24f,
                            isNightMode = false,
                            rubInHizb = verse.rubInHizb,
                            juzNumber = verse.juz
                        ),
                        fontFamily = MushafQuranFontFamily,
                        fontSize = 24.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Normal,
                        color = Color(0xFF1A110B),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Play Audio Button inside Tafsir Sheet too
                Button(
                    onClick = {
                        QuranAudioPlayerManager.playAyahOnline(
                            context = context,
                            surahNumber = verse.surahNumber,
                            surahNameAr = verse.surahNameAr,
                            ayahNumber = verse.ayahNumber,
                            page = verse.page
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoyalNavyDark,
                        contentColor = GoldAccent
                    ),
                    border = BorderStroke(1.dp, GoldAccent)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "▶️ استماع لتلاوة الآية بصوت ${audioPlaybackState.selectedReciter.nameAr}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Primary Action Buttons for this Ayah:
                // 1) Set as Stop Bookmark (علامة قراءة / وقف الورد)
                // 2) Mark as Memorized/Saved (علامة حفظ ومراجعة)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            persistAutoStopPoint(verse.surahNameAr, verse.ayahNumber, verse.page)
                            onSaveStopBookmark(verse.surahNameAr, verse.ayahNumber, verse.page)
                            Toast.makeText(
                                context,
                                "تم تسجيل علامة الوقف عند سورة ${verse.surahNameAr} آية ${verse.ayahNumber}",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 46.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isStopBookmark) GoldAccent else EmeraldGreen,
                            contentColor = if (isStopBookmark) RoyalNavyDark else Color.White
                        )
                    ) {
                        Icon(
                            imageVector = if (isStopBookmark) Icons.Default.BookmarkAdded else Icons.Default.Bookmark,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isStopBookmark) "توقف الختمة الحالي ✓" else "تحديد توقف الختمة",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val nowMemorized = toggleMemorizedAyah(verse.surahNumber, verse.ayahNumber)
                            val msg = if (nowMemorized) {
                                "تمت إضافة الآية ${verse.ayahNumber} من سورة ${verse.surahNameAr} إلى محفوظاتك"
                            } else {
                                "تم إزالة علامة الحفظ عن الآية"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 46.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, if (isMemorized) EmeraldGreen else GoldAccent),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isMemorized) EmeraldGreen.copy(alpha = 0.15f) else Color.Transparent,
                            contentColor = if (isMemorized) EmeraldGreen else GoldAccent
                        )
                    ) {
                        Icon(
                            imageVector = if (isMemorized) Icons.Default.CheckCircle else Icons.Default.BookmarkBorder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isMemorized) "آية محفوظة ✓" else "حفظ للمراجعة",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Authentic Offline Tafsir Al-Muyassar Section
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, GoldBorder, RoundedCornerShape(14.dp)),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "🔎 التفسير الميسر للآية الكريمة (أوفلاين):",
                                style = MaterialTheme.typography.titleMedium,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = verse.tafsirMuyassar.ifBlank {
                                OfflineQuranDatabase.getSurahTafsirOverview(context, verse.surahNameAr)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            lineHeight = 28.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        if (verse.textEn.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = GoldBorder.copy(alpha = 0.3f))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "الترجمة الإنجليزية للمعاني:",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldGreen,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = verse.textEn,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = GoldBorder.copy(alpha = 0.3f))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "مقاصد السورة وأسباب النزول:",
                            style = MaterialTheme.typography.labelMedium,
                            color = GoldAccent,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = asbabNuzul,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Copy & Share Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val copyString = "﴿ ${verse.textAr} ﴾ [سورة ${verse.surahNameAr}: ${verse.ayahNumber}]\n\nالتفسير الميسر:\n${verse.tafsirMuyassar}"
                            clipboard.setPrimaryClip(ClipData.newPlainText("آية وتفسير", copyString))
                            Toast.makeText(context, "تم نسخ الآية الكريمة مع التفسير", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, GoldBorder)
                    ) {
                        Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("نسخ الآية والتفسير", color = GoldAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            val shareText = "﴿ ${verse.textAr} ﴾\n[سورة ${verse.surahNameAr} - الآية ${verse.ayahNumber} - صفحة ${verse.page}]\n\nالتفسير الميسر:\n${verse.tafsirMuyassar}\n\n— تطبيق محرابي"
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(intent, "مشاركة الآية والتفسير"))
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, GoldBorder)
                    ) {
                        Icon(imageVector = Icons.Default.Share, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مشاركة التدبر", color = GoldAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Surah & 30-Juz Index + Direct Page Jump Dialog
    if (showSurahIndexDialog) {
        MushafIndexDialog(
            currentPage = currentPage,
            currentSurahName = currentSurahInfo.nameArabic,
            isFixedSurahWerd = isFixedSurahWerd,
            khatmahProgressPage = khatmahProgressPage,
            isKhatmahCompleted = isKhatmahCompleted,
            onJumpToPage = { targetPage ->
                val clamped = targetPage.coerceIn(1, 604)
                coroutineScope.launch {
                    pagerState.scrollToPage(clamped - 1)
                }
            },
            onSetKhatmahMarkerHere = {
                val targetVerse = currentPageVerses.firstOrNull()
                val s = targetVerse?.surahNameAr ?: currentSurahInfo.nameArabic
                val a = targetVerse?.ayahNumber ?: 1
                if (isKhatmahCompleted || currentPage < khatmahProgressPage) {
                    pendingManualKhatmahTarget = Triple(s, a, currentPage)
                } else {
                    persistAutoStopPoint(s, a, currentPage)
                    onSetKhatmahMarker(s, a, currentPage)
                    Toast.makeText(
                        context,
                        "تم تعيين موضع الختمة عند سورة $s (صفحة $currentPage)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = { showSurahIndexDialog = false }
        )
    }

    pendingManualKhatmahTarget?.let { (targetSurah, targetAyah, targetPage) ->
        AlertDialog(
            onDismissRequest = { pendingManualKhatmahTarget = null },
            title = {
                Text(
                    text = "تعيين موضع الختمة يدوياً",
                    fontWeight = FontWeight.Bold,
                    color = GoldAccent
                )
            },
            text = {
                Text(
                    text = if (isKhatmahCompleted) {
                        "ختمتك الحالية مكتملة 100%. هل تريد نقل موضع الختمة يدوياً إلى سورة $targetSurah (آية $targetAyah • صفحة $targetPage)؟"
                    } else {
                        "موضع الختمة الحالي هو صفحة $khatmahProgressPage. هل تريد نقله يدوياً إلى سورة $targetSurah (آية $targetAyah • صفحة $targetPage)؟"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingManualKhatmahTarget = null
                        persistAutoStopPoint(targetSurah, targetAyah, targetPage)
                        onSetKhatmahMarker(targetSurah, targetAyah, targetPage)
                        Toast.makeText(
                            context,
                            "تم تعيين موضع الختمة عند سورة $targetSurah آية $targetAyah (ص $targetPage)",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
                ) {
                    Text("نعم، تعيين هنا", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingManualKhatmahTarget = null }) {
                    Text("إلغاء", color = GoldAccent)
                }
            }
        )
    }

    // Offline Full-Quran Instant Word & Ayah Search Dialog
    if (showSearchDialog) {
        var searchQuery by remember { mutableStateOf("") }
        var exactWholeWordOnly by remember { mutableStateOf(false) }

        val searchResult: QuranSearchResult = remember(searchQuery, exactWholeWordOnly, isDatabaseReady) {
            if (isDatabaseReady && searchQuery.trim().length >= 2) {
                OfflineQuranDatabase.searchVersesInstant(
                    context = context,
                    query = searchQuery,
                    exactWholeWordOnly = exactWholeWordOnly,
                    limit = 800
                )
            } else {
                QuranSearchResult(
                    query = searchQuery.trim(),
                    totalMatchingVerses = 0,
                    totalWordOccurrences = 0,
                    matches = emptyList()
                )
            }
        }

        val quickExamples = remember {
            listOf("الصلاة", "الرحمن", "الجنة", "يمشي", "الصراط المستقيم", "الحمد لله", "شهر رمضان")
        }

        Dialog(
            onDismissRequest = { showSearchDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .fillMaxHeight(0.88f)
                    .border(1.4.dp, GoldAccent, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = "البحث الفوري في المصحف الشريف",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = GoldAccent,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "ابحث عن أي كلمة أو آية ليظهر كل موضع لها فوراً",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        IconButton(
                            onClick = { showSearchDialog = false },
                            modifier = Modifier.testTag("close_quran_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "إغلاق البحث",
                                tint = GoldAccent
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Instant Search Input Field
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("اكتب كلمة أو جزءاً من آية...") },
                        placeholder = { Text("مثال: الصلاة، يمشي، الرحمن، الصراط المستقيم") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = EmeraldGreen
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "مسح البحث",
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quran_search_input")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Search Match Mode Toggle Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = !exactWholeWordOnly,
                            onClick = { exactWholeWordOnly = false },
                            label = {
                                Text(
                                    text = "جميع المطابقات",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.testTag("search_mode_all_chip")
                        )
                        FilterChip(
                            selected = exactWholeWordOnly,
                            onClick = { exactWholeWordOnly = true },
                            label = {
                                Text(
                                    text = "كلمة مطابقة تماماً",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.testTag("search_mode_exact_chip")
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (searchQuery.trim().length < 2) {
                        // Quick Suggestions when empty
                        Text(
                            text = "أمثلة سريعة للبحث الفوري:",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(quickExamples) { sample ->
                                AssistChip(
                                    onClick = { searchQuery = sample },
                                    label = {
                                        Text(
                                            text = sample,
                                            fontFamily = AmiriFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = EmeraldGreen.copy(alpha = 0.08f),
                            border = BorderStroke(0.8.dp, EmeraldGreen.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "بحث ذكي يدعم الرسم العثماني والإملائي",
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldGreen,
                                    fontSize = 13.5.sp
                                )
                                Text(
                                    text = "• اكتب الكلمة بإملاء لوحة المفاتيح العادي (مثل: الصلاة، الكتاب، السماوات، يمشي، في) وستظهر لك فوراً كل الآيات التي وردت فيها مع تظليل الكلمة داخل كل آية.\n• اضغط على أي نتيجة للانتقال المباشر إلى صفحتها وتحديد الآية في المصحف.",
                                    fontSize = 12.sp,
                                    lineHeight = 19.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                )
                            }
                        }
                    } else if (searchResult.totalMatchingVerses == 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = GoldAccent.copy(alpha = 0.55f),
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = "لم يتم العثور على آيات مطابقة لعبارة «${searchQuery.trim()}»",
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                if (exactWholeWordOnly) {
                                    TextButton(onClick = { exactWholeWordOnly = false }) {
                                        Text(
                                            text = "جرب البحث في «جميع المطابقات»",
                                            color = EmeraldGreen,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Live Match Statistics Summary Banner
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = EmeraldGreen.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, EmeraldGreen.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "الآيات المطابقة: ${toArabicIndicDigits(searchResult.totalMatchingVerses)} آية",
                                    color = EmeraldGreen,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "إجمالي التكرار: ${toArabicIndicDigits(searchResult.totalWordOccurrences)} مرة",
                                    color = GoldAccent,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        if (searchResult.totalMatchingVerses > searchResult.matches.size) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "يتم عرض أول ${toArabicIndicDigits(searchResult.matches.size)} آية مطابقة (يمكنك كتابة كلمة إضافية لتضييق النتائج)",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("quran_search_results_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = searchResult.matches,
                                key = { "${it.verse.surahNumber}:${it.verse.ayahNumber}" }
                            ) { matchItem ->
                                val v = matchItem.verse
                                val highlightedAyahText = remember(v.textAr, searchQuery, exactWholeWordOnly) {
                                    val matchedIndices = OfflineQuranDatabase.findMatchingWordIndicesInVerse(
                                        rawVerseText = v.textAr,
                                        query = searchQuery,
                                        exactWholeWordOnly = exactWholeWordOnly
                                    )
                                    val tokens = OfflineQuranDatabase.normalizeUthmaniTextForKfgqpcFont(v.textAr)
                                        .trim()
                                        .split(Regex("\\s+"))
                                        .filter { it.isNotEmpty() }
                                    buildAnnotatedString {
                                        tokens.forEachIndexed { idx, token ->
                                            if (idx > 0) append(" ")
                                            if (matchedIndices.contains(idx)) {
                                                withStyle(
                                                    SpanStyle(
                                                        color = Color(0xFF065F46),
                                                        background = Color(0xFFFDE68A)
                                                    )
                                                ) {
                                                    append(token)
                                                }
                                            } else {
                                                append(token)
                                            }
                                        }
                                        withStyle(
                                            SpanStyle(
                                                color = Color(0xFF9A6F0B)
                                            )
                                        ) {
                                            append("\u00A0\u06DD${toArabicIndicDigits(v.ayahNumber)}")
                                        }
                                    }
                                }

                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            val targetKey = "${v.surahNumber}:${v.ayahNumber}"
                                            focusedReadingVerseKey = targetKey
                                            quranPrefs.edit()
                                                .putString("focused_verse_key_$activeTrackId", targetKey)
                                                .apply()
                                            showSearchDialog = false
                                            coroutineScope.launch {
                                                pagerState.scrollToPage((v.page - 1).coerceIn(0, 603))
                                                floatingPopoverVerse = v
                                            }
                                        }
                                        .border(0.9.dp, GoldBorder, RoundedCornerShape(12.dp)),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isNightMushafMode) Color(0xFF132436) else Color(0xFFFFFFFF)
                                    )
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "سورة ${v.surahNameAr} • الآية ${toArabicIndicDigits(v.ayahNumber)}",
                                                color = if (isNightMushafMode) GoldAccent else Color(0xFF0F5257),
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 13.sp
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (matchItem.occurrenceCount > 1) {
                                                    Surface(
                                                        shape = RoundedCornerShape(50),
                                                        color = GoldAccent.copy(alpha = 0.2f)
                                                    ) {
                                                        Text(
                                                            text = "${toArabicIndicDigits(matchItem.occurrenceCount)}×",
                                                            color = GoldAccent,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            fontSize = 11.sp,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = EmeraldGreen.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = "صفحة ${toArabicIndicDigits(v.page)}",
                                                        color = EmeraldGreen,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.5.sp,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Text(
                                            text = "الجزء ${toArabicIndicDigits(v.juz)} • الحزب ${toArabicIndicDigits(v.hizb)} (${rubFractionShortLabel(v.rubInHizb)})",
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )

                                        Spacer(modifier = Modifier.height(6.dp))

                                        Text(
                                            text = highlightedAyahText,
                                            fontFamily = AmiriFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.5.sp,
                                            lineHeight = 31.sp,
                                            color = if (isNightMushafMode) Color(0xFFF5EFE0) else Color(0xFF111111),
                                            textAlign = TextAlign.Right,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuranAudioSettingsDialog(
    currentSurahNumber: Int,
    currentSurahNameAr: String,
    currentPage: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val playbackState by QuranAudioPlayerManager.playbackState.collectAsState()
    val downloadState by QuranAudioPlayerManager.downloadState.collectAsState()

    val currentJuzEstimate = remember(currentPage) {
        (((currentPage - 1) / 20) + 1).coerceIn(1, 30)
    }
    var selectedOfflineTab by remember { mutableStateOf(OfflineDownloadScope.SINGLE_SURAH) }
    var selectedSurahToDownload by remember(currentSurahNumber) {
        mutableIntStateOf(currentSurahNumber.coerceIn(1, 114))
    }
    var selectedJuzToDownload by remember(currentJuzEstimate) {
        mutableIntStateOf(currentJuzEstimate.coerceIn(1, 30))
    }

    LaunchedEffect(playbackState.selectedReciter.id) {
        QuranAudioPlayerManager.refreshOfflineStorageStats(context, playbackState.selectedReciter)
    }

    val repeatOptions = listOf(
        1 to "مرة واحدة (1x)",
        2 to "مرتان (2x)",
        3 to "3 مرات (3x)",
        5 to "5 مرات (5x)",
        7 to "7 مرات (7x)",
        -1 to "تكرار مستمر للحفظ (∞)"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "مشغل التلاوة والتحميل أوفلاين بأصوات القراء",
                    style = MaterialTheme.typography.titleMedium,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "استماع مباشر أو تحميل أوفلاين (سورة • جزء • المصحف كاملاً)",
                    style = MaterialTheme.typography.bodySmall,
                    color = EmeraldGreen,
                    fontSize = 11.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Full Surah Stream / Offline Play Button
                val isCurrentSurahOffline = remember(
                    playbackState.selectedReciter.id,
                    currentSurahNumber,
                    downloadState.downloadedSurahsCount,
                    downloadState.downloadedAyahsCount
                ) {
                    QuranAudioPlayerManager.isSurahDownloadedOffline(
                        context,
                        playbackState.selectedReciter.id,
                        currentSurahNumber
                    )
                }

                Button(
                    onClick = {
                        QuranAudioPlayerManager.playFullSurahFromMp3Quran(
                            context = context,
                            surahNumber = currentSurahNumber,
                            surahNameAr = currentSurahNameAr,
                            page = currentPage
                        )
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldGreen,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Default.PlayCircleFilled, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isCurrentSurahOffline)
                            "تشغيل سورة $currentSurahNameAr كاملة (متاحة أوفلاين ✓)"
                        else
                            "تشغيل سورة $currentSurahNameAr كاملة بصوت ${playbackState.selectedReciter.nameAr}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }

                // =========================================================================
                // OFFLINE DOWNLOAD MANAGER SECTION (SURAH / JUZ / FULL MUSHAF)
                // =========================================================================
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RoyalNavyDark.copy(alpha = 0.08f),
                    border = BorderStroke(1.2.dp, GoldAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("offline_audio_download_manager_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "⬇️ تحميل القرآن أوفلاين بدون إنترنت",
                                    fontWeight = FontWeight.ExtraBold,
                                    color = GoldAccent,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "القارئ: الشيخ ${playbackState.selectedReciter.nameAr}",
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldGreen,
                                    fontSize = 11.5.sp
                                )
                                val extFolderLabel = remember(downloadState.totalStorageMb) {
                                    ExternalSafAudioStorage.getConfiguredFolderLabel(context)
                                }
                                Text(
                                    text = if (extFolderLabel != null) {
                                        "📁 الحفظ الخارجي النشط: $extFolderLabel"
                                    } else {
                                        "💾 الحفظ داخلي (اختر مجلداً خارجياً من الإعدادات لحمايته)"
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (extFolderLabel != null) EmeraldGreen else GoldAccent
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = EmeraldGreen.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, EmeraldGreen)
                            ) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%d سورة • %.1f MB",
                                        downloadState.downloadedSurahsCount,
                                        downloadState.totalStorageMb
                                    ),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldGreen,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Scope Selector Tabs: 1) سورة فقط  2) جزء كامل  3) المصحف كاملاً
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val scopeTabs = listOf(
                                OfflineDownloadScope.SINGLE_SURAH to "سورة فقط",
                                OfflineDownloadScope.JUZ to "جزء كامل",
                                OfflineDownloadScope.FULL_MUSHAF to "المصحف كاملاً"
                            )
                            scopeTabs.forEach { (scope, label) ->
                                val isTabSelected = selectedOfflineTab == scope
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isTabSelected) EmeraldGreen else Color.Transparent,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isTabSelected) EmeraldGreen else GoldBorder
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            AppDiagnosticLogger.logClick("تحميل أوفلاين", "اختيار تبويب $label")
                                            selectedOfflineTab = scope
                                        }
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isTabSelected) Color.White else GoldAccent,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp)
                                    )
                                }
                            }
                        }

                        // Tab Content
                        when (selectedOfflineTab) {
                            OfflineDownloadScope.SINGLE_SURAH -> {
                                val selectedSurahObj = remember(selectedSurahToDownload) {
                                    QuranDataHelper.getSurahByNumber(selectedSurahToDownload)
                                        ?: QuranDataHelper.surahs.first()
                                }
                                val isThisSurahDownloaded = remember(
                                    playbackState.selectedReciter.id,
                                    selectedSurahToDownload,
                                    downloadState.downloadedSurahsCount,
                                    downloadState.downloadedAyahsCount
                                ) {
                                    QuranAudioPlayerManager.isSurahDownloadedOffline(
                                        context,
                                        playbackState.selectedReciter.id,
                                        selectedSurahToDownload
                                    )
                                }

                                Text(
                                    text = "اختر السورة لتحميلها أوفلاين (السورة كاملة + آياتها للتكرار):",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )

                                // Horizontal scrollable chips of Surahs + prev/next arrows
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    OutlinedIconButton(
                                        onClick = {
                                            selectedSurahToDownload = if (selectedSurahToDownload > 1) selectedSurahToDownload - 1 else 114
                                        },
                                        border = BorderStroke(1.dp, GoldBorder),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Default.NavigateNext, contentDescription = "السورة السابقة", tint = GoldAccent)
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = GoldAccent.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, GoldAccent),
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 8.dp)
                                    ) {
                                        Text(
                                            text = "${selectedSurahObj.number}. سورة ${selectedSurahObj.nameArabic}" +
                                                    if (isThisSurahDownloaded) " (محملة أوفلاين ✓)" else "",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp,
                                            color = if (isThisSurahDownloaded) EmeraldGreen else GoldAccent,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp)
                                        )
                                    }

                                    OutlinedIconButton(
                                        onClick = {
                                            selectedSurahToDownload = if (selectedSurahToDownload < 114) selectedSurahToDownload + 1 else 1
                                        },
                                        border = BorderStroke(1.dp, GoldBorder),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Default.NavigateBefore, contentDescription = "السورة التالية", tint = GoldAccent)
                                    }
                                }

                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(QuranDataHelper.surahs) { s ->
                                        val isPicked = s.number == selectedSurahToDownload
                                        FilterChip(
                                            selected = isPicked,
                                            onClick = { selectedSurahToDownload = s.number },
                                            label = {
                                                Text(
                                                    text = "${s.number}. ${s.nameArabic}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = GoldAccent,
                                                selectedLabelColor = Color.White
                                            )
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        QuranAudioPlayerManager.downloadSingleSurahOffline(
                                            context = context,
                                            surahNumber = selectedSurahToDownload,
                                            includeAyahByAyah = true,
                                            reciter = playbackState.selectedReciter
                                        )
                                    },
                                    enabled = !downloadState.isDownloading,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldGreen,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("download_single_surah_offline_button")
                                ) {
                                    Icon(
                                        imageVector = if (isThisSurahDownloaded) Icons.Default.CheckCircle else Icons.Default.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isThisSurahDownloaded)
                                            "سورة ${selectedSurahObj.nameArabic} محملة أوفلاين ✓ (تحديث)"
                                        else
                                            "تحميل سورة ${selectedSurahObj.nameArabic} أوفلاين الآن",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            OfflineDownloadScope.JUZ -> {
                                val isThisJuzDownloaded = remember(
                                    playbackState.selectedReciter.id,
                                    selectedJuzToDownload,
                                    downloadState.downloadedSurahsCount,
                                    downloadState.downloadedAyahsCount
                                ) {
                                    QuranAudioPlayerManager.isJuzDownloadedOffline(
                                        context,
                                        playbackState.selectedReciter.id,
                                        selectedJuzToDownload
                                    )
                                }

                                Text(
                                    text = "اختر الجزء (1 إلى 30) لتحميل سور وآيات الجزء كاملة أوفلاين:",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )

                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items((1..30).toList()) { juzNum ->
                                        val isPicked = juzNum == selectedJuzToDownload
                                        FilterChip(
                                            selected = isPicked,
                                            onClick = { selectedJuzToDownload = juzNum },
                                            label = {
                                                Text(
                                                    text = "الجزء $juzNum",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = GoldAccent,
                                                selectedLabelColor = Color.White
                                            )
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        QuranAudioPlayerManager.downloadJuzOffline(
                                            context = context,
                                            juzNumber = selectedJuzToDownload,
                                            reciter = playbackState.selectedReciter
                                        )
                                    },
                                    enabled = !downloadState.isDownloading,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldGreen,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("download_juz_offline_button")
                                ) {
                                    Icon(
                                        imageVector = if (isThisJuzDownloaded) Icons.Default.CheckCircle else Icons.Default.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isThisJuzDownloaded)
                                            "الجزء $selectedJuzToDownload محمل أوفلاين ✓ (استكمال/تحديث)"
                                        else
                                            "تحميل الجزء $selectedJuzToDownload كاملاً أوفلاين",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            OfflineDownloadScope.FULL_MUSHAF -> {
                                val isFullMushafReady = remember(
                                    playbackState.selectedReciter.id,
                                    downloadState.downloadedSurahsCount
                                ) {
                                    downloadState.downloadedSurahsCount >= 114
                                }

                                Text(
                                    text = "تحميل المصحف المرتل كاملاً (114 سورة) بصوت الشيخ ${playbackState.selectedReciter.nameAr} للعمل بدون إنترنت نهائياً:",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )

                                Button(
                                    onClick = {
                                        QuranAudioPlayerManager.downloadFullMushafOffline(
                                            context = context,
                                            reciter = playbackState.selectedReciter
                                        )
                                    },
                                    enabled = !downloadState.isDownloading,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldGreen,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("download_full_mushaf_offline_button")
                                ) {
                                    Icon(
                                        imageVector = if (isFullMushafReady) Icons.Default.CheckCircle else Icons.Default.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isFullMushafReady)
                                            "المصحف كاملاً (114 سورة) محمل أوفلاين ✓"
                                        else
                                            "تحميل المصحف كاملاً (114 سورة) أوفلاين (${downloadState.downloadedSurahsCount}/114)",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }

                        // Live Progress Bar during active download
                        if (downloadState.isDownloading) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = EmeraldGreen.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, EmeraldGreen),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = downloadState.titleAr,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.5.sp,
                                            color = EmeraldGreen,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${downloadState.progressPercent}% (${downloadState.completedFiles}/${downloadState.totalFiles})",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 11.5.sp,
                                            color = GoldAccent
                                        )
                                    }

                                    LinearProgressIndicator(
                                        progress = { downloadState.progressFraction },
                                        color = EmeraldGreen,
                                        trackColor = GoldBorder.copy(alpha = 0.35f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(50))
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = downloadState.currentItemLabel,
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { QuranAudioPlayerManager.cancelActiveDownload() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "إيقاف التحميل",
                                                color = MaterialTheme.colorScheme.error,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (!downloadState.statusMessage.isNullOrBlank()) {
                            Text(
                                text = downloadState.statusMessage!!,
                                color = EmeraldGreen,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }

                        if (!downloadState.errorMessage.isNullOrBlank()) {
                            Text(
                                text = downloadState.errorMessage!!,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }

                        if (!downloadState.isDownloading && (downloadState.downloadedSurahsCount > 0 || downloadState.downloadedAyahsCount > 0)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "محفوظ أوفلاين: ${downloadState.downloadedSurahsCount} سورة • ${downloadState.downloadedAyahsCount} آية",
                                    fontSize = 10.5.sp,
                                    color = GoldAccent,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(
                                    onClick = {
                                        QuranAudioPlayerManager.deleteOfflineAudioForReciter(
                                            context,
                                            playbackState.selectedReciter
                                        )
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "مسح الملفات المحملة",
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Repeat Count Section
                Text(
                    text = "عدد مرات تكرار الآية (للتحفيظ والتدبر):",
                    fontWeight = FontWeight.Bold,
                    color = GoldAccent,
                    fontSize = 13.sp
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeatOptions.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { (countVal, label) ->
                                val selected = playbackState.targetRepeatCount == countVal
                                FilterChip(
                                    selected = selected,
                                    onClick = { QuranAudioPlayerManager.setRepeatCount(context, countVal) },
                                    label = {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = EmeraldGreen,
                                        selectedLabelColor = Color.White
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Auto-Advance Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "الانتقال التلقائي للآية التالية بعد التكرار",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(
                        checked = playbackState.autoAdvanceNextAyah,
                        onCheckedChange = { QuranAudioPlayerManager.setAutoAdvanceNextAyah(context, it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = EmeraldGreen
                        )
                    )
                }

                HorizontalDivider(color = GoldBorder.copy(alpha = 0.4f))

                // Reciter Selection List
                Text(
                    text = "اختر القارئ المفضل (للاستماع والتحميل أوفلاين):",
                    fontWeight = FontWeight.Bold,
                    color = GoldAccent,
                    fontSize = 13.sp
                )

                QuranAudioPlayerManager.reciters.forEach { reciter ->
                    val isSelected = playbackState.selectedReciter.id == reciter.id
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) EmeraldGreen.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 0.7.dp,
                            color = if (isSelected) EmeraldGreen else GoldBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                QuranAudioPlayerManager.selectReciter(context, reciter)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { QuranAudioPlayerManager.selectReciter(context, reciter) },
                                colors = RadioButtonDefaults.colors(selectedColor = EmeraldGreen)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "الشيخ ${reciter.nameAr}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = reciter.styleAr,
                                    fontSize = 10.5.sp,
                                    color = GoldAccent
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
            ) {
                Text("تم الحفظ", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    )
}

// Exact 15 Sajdah Tilawah (سجدة تلاوة) positions in the Holy Quran
private val SAJDAH_VERSE_KEYS = setOf(
    "7:206",   // الأعراف ٢٠٦
    "13:15",   // الرعد ١٥
    "16:50",   // النحل ٥٠
    "17:109",  // الإسراء ١٠٩
    "19:58",   // مريم ٥٨
    "22:18",   // الحج ١٨
    "22:77",   // الحج ٧٧
    "25:60",   // الفرقان ٦٠
    "27:26",   // النمل ٢٦
    "32:15",   // السجدة ١٥
    "38:24",   // ص ٢٤
    "41:38",   // فصلت ٣٨
    "53:62",   // النجم ٦٢
    "84:21",   // الانشقاق ٢١
    "96:19"    // العلق ١٩
)

private val DIVINE_NAME_NORMALIZED_FORMS = setOf(
    "الله", "اللهم", "لله", "بالله", "تالله", "وتالله", "والله", "فالله",
    "واللهم", "ولله", "فلله", "ابالله", "افالله", "ءالله", "االله"
)

// True standalone Uthmani Waqf, Saktah, Rub' Al-Hizb (۞), and Sajdah (۩) symbols.
// Excludes word-internal Uthmani orthography/diacritics such as U+06E1 (ۡ Sukun),
// U+06E2 (ۢ Iqlab Meem), U+06E4 (ۤ Maddah), U+06E5 (ۥ Small Waw), U+06E6 (ۦ Small Yeh), U+06E0 (۠ Rectangular Zero).
private fun isUthmaniWaqfChar(ch: Char): Boolean {
    return ch in '\u06D6'..'\u06DC' || ch == '\u06DE' || ch == '\u06E9'
}

private fun normalizeWordForDivineNameCheck(word: String): String {
    val sb = StringBuilder(word.length)
    for (ch in word) {
        when {
            ch == '\u0671' || ch == 'أ' || ch == 'إ' || ch == 'آ' -> sb.append('ا')
            ch == '\u0640' -> {} // Tatweel
            ch in '\u064B'..'\u065F' || ch == '\u0670' || ch in '\u06D6'..'\u06ED' -> {} // Harakat & Uthmani marks
            ch in '؀'..'ۿ' -> sb.append(ch)
        }
    }
    return sb.toString()
}

private fun countSpokenWordsInAyah(rawText: String): Int {
    var count = 0
    var index = 0
    val len = rawText.length
    while (index < len) {
        val start = index
        val isSpace = rawText[index].isWhitespace()
        while (index < len && rawText[index].isWhitespace() == isSpace) {
            index++
        }
        if (!isSpace) {
            val token = rawText.substring(start, index)
            var leadIdx = 0
            while (leadIdx < token.length && token[leadIdx] == '\u06DE') {
                leadIdx++
            }
            val remainingToken = token.substring(leadIdx)
            if (remainingToken.isNotEmpty()) {
                var splitIdx = remainingToken.length
                while (splitIdx > 0 && isUthmaniWaqfChar(remainingToken[splitIdx - 1])) {
                    splitIdx--
                }
                val coreWord = remainingToken.substring(0, splitIdx)
                val isPureWaqfToken = coreWord.isEmpty() || coreWord.all { isUthmaniWaqfChar(it) }
                if (coreWord.isNotEmpty() && !isPureWaqfToken) {
                    count++
                }
            }
        }
    }
    return count.coerceAtLeast(1)
}

private const val QURAN_OPENTYPE_FONT_FEATURES = "\"liga\" 1, \"calt\" 1, \"mark\" 1, \"mkmk\" 1, \"kern\" 1"
private val REPEATED_WHITESPACE_REGEX = Regex("\\s+")

/**
 * Collapses any repeated whitespace in the source ayah string to a single standard space (' ').
 */
private fun collapseRepeatedSpaces(rawText: String): String {
    return OfflineQuranDatabase.normalizeUthmaniTextForKfgqpcFont(rawText)
        .trim()
        .replace(REPEATED_WHITESPACE_REGEX, " ")
}

/**
 * Returns the exact Placeholder dimensions for any inline Mushaf symbol ID so
 * layout measurement and Compose rendering always reserve identical geometry.
 */
internal fun mushafPlaceholderForId(id: String, fontSizeSp: Float): Placeholder? {
    return when {
        id == "RUB_STAR" || id.startsWith("RUB_STAR_") -> Placeholder(
            width = (fontSizeSp * 1.35f).sp,
            height = (fontSizeSp * 1.35f).sp,
            placeholderVerticalAlign = PlaceholderVerticalAlign.Center
        )
        id == "SAJDAH_MARK" -> Placeholder(
            width = (fontSizeSp * 1.28f).sp,
            height = (fontSizeSp * 1.28f).sp,
            placeholderVerticalAlign = PlaceholderVerticalAlign.Center
        )
        id.startsWith("JUZ_END_") -> Placeholder(
            width = (fontSizeSp * 3.65f).sp,
            height = (fontSizeSp * 1.28f).sp,
            placeholderVerticalAlign = PlaceholderVerticalAlign.Center
        )
        else -> null
    }
}

internal fun extractInlinePlaceholdersForFont(
    text: AnnotatedString,
    fontSizeSp: Float
): List<AnnotatedString.Range<Placeholder>> {
    return text.getStringAnnotations(INLINE_CONTENT_TAG, 0, text.length)
        .mapNotNull { ann ->
            val placeholder = mushafPlaceholderForId(ann.item, fontSizeSp) ?: return@mapNotNull null
            AnnotatedString.Range(placeholder, ann.start, ann.end)
        }
}

/**
 * Shared AnnotatedString builder used by BOTH page measurement and page rendering
 * so line wrapping and inline placeholders match 100% identically across all 604 pages.
 */
internal fun buildMushafGroupAnnotatedText(
    groupVerses: List<OfflineVerse>,
    fontSizeSp: Float,
    textColor: Color,
    divineNameColor: Color,
    waqfMarkColor: Color,
    isNightMode: Boolean,
    bookmarkedSurah: String = "",
    bookmarkedAyah: Int = -1,
    memorizedAyahKeys: Set<String> = emptySet(),
    focusedReadingVerseKey: String? = null,
    selectedVerse: OfflineVerse? = null,
    activeWordKey: String? = null,
    activeWordHighlightColor: Color = Color.Transparent,
    includeInteractiveAnnotations: Boolean = true
): AnnotatedString {
    return buildAnnotatedString {
        groupVerses.forEachIndexed { verseIdx, v ->
            if (verseIdx > 0) {
                withStyle(
                    style = SpanStyle(
                        color = textColor,
                        background = Color.Transparent
                    )
                ) {
                    append(" ")
                }
            }

            val tagKey = if (includeInteractiveAnnotations) "${v.surahNumber}:${v.ayahNumber}" else ""
            val isBookmarked = includeInteractiveAnnotations &&
                (bookmarkedSurah == v.surahNameAr && bookmarkedAyah == v.ayahNumber)
            val isMemorized = includeInteractiveAnnotations && memorizedAyahKeys.contains(tagKey)
            val isFocusedReading = includeInteractiveAnnotations && (focusedReadingVerseKey == tagKey)
            val isSelected = includeInteractiveAnnotations &&
                (selectedVerse?.surahNumber == v.surahNumber && selectedVerse.ayahNumber == v.ayahNumber)

            val bgHighlight = when {
                isFocusedReading -> if (isNightMode) Color(0xFF1E3A5F).copy(alpha = 0.45f) else Color(0xFFF3E5AB).copy(alpha = 0.42f)
                isSelected -> GoldAccent.copy(alpha = 0.22f)
                isBookmarked -> if (isNightMode) EmeraldGreen.copy(alpha = 0.20f) else Color(0xFFD8F3DC).copy(alpha = 0.50f)
                isMemorized -> GoldAccent.copy(alpha = 0.14f)
                else -> Color.Transparent
            }

            if (includeInteractiveAnnotations) {
                pushStringAnnotation(tag = "AYAH_TAP", annotation = tagKey)
            }

            appendShamarlyColoredQuranText(
                rawText = v.textAr,
                baseTextColor = textColor,
                divineNameColor = divineNameColor,
                waqfColor = waqfMarkColor,
                bgHighlight = bgHighlight,
                fontSizeSp = fontSizeSp,
                verseTagKey = tagKey,
                activeWordKey = activeWordKey,
                activeWordHighlightColor = activeWordHighlightColor,
                sajdaMarkColor = divineNameColor,
                rubInHizb = v.rubInHizb,
                endsJuz = v.endsJuz,
                juzNumber = v.juz
            )

            val ayahOrnamentColor = when {
                isNightMode -> Color.White
                isBookmarked -> EmeraldGreen
                isMemorized -> GoldAccent
                else -> Color(0xFF8A5D00)
            }

            withStyle(
                style = SpanStyle(
                    color = ayahOrnamentColor,
                    background = bgHighlight,
                    textGeometricTransform = TextGeometricTransform(scaleX = 0.35f)
                )
            ) {
                append(" ")
            }

            if (isBookmarked) {
                pushStringAnnotation(tag = "BOOKMARKED_AYAH_MARKER", annotation = tagKey)
            }
            withStyle(
                style = SpanStyle(
                    color = ayahOrnamentColor,
                    background = bgHighlight
                )
            ) {
                append(mushafAyahRosetteGlyph(v.ayahNumber))
            }
            if (isBookmarked) {
                pop()
            }

            if (v.endsJuz) {
                withStyle(
                    SpanStyle(
                        color = textColor,
                        background = bgHighlight,
                        textGeometricTransform = TextGeometricTransform(scaleX = 0.45f)
                    )
                ) {
                    append(" ")
                }
                appendInlineContent("JUZ_END_${v.juz}", "۞")
            }
            if (includeInteractiveAnnotations) {
                pop()
            }
        }
    }
}

private fun <K, V> createBoundedLruCache(maxEntries: Int): MutableMap<K, V> {
    return Collections.synchronizedMap(
        object : LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                return size > maxEntries
            }
        }
    )
}

private data class ParsedMushafToken(
    val leadingRubCount: Int,
    val wordPart: String,
    val coreWord: String,
    val isDivineName: Boolean,
    val isPureWaqfToken: Boolean,
    val spokenWordIndex: Int,
    val hasSajda: Boolean
)

private data class ParsedMushafVerse(
    val totalWordsInAyah: Int,
    val tokens: List<ParsedMushafToken>
)

private val parsedMushafVerseCache = createBoundedLruCache<String, ParsedMushafVerse>(1200)

private fun getOrCreateParsedMushafVerse(rawText: String): ParsedMushafVerse {
    parsedMushafVerseCache[rawText]?.let { return it }
    val normalizedText = collapseRepeatedSpaces(rawText)
    val rawTokens = normalizedText.split(' ')
    var spokenWordCounter = 0
    val parsedTokens = ArrayList<ParsedMushafToken>(rawTokens.size)
    for (token in rawTokens) {
        if (token.isEmpty()) {
            parsedTokens.add(
                ParsedMushafToken(
                    leadingRubCount = 0,
                    wordPart = "",
                    coreWord = "",
                    isDivineName = false,
                    isPureWaqfToken = true,
                    spokenWordIndex = 0,
                    hasSajda = false
                )
            )
            continue
        }
        var leadIdx = 0
        while (leadIdx < token.length && token[leadIdx] == '\u06DE') {
            leadIdx++
        }
        val remainingToken = if (leadIdx > 0) token.substring(leadIdx) else token
        var wordPart = ""
        var coreWord = ""
        var isDivineName = false
        var isPureWaqfToken = true
        var spokenWordIndex = 0
        var hasSajda = false
        if (remainingToken.isNotEmpty()) {
            val sajdaIdx = remainingToken.indexOf('۩')
            hasSajda = sajdaIdx >= 0
            wordPart = when {
                sajdaIdx > 0 -> remainingToken.substring(0, sajdaIdx)
                sajdaIdx == 0 -> ""
                else -> remainingToken
            }
            if (wordPart.isNotEmpty()) {
                var splitIdx = wordPart.length
                while (splitIdx > 0 && isUthmaniWaqfChar(wordPart[splitIdx - 1])) {
                    splitIdx--
                }
                coreWord = if (splitIdx < wordPart.length) wordPart.substring(0, splitIdx) else wordPart
                isDivineName = normalizeWordForDivineNameCheck(coreWord) in DIVINE_NAME_NORMALIZED_FORMS
                isPureWaqfToken = coreWord.isEmpty() || coreWord.all { isUthmaniWaqfChar(it) }
                if (coreWord.isNotEmpty() && !isPureWaqfToken) {
                    spokenWordCounter++
                    spokenWordIndex = spokenWordCounter
                }
            }
        }
        parsedTokens.add(
            ParsedMushafToken(
                leadingRubCount = leadIdx,
                wordPart = wordPart,
                coreWord = coreWord,
                isDivineName = isDivineName,
                isPureWaqfToken = isPureWaqfToken,
                spokenWordIndex = spokenWordIndex,
                hasSajda = hasSajda
            )
        )
    }
    val parsed = ParsedMushafVerse(
        totalWordsInAyah = spokenWordCounter.coerceAtLeast(1),
        tokens = parsedTokens
    )
    parsedMushafVerseCache[rawText] = parsed
    return parsed
}

private fun prewarmMushafPageTokens(verses: List<OfflineVerse>) {
    for (v in verses) {
        getOrCreateParsedMushafVerse(v.textAr)
    }
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.appendShamarlyColoredQuranText(
    rawText: String,
    baseTextColor: Color,
    divineNameColor: Color,
    waqfColor: Color,
    bgHighlight: Color,
    fontSizeSp: Float,
    verseTagKey: String = "",
    activeWordKey: String? = null,
    activeWordHighlightColor: Color = Color.Transparent,
    sajdaMarkColor: Color = Color(0xFFB07D12),
    rubInHizb: Int = 1,
    endsJuz: Boolean = false,
    juzNumber: Int = 1
) {
    // 1. Use pre-parsed/cached Uthmani word tokens to avoid repeated regex/normalization work during page turns.
    val parsedVerse = getOrCreateParsedMushafVerse(rawText)
    val totalWordsInAyah = if (verseTagKey.isNotEmpty()) parsedVerse.totalWordsInAyah else 1
    val tokens = parsedVerse.tokens

    // 2. Keep each ayah as one continuous inline Arabic text stream with standard single spaces (' ').
    // Never insert non-breaking spaces (\u00A0, \u202F), never wrap words in separate layout elements,
    // and never split a word from its trailing Uthmani marks.
    for (tokenIdx in tokens.indices) {
        if (tokenIdx > 0) {
            withStyle(
                SpanStyle(
                    color = baseTextColor,
                    background = bgHighlight
                )
            ) {
                append(" ")
            }
        }
        val token = tokens[tokenIdx]
        if (token.leadingRubCount > 0 || token.wordPart.isNotEmpty() || token.hasSajda) {
            for (k in 0 until token.leadingRubCount) {
                appendInlineContent("RUB_STAR_$rubInHizb", "۞")
            }
            if (token.wordPart.isNotEmpty()) {
                val isSpokenWord = token.spokenWordIndex > 0 && verseTagKey.isNotEmpty()
                val currentWordKey = if (isSpokenWord) "$verseTagKey:${token.spokenWordIndex}" else ""
                val isWordPronouncing = currentWordKey.isNotEmpty() && currentWordKey == activeWordKey
                val effectiveWordBg = if (isWordPronouncing) activeWordHighlightColor else bgHighlight

                val tokenColor = when {
                    isWordPronouncing -> Color(0xFF064E3B)
                    token.isPureWaqfToken -> waqfColor
                    token.isDivineName -> divineNameColor
                    else -> baseTextColor
                }

                if (token.hasSajda) {
                    pushStringAnnotation(tag = "SAJDAH_WORD", annotation = "sajda")
                }
                if (isSpokenWord) {
                    pushStringAnnotation(
                        tag = "WORD_TAP",
                        annotation = "$currentWordKey|$totalWordsInAyah|${token.coreWord}"
                    )
                }
                if (token.isPureWaqfToken) {
                    withStyle(
                        SpanStyle(
                            color = tokenColor,
                            fontSize = (fontSizeSp * 1.08f).sp,
                            fontWeight = FontWeight.Normal,
                            background = effectiveWordBg
                        )
                    ) {
                        append(token.wordPart)
                    }
                } else {
                    withStyle(
                        SpanStyle(
                            color = tokenColor,
                            background = effectiveWordBg
                        )
                    ) {
                        append(token.wordPart)
                    }
                }
                if (isSpokenWord) {
                    pop()
                }
                if (token.hasSajda) {
                    pop()
                }
            }

            if (token.hasSajda) {
                appendInlineContent("SAJDAH_MARK", "۩")
            }
        }
    }
}

private fun mushafInlineContent(
    fontSizeSp: Float,
    isNightMode: Boolean,
    rubInHizb: Int = 1,
    juzNumber: Int = 1
): Map<String, InlineTextContent> {
    val map = HashMap<String, InlineTextContent>(8)
    val rubPlaceholder = mushafPlaceholderForId("RUB_STAR", fontSizeSp)!!
    map["RUB_STAR"] = InlineTextContent(rubPlaceholder) {
        RubAlHizbStarIcon(
            isNightMode = isNightMode,
            accentColor = rubFractionAccentColor(rubInHizb, isNightMode),
            modifier = Modifier.fillMaxSize()
        )
    }
    for (r in 1..4) {
        map["RUB_STAR_$r"] = InlineTextContent(rubPlaceholder) {
            RubAlHizbStarIcon(
                isNightMode = isNightMode,
                accentColor = rubFractionAccentColor(r, isNightMode),
                modifier = Modifier.fillMaxSize()
            )
        }
    }
    map["SAJDAH_MARK"] = InlineTextContent(
        mushafPlaceholderForId("SAJDAH_MARK", fontSizeSp)!!
    ) {
        SajdahMihrabIcon(
            isNightMode = isNightMode,
            modifier = Modifier.fillMaxSize()
        )
    }
    for (j in 1..30) {
        map["JUZ_END_$j"] = InlineTextContent(
            mushafPlaceholderForId("JUZ_END_$j", fontSizeSp)!!
        ) {
            JuzEndOrnamentBadge(
                juzNumber = j,
                isNightMode = isNightMode,
                fontSizeSp = fontSizeSp,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
    return map
}

private fun DrawScope.drawMushafWordOverlays(
    layout: TextLayoutResult,
    annotatedText: AnnotatedString,
    isNightMode: Boolean,
    ribbonHeightFactor: Float = 0.48f
) {
    // 1. Traditional Madinah Mushaf horizontal bar beneath Sajdah words
    val sajdahWordAnns = annotatedText.getStringAnnotations(
        tag = "SAJDAH_WORD",
        start = 0,
        end = annotatedText.length
    )
    val sajdahLineColor = if (isNightMode) Color(0xFFFF6B7D) else Color(0xFFC41E3A)
    for (ann in sajdahWordAnns) {
        if (ann.start < ann.end && ann.end <= annotatedText.length) {
            val boxStart = layout.getBoundingBox(ann.start)
            val boxEnd = layout.getBoundingBox((ann.end - 1).coerceAtLeast(ann.start))
            val lineIdx = layout.getLineForOffset(ann.start)
            val lineBottom = layout.getLineBottom(lineIdx)
            val minLeft = minOf(boxStart.left, boxEnd.left).coerceAtLeast(0f)
            val maxRight = maxOf(boxStart.right, boxEnd.right).coerceAtMost(size.width)
            if (maxRight > minLeft) {
                val barY = (maxOf(boxStart.bottom, boxEnd.bottom) + 2f).coerceAtMost(lineBottom - 2f)
                drawLine(
                    color = sajdahLineColor,
                    start = androidx.compose.ui.geometry.Offset(minLeft, barY),
                    end = androidx.compose.ui.geometry.Offset(maxRight, barY),
                    strokeWidth = 3.2f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            }
        }
    }

    // 2. Green Khatmah bookmark ribbon on the bookmarked ayah rosette
    val ribbonAnns = annotatedText.getStringAnnotations(
        tag = "BOOKMARKED_AYAH_MARKER",
        start = 0,
        end = annotatedText.length
    )
    for (ann in ribbonAnns) {
        if (ann.start < ann.end && ann.end <= annotatedText.length) {
            val boxOpen = layout.getBoundingBox(ann.start)
            val boxClose = layout.getBoundingBox((ann.end - 1).coerceAtLeast(ann.start))
            val minLeft = minOf(boxOpen.left, boxClose.left)
            val maxRight = maxOf(boxOpen.right, boxClose.right)
            val lineIdx = layout.getLineForOffset(ann.start)
            val lineTop = layout.getLineTop(lineIdx)
            val lineBottom = layout.getLineBottom(lineIdx)
            val lineH = (lineBottom - lineTop).coerceAtLeast(16f)
            val ribbonW = (lineH * 0.20f).coerceAtLeast(7f)
            val ribbonH = (lineH * ribbonHeightFactor).coerceAtLeast(12f)
            val cx = ((minLeft + maxRight) * 0.5f).coerceIn(
                ribbonW * 0.5f,
                (size.width - ribbonW * 0.5f).coerceAtLeast(ribbonW * 0.5f)
            )
            val topY = lineTop + lineH * 0.04f
            drawWaqfGreenRibbonOnCanvas(
                left = cx - ribbonW * 0.5f,
                top = topY,
                width = ribbonW,
                height = ribbonH
            )
        }
    }
}

private const val INLINE_CONTENT_TAG = "androidx.compose.foundation.text.inlineContent"

private fun extractInlinePlaceholders(
    text: AnnotatedString,
    inlineContentMap: Map<String, InlineTextContent>
): List<AnnotatedString.Range<Placeholder>> {
    return text.getStringAnnotations(INLINE_CONTENT_TAG, 0, text.length)
        .mapNotNull { ann ->
            val placeholder = inlineContentMap[ann.item]?.placeholder ?: return@mapNotNull null
            AnnotatedString.Range(placeholder, ann.start, ann.end)
        }
}

private fun buildJustifiedMushafLine(
    lineBase: AnnotatedString,
    targetWidthPx: Float,
    maxAllowableWidthPx: Float,
    singleLineStyle: TextStyle,
    inlineContentMap: Map<String, InlineTextContent>,
    textMeasurer: TextMeasurer,
    density: Density,
    shouldJustify: Boolean
): Pair<AnnotatedString, Float> {
    val placeholders = extractInlinePlaceholders(lineBase, inlineContentMap)
    val baseLayout = textMeasurer.measure(
        text = lineBase,
        style = singleLineStyle,
        placeholders = placeholders,
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = Int.MAX_VALUE)
    )
    val naturalWidth = (baseLayout.getLineRight(0) - baseLayout.getLineLeft(0)).coerceAtLeast(0f)
    val inlineRanges = lineBase.getStringAnnotations(INLINE_CONTENT_TAG, 0, lineBase.length)
    val raw = lineBase.text
    val spaceIndices = buildList {
        for (k in raw.indices) {
            if (raw[k] == ' ' && inlineRanges.none { k in it.start until it.end }) {
                add(k)
            }
        }
    }
    // Keep ayah number rosettes snugly paired with their preceding word; stretch only true inter-word gaps.
    val wordSpaceIndices = spaceIndices.filterNot { idx ->
        idx + 1 < raw.length && isAyahRosetteStartChar(raw[idx + 1])
    }
    val stretchIndices = if (wordSpaceIndices.isNotEmpty()) wordSpaceIndices else spaceIndices

    val maxExtraPerSpacePx = with(density) {
        val multiplier = if (stretchIndices.size <= 5) 1.65f else 1.30f
        (singleLineStyle.fontSize.toPx() * multiplier).coerceAtLeast(4f)
    }
    val cappedTargetWidthPx = minOf(
        targetWidthPx,
        naturalWidth + stretchIndices.size * maxExtraPerSpacePx
    )
    val deficitPx = cappedTargetWidthPx - naturalWidth
    if (!shouldJustify || stretchIndices.isEmpty() || naturalWidth < targetWidthPx * 0.48f || deficitPx <= 1.5f) {
        return lineBase to naturalWidth
    }

    fun applySpaceLetterSpacing(gapSp: Float): AnnotatedString {
        val safeGap = gapSp.coerceAtLeast(0f).sp
        return buildAnnotatedString {
            append(lineBase)
            for (pos in stretchIndices) {
                addStyle(SpanStyle(letterSpacing = safeGap), pos, pos + 1)
            }
        }
    }

    fun measureSingleLineWidth(candidate: AnnotatedString): Float {
        val layout = textMeasurer.measure(
            text = candidate,
            style = singleLineStyle,
            placeholders = placeholders,
            maxLines = 1,
            softWrap = false,
            constraints = Constraints(maxWidth = Int.MAX_VALUE)
        )
        return (layout.getLineRight(0) - layout.getLineLeft(0)).coerceAtLeast(0f)
    }

    val initialGapSp = with(density) { (deficitPx / stretchIndices.size.toFloat()).toSp().value }
    val firstAttempt = applySpaceLetterSpacing(initialGapSp)
    val w1 = measureSingleLineWidth(firstAttempt)
    val added1 = w1 - naturalWidth

    if (added1 > 0.5f) {
        var refinedGapSp = initialGapSp * (deficitPx / added1)
        var secondAttempt = applySpaceLetterSpacing(refinedGapSp)
        val w2 = measureSingleLineWidth(secondAttempt)
        if (w2 > maxAllowableWidthPx - 1f && w2 - naturalWidth > 0.5f) {
            val safeTargetDelta = (maxAllowableWidthPx - 2f - naturalWidth).coerceAtLeast(0f)
            refinedGapSp *= (safeTargetDelta / (w2 - naturalWidth)).coerceIn(0f, 0.99f)
            secondAttempt = applySpaceLetterSpacing(refinedGapSp)
        }
        return secondAttempt to naturalWidth
    }

    // Fallback: horizontal scaleX on space runs if letterSpacing on space had no advance delta
    fun applySpaceScaleX(scaleX: Float): AnnotatedString {
        val safeScale = scaleX.coerceIn(1f, 6f)
        return buildAnnotatedString {
            append(lineBase)
            for (pos in stretchIndices) {
                addStyle(
                    SpanStyle(textGeometricTransform = TextGeometricTransform(scaleX = safeScale)),
                    pos,
                    pos + 1
                )
            }
        }
    }

    val approxSpaceWidthPx = with(density) { (singleLineStyle.fontSize.toPx() * 0.24f).coerceAtLeast(2f) }
    val initialScaleX = 1f + (deficitPx / (stretchIndices.size * approxSpaceWidthPx))
    val scaled1 = applySpaceScaleX(initialScaleX)
    val sw1 = measureSingleLineWidth(scaled1)
    val scaleAdded1 = sw1 - naturalWidth
    if (scaleAdded1 > 0.5f) {
        var refinedScaleX = 1f + ((initialScaleX - 1f) * (deficitPx / scaleAdded1))
        var scaled2 = applySpaceScaleX(refinedScaleX)
        val sw2 = measureSingleLineWidth(scaled2)
        if (sw2 > maxAllowableWidthPx - 1f && sw2 - naturalWidth > 0.5f) {
            val safeTargetDelta = (maxAllowableWidthPx - 2f - naturalWidth).coerceAtLeast(0f)
            refinedScaleX = 1f + ((refinedScaleX - 1f) * (safeTargetDelta / (sw2 - naturalWidth))).coerceAtLeast(0f)
            scaled2 = applySpaceScaleX(refinedScaleX)
        }
        return scaled2 to naturalWidth
    }

    return lineBase to naturalWidth
}

private data class MushafColorPalette(
    val isNightMode: Boolean,
    val pageBg: Color,
    val pageCard: Color,
    val chromeSurface: Color,
    val divider: Color,
    val borderAccent: Color,
    val quranInk: Color,
    val secondaryInk: Color,
    val divineName: Color,
    val waqfMark: Color,
    val ayahMarker: Color,
    val accent: Color,
    val iconTint: Color,
    val activeTint: Color,
    val focusBg: Color,
    val selectedBg: Color,
    val bookmarkBg: Color,
    val memorizedBg: Color,
    val activeWordText: Color,
    val activeWordBg: Color
)

private val LIGHT_MUSHAF_PALETTE = MushafColorPalette(
    isNightMode = false,
    pageBg = Color(0xFFF3EFE6),
    pageCard = Color(0xFFFDFBF7),
    chromeSurface = Color(0xFFF5EFE0),
    divider = Color(0xFFDFD5BF),
    borderAccent = Color(0x99C59B27),
    quranInk = Color(0xFF1A1A1A),
    secondaryInk = Color(0xFF4A4236),
    divineName = Color(0xFFC41E3A),
    waqfMark = Color(0xFF0F6B58),
    ayahMarker = Color(0xFF8A5D00),
    accent = Color(0xFF0F5257),
    iconTint = Color(0xFF7A5508),
    activeTint = Color(0xFF0F5257),
    focusBg = Color(0xFFE5DFCE).copy(alpha = 0.70f),
    selectedBg = Color(0xFFD4AF37).copy(alpha = 0.24f),
    bookmarkBg = Color(0xFFD8F3DC).copy(alpha = 0.65f),
    memorizedBg = Color(0xFFD4AF37).copy(alpha = 0.16f),
    activeWordText = Color(0xFF064E3B),
    activeWordBg = Color(0xFF34D399).copy(alpha = 0.45f)
)

private val DARK_MUSHAF_PALETTE = MushafColorPalette(
    isNightMode = true,
    pageBg = Color(0xFF0B1218),
    pageCard = Color(0xFF0E171E),
    chromeSurface = Color(0xFF15222C),
    divider = Color(0xFF243442),
    borderAccent = Color(0x88D4AF37),
    quranInk = Color(0xFFF2EFE9),
    secondaryInk = Color(0xFFB5C4D1),
    divineName = Color(0xFFFF7A7A),
    waqfMark = Color(0xFF7CD4B5),
    ayahMarker = Color(0xFFD4AF37),
    accent = Color(0xFFE8C56E),
    iconTint = Color(0xFFE6EEF5),
    activeTint = Color(0xFF7CD4B5),
    focusBg = Color(0xFF1F3444).copy(alpha = 0.72f),
    selectedBg = Color(0xFFD4AF37).copy(alpha = 0.22f),
    bookmarkBg = Color(0xFF1B4332).copy(alpha = 0.58f),
    memorizedBg = Color(0xFFD4AF37).copy(alpha = 0.16f),
    activeWordText = Color(0xFF0E171E),
    activeWordBg = Color(0xFF7CD4B5).copy(alpha = 0.85f)
)

private fun buildMushafColorPalette(isNightMode: Boolean): MushafColorPalette {
    return if (isNightMode) DARK_MUSHAF_PALETTE else LIGHT_MUSHAF_PALETTE
}

private data class LightweightSurahGroup(
    val firstVerse: OfflineVerse,
    val verses: List<OfflineVerse>,
    val text: AnnotatedString
)

private data class LightweightMushafPageData(
    val pageNumber: Int,
    val isNightMode: Boolean,
    val groups: List<LightweightSurahGroup>
)

private data class LightweightPageCacheKey(
    val pageNumber: Int,
    val isNightMode: Boolean
)

private val lightweightMushafPageCache = createBoundedLruCache<LightweightPageCacheKey, LightweightMushafPageData>(64)

private fun getCachedLightweightMushafPageIfPresent(
    pageNumber: Int,
    isNightMode: Boolean
): LightweightMushafPageData? {
    return lightweightMushafPageCache[LightweightPageCacheKey(pageNumber, isNightMode)]
}

private data class MushafPageFitKey(
    val pageNumber: Int,
    val textWrapWidthPx: Int,
    val availableHeightPx: Int
)

private data class MushafPageFitResult(
    val fontSizeSp: Float,
    val lineHeightMultiplier: Float,
    val isCenteredShortPage: Boolean
)

private val mushafPageFitCache = createBoundedLruCache<MushafPageFitKey, MushafPageFitResult>(128)

@Volatile
private var cachedMushafTypeface: Typeface? = null

@Volatile
private var cachedAmiriBoldTypeface: Typeface? = null

private fun getCachedMushafTypeface(context: Context): Typeface? {
    cachedMushafTypeface?.let { return it }
    return try {
        ResourcesCompat.getFont(context.applicationContext, R.font.kfgqpc_uthmanic_hafs)?.also {
            cachedMushafTypeface = it
        }
    } catch (_: Exception) {
        null
    }
}

private fun getCachedAmiriBoldTypeface(context: Context): Typeface? {
    cachedAmiriBoldTypeface?.let { return it }
    return try {
        ResourcesCompat.getFont(context.applicationContext, R.font.amiri_bold)?.also {
            cachedAmiriBoldTypeface = it
        }
    } catch (_: Exception) {
        null
    }
}

private enum class MushafAtomKind {
    WORD,
    RUB_STAR,
    SAJDA,
    ROSETTE
}

private enum class MushafInkRole {
    DEFAULT,
    DIVINE,
    WAQF,
    AYAH_MARKER
}

private data class MushafRawAtom(
    val kind: MushafAtomKind,
    val text: String,
    val inkRole: MushafInkRole,
    val surahNumber: Int,
    val ayahNumber: Int,
    val tagKey: String,
    val wordKey: String,
    val totalWordsInAyah: Int,
    val coreWord: String,
    val verseEndsSurah: Boolean
)

private data class MushafMeasuredAtom(
    val raw: MushafRawAtom,
    val widthPx: Float
)

private data class MushafAtomCluster(
    val atoms: List<MushafMeasuredAtom>,
    val intraGapsPx: FloatArray,
    val totalWidthPx: Float,
    val endsSurah: Boolean
)

private data class MushafPositionedAtom(
    val raw: MushafRawAtom,
    val xLeft: Float,
    val xRight: Float,
    val yTop: Float,
    val yBottom: Float
)

private sealed class MushafGridSlot {
    data class BannerSlot(
        val rowTopY: Float,
        val rowBottomY: Float,
        val surahNameAr: String,
        val revelationPlaceAr: String
    ) : MushafGridSlot()

    data class BasmalahSlot(
        val rowTopY: Float,
        val rowBottomY: Float,
        val baselineY: Float
    ) : MushafGridSlot()

    data class TextLineSlot(
        val rowTopY: Float,
        val rowBottomY: Float,
        val baselineY: Float,
        val atoms: List<MushafPositionedAtom>,
        val textScaleX: Float
    ) : MushafGridSlot()
}

private data class MushafCanvasLayoutKey(
    val pageNumber: Int,
    val widthPx: Int,
    val heightPx: Int,
    val fontOffsetHalfSteps: Int
)

private data class MushafCanvasPageLayout(
    val pageNumber: Int,
    val widthPx: Int,
    val heightPx: Int,
    val fontOffsetHalfSteps: Int,
    val fontSizePx: Float,
    val rowHeightPx: Float,
    val isCenteredShortPage: Boolean,
    val slots: List<MushafGridSlot>
)

private data class MushafRawSurahGroup(
    val firstVerse: OfflineVerse,
    val hasBanner: Boolean,
    val hasBasmalah: Boolean,
    val endsSurahOnPage: Boolean,
    val rawClusters: List<List<MushafRawAtom>>
)

private val mushafCanvasLayoutCache = createBoundedLruCache<MushafCanvasLayoutKey, MushafCanvasPageLayout>(96)
private val mushafRawGroupsCache = createBoundedLruCache<Int, List<MushafRawSurahGroup>>(128)

private fun getCachedMushafCanvasLayoutIfPresent(
    pageNumber: Int,
    widthPx: Int,
    heightPx: Int,
    fontOffsetHalfSteps: Int
): MushafCanvasPageLayout? {
    if (widthPx <= 0 || heightPx <= 0) return null
    return mushafCanvasLayoutCache[MushafCanvasLayoutKey(pageNumber, widthPx, heightPx, fontOffsetHalfSteps)]
}

private fun createBoldMushafWordPaint(context: Context, fontSizePx: Float): TextPaint {
    return TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = getCachedMushafTypeface(context) ?: Typeface.DEFAULT
        fontFeatureSettings = QURAN_OPENTYPE_FONT_FEATURES
        textSize = fontSizePx
        textAlign = Paint.Align.RIGHT
        isFakeBoldText = true
        style = Paint.Style.FILL_AND_STROKE
        // Crisp micro-stroke so stacked diacritics and Teh Marbuta dots never smear or collide
        strokeWidth = (fontSizePx * 0.009f).coerceIn(0.18f, 0.40f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
}

private fun createMushafRosettePaint(context: Context, fontSizePx: Float): TextPaint {
    return TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = getCachedMushafTypeface(context) ?: Typeface.DEFAULT
        fontFeatureSettings = QURAN_OPENTYPE_FONT_FEATURES
        textSize = fontSizePx * 0.98f
        textAlign = Paint.Align.RIGHT
        isFakeBoldText = false
        style = Paint.Style.FILL
    }
}

private fun createSurahBannerPaint(context: Context, textSizePx: Float): TextPaint {
    return TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = getCachedAmiriBoldTypeface(context) ?: Typeface.DEFAULT_BOLD
        textSize = textSizePx
        textAlign = Paint.Align.CENTER
        style = Paint.Style.FILL
    }
}

private fun getOrBuildRawSurahGroups(
    pageNumber: Int,
    verses: List<OfflineVerse>
): List<MushafRawSurahGroup> {
    mushafRawGroupsCache[pageNumber]?.let { return it }
    if (verses.isEmpty()) return emptyList()

    val groupedVerses = ArrayList<MutableList<OfflineVerse>>(2)
    var currentSurah = -1
    for (v in verses) {
        if (v.surahNumber != currentSurah) {
            groupedVerses.add(ArrayList())
            currentSurah = v.surahNumber
        }
        groupedVerses.last().add(v)
    }

    val result = ArrayList<MushafRawSurahGroup>(groupedVerses.size)
    for (gIdx in groupedVerses.indices) {
        val gVerses = groupedVerses[gIdx]
        val firstV = gVerses.first()
        val lastV = gVerses.last()
        val hasBanner = (firstV.ayahNumber == 1)
        val hasBasmalah = hasBanner && firstV.surahNumber != 1 && firstV.surahNumber != 9
        val surahTotalVerses = QuranDataHelper.surahs.getOrNull(lastV.surahNumber - 1)?.totalAyahs ?: -1
        val endsSurahOnPage = (gIdx < groupedVerses.lastIndex) || (surahTotalVerses > 0 && lastV.ayahNumber >= surahTotalVerses)

        val rawClusters = ArrayList<List<MushafRawAtom>>(gVerses.size * 8)
        for (vIdx in gVerses.indices) {
            val v = gVerses[vIdx]
            val tagKey = "${v.surahNumber}:${v.ayahNumber}"
            val isLastVerseOfGroup = (vIdx == gVerses.lastIndex)
            val parsedVerse = getOrCreateParsedMushafVerse(v.textAr)
            val totalWordsInAyah = parsedVerse.totalWordsInAyah
            val tokens = parsedVerse.tokens
            var pendingRubCount = 0
            var lastClusterRef: MutableList<MushafRawAtom>? = null

            for (tIdx in tokens.indices) {
                val token = tokens[tIdx]
                if (token.leadingRubCount > 0) {
                    pendingRubCount += token.leadingRubCount
                }

                if (token.wordPart.isEmpty()) {
                    if (token.hasSajda) {
                        val sajdaAtom = MushafRawAtom(
                            kind = MushafAtomKind.SAJDA,
                            text = "۩",
                            inkRole = MushafInkRole.DIVINE,
                            surahNumber = v.surahNumber,
                            ayahNumber = v.ayahNumber,
                            tagKey = tagKey,
                            wordKey = "",
                            totalWordsInAyah = totalWordsInAyah,
                            coreWord = "",
                            verseEndsSurah = isLastVerseOfGroup && endsSurahOnPage
                        )
                        val prev = lastClusterRef
                        if (prev != null) {
                            prev.add(sajdaAtom)
                        } else {
                            val newC = ArrayList<MushafRawAtom>(2)
                            repeat(pendingRubCount) {
                                newC.add(
                                    MushafRawAtom(
                                        kind = MushafAtomKind.RUB_STAR,
                                        text = "۞",
                                        inkRole = MushafInkRole.WAQF,
                                        surahNumber = v.surahNumber,
                                        ayahNumber = v.ayahNumber,
                                        tagKey = tagKey,
                                        wordKey = "",
                                        totalWordsInAyah = totalWordsInAyah,
                                        coreWord = "",
                                        verseEndsSurah = false
                                    )
                                )
                            }
                            pendingRubCount = 0
                            newC.add(sajdaAtom)
                            rawClusters.add(newC)
                            lastClusterRef = newC
                        }
                    }
                    continue
                }

                val cluster = ArrayList<MushafRawAtom>(4)
                if (pendingRubCount > 0) {
                    repeat(pendingRubCount) {
                        cluster.add(
                            MushafRawAtom(
                                kind = MushafAtomKind.RUB_STAR,
                                text = "۞",
                                inkRole = MushafInkRole.WAQF,
                                surahNumber = v.surahNumber,
                                ayahNumber = v.ayahNumber,
                                tagKey = tagKey,
                                wordKey = "",
                                totalWordsInAyah = totalWordsInAyah,
                                coreWord = "",
                                verseEndsSurah = false
                            )
                        )
                    }
                    pendingRubCount = 0
                }

                val isSpoken = token.spokenWordIndex > 0
                val wordKey = if (isSpoken) "$tagKey:${token.spokenWordIndex}" else ""
                val inkRole = when {
                    token.isPureWaqfToken -> MushafInkRole.WAQF
                    token.isDivineName -> MushafInkRole.DIVINE
                    else -> MushafInkRole.DEFAULT
                }
                cluster.add(
                    MushafRawAtom(
                        kind = MushafAtomKind.WORD,
                        text = token.wordPart,
                        inkRole = inkRole,
                        surahNumber = v.surahNumber,
                        ayahNumber = v.ayahNumber,
                        tagKey = tagKey,
                        wordKey = wordKey,
                        totalWordsInAyah = totalWordsInAyah,
                        coreWord = token.coreWord,
                        verseEndsSurah = false
                    )
                )

                if (token.hasSajda) {
                    cluster.add(
                        MushafRawAtom(
                            kind = MushafAtomKind.SAJDA,
                            text = "۩",
                            inkRole = MushafInkRole.DIVINE,
                            surahNumber = v.surahNumber,
                            ayahNumber = v.ayahNumber,
                            tagKey = tagKey,
                            wordKey = "",
                            totalWordsInAyah = totalWordsInAyah,
                            coreWord = "",
                            verseEndsSurah = false
                        )
                    )
                }

                rawClusters.add(cluster)
                lastClusterRef = cluster
            }

            // Attach ayah rosette glyph to the last cluster of the verse (equivalent to \u00A0 + rosette)
            val rosetteAtom = MushafRawAtom(
                kind = MushafAtomKind.ROSETTE,
                text = mushafAyahRosetteGlyph(v.ayahNumber),
                inkRole = MushafInkRole.AYAH_MARKER,
                surahNumber = v.surahNumber,
                ayahNumber = v.ayahNumber,
                tagKey = tagKey,
                wordKey = "",
                totalWordsInAyah = totalWordsInAyah,
                coreWord = "",
                verseEndsSurah = isLastVerseOfGroup && endsSurahOnPage
            )
            val targetForRosette = lastClusterRef
            if (targetForRosette != null) {
                targetForRosette.add(rosetteAtom)
            } else {
                val solo = ArrayList<MushafRawAtom>(1 + pendingRubCount)
                repeat(pendingRubCount) {
                    solo.add(
                        MushafRawAtom(
                            kind = MushafAtomKind.RUB_STAR,
                            text = "۞",
                            inkRole = MushafInkRole.WAQF,
                            surahNumber = v.surahNumber,
                            ayahNumber = v.ayahNumber,
                            tagKey = tagKey,
                            wordKey = "",
                            totalWordsInAyah = totalWordsInAyah,
                            coreWord = "",
                            verseEndsSurah = false
                        )
                    )
                }
                solo.add(rosetteAtom)
                rawClusters.add(solo)
            }
        }

        result.add(
            MushafRawSurahGroup(
                firstVerse = firstV,
                hasBanner = hasBanner,
                hasBasmalah = hasBasmalah,
                endsSurahOnPage = endsSurahOnPage,
                rawClusters = rawClusters
            )
        )
    }

    mushafRawGroupsCache[pageNumber] = result
    return result
}

private fun measureGroupClusters(
    rawGroup: MushafRawSurahGroup,
    wordPaint: TextPaint,
    rosettePaint: TextPaint,
    rubStarWidthPx: Float,
    baseSpacePx: Float
): List<MushafAtomCluster> {
    val result = ArrayList<MushafAtomCluster>(rawGroup.rawClusters.size)
    for (rawCluster in rawGroup.rawClusters) {
        val measuredAtoms = ArrayList<MushafMeasuredAtom>(rawCluster.size)
        val gapCount = (rawCluster.size - 1).coerceAtLeast(0)
        val intraGaps = FloatArray(gapCount)
        var totalW = 0f
        var clusterEndsSurah = false
        for (i in rawCluster.indices) {
            val raw = rawCluster[i]
            val w = when (raw.kind) {
                MushafAtomKind.RUB_STAR -> rubStarWidthPx
                MushafAtomKind.ROSETTE -> rosettePaint.measureText(raw.text)
                MushafAtomKind.SAJDA -> wordPaint.measureText(raw.text)
                MushafAtomKind.WORD -> wordPaint.measureText(raw.text)
            }.coerceAtLeast(1f)
            if (raw.verseEndsSurah) clusterEndsSurah = true
            measuredAtoms.add(MushafMeasuredAtom(raw, w))
            totalW += w
            if (i > 0) {
                val prevKind = rawCluster[i - 1].kind
                val gap = when {
                    prevKind == MushafAtomKind.RUB_STAR -> baseSpacePx * 0.82f
                    raw.kind == MushafAtomKind.ROSETTE -> baseSpacePx * 0.48f
                    raw.kind == MushafAtomKind.SAJDA -> baseSpacePx * 0.48f
                    else -> baseSpacePx * 0.54f
                }
                intraGaps[i - 1] = gap
                totalW += gap
            }
        }
        result.add(
            MushafAtomCluster(
                atoms = measuredAtoms,
                intraGapsPx = intraGaps,
                totalWidthPx = totalW,
                endsSurah = clusterEndsSurah
            )
        )
    }
    return result
}

private fun greedyPackClustersIntoLines(
    clusters: List<MushafAtomCluster>,
    maxLineWidthPx: Float,
    baseSpacePx: Float
): List<List<MushafAtomCluster>> {
    if (clusters.isEmpty()) return emptyList()
    val lines = ArrayList<List<MushafAtomCluster>>()
    var currentLine = ArrayList<MushafAtomCluster>()
    var currentW = 0f
    for (cluster in clusters) {
        val needed = if (currentLine.isEmpty()) cluster.totalWidthPx else (baseSpacePx + cluster.totalWidthPx)
        if (currentLine.isNotEmpty() && currentW + needed > maxLineWidthPx) {
            lines.add(currentLine)
            currentLine = ArrayList()
            currentLine.add(cluster)
            currentW = cluster.totalWidthPx
        } else {
            currentLine.add(cluster)
            currentW += needed
        }
    }
    if (currentLine.isNotEmpty()) {
        lines.add(currentLine)
    }
    return lines
}

private fun partitionClustersIntoExactLinesDp(
    clusters: List<MushafAtomCluster>,
    maxLineWidthPx: Float,
    baseSpacePx: Float,
    targetLines: Int
): List<List<MushafAtomCluster>> {
    val n = clusters.size
    if (n == 0) return emptyList()
    val k = targetLines.coerceIn(1, n)
    if (k == 1) return listOf(clusters)
    if (n == k) return clusters.map { listOf(it) }

    val widthPrefix = FloatArray(n + 1)
    for (i in 0 until n) {
        widthPrefix[i + 1] = widthPrefix[i] + clusters[i].totalWidthPx
    }

    fun lineNaturalWidth(start: Int, endInclusive: Int): Float {
        return (widthPrefix[endInclusive + 1] - widthPrefix[start]) + (endInclusive - start) * baseSpacePx
    }

    val dp = Array(k + 1) { DoubleArray(n + 1) { Double.POSITIVE_INFINITY } }
    val prev = Array(k + 1) { IntArray(n + 1) { -1 } }
    dp[0][0] = 0.0

    for (line in 1..k) {
        val minI = line
        val maxI = n - (k - line)
        for (i in minI..maxI) {
            val maxP = i - 1
            val minP = line - 1
            var bestCost = Double.POSITIVE_INFINITY
            var bestP = -1
            for (p in maxP downTo minP) {
                val baseCost = dp[line - 1][p]
                if (baseCost.isInfinite()) continue
                val w = lineNaturalWidth(p, i - 1)
                if (w > maxLineWidthPx * 1.16f && p < maxP) break
                val ratio = w / maxLineWidthPx
                val penalty = if (w <= maxLineWidthPx) {
                    val slack = (1f - ratio).toDouble()
                    var c = slack * slack * 10.0
                    if (ratio < 0.58f) {
                        val sparse = (0.58f - ratio).toDouble()
                        c += sparse * sparse * 25.0
                    }
                    c
                } else {
                    val overflow = (ratio - 1f).toDouble()
                    6.0 + overflow * overflow * 500.0
                }
                val totalCost = baseCost + penalty
                if (totalCost < bestCost) {
                    bestCost = totalCost
                    bestP = p
                }
            }
            dp[line][i] = bestCost
            prev[line][i] = bestP
        }
    }

    if (dp[k][n].isInfinite() || prev[k][n] < 0) {
        return greedyPackClustersIntoLines(clusters, maxLineWidthPx, baseSpacePx)
    }

    val lines = ArrayList<List<MushafAtomCluster>>(k)
    var curI = n
    for (line in k downTo 1) {
        val start = prev[line][curI]
        if (start < 0 || start >= curI) {
            return greedyPackClustersIntoLines(clusters, maxLineWidthPx, baseSpacePx)
        }
        lines.add(clusters.subList(start, curI))
        curI = start
    }
    lines.reverse()
    return lines
}

private fun allocateTargetLinesForGroups(
    naturalCounts: IntArray,
    clusterCounts: IntArray,
    targetTotal: Int
): IntArray {
    val m = naturalCounts.size
    val alloc = IntArray(m)
    var remaining = targetTotal
    for (i in 0 until m) {
        alloc[i] = minOf(naturalCounts[i].coerceAtLeast(1), clusterCounts[i].coerceAtLeast(1))
        remaining -= alloc[i]
    }
    if (remaining > 0) {
        // Distribute any extra line slots to groups with the most remaining room so exact 15 lines fill cleanly,
        // while avoiding splitting tiny 1-line surah-ending blocks (e.g. 100:10-11 on Page 600) into sparse lines.
        while (remaining > 0) {
            var bestIdx = -1
            var bestScore = -1f
            for (pass in 0..1) {
                for (i in 0 until m) {
                    if (alloc[i] < clusterCounts[i]) {
                        val isTinySingleLineBlock = naturalCounts[i] <= 1 && clusterCounts[i] <= 11
                        if (pass == 0 && isTinySingleLineBlock) continue
                        val score = clusterCounts[i].toFloat() / alloc[i].coerceAtLeast(1).toFloat()
                        if (score > bestScore) {
                            bestScore = score
                            bestIdx = i
                        }
                    }
                }
                if (bestIdx >= 0) break
            }
            if (bestIdx < 0) break
            alloc[bestIdx]++
            remaining--
        }
    } else if (remaining < 0) {
        // Trim from groups with the most lines if greedy slightly exceeded target
        while (remaining < 0) {
            var bestIdx = -1
            var maxAlloc = 1
            for (i in 0 until m) {
                if (alloc[i] > maxAlloc) {
                    maxAlloc = alloc[i]
                    bestIdx = i
                }
            }
            if (bestIdx < 0) break
            alloc[bestIdx]--
            remaining++
        }
    }
    return alloc
}

private fun buildPositionedLineAtoms(
    lineClusters: List<MushafAtomCluster>,
    lineWidthPx: Float,
    baseSpacePx: Float,
    rowTopY: Float,
    rowBottomY: Float,
    isCenteredShortPage: Boolean,
    isShortSurahEndLine: Boolean,
    isShortCenteredBlock: Boolean = false
): Pair<List<MushafPositionedAtom>, Float> {
    if (lineClusters.isEmpty()) return emptyList<MushafPositionedAtom>() to 1f

    val clusterGapCount = (lineClusters.size - 1).coerceAtLeast(0)
    var totalClustersWidth = 0f
    for (c in lineClusters) {
        totalClustersWidth += c.totalWidthPx
    }
    val naturalLineWidth = totalClustersWidth + clusterGapCount * baseSpacePx

    val shouldCenter = isCenteredShortPage || isShortCenteredBlock
    val shouldJustify = !shouldCenter &&
        clusterGapCount > 0 &&
        !isShortSurahEndLine

    var scaleX = 1f
    val interClusterGapPx: Float
    var cursorX: Float

    if (naturalLineWidth > lineWidthPx && naturalLineWidth > 0f) {
        // Slight compression so overflowing lines (e.g. manual large font slider) never clip
        val minTotalWithTightGap = totalClustersWidth + clusterGapCount * (baseSpacePx * 0.30f)
        if (minTotalWithTightGap <= lineWidthPx && clusterGapCount > 0) {
            interClusterGapPx = (lineWidthPx - totalClustersWidth) / clusterGapCount
            scaleX = 1f
        } else {
            interClusterGapPx = baseSpacePx * 0.30f
            scaleX = (lineWidthPx / minTotalWithTightGap).coerceIn(0.84f, 1f)
        }
        val renderedWidth = (totalClustersWidth + clusterGapCount * interClusterGapPx) * scaleX
        cursorX = if (shouldCenter) (lineWidthPx + renderedWidth) * 0.5f else lineWidthPx
    } else if (shouldJustify) {
        val rawGap = (lineWidthPx - totalClustersWidth) / clusterGapCount
        // Strict guard against extreme justification gaps on sparse 4-5 word lines
        val maxReasonableGap = baseSpacePx * 2.6f
        if (rawGap <= maxReasonableGap && naturalLineWidth >= lineWidthPx * 0.68f) {
            interClusterGapPx = rawGap
            cursorX = lineWidthPx
        } else {
            interClusterGapPx = baseSpacePx
            cursorX = lineWidthPx
        }
    } else if (shouldCenter) {
        interClusterGapPx = baseSpacePx
        cursorX = (lineWidthPx + naturalLineWidth) * 0.5f
    } else {
        interClusterGapPx = baseSpacePx
        cursorX = lineWidthPx
    }

    val positioned = ArrayList<MushafPositionedAtom>(lineClusters.size * 2)
    for (cIdx in lineClusters.indices) {
        val cluster = lineClusters[cIdx]
        for (aIdx in cluster.atoms.indices) {
            val mAtom = cluster.atoms[aIdx]
            val drawnW = mAtom.widthPx * scaleX
            val xRight = cursorX
            val xLeft = cursorX - drawnW
            positioned.add(
                MushafPositionedAtom(
                    raw = mAtom.raw,
                    xLeft = xLeft,
                    xRight = xRight,
                    yTop = rowTopY,
                    yBottom = rowBottomY
                )
            )
            cursorX = xLeft
            if (aIdx < cluster.intraGapsPx.size) {
                cursorX -= cluster.intraGapsPx[aIdx] * scaleX
            }
        }
        if (cIdx < clusterGapCount) {
            cursorX -= interClusterGapPx * scaleX
        }
    }
    return positioned to scaleX
}

/**
 * Off-main-thread exact 15-line Madinah Mushaf layout engine.
 * - Pre-computes balanced Knuth-Plass-style DP line breaks and per-word X coordinates.
 * - Justifies EVERY full line from line 1 through line 15 flush edge-to-edge (leaving only
 *   genuinely short surah-ending lines < 45% width naturally right-aligned, and ceremonial
 *   pages 1–2 / short end-of-Juz-Amma pages centered).
 * - Uses bold KFGQPC text metrics (`isFakeBoldText = true` + micro-stroke) so rendered glyphs
 *   never clip or overflow.
 * - Reserves exact inline width for the large multi-colored Rub' Al-Hizb Canvas star.
 */
private fun computeAndCacheMushafCanvasLayout(
    context: Context,
    pageNumber: Int,
    verses: List<OfflineVerse>,
    widthPx: Int,
    heightPx: Int,
    fontOffsetHalfSteps: Int
): MushafCanvasPageLayout {
    val safeW = widthPx.coerceAtLeast(100)
    val safeH = heightPx.coerceAtLeast(100)
    val cacheKey = MushafCanvasLayoutKey(pageNumber, safeW, safeH, fontOffsetHalfSteps)
    mushafCanvasLayoutCache[cacheKey]?.let { return it }

    val rawGroups = getOrBuildRawSurahGroups(pageNumber, verses)
    if (rawGroups.isEmpty()) {
        return MushafCanvasPageLayout(
            pageNumber = pageNumber,
            widthPx = safeW,
            heightPx = safeH,
            fontOffsetHalfSteps = fontOffsetHalfSteps,
            fontSizePx = 40f,
            rowHeightPx = safeH / 15f,
            isCenteredShortPage = false,
            slots = emptyList()
        )
    }

    val dm = context.resources.displayMetrics
    val density = dm.density.coerceAtLeast(1f)
    val scaledDensity = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1f, dm).coerceAtLeast(density)
    val reservedHeaderSlots = rawGroups.sumOf { (if (it.hasBanner) 1 else 0) + (if (it.hasBasmalah) 1 else 0) }
    val totalRawWords = rawGroups.sumOf { it.rawClusters.size }
    val isCenteredShortPage = (pageNumber <= 2) ||
        (totalRawWords <= 40) ||
        (reservedHeaderSlots >= 6 && totalRawWords <= 72)

    val verticalSafePadPx = (4f * density)
    val usableHeightPx = (safeH - verticalSafePadPx).coerceAtLeast(safeH * 0.8f)
    val targetTotalRows = 15
    val standardRowHeightPx = usableHeightPx / targetTotalRows.toFloat()
    val targetTextLines = (targetTotalRows - reservedHeaderSlots).coerceAtLeast(1)
    val fontOffsetSp = fontOffsetHalfSteps * 0.5f

    val maxFontPxByRow = standardRowHeightPx * 0.56f
    val maxSp = when {
        pageNumber <= 2 -> (maxFontPxByRow / scaledDensity).coerceIn(18f, 27.5f)
        isCenteredShortPage -> (maxFontPxByRow / scaledDensity).coerceIn(20f, 30.0f)
        else -> (maxFontPxByRow / scaledDensity).coerceIn(16f, 29.0f)
    }
    val minSp = 10.5f

    fun measureAllGroupsAt(candidateSp: Float): Pair<List<List<MushafAtomCluster>>, Float> {
        val fontPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, candidateSp, dm)
        val wordPaint = createBoldMushafWordPaint(context, fontPx)
        val rosettePaint = createMushafRosettePaint(context, fontPx)
        val rubStarW = fontPx * 1.36f
        val baseSpace = (wordPaint.measureText(" ") * 0.95f).coerceAtLeast(fontPx * 0.20f)
        val measured = rawGroups.map { g ->
            measureGroupClusters(g, wordPaint, rosettePaint, rubStarW, baseSpace)
        }
        return measured to baseSpace
    }

    fun greedyLineTotalAt(candidateSp: Float): Int {
        val (measuredGroups, baseSpace) = measureAllGroupsAt(candidateSp)
        var total = 0
        for (clusters in measuredGroups) {
            total += greedyPackClustersIntoLines(clusters, safeW.toFloat(), baseSpace).size
        }
        return total
    }

    // Fast 10-step binary search for the largest font size that fits inside exact 15-line grid
    val autoFitSp = if (isCenteredShortPage) {
        var lo = minSp
        var hi = maxSp
        var best = lo
        val maxCenteredLines = if (pageNumber <= 2) 10 else targetTextLines
        if (greedyLineTotalAt(hi) <= maxCenteredLines) {
            best = hi
        } else {
            repeat(9) {
                val mid = (lo + hi) * 0.5f
                if (greedyLineTotalAt(mid) <= maxCenteredLines) {
                    best = mid
                    lo = mid
                } else {
                    hi = mid
                }
            }
        }
        best
    } else {
        var lo = minSp
        var hi = maxSp
        var best = lo
        if (greedyLineTotalAt(hi) <= targetTextLines) {
            best = hi
        } else {
            repeat(10) {
                val mid = (lo + hi) * 0.5f
                if (greedyLineTotalAt(mid) <= targetTextLines) {
                    best = mid
                    lo = mid
                } else {
                    hi = mid
                }
            }
        }
        best
    }

    val finalFontSp = if (fontOffsetHalfSteps == 0) {
        autoFitSp
    } else {
        (autoFitSp + fontOffsetSp).coerceIn(11f, 34f)
    }
    val finalFontPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, finalFontSp, dm)
    val wordPaint = createBoldMushafWordPaint(context, finalFontPx)
    val fm = wordPaint.fontMetrics
    val textCenterOffset = -(fm.ascent + fm.descent) * 0.5f
    val (measuredGroups, baseSpacePx) = measureAllGroupsAt(finalFontSp)

    val groupLinesList: List<List<List<MushafAtomCluster>>>
    if (!isCenteredShortPage && fontOffsetHalfSteps == 0) {
        val naturalCounts = IntArray(measuredGroups.size)
        val clusterCounts = IntArray(measuredGroups.size)
        for (i in measuredGroups.indices) {
            naturalCounts[i] = greedyPackClustersIntoLines(measuredGroups[i], safeW.toFloat(), baseSpacePx).size
            clusterCounts[i] = measuredGroups[i].size
        }
        val targetAlloc = allocateTargetLinesForGroups(naturalCounts, clusterCounts, targetTextLines)
        groupLinesList = measuredGroups.mapIndexed { idx, clusters ->
            val targetForGroup = targetAlloc[idx].coerceAtLeast(1)
            val dpLines = partitionClustersIntoExactLinesDp(
                clusters = clusters,
                maxLineWidthPx = safeW.toFloat(),
                baseSpacePx = baseSpacePx,
                targetLines = targetForGroup
            )
            // Keep greedy only if DP couldn't partition
            if (dpLines.isEmpty()) greedyPackClustersIntoLines(clusters, safeW.toFloat(), baseSpacePx) else dpLines
        }
    } else {
        groupLinesList = measuredGroups.map { clusters ->
            val greedy = greedyPackClustersIntoLines(clusters, safeW.toFloat(), baseSpacePx)
            if (isCenteredShortPage && greedy.size >= 2) {
                partitionClustersIntoExactLinesDp(
                    clusters = clusters,
                    maxLineWidthPx = safeW.toFloat(),
                    baseSpacePx = baseSpacePx,
                    targetLines = greedy.size
                )
            } else {
                greedy
            }
        }
    }

    val totalActualRows = reservedHeaderSlots + groupLinesList.sumOf { it.size }
    val rowHeightPx = when {
        isCenteredShortPage -> minOf(usableHeightPx / totalActualRows.coerceAtLeast(1), standardRowHeightPx * 1.24f)
        totalActualRows > 0 -> usableHeightPx / totalActualRows.toFloat()
        else -> standardRowHeightPx
    }
    val totalBlockHeightPx = totalActualRows * rowHeightPx
    val startY = if (isCenteredShortPage) {
        ((safeH - totalBlockHeightPx) * 0.5f).coerceAtLeast(0f)
    } else {
        verticalSafePadPx * 0.5f
    }

    val slots = ArrayList<MushafGridSlot>(totalActualRows)
    var curRow = 0
    for (gIdx in rawGroups.indices) {
        val rawGroup = rawGroups[gIdx]
        val groupLines = groupLinesList[gIdx]
        if (rawGroup.hasBanner) {
            val topY = startY + curRow * rowHeightPx
            slots.add(
                MushafGridSlot.BannerSlot(
                    rowTopY = topY,
                    rowBottomY = topY + rowHeightPx,
                    surahNameAr = rawGroup.firstVerse.surahNameAr,
                    revelationPlaceAr = rawGroup.firstVerse.revelationPlaceAr
                )
            )
            curRow++
        }
        if (rawGroup.hasBasmalah) {
            val topY = startY + curRow * rowHeightPx
            val botY = topY + rowHeightPx
            slots.add(
                MushafGridSlot.BasmalahSlot(
                    rowTopY = topY,
                    rowBottomY = botY,
                    baselineY = (topY + botY) * 0.5f + textCenterOffset
                )
            )
            curRow++
        }
        for (lIdx in groupLines.indices) {
            val lineClusters = groupLines[lIdx]
            val topY = startY + curRow * rowHeightPx
            val botY = topY + rowHeightPx
            val isLastLineOfGroup = (lIdx == groupLines.lastIndex)
            val naturalLineWidth = lineClusters.sumOf { it.totalWidthPx.toDouble() }.toFloat() +
                (lineClusters.size - 1).coerceAtLeast(0) * baseSpacePx
            val isShortSurahEndBlock = rawGroup.endsSurahOnPage &&
                groupLines.size <= 2 &&
                naturalLineWidth < safeW * 0.84f
            val isShortSurahEnd = isShortSurahEndBlock || (
                isLastLineOfGroup &&
                    rawGroup.endsSurahOnPage &&
                    naturalLineWidth < safeW * 0.70f
                )

            val (positionedAtoms, scaleX) = buildPositionedLineAtoms(
                lineClusters = lineClusters,
                lineWidthPx = safeW.toFloat(),
                baseSpacePx = baseSpacePx,
                rowTopY = topY,
                rowBottomY = botY,
                isCenteredShortPage = isCenteredShortPage,
                isShortSurahEndLine = isShortSurahEnd,
                isShortCenteredBlock = isShortSurahEndBlock
            )
            slots.add(
                MushafGridSlot.TextLineSlot(
                    rowTopY = topY,
                    rowBottomY = botY,
                    baselineY = (topY + botY) * 0.5f + textCenterOffset,
                    atoms = positionedAtoms,
                    textScaleX = scaleX
                )
            )
            curRow++
        }
    }

    val layout = MushafCanvasPageLayout(
        pageNumber = pageNumber,
        widthPx = safeW,
        heightPx = safeH,
        fontOffsetHalfSteps = fontOffsetHalfSteps,
        fontSizePx = finalFontPx,
        rowHeightPx = rowHeightPx,
        isCenteredShortPage = isCenteredShortPage,
        slots = slots
    )
    mushafCanvasLayoutCache[cacheKey] = layout
    return layout
}

private fun measureMushafGroupLineCount(
    text: String,
    textPaint: TextPaint,
    widthPx: Int
): Int {
    if (text.isEmpty() || widthPx <= 0) return 0
    val builder = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, widthPx)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setTextDirection(TextDirectionHeuristics.RTL)
        .setIncludePad(false)
        .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        builder.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
    }
    return builder.build().lineCount
}

/**
 * Fast 6-step bounded binary search using thread-safe Android StaticLayout.Builder with the
 * bundled KFGQPC Uthmanic Hafs typeface so every Mushaf page fits 100% inside the viewport
 * height with zero vertical scrolling and zero UI-thread lag during swipes.
 */
private fun computeAndCacheMushafPageFit(
    context: Context,
    pageNumber: Int,
    pageData: LightweightMushafPageData,
    versesCount: Int,
    textWrapWidthPx: Int,
    availableHeightPx: Int
): MushafPageFitResult {
    val isCenteredShortPage = (pageNumber <= 2 || versesCount <= 3)
    if (textWrapWidthPx <= 0 || availableHeightPx <= 0 || pageData.groups.isEmpty()) {
        return MushafPageFitResult(
            fontSizeSp = if (isCenteredShortPage) 24f else 20f,
            lineHeightMultiplier = if (isCenteredShortPage) 1.56f else 1.48f,
            isCenteredShortPage = isCenteredShortPage
        )
    }

    val cacheKey = MushafPageFitKey(pageNumber, textWrapWidthPx, availableHeightPx)
    mushafPageFitCache[cacheKey]?.let { return it }

    val dm = context.resources.displayMetrics
    val density = dm.density.coerceAtLeast(1f)
    val lineHeightMult = if (isCenteredShortPage) 1.56f else 1.48f
    val bannerHeightPx = 38f * density
    val groupGapPx = (if (isCenteredShortPage) 8f else 5f) * density
    val safeCushionPx = 10f * density
    val safeMaxHeightPx = (availableHeightPx - safeCushionPx).coerceAtLeast(availableHeightPx * 0.65f)

    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        typeface = getCachedMushafTypeface(context) ?: Typeface.DEFAULT
        fontFeatureSettings = QURAN_OPENTYPE_FONT_FEATURES
    }

    val groupPlainTexts = pageData.groups.map { it.text.text }
    val groupHeaders = pageData.groups.map { g ->
        val firstV = g.firstVerse
        val hasBanner = (firstV.ayahNumber == 1)
        val hasBasmalah = hasBanner && firstV.surahNumber != 1 && firstV.surahNumber != 9
        hasBanner to hasBasmalah
    }

    fun fitsHeight(candidateSp: Float): Boolean {
        val fontPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, candidateSp, dm)
        val lineHeightPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, candidateSp * lineHeightMult, dm)
        paint.textSize = fontPx
        var totalHeight = 0f
        for (i in pageData.groups.indices) {
            if (i > 0) totalHeight += groupGapPx
            val (hasBanner, hasBasmalah) = groupHeaders[i]
            if (hasBanner) {
                totalHeight += bannerHeightPx + groupGapPx
            }
            if (hasBasmalah) {
                totalHeight += TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    candidateSp * 0.92f * 1.44f,
                    dm
                ) + (2f * density)
            }
            val lines = measureMushafGroupLineCount(groupPlainTexts[i], paint, textWrapWidthPx)
            // Tiny 3% cushion prevents rare stacked harakat on dense lines from touching bounds
            totalHeight += lines * lineHeightPx * 1.03f
            if (totalHeight > safeMaxHeightPx) return false
        }
        // Reserve slight extra headroom once per page for top/bottom diacritics
        totalHeight += fontPx * 0.25f
        return totalHeight <= safeMaxHeightPx
    }

    var low = 11.0f
    var high = when {
        pageNumber <= 2 -> 27.0f
        isCenteredShortPage -> 31.0f
        else -> 28.5f
    }
    var best = low

    // Strictly bounded 6-step binary search (converges within ~0.27sp)
    if (fitsHeight(high)) {
        best = high
    } else {
        for (step in 0 until 6) {
            val mid = (low + high) * 0.5f
            if (fitsHeight(mid)) {
                best = mid
                low = mid
            } else {
                high = mid
            }
        }
    }

    // Round down to nearest 0.25sp so rendered Compose Text never rounds slightly over bounds
    val quantizedSp = (kotlin.math.floor(best * 4.0) / 4.0).toFloat().coerceIn(11.0f, 32.0f)
    return MushafPageFitResult(
        fontSizeSp = quantizedSp,
        lineHeightMultiplier = lineHeightMult,
        isCenteredShortPage = isCenteredShortPage
    ).also {
        mushafPageFitCache[cacheKey] = it
    }
}

/**
 * Builds a single plain AnnotatedString per Surah group using ONE clean inline KFGQPC ornate
 * ayah rosette glyph (`\u00A0` + PUA `U+FC00..U+FD1D`) with ZERO InlineTextContent composables,
 * ZERO doubled brackets, and base Quran ink color left unset so `Text(color = palette.quranInk)`
 * always applies the active Light/Dark ink color dynamically.
 */
private fun buildLightweightMushafGroupText(
    groupVerses: List<OfflineVerse>,
    palette: MushafColorPalette
): AnnotatedString {
    val divineNameColor = palette.divineName
    val waqfMarkColor = palette.waqfMark
    val ayahMarkerColor = palette.ayahMarker
    return buildAnnotatedString {
        for (verseIdx in groupVerses.indices) {
            if (verseIdx > 0) {
                append(" ")
            }
            val v = groupVerses[verseIdx]
            val tagKey = "${v.surahNumber}:${v.ayahNumber}"
            val parsedVerse = getOrCreateParsedMushafVerse(v.textAr)
            val totalWordsInAyah = parsedVerse.totalWordsInAyah
            val tokens = parsedVerse.tokens

            pushStringAnnotation(tag = "AYAH_TAP", annotation = tagKey)
            for (tokenIdx in tokens.indices) {
                if (tokenIdx > 0) {
                    append(" ")
                }
                val token = tokens[tokenIdx]
                if (token.leadingRubCount > 0) {
                    withStyle(SpanStyle(color = waqfMarkColor)) {
                        for (k in 0 until token.leadingRubCount) {
                            append("۞\u00A0")
                        }
                    }
                }
                if (token.wordPart.isNotEmpty()) {
                    val isSpokenWord = token.spokenWordIndex > 0
                    val currentWordKey = if (isSpokenWord) "$tagKey:${token.spokenWordIndex}" else ""
                    val accentColor = when {
                        token.isPureWaqfToken -> waqfMarkColor
                        token.isDivineName -> divineNameColor
                        else -> Color.Unspecified
                    }
                    if (isSpokenWord) {
                        pushStringAnnotation(
                            tag = "WORD_TAP",
                            annotation = "$currentWordKey|$totalWordsInAyah|${token.coreWord}"
                        )
                    }
                    if (accentColor != Color.Unspecified) {
                        withStyle(SpanStyle(color = accentColor)) {
                            append(token.wordPart)
                        }
                    } else {
                        append(token.wordPart)
                    }
                    if (isSpokenWord) {
                        pop()
                    }
                }
                if (token.hasSajda) {
                    withStyle(SpanStyle(color = divineNameColor)) {
                        append("\u00A0۩")
                    }
                }
            }
            // Non-breaking space + single authentic KFGQPC ornate ayah rosette (prevents orphan markers & overlap)
            withStyle(SpanStyle(color = ayahMarkerColor)) {
                append("\u00A0")
                append(mushafAyahRosetteGlyph(v.ayahNumber))
            }
            pop()
        }
    }
}

private fun getOrBuildLightweightMushafPage(
    pageNumber: Int,
    verses: List<OfflineVerse>,
    palette: MushafColorPalette
): LightweightMushafPageData {
    val key = LightweightPageCacheKey(pageNumber, palette.isNightMode)
    lightweightMushafPageCache[key]?.let { return it }

    val groups = ArrayList<LightweightSurahGroup>(2)
    var currentList = ArrayList<OfflineVerse>()
    var currentSurahNum = -1
    for (v in verses) {
        if (v.surahNumber != currentSurahNum) {
            if (currentList.isNotEmpty()) {
                groups.add(
                    LightweightSurahGroup(
                        firstVerse = currentList.first(),
                        verses = currentList,
                        text = buildLightweightMushafGroupText(
                            groupVerses = currentList,
                            palette = palette
                        )
                    )
                )
            }
            currentList = ArrayList()
            currentList.add(v)
            currentSurahNum = v.surahNumber
        } else {
            currentList.add(v)
        }
    }
    if (currentList.isNotEmpty()) {
        groups.add(
            LightweightSurahGroup(
                firstVerse = currentList.first(),
                verses = currentList,
                text = buildLightweightMushafGroupText(
                    groupVerses = currentList,
                    palette = palette
                )
            )
        )
    }

    val data = LightweightMushafPageData(
        pageNumber = pageNumber,
        isNightMode = palette.isNightMode,
        groups = groups
    )
    lightweightMushafPageCache[key] = data
    return data
}

private fun applyLightweightHighlights(
    baseText: AnnotatedString,
    versesInGroup: List<OfflineVerse>,
    palette: MushafColorPalette,
    bookmarkedSurah: String,
    bookmarkedAyah: Int,
    memorizedAyahKeys: Set<String>,
    focusedReadingVerseKey: String?,
    selectedVerse: OfflineVerse?,
    activeWordKey: String?,
    activeWordHighlightColor: Color
): AnnotatedString {
    val bookmarkedKey = if (bookmarkedAyah > 0 && bookmarkedSurah.isNotBlank()) {
        versesInGroup.firstOrNull {
            it.surahNameAr == bookmarkedSurah && it.ayahNumber == bookmarkedAyah
        }?.let { "${it.surahNumber}:${it.ayahNumber}" }
    } else null
    val selectedKey = selectedVerse?.let { "${it.surahNumber}:${it.ayahNumber}" }

    var needsHighlight = false
    for (v in versesInGroup) {
        val k = "${v.surahNumber}:${v.ayahNumber}"
        if (k == focusedReadingVerseKey ||
            k == selectedKey ||
            k == bookmarkedKey ||
            memorizedAyahKeys.contains(k) ||
            (activeWordKey != null && activeWordKey.startsWith("$k:"))
        ) {
            needsHighlight = true
            break
        }
    }
    if (!needsHighlight) return baseText

    val ayahAnns = baseText.getStringAnnotations("AYAH_TAP", 0, baseText.length)
    val wordAnns = if (activeWordKey != null) {
        baseText.getStringAnnotations("WORD_TAP", 0, baseText.length)
            .filter { it.item.startsWith("$activeWordKey|") }
    } else emptyList()

    return buildAnnotatedString {
        append(baseText)
        for (ann in ayahAnns) {
            val key = ann.item
            val isFocusedReading = (focusedReadingVerseKey == key)
            val isSelected = (selectedKey == key)
            val isBookmarked = (bookmarkedKey == key)
            val isMemorized = memorizedAyahKeys.contains(key)
            if (!isFocusedReading && !isSelected && !isBookmarked && !isMemorized) continue

            val bgHighlight = when {
                isFocusedReading -> palette.focusBg
                isSelected -> palette.selectedBg
                isBookmarked -> palette.bookmarkBg
                isMemorized -> palette.memorizedBg
                else -> Color.Transparent
            }
            if (bgHighlight != Color.Transparent) {
                addStyle(SpanStyle(background = bgHighlight), ann.start, ann.end)
            }
        }
        for (wAnn in wordAnns) {
            addStyle(
                SpanStyle(
                    color = palette.activeWordText,
                    background = activeWordHighlightColor
                ),
                wAnn.start,
                wAnn.end
            )
        }
    }
}

private data class InlineContentCacheKey(
    val fontSizeSp: Float,
    val isNightMode: Boolean,
    val rubInHizb: Int
)

private data class CachedInlineMaps(
    val inlineMap: Map<String, InlineTextContent>,
    val strokePlaceholderMap: Map<String, InlineTextContent>
)

private val mushafInlineMapsCache = createBoundedLruCache<InlineContentCacheKey, CachedInlineMaps>(24)

private fun getCachedMushafInlineMaps(
    fontSizeSp: Float,
    isNightMode: Boolean,
    rubInHizb: Int,
    juzNumber: Int
): CachedInlineMaps {
    val key = InlineContentCacheKey(fontSizeSp, isNightMode, rubInHizb)
    mushafInlineMapsCache[key]?.let { return it }
    val inlineMap = mushafInlineContent(
        fontSizeSp = fontSizeSp,
        isNightMode = isNightMode,
        rubInHizb = rubInHizb,
        juzNumber = juzNumber
    )
    val strokeMap = inlineMap.mapValues { (_, content) ->
        InlineTextContent(content.placeholder) { _ -> }
    }
    val cached = CachedInlineMaps(inlineMap, strokeMap)
    mushafInlineMapsCache[key] = cached
    return cached
}

@Composable
internal fun MushafPageContent(
    pageNumber: Int,
    verses: List<OfflineVerse>,
    isAyahByAyahMode: Boolean,
    fontScaleSp: Float,
    fontSliderOffsetSp: Float = 0f,
    showFontSizeSlider: Boolean = false,
    onViewportMeasured: (widthPx: Int, heightPx: Int) -> Unit = { _, _ -> },
    onToggleFontSizeSlider: () -> Unit = {},
    onFontSliderOffsetChange: (Float) -> Unit = {},
    fontZoomStep: Int = 0,
    pageCardColor: Color,
    textColor: Color,
    secondaryTextColor: Color,
    isNightMode: Boolean,
    isFullScreen: Boolean = false,
    onExitFullScreen: () -> Unit = {},
    onToggleFullScreen: () -> Unit = onExitFullScreen,
    onOpenSearch: () -> Unit = {},
    onPreviousPage: () -> Unit = {},
    onNextPage: () -> Unit = {},
    bookmarkedSurah: String,
    bookmarkedAyah: Int,
    memorizedAyahKeys: Set<String>,
    focusedReadingVerseKey: String? = null,
    activeWordKey: String? = null,
    activeWordHighlightColor: Color = Color.Transparent,
    selectedVerse: OfflineVerse?,
    onVerseClicked: (OfflineVerse) -> Unit,
    onVerseDoubleTapped: (OfflineVerse) -> Unit = onVerseClicked,
    onWordLongPressed: (surahNumber: Int, ayahNumber: Int, wordIndex1Based: Int, totalWordsInAyah: Int, wordText: String) -> Unit = { _, _, _, _, _ -> }
) {
    val firstVerse = verses.firstOrNull()
    val lastVerse = verses.lastOrNull()
    val surahName = firstVerse?.surahNameAr ?: ""
    val newRubVerseOnPage = remember(verses) {
        verses.firstOrNull { it.startsNewRub && !(it.surahNumber == 1 && it.ayahNumber == 1) }
    }
    val headerRubVerse = newRubVerseOnPage ?: firstVerse
    val juzNumber = lastVerse?.juz ?: firstVerse?.juz ?: (((pageNumber - 1) / 20) + 1).coerceIn(1, 30)
    val hizbNumber = headerRubVerse?.hizb ?: lastVerse?.hizb ?: firstVerse?.hizb ?: 1
    val currentRubInHizb = headerRubVerse?.rubInHizb ?: lastVerse?.rubInHizb ?: firstVerse?.rubInHizb ?: 1
    val headerRubNumber = ((hizbNumber - 1) * 4 + currentRubInHizb).coerceIn(1, 240)
    val headerRubFractionLabel = remember(currentRubInHizb) {
        rubFractionShortLabel(currentRubInHizb)
    }
    val hasNewRubOnPage = newRubVerseOnPage != null
    val hasSajdahOnPage = remember(verses) {
        verses.any { it.isSajda || SAJDAH_VERSE_KEYS.contains("${it.surahNumber}:${it.ayahNumber}") }
    }
    val westernPageNumber = remember(pageNumber) { pageNumber.toString() }

    val context = LocalContext.current
    val palette = remember(isNightMode) { buildMushafColorPalette(isNightMode) }
    val divineNameColor = palette.divineName
    val waqfMarkColor = palette.waqfMark
    val verseNumberInnerColor = if (isNightMode) Color.White else Color(0xFF6B4E00)
    val dividerColor = palette.divider
    val headerSurfaceColor = palette.chromeSurface

    // Enforce authentic RTL direction across Mushaf chrome, banners, Basmalah, and justified verses
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    // Flat, zero-elevation, zero-gradient page container for maximum swipe framerate on all devices
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.pageCard)
            .border(0.5.dp, dividerColor)
            .padding(
                horizontal = if (isFullScreen) 6.dp else 8.dp,
                vertical = if (isFullScreen) 3.dp else 5.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Flat Single-Row Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerSurfaceColor, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "سُورَةُ $surahName",
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = palette.accent,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "ج$juzNumber • ح$hizbNumber",
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    color = palette.secondaryInk,
                    maxLines = 1,
                    softWrap = false
                )

                val rubGoldColor = if (isNightMode) Color(0xFFD4AF37) else Color(0xFFB8860B)
                val rubBadgeBg = if (hasNewRubOnPage) {
                    rubGoldColor.copy(alpha = if (isNightMode) 0.22f else 0.14f)
                } else {
                    Color.Transparent
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .background(rubBadgeBg, RoundedCornerShape(6.dp))
                        .padding(horizontal = if (hasNewRubOnPage) 4.dp else 0.dp, vertical = 1.dp)
                ) {
                    if (hasNewRubOnPage) {
                        RubAlHizbStarIcon(
                            isNightMode = isNightMode,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Text(
                            text = "•",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = rubGoldColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Text(
                        text = "الربع $headerRubNumber ($headerRubFractionLabel)",
                        fontFamily = AmiriFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (hasNewRubOnPage) rubGoldColor else palette.secondaryInk,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (hasSajdahOnPage) {
                    Text(
                        text = "۩ سجدة",
                        fontFamily = AmiriFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = divineNameColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "aA",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (showFontSizeSlider || fontSliderOffsetSp != 0f) palette.activeTint else palette.iconTint,
                    modifier = Modifier
                        .clickable(onClick = onToggleFontSizeSlider)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .testTag("header_font_size_icon_button")
                )

                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "بحث",
                    tint = palette.iconTint,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onOpenSearch)
                        .padding(2.dp)
                        .testTag("header_search_icon_button")
                )

                Icon(
                    imageVector = if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    contentDescription = if (isFullScreen) "تصغير" else "ملء الشاشة",
                    tint = palette.iconTint,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { if (isFullScreen) onExitFullScreen() else onToggleFullScreen() }
                        .padding(2.dp)
                        .testTag("header_fullscreen_icon_button")
                )
            }
        }

        // 1A. Compact Font-Size Slider (only composed when toggled open)
        if (showFontSizeSlider) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .background(headerSurfaceColor, RoundedCornerShape(8.dp))
                    .border(0.8.dp, palette.borderAccent, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("mushaf_font_size_slider_panel"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedIconButton(
                        onClick = { onFontSliderOffsetChange((fontSliderOffsetSp - 1.5f).coerceIn(-6f, 14f)) },
                        border = BorderStroke(1.dp, palette.borderAccent),
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("mushaf_font_decrease_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "تصغير حجم الخط",
                            tint = palette.iconTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Slider(
                        value = fontSliderOffsetSp,
                        onValueChange = onFontSliderOffsetChange,
                        valueRange = -6f..14f,
                        steps = 39,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.activeTint,
                            activeTrackColor = palette.activeTint,
                            inactiveTrackColor = palette.divider
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .testTag("mushaf_font_size_slider")
                    )

                    Button(
                        onClick = { onFontSliderOffsetChange((fontSliderOffsetSp + 1.5f).coerceIn(-6f, 14f)) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.activeTint,
                            contentColor = if (isNightMode) palette.pageCard else Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("mushaf_font_increase_button")
                    ) {
                        Text(text = "تكبير +", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    IconButton(
                        onClick = { onFontSliderOffsetChange(0f) },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("mushaf_font_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "إعادة ضبط حجم الخط",
                            tint = if (fontSliderOffsetSp == 0f) palette.iconTint.copy(alpha = 0.4f) else palette.activeTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(3.dp))

        // 2. Main Single-Screen Exact 15-Line Justified Bold Mushaf Canvas (ZERO vertical scrolling, ZERO reflow on tap)
        if (!isAyahByAyahMode) {
            val density = LocalDensity.current
            val horizontalSafeInsetDp = 4.dp
            val horizontalSafeInsetPx = with(density) { horizontalSafeInsetDp.toPx().toInt() }.coerceAtLeast(4)
            val fontOffsetHalfSteps = (fontSliderOffsetSp * 2f).toInt()
            var lastValidLayout by remember(pageNumber) { mutableStateOf<MushafCanvasPageLayout?>(null) }

            BoxWithConstraints(
                modifier = Modifier
                    .widthIn(max = if (isFullScreen) 840.dp else 760.dp)
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
                    .testTag("mushaf_verses_viewport"),
                contentAlignment = Alignment.Center
            ) {
                val maxWidthPx = constraints.maxWidth
                val maxHeightPx = constraints.maxHeight
                val textWrapWidthPx = (maxWidthPx - horizontalSafeInsetPx * 2).coerceAtLeast(100)

                SideEffect {
                    if (textWrapWidthPx > 100 && maxHeightPx > 100) {
                        onViewportMeasured(textWrapWidthPx, maxHeightPx)
                    }
                }

                val cachedImmediate = remember(pageNumber, textWrapWidthPx, maxHeightPx, fontOffsetHalfSteps) {
                    getCachedMushafCanvasLayoutIfPresent(pageNumber, textWrapWidthPx, maxHeightPx, fontOffsetHalfSteps)
                }
                if (cachedImmediate != null && lastValidLayout !== cachedImmediate) {
                    SideEffect { lastValidLayout = cachedImmediate }
                }

                val computedLayout by produceState<MushafCanvasPageLayout?>(
                    initialValue = cachedImmediate ?: lastValidLayout,
                    key1 = pageNumber,
                    key2 = textWrapWidthPx,
                    key3 = maxHeightPx * 100 + (fontOffsetHalfSteps + 50)
                ) {
                    val hit = getCachedMushafCanvasLayoutIfPresent(pageNumber, textWrapWidthPx, maxHeightPx, fontOffsetHalfSteps)
                    if (hit != null) {
                        value = hit
                        lastValidLayout = hit
                    } else if (verses.isNotEmpty() && textWrapWidthPx > 100 && maxHeightPx > 100) {
                        // Keep previous cached layout visible cleanly for 1 frame while computing off the main thread
                        if (lastValidLayout != null) {
                            value = lastValidLayout
                        }
                        val appCtx = context.applicationContext
                        val newLayout = withContext(Dispatchers.Default) {
                            computeAndCacheMushafCanvasLayout(
                                context = appCtx,
                                pageNumber = pageNumber,
                                verses = verses,
                                widthPx = textWrapWidthPx,
                                heightPx = maxHeightPx,
                                fontOffsetHalfSteps = fontOffsetHalfSteps
                            )
                        }
                        value = newLayout
                        lastValidLayout = newLayout
                    }
                }

                val activeLayout = cachedImmediate ?: computedLayout ?: lastValidLayout
                if (activeLayout != null && activeLayout.slots.isNotEmpty()) {
                    val bookmarkedKey = remember(bookmarkedSurah, bookmarkedAyah, verses) {
                        if (bookmarkedAyah > 0 && bookmarkedSurah.isNotBlank()) {
                            verses.firstOrNull {
                                it.surahNameAr == bookmarkedSurah && it.ayahNumber == bookmarkedAyah
                            }?.let { "${it.surahNumber}:${it.ayahNumber}" }
                        } else null
                    }
                    val selectedKey = selectedVerse?.let { "${it.surahNumber}:${it.ayahNumber}" }
                    val wordPaint = remember(activeLayout.fontSizePx, context) {
                        createBoldMushafWordPaint(context, activeLayout.fontSizePx)
                    }
                    val rosettePaint = remember(activeLayout.fontSizePx, context) {
                        createMushafRosettePaint(context, activeLayout.fontSizePx)
                    }
                    val bannerTextSizePx = with(density) { 14.sp.toPx() }
                    val bannerPaint = remember(bannerTextSizePx, context) {
                        createSurahBannerPaint(context, bannerTextSizePx)
                    }
                    val basmalahPaint = remember(activeLayout.fontSizePx, context) {
                        createBoldMushafWordPaint(context, activeLayout.fontSizePx * 0.94f).apply {
                            textAlign = Paint.Align.CENTER
                        }
                    }

                    val currentLayoutRef by rememberUpdatedState(activeLayout)
                    val currentVersesRef by rememberUpdatedState(verses)
                    val currentOnVerseClicked by rememberUpdatedState(onVerseClicked)
                    val currentOnVerseDoubleTapped by rememberUpdatedState(onVerseDoubleTapped)
                    val currentOnWordLongPressed by rememberUpdatedState(onWordLongPressed)
                    val highlightCornerPx = with(density) { 5.dp.toPx() }
                    val bannerRadiusPx = with(density) { 6.dp.toPx() }
                    val bannerBorderPx = with(density) { 0.8.dp.toPx() }
                    val bannerVertInsetPx = with(density) { 3.dp.toPx() }
                    val tapSlopXPx = with(density) { 6.dp.toPx() }

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = horizontalSafeInsetDp)
                            .pointerInput(pageNumber) {
                                fun findAtomAt(offset: Offset): MushafPositionedAtom? {
                                    val layout = currentLayoutRef
                                    val scaleToLayoutX = if (size.width > 0 && layout.widthPx > 0) {
                                        layout.widthPx.toFloat() / size.width.toFloat()
                                    } else 1f
                                    val scaleToLayoutY = if (size.height > 0 && layout.heightPx > 0) {
                                        layout.heightPx.toFloat() / size.height.toFloat()
                                    } else 1f
                                    val y = offset.y * scaleToLayoutY
                                    val x = offset.x * scaleToLayoutX
                                    for (slot in layout.slots) {
                                        if (slot is MushafGridSlot.TextLineSlot && y >= slot.rowTopY && y <= slot.rowBottomY) {
                                            // Exact hit first
                                            for (atom in slot.atoms) {
                                                if (x >= atom.xLeft - tapSlopXPx && x <= atom.xRight + tapSlopXPx) {
                                                    return atom
                                                }
                                            }
                                            // Nearest atom on the same line fallback
                                            var nearest: MushafPositionedAtom? = null
                                            var minDist = Float.MAX_VALUE
                                            for (atom in slot.atoms) {
                                                val center = (atom.xLeft + atom.xRight) * 0.5f
                                                val d = kotlin.math.abs(x - center)
                                                if (d < minDist) {
                                                    minDist = d
                                                    nearest = atom
                                                }
                                            }
                                            return nearest
                                        }
                                    }
                                    return null
                                }

                                detectTapGestures(
                                    onTap = { tapOffset ->
                                        val atom = findAtomAt(tapOffset) ?: return@detectTapGestures
                                        val matched = currentVersesRef.find {
                                            it.surahNumber == atom.raw.surahNumber && it.ayahNumber == atom.raw.ayahNumber
                                        }
                                        if (matched != null) {
                                            currentOnVerseClicked(matched)
                                        }
                                    },
                                    onDoubleTap = { tapOffset ->
                                        val atom = findAtomAt(tapOffset) ?: return@detectTapGestures
                                        val matched = currentVersesRef.find {
                                            it.surahNumber == atom.raw.surahNumber && it.ayahNumber == atom.raw.ayahNumber
                                        }
                                        if (matched != null) {
                                            currentOnVerseDoubleTapped(matched)
                                        }
                                    },
                                    onLongPress = { longPressOffset ->
                                        val atom = findAtomAt(longPressOffset) ?: return@detectTapGestures
                                        val wKey = atom.raw.wordKey
                                        if (wKey.isNotEmpty() && atom.raw.coreWord.isNotBlank()) {
                                            val parts = wKey.split(":")
                                            val sNum = parts.getOrNull(0)?.toIntOrNull()
                                            val aNum = parts.getOrNull(1)?.toIntOrNull()
                                            val wIdx = parts.getOrNull(2)?.toIntOrNull()
                                            if (sNum != null && aNum != null && wIdx != null) {
                                                currentOnWordLongPressed(
                                                    sNum,
                                                    aNum,
                                                    wIdx,
                                                    atom.raw.totalWordsInAyah,
                                                    atom.raw.coreWord
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                    ) {
                        val layout = activeLayout
                        val canvasW = size.width
                        val canvasH = size.height
                        val layoutScaleX = if (layout.widthPx > 0) canvasW / layout.widthPx.toFloat() else 1f
                        val layoutScaleY = if (layout.heightPx > 0) canvasH / layout.heightPx.toFloat() else 1f
                        val xOffset = 0f
                        val quranInkArgb = palette.quranInk.toArgb()
                        val divineInkArgb = palette.divineName.toArgb()
                        val waqfInkArgb = palette.waqfMark.toArgb()
                        val ayahMarkerArgb = palette.ayahMarker.toArgb()
                        val activeWordTextArgb = palette.activeWordText.toArgb()
                        val accentArgb = palette.accent.toArgb()
                        val rubStarRadius = minOf(layout.fontSizePx * 0.64f, layout.rowHeightPx * 0.44f)
                        val bannerStarRadius = minOf(layout.rowHeightPx * 0.30f, 12.dp.toPx())
                        val highlightVertPad = (layout.rowHeightPx * 0.08f)

                        // Pass 1: Background highlight rectangles (ZERO reflow on tap/select/bookmark/word)
                        for (slot in layout.slots) {
                            if (slot !is MushafGridSlot.TextLineSlot) continue
                            val lineAtoms = slot.atoms
                            var i = 0
                            while (i < lineAtoms.size) {
                                val first = lineAtoms[i]
                                val key = first.raw.tagKey
                                val bgColor = when {
                                    focusedReadingVerseKey == key -> palette.focusBg
                                    selectedKey == key -> palette.selectedBg
                                    bookmarkedKey == key -> palette.bookmarkBg
                                    memorizedAyahKeys.contains(key) -> palette.memorizedBg
                                    else -> Color.Transparent
                                }
                                // Merge consecutive atoms of the same ayah into one smooth rounded highlight rect
                                var j = i
                                var minX = first.xLeft
                                var maxX = first.xRight
                                while (j + 1 < lineAtoms.size && lineAtoms[j + 1].raw.tagKey == key) {
                                    j++
                                    val nextA = lineAtoms[j]
                                    if (nextA.xLeft < minX) minX = nextA.xLeft
                                    if (nextA.xRight > maxX) maxX = nextA.xRight
                                }
                                if (bgColor != Color.Transparent) {
                                    drawRoundRect(
                                        color = bgColor,
                                        topLeft = Offset(minX * layoutScaleX + xOffset - 2f, (slot.rowTopY + highlightVertPad) * layoutScaleY),
                                        size = Size((maxX - minX) * layoutScaleX + 4f, ((slot.rowBottomY - slot.rowTopY - highlightVertPad * 2f) * layoutScaleY).coerceAtLeast(4f)),
                                        cornerRadius = CornerRadius(highlightCornerPx, highlightCornerPx)
                                    )
                                }
                                i = j + 1
                            }

                            if (activeWordKey != null) {
                                for (atom in lineAtoms) {
                                    if (atom.raw.wordKey == activeWordKey && activeWordHighlightColor != Color.Transparent) {
                                        drawRoundRect(
                                            color = activeWordHighlightColor,
                                            topLeft = Offset(atom.xLeft * layoutScaleX + xOffset - 3f, (slot.rowTopY + highlightVertPad) * layoutScaleY),
                                            size = Size((atom.xRight - atom.xLeft) * layoutScaleX + 6f, ((slot.rowBottomY - slot.rowTopY - highlightVertPad * 2f) * layoutScaleY).coerceAtLeast(4f)),
                                            cornerRadius = CornerRadius(highlightCornerPx, highlightCornerPx)
                                        )
                                    }
                                }
                            }
                        }

                        // Pass 2: Banners, Basmalah, Bold Quran text, Rosettes, and Multi-Colored Rub' Al-Hizb Stars
                        for (slot in layout.slots) {
                            when (slot) {
                                is MushafGridSlot.BannerSlot -> {
                                    val bTop = (slot.rowTopY + bannerVertInsetPx) * layoutScaleY
                                    val bHeight = ((slot.rowBottomY - slot.rowTopY - bannerVertInsetPx * 2f) * layoutScaleY).coerceAtLeast(18f)
                                    val bCenterY = bTop + bHeight * 0.5f
                                    drawRoundRect(
                                        color = headerSurfaceColor,
                                        topLeft = Offset(0f, bTop),
                                        size = Size(canvasW, bHeight),
                                        cornerRadius = CornerRadius(bannerRadiusPx, bannerRadiusPx)
                                    )
                                    drawRoundRect(
                                        color = palette.borderAccent,
                                        topLeft = Offset(0f, bTop),
                                        size = Size(canvasW, bHeight),
                                        cornerRadius = CornerRadius(bannerRadiusPx, bannerRadiusPx),
                                        style = Stroke(width = bannerBorderPx)
                                    )
                                    val starInsetX = bannerStarRadius + 10.dp.toPx()
                                    drawRubAlHizbStarOnCanvas(
                                        cx = starInsetX,
                                        cy = bCenterY,
                                        radius = bannerStarRadius,
                                        isNightMode = isNightMode
                                    )
                                    drawRubAlHizbStarOnCanvas(
                                        cx = canvasW - starInsetX,
                                        cy = bCenterY,
                                        radius = bannerStarRadius,
                                        isNightMode = isNightMode
                                    )
                                    drawIntoCanvas { c ->
                                        bannerPaint.color = accentArgb
                                        val bFm = bannerPaint.fontMetrics
                                        val bBaseY = bCenterY - (bFm.ascent + bFm.descent) * 0.5f
                                        c.nativeCanvas.drawText(
                                            "سُورَةُ ${slot.surahNameAr} • ${slot.revelationPlaceAr}",
                                            canvasW * 0.5f,
                                            bBaseY,
                                            bannerPaint
                                        )
                                    }
                                }

                                is MushafGridSlot.BasmalahSlot -> {
                                    drawIntoCanvas { c ->
                                        basmalahPaint.color = accentArgb
                                        c.nativeCanvas.drawText(
                                            "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ",
                                            canvasW * 0.5f,
                                            slot.baselineY * layoutScaleY,
                                            basmalahPaint
                                        )
                                    }
                                }

                                is MushafGridSlot.TextLineSlot -> {
                                    val starCenterY = (slot.rowTopY + slot.rowBottomY) * 0.5f * layoutScaleY
                                    val scaledBaselineY = slot.baselineY * layoutScaleY
                                    // Draw multi-colored Rub' Al-Hizb stars first
                                    for (atom in slot.atoms) {
                                        if (atom.raw.kind == MushafAtomKind.RUB_STAR) {
                                            val cx = (atom.xLeft + atom.xRight) * 0.5f * layoutScaleX + xOffset
                                            drawRubAlHizbStarOnCanvas(
                                                cx = cx,
                                                cy = starCenterY,
                                                radius = minOf(rubStarRadius, rubStarRadius * layoutScaleY),
                                                isNightMode = isNightMode
                                            )
                                        }
                                    }
                                    // Draw all words, sajda marks, and circular ayah rosettes on nativeCanvas
                                    drawIntoCanvas { c ->
                                        val nc = c.nativeCanvas
                                        wordPaint.textScaleX = slot.textScaleX * layoutScaleX
                                        rosettePaint.textScaleX = slot.textScaleX * layoutScaleX
                                        for (atom in slot.atoms) {
                                            if (atom.raw.kind == MushafAtomKind.RUB_STAR) continue
                                            val isActiveWord = activeWordKey != null && atom.raw.wordKey == activeWordKey
                                            val drawXRight = atom.xRight * layoutScaleX + xOffset
                                            if (atom.raw.kind == MushafAtomKind.ROSETTE) {
                                                rosettePaint.color = ayahMarkerArgb
                                                nc.drawText(atom.raw.text, drawXRight, scaledBaselineY, rosettePaint)
                                            } else {
                                                wordPaint.color = when {
                                                    isActiveWord -> activeWordTextArgb
                                                    atom.raw.inkRole == MushafInkRole.DIVINE -> divineInkArgb
                                                    atom.raw.inkRole == MushafInkRole.WAQF -> waqfInkArgb
                                                    else -> quranInkArgb
                                                }
                                                nc.drawText(atom.raw.text, drawXRight, scaledBaselineY, wordPaint)
                                            }
                                        }
                                        wordPaint.textScaleX = 1f
                                        rosettePaint.textScaleX = 1f
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
                // Ayah-by-Ayah Interactive Cards Mode on current page
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 736.dp)
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = verses,
                        key = { "${it.surahNumber}:${it.ayahNumber}" }
                    ) { v ->
                        val tagKey = "${v.surahNumber}:${v.ayahNumber}"
                        val isBookmarked = (bookmarkedSurah == v.surahNameAr && bookmarkedAyah == v.ayahNumber)
                        val isMemorized = memorizedAyahKeys.contains(tagKey)
                        val isFocusedReading = (focusedReadingVerseKey == tagKey)
                        val isSajdahVerse = v.isSajda || SAJDAH_VERSE_KEYS.contains(tagKey)

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onVerseClicked(v) }
                                .border(
                                    width = 1.2.dp,
                                    color = when {
                                        isFocusedReading -> if (isNightMode) Color(0xFF94A3B8) else Color(0xFFD4AF37)
                                        isBookmarked -> EmeraldGreen
                                        isMemorized -> GoldAccent
                                        else -> GoldBorder
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ),
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    isFocusedReading -> if (isNightMode) Color(0xFF1E3A5F).copy(alpha = 0.55f) else Color(0xFFFDF8E7)
                                    isNightMode -> Color(0xFF162A3F).copy(alpha = 0.55f)
                                    else -> Color(0xFFFFFFFF)
                                }
                            )
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "سورة ${v.surahNameAr} • الآية ${v.ayahNumber}",
                                        color = palette.accent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (v.startsNewRub && !(v.surahNumber == 1 && v.ayahNumber == 1)) {
                                            val rubAccent = rubFractionAccentColor(v.rubInHizb, isNightMode)
                                            Surface(
                                                color = rubAccent.copy(alpha = 0.14f),
                                                border = BorderStroke(0.9.dp, rubAccent),
                                                shape = RoundedCornerShape(50)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    RubAlHizbStarIcon(
                                                        isNightMode = isNightMode,
                                                        accentColor = rubAccent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = rubFractionLabel(v.rubInHizb, v.hizb),
                                                        color = rubAccent,
                                                        fontFamily = AmiriFontFamily,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                        if (isSajdahVerse) {
                                            Surface(
                                                color = divineNameColor.copy(alpha = 0.15f),
                                                border = BorderStroke(0.9.dp, divineNameColor),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    SajdahMihrabIcon(
                                                        isNightMode = isNightMode,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = "سجدة تلاوة",
                                                        color = divineNameColor,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        if (isBookmarked) {
                                            WaqfGreenRibbonBadge(
                                                modifier = Modifier
                                                    .width(14.dp)
                                                    .height(28.dp)
                                            )
                                        }
                                        if (isMemorized) {
                                            Surface(
                                                color = GoldAccent,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "محفوظة ✓",
                                                    color = RoyalNavyDark,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))

                                val clampedCardFontSp = fontScaleSp.coerceIn(20f, 34f)
                                val coloredAyahText = remember(
                                    v.textAr,
                                    isNightMode,
                                    clampedCardFontSp,
                                    isBookmarked,
                                    verseNumberInnerColor,
                                    activeWordKey,
                                    activeWordHighlightColor
                                ) {
                                    buildAnnotatedString {
                                        appendShamarlyColoredQuranText(
                                            rawText = v.textAr,
                                            baseTextColor = textColor,
                                            divineNameColor = divineNameColor,
                                            waqfColor = waqfMarkColor,
                                            bgHighlight = Color.Transparent,
                                            fontSizeSp = clampedCardFontSp,
                                            verseTagKey = tagKey,
                                            activeWordKey = activeWordKey,
                                            activeWordHighlightColor = activeWordHighlightColor,
                                            sajdaMarkColor = divineNameColor,
                                            rubInHizb = v.rubInHizb,
                                            endsJuz = v.endsJuz,
                                            juzNumber = v.juz
                                        )
                                        val markerColor = when {
                                            isNightMode -> Color.White
                                            isBookmarked -> EmeraldGreen
                                            else -> Color(0xFFB07D12)
                                        }
                                        withStyle(SpanStyle(color = markerColor)) {
                                            append(" ")
                                        }
                                        if (isBookmarked) {
                                            pushStringAnnotation(tag = "BOOKMARKED_AYAH_MARKER", annotation = tagKey)
                                        }
                                        withStyle(SpanStyle(color = markerColor)) {
                                            append(mushafAyahRosetteGlyph(v.ayahNumber))
                                        }
                                        if (isBookmarked) {
                                            pop()
                                        }
                                        if (v.endsJuz) {
                                            append(" ")
                                            appendInlineContent("JUZ_END_${v.juz}", "۞")
                                        }
                                    }
                                }

                                var ayahTextLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                                val currentColoredAyahText by rememberUpdatedState(coloredAyahText)
                                val currentOnVerseClickedCard by rememberUpdatedState(onVerseClicked)
                                val currentOnVerseDoubleTappedCard by rememberUpdatedState(onVerseDoubleTapped)
                                val currentOnWordLongPressedCard by rememberUpdatedState(onWordLongPressed)

                                Text(
                                    text = coloredAyahText,
                                    inlineContent = getCachedMushafInlineMaps(
                                        fontSizeSp = clampedCardFontSp,
                                        isNightMode = isNightMode,
                                        rubInHizb = v.rubInHizb,
                                        juzNumber = v.juz
                                    ).inlineMap,
                                    onTextLayout = { ayahTextLayout = it },
                                    style = TextStyle(
                                        fontFamily = MushafQuranFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = clampedCardFontSp.sp,
                                        lineHeight = (clampedCardFontSp * 1.78f).sp,
                                        fontFeatureSettings = QURAN_OPENTYPE_FONT_FEATURES,
                                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                                        lineHeightStyle = LineHeightStyle(
                                            alignment = LineHeightStyle.Alignment.Center,
                                            trim = LineHeightStyle.Trim.None
                                        ),
                                        textAlign = if (getOrCreateParsedMushafVerse(v.textAr).totalWordsInAyah <= 7) TextAlign.Right else TextAlign.Justify,
                                        textDirection = TextDirection.Rtl
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp)
                                        .drawWithContent {
                                            drawContent()
                                            val layout = ayahTextLayout ?: return@drawWithContent
                                            drawMushafWordOverlays(
                                                layout = layout,
                                                annotatedText = coloredAyahText,
                                                isNightMode = isNightMode,
                                                ribbonHeightFactor = 0.58f
                                            )
                                        }
                                        .pointerInput(v) {
                                            detectTapGestures(
                                                onTap = { currentOnVerseClickedCard(v) },
                                                onDoubleTap = { currentOnVerseDoubleTappedCard(v) },
                                                onLongPress = { longPressOffset ->
                                                    val layout = ayahTextLayout ?: return@detectTapGestures
                                                    val activeText = currentColoredAyahText
                                                    val charOffset = layout.getOffsetForPosition(longPressOffset)
                                                    val minSearch = (charOffset - 2).coerceAtLeast(0)
                                                    val maxSearch = (charOffset + 2).coerceAtMost(activeText.length)
                                                    val wordAnnotation = activeText.getStringAnnotations(
                                                        tag = "WORD_TAP",
                                                        start = charOffset,
                                                        end = charOffset
                                                    ).firstOrNull() ?: activeText.getStringAnnotations(
                                                        tag = "WORD_TAP",
                                                        start = minSearch,
                                                        end = maxSearch
                                                    ).firstOrNull()

                                                    if (wordAnnotation != null) {
                                                        val segments = wordAnnotation.item.split("|", limit = 3)
                                                        val keyParts = segments.getOrNull(0)?.split(":") ?: emptyList()
                                                        val sNum = keyParts.getOrNull(0)?.toIntOrNull()
                                                        val aNum = keyParts.getOrNull(1)?.toIntOrNull()
                                                        val wIdx = keyParts.getOrNull(2)?.toIntOrNull()
                                                        val totalW = segments.getOrNull(1)?.toIntOrNull() ?: 1
                                                        val wText = segments.getOrNull(2).orEmpty()
                                                        if (sNum != null && aNum != null && wIdx != null && wText.isNotBlank()) {
                                                            currentOnWordLongPressedCard(sNum, aNum, wIdx, totalW, wText)
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                )
                                if (v.tafsirMuyassar.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isNightMode) Color(0xFF0E1D2F).copy(alpha = 0.85f)
                                        else Color(0xFFF6F8FA),
                                        border = BorderStroke(0.8.dp, GoldBorder.copy(alpha = 0.55f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = "📖 التفسير الميسر:",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = palette.accent
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = v.tafsirMuyassar,
                                                fontSize = 16.5.sp,
                                                lineHeight = 26.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isNightMode) Color(0xFFFDF8EE) else Color(0xFF1F160A),
                                                textAlign = TextAlign.Right,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // 3. Flat Lightweight Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerSurfaceColor, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "‹ السابقة",
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = if (pageNumber > 1) palette.iconTint else palette.iconTint.copy(alpha = 0.35f),
                    modifier = Modifier
                        .clickable(enabled = pageNumber > 1) { onPreviousPage() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )

                Text(
                    text = "صفحة $westernPageNumber",
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = palette.accent
                )

                Text(
                    text = "التالية ›",
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = if (pageNumber < 604) palette.iconTint else palette.iconTint.copy(alpha = 0.35f),
                    modifier = Modifier
                        .clickable(enabled = pageNumber < 604) { onNextPage() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
    }

private fun rubFractionShortLabel(rubInHizb: Int): String = when (rubInHizb) {
    1 -> "بداية الحزب"
    2 -> "ربع الحزب"
    3 -> "نصف الحزب"
    4 -> "ثلاثة أرباع الحزب"
    else -> "ربع الحزب"
}

private fun rubFractionLabel(rubInHizb: Int, hizbNumber: Int): String {
    val hizbAr = toArabicIndicDigits(hizbNumber)
    return when (rubInHizb) {
        1 -> "بداية الحزب $hizbAr"
        2 -> "ربع الحزب $hizbAr"
        3 -> "نصف الحزب $hizbAr"
        4 -> "ثلاثة أرباع الحزب $hizbAr"
        else -> "الحزب $hizbAr"
    }
}

private fun rubFractionAccentColor(rubInHizb: Int, isNightMode: Boolean): Color = when (rubInHizb) {
    1 -> if (isNightMode) Color(0xFF34D399) else Color(0xFF067A4F) // بداية الحزب
    2 -> if (isNightMode) Color(0xFF38BDF8) else Color(0xFF0E7490) // ربع الحزب
    3 -> if (isNightMode) Color(0xFFFBBF24) else Color(0xFFB45309) // نصف الحزب
    4 -> if (isNightMode) Color(0xFFC084FC) else Color(0xFF6D28D9) // ثلاثة أرباع الحزب
    else -> if (isNightMode) GoldAccent else Color(0xFF0F5257)
}

private fun DrawScope.drawRubAlHizbStarOnCanvas(
    cx: Float,
    cy: Float,
    radius: Float,
    isNightMode: Boolean,
    accentColor: Color? = null
) {
    val rOuter = radius.coerceAtLeast(6f)
    val goldColor = if (isNightMode) Color(0xFFD4AF37) else Color(0xFFC89B2B)
    val amberLayer = accentColor ?: if (isNightMode) Color(0xFFC46210) else Color(0xFFB85D19)
    val innerCutout = if (isNightMode) Color(0xFF16232D) else Color(0xFFFFFFFF)

    fun drawOctagram(r: Float, color: Color) {
        val halfSide = r * 0.7071f
        val sq1 = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx - halfSide, cy - halfSide)
            lineTo(cx + halfSide, cy - halfSide)
            lineTo(cx + halfSide, cy + halfSide)
            lineTo(cx - halfSide, cy + halfSide)
            close()
        }
        drawPath(path = sq1, color = color)

        val sq2 = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, cy - r)
            lineTo(cx + r, cy)
            lineTo(cx, cy + r)
            lineTo(cx - r, cy)
            close()
        }
        drawPath(path = sq2, color = color)
    }

    drawOctagram(rOuter, goldColor)
    drawOctagram(rOuter * 0.78f, amberLayer)
    drawOctagram(rOuter * 0.54f, innerCutout)
    drawCircle(color = goldColor, radius = rOuter * 0.24f, center = Offset(cx, cy))
}

@Composable
private fun RubAlHizbStarIcon(
    isNightMode: Boolean,
    modifier: Modifier = Modifier,
    accentColor: Color? = null
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        drawRubAlHizbStarOnCanvas(
            cx = size.width * 0.5f,
            cy = size.height * 0.5f,
            radius = minOf(size.width, size.height) * 0.48f,
            isNightMode = isNightMode,
            accentColor = accentColor
        )
    }
}

/**
 * Traditional Madinah Mushaf Sajdah Mihrab / Arch Dome ornament (القبة والمحراب العثماني).
 */
@Composable
private fun SajdahMihrabIcon(
    isNightMode: Boolean,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val crimsonColor = if (isNightMode) Color(0xFFFF5A6E) else Color(0xFFC41E3A)
        val goldColor = if (isNightMode) Color(0xFFF5D06B) else Color(0xFFC8961E)
        val innerFill = if (isNightMode) Color(0xFF0D2137) else Color(0xFFFFFFFF)

        // Base pedestal bar
        drawLine(
            color = goldColor,
            start = androidx.compose.ui.geometry.Offset(w * 0.14f, h * 0.90f),
            end = androidx.compose.ui.geometry.Offset(w * 0.86f, h * 0.90f),
            strokeWidth = (h * 0.10f).coerceAtLeast(2f),
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )

        // Outer pointed Islamic mihrab dome arch
        val outerArch = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.20f, h * 0.86f)
            lineTo(w * 0.20f, h * 0.46f)
            quadraticBezierTo(w * 0.20f, h * 0.22f, cx, h * 0.12f)
            quadraticBezierTo(w * 0.80f, h * 0.22f, w * 0.80f, h * 0.46f)
            lineTo(w * 0.80f, h * 0.86f)
            close()
        }
        drawPath(path = outerArch, color = crimsonColor)

        // Inner arch cutout
        val innerArch = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.34f, h * 0.84f)
            lineTo(w * 0.34f, h * 0.50f)
            quadraticBezierTo(w * 0.34f, h * 0.33f, cx, h * 0.25f)
            quadraticBezierTo(w * 0.66f, h * 0.33f, w * 0.66f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.84f)
            close()
        }
        drawPath(path = innerArch, color = innerFill)

        // Central mihrab lamp dot + top finial crescent dot
        drawCircle(
            color = goldColor,
            radius = (minOf(w, h) * 0.11f).coerceAtLeast(2f),
            center = androidx.compose.ui.geometry.Offset(cx, h * 0.56f)
        )
        drawCircle(
            color = goldColor,
            radius = (minOf(w, h) * 0.08f).coerceAtLeast(1.5f),
            center = androidx.compose.ui.geometry.Offset(cx, h * 0.07f)
        )
    }
}

/**
 * Large, vividly colored inline Juz End ornamental medallion (علامة انتهاء الجزء).
 */
@Composable
private fun JuzEndOrnamentBadge(
    juzNumber: Int,
    isNightMode: Boolean,
    fontSizeSp: Float = 22f,
    modifier: Modifier = Modifier
) {
    val bg = if (isNightMode) Color(0xFF064E3B) else Color(0xFF066C46)
    val border = if (isNightMode) Color(0xFFF5D06B) else Color(0xFFD4AF37)
    val labelColor = if (isNightMode) Color(0xFFFDE68A) else Color(0xFFFFFFFF)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = bg,
        border = BorderStroke(1.3.dp, border)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp)
        ) {
            Text(
                text = "✦ جزء ${toArabicIndicDigits(juzNumber)} ✦",
                fontFamily = AmiriFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (fontSizeSp * 0.44f).coerceIn(9.5f, 15.5f).sp,
                color = labelColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun SurahOrnamentalBanner(
    surahNameAr: String,
    revelationPlaceAr: String,
    isNightMode: Boolean,
    onHeightMeasured: (Int) -> Unit = {}
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeightMeasured(it.height) }
            .padding(vertical = 2.dp),
        shape = RoundedCornerShape(10.dp),
        color = if (isNightMode) RoyalNavyDark else Color(0xFFF8F9FA),
        border = BorderStroke(1.2.dp, GoldAccent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RubAlHizbStarIcon(
                isNightMode = isNightMode,
                modifier = Modifier.size(28.dp)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "سُورَةُ $surahNameAr",
                    fontFamily = AmiriFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isNightMode) GoldAccent else Color(0xFF0F5257)
                )
                Text(
                    text = "(${revelationPlaceAr})",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isNightMode) Color.White.copy(alpha = 0.78f) else Color(0xFF4B5563)
                )
            }
            RubAlHizbStarIcon(
                isNightMode = isNightMode,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

private fun DrawScope.drawWaqfGreenRibbonOnCanvas(
    left: Float,
    top: Float,
    width: Float,
    height: Float
) {
    val w = width
    val h = height
    val cx = left + w * 0.5f

    val goldOuter = Color(0xFFD9B863)
    val goldBright = Color(0xFFE5C878)
    val emeraldDark = Color(0xFF065535)
    val emeraldMid = Color(0xFF0B6E45)
    val emeraldCore = Color(0xFF043D26)

    // 1. Vertical Green Ribbon Body with Swallowtail V-Notch at bottom
    val ribbonLeft = left + w * 0.24f
    val ribbonRight = left + w * 0.76f
    val ribbonTop = top + h * 0.24f
    val ribbonBottom = top + h * 0.96f
    val ribbonNotchY = top + h * 0.88f

    val outerRibbonPath = androidx.compose.ui.graphics.Path().apply {
        moveTo(ribbonLeft, ribbonTop)
        lineTo(ribbonRight, ribbonTop)
        lineTo(ribbonRight, ribbonBottom)
        lineTo(cx, ribbonNotchY)
        lineTo(ribbonLeft, ribbonBottom)
        close()
    }
    drawPath(path = outerRibbonPath, color = emeraldDark)

    val innerMargin = w * 0.055f
    val innerRibbonPath = androidx.compose.ui.graphics.Path().apply {
        moveTo(ribbonLeft + innerMargin, ribbonTop)
        lineTo(ribbonRight - innerMargin, ribbonTop)
        lineTo(ribbonRight - innerMargin, ribbonBottom - h * 0.02f)
        lineTo(cx, ribbonNotchY - h * 0.015f)
        lineTo(ribbonLeft + innerMargin, ribbonBottom - h * 0.02f)
        close()
    }
    drawPath(path = innerRibbonPath, color = emeraldMid)

    // 2. Top 8-Pointed Gold & Emerald Islamic Rosette Medallion
    val rosetteCenterY = top + h * 0.21f
    val rOuter = minOf(w * 0.46f, h * 0.20f)

    fun drawOctagramStar(radius: Float, color: Color) {
        val halfSide = radius * 0.7071f
        // Axis-aligned square
        val sq1 = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx - halfSide, rosetteCenterY - halfSide)
            lineTo(cx + halfSide, rosetteCenterY - halfSide)
            lineTo(cx + halfSide, rosetteCenterY + halfSide)
            lineTo(cx - halfSide, rosetteCenterY + halfSide)
            close()
        }
        drawPath(path = sq1, color = color)

        // 45-degree rotated diamond square
        val sq2 = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, rosetteCenterY - radius)
            lineTo(cx + radius, rosetteCenterY)
            lineTo(cx, rosetteCenterY + radius)
            lineTo(cx - radius, rosetteCenterY)
            close()
        }
        drawPath(path = sq2, color = color)
    }

    drawOctagramStar(rOuter, goldOuter)
    drawOctagramStar(rOuter * 0.82f, emeraldDark)
    drawOctagramStar(rOuter * 0.64f, goldBright)
    drawOctagramStar(rOuter * 0.46f, emeraldCore)
    drawOctagramStar(rOuter * 0.28f, goldOuter)
    drawOctagramStar(rOuter * 0.16f, emeraldMid)
}

@Composable
private fun WaqfGreenRibbonBadge(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        drawWaqfGreenRibbonOnCanvas(
            left = 0f,
            top = 0f,
            width = size.width,
            height = size.height
        )
    }
}


