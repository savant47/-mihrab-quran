package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    isFullScreen: Boolean = false,
    onToggleFullScreen: (Boolean) -> Unit = {},
    onAutoSaveStopBookmark: (surahName: String, ayahNumber: Int, pageNumber: Int) -> Unit = { _, _, _ -> },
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
        QuranAudioPlayerManager.initPreferences(context)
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

    val sharedTextMeasurer = rememberTextMeasurer(cacheSize = 64)
    val currentPage by remember(pagerState) { derivedStateOf { pagerState.currentPage + 1 } }
    var hasSettledInitialPage by remember(activeTrackId) { mutableStateOf(false) }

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
        quranPrefs.edit().putStringSet("memorized_ayahs_set", updated).apply()
        return added
    }

    // Floating Mini Popover above tapped Ayah (Play ▶️, Tafsir 🔎, Reciter/Repeat ⚙️, Stop Bookmark 🔖)
    var floatingPopoverVerse by remember { mutableStateOf<OfflineVerse?>(null) }
    // Full Tafsir Al-Muyassar Bottom Sheet (opened when user clicks 🔎 in the floating popover)
    var selectedVerseForSheet by remember { mutableStateOf<OfflineVerse?>(null) }
    var showAudioSettingsDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showSurahIndexDialog by remember { mutableStateOf(false) }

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

    // Pre-tokenize adjacent Mushaf pages off the main thread for instant page turns
    LaunchedEffect(currentPage, isDatabaseReady) {
        if (isDatabaseReady) {
            withContext(Dispatchers.Default) {
                for (offset in listOf(1, -1, 2, -2)) {
                    val targetP = (currentPage + offset).coerceIn(1, 604)
                    val verses = OfflineQuranDatabase.getVersesForPage(context, targetP)
                    prewarmMushafPageTokens(verses)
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

    // Helper that silently saves the current reading stop-point automatically
    fun persistAutoStopPoint(surahName: String, ayahNumber: Int, pageNumber: Int) {
        if (isFixedSurahWerd) {
            val lockedStartPage = initialPage.coerceIn(1, 604)
            bookmarkedPage = lockedStartPage
            quranPrefs.edit()
                .putInt("last_viewed_page_$activeTrackId", lockedStartPage)
                .putInt("last_read_page_$activeTrackId", lockedStartPage)
                .apply()
            return
        }
        bookmarkedSurah = surahName
        bookmarkedAyah = ayahNumber
        bookmarkedPage = pageNumber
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
        onAutoSaveStopBookmark(surahName, ayahNumber, pageNumber)
    }

    // Automatically save stop-point once pager settles (never mid-swipe to keep page turning jank-free)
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
            val settledVerses = OfflineQuranDatabase.getVersesForPage(context, settledPageNum)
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

    val pageBgColor = if (isNightMushafMode) Color(0xFF0B1520) else Color(0xFFF6F7F9)
    val pageCardColor = if (isNightMushafMode) Color(0xFF101F2E) else Color(0xFFFFFFFF)
    val textColor = if (isNightMushafMode) Color(0xFFF5EFE0) else Color(0xFF111111)
    val secondaryTextColor = if (isNightMushafMode) Color(0xFFB8C7D9) else Color(0xFF4B5563)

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
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .border(1.dp, GoldBorder, RoundedCornerShape(14.dp)),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                                        tint = if (currentPage > 1) GoldAccent else GoldAccent.copy(alpha = 0.3f)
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
                                        color = GoldAccent,
                                        fontSize = 15.sp
                                    )
                                    Text(
                                        text = "صفحة $currentPage من 604 • الجزء $currentJuz (حفظ تلقائي ✓)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EmeraldGreen,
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
                                        tint = if (currentPage < 604) GoldAccent else GoldAccent.copy(alpha = 0.3f)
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
                                    border = BorderStroke(1.dp, GoldBorder),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.List,
                                        contentDescription = "فهرس السور",
                                        tint = GoldAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "الفهرس",
                                        fontSize = 11.5.sp,
                                        color = GoldAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Search Ayahs Offline Button
                                OutlinedButton(
                                    onClick = { showSearchDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, GoldAccent),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = GoldAccent.copy(alpha = 0.12f)
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("open_quran_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "بحث في المصحف",
                                        tint = GoldAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "بحث",
                                        fontSize = 11.5.sp,
                                        color = GoldAccent,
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
                                    border = BorderStroke(1.dp, EmeraldGreen),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = EmeraldGreen.copy(alpha = 0.12f)
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("open_quran_audio_settings_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Headphones,
                                        contentDescription = "إعدادات القارئ والتحميل أوفلاين",
                                        tint = GoldAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "القارئ / تحميل",
                                        fontSize = 11.5.sp,
                                        color = GoldAccent,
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
                                        tint = GoldAccent,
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
                                        tint = if (showFontSizeSlider || fontSliderOffsetSp != 0f) EmeraldGreen else GoldAccent,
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
                                        tint = GoldAccent,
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
                                containerColor = RoyalNavyDark,
                                contentColor = EmeraldGreen
                            ),
                            border = BorderStroke(1.dp, GoldAccent),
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
                                tint = EmeraldGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "وضع ملء الشاشة",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldGreen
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
                    color = RoyalNavyDark,
                    border = BorderStroke(1.dp, EmeraldGreen),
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
                                    color = GoldAccent,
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
                                    color = EmeraldGreen,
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
                                    Icon(Icons.Default.SkipNext, contentDescription = "الآية السابقة", tint = GoldAccent)
                                }

                                IconButton(
                                    onClick = { QuranAudioPlayerManager.togglePlayPause() },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    if (audioPlaybackState.isLoading) {
                                        CircularProgressIndicator(
                                            color = GoldAccent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (audioPlaybackState.isPlaying) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled,
                                            contentDescription = "تشغيل / إيقاف مؤقت",
                                            tint = EmeraldGreen,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { QuranAudioPlayerManager.playNextAyah(context) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = "الآية التالية", tint = GoldAccent)
                                }

                                IconButton(
                                    onClick = { showAudioSettingsDialog = true },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.Settings, contentDescription = "إعدادات الصوت", tint = GoldAccent, modifier = Modifier.size(17.dp))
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

            // Subtle Non-Intrusive Word Pronunciation Status Pill (when long-pressing a single word)
            AnimatedVisibility(
                visible = activeWordPronunciation != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                activeWordPronunciation?.let { wordState ->
                    Surface(
                        color = Color(0xFFD1FAE5),
                        border = BorderStroke(1.2.dp, Color(0xFF10B981)),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                            .testTag("active_word_pronunciation_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = null,
                                tint = EmeraldGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "نطق الكلمة: «${wordState.wordText}» (${toArabicIndicDigits(wordState.currentIteration)}/${toArabicIndicDigits(wordState.totalIterations)})",
                                fontFamily = AmiriFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                color = Color(0xFF064E3B),
                                maxLines = 1,
                                softWrap = false
                            )
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "إيقاف نطق الكلمة",
                                tint = EmeraldGreen,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .clickable { QuranAudioPlayerManager.stopWordPronunciation() }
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

                    val activeWordHighlightColor = if (isNightMushafMode) {
                        Color(0xFF10B981).copy(alpha = 0.42f)
                    } else {
                        Color(0xFF34D399).copy(alpha = 0.45f)
                    }

                    MushafPageContent(
                        pageNumber = pageNum,
                        verses = versesOnThisPage,
                        textMeasurer = sharedTextMeasurer,
                        isAyahByAyahMode = isAyahByAyahMode,
                        fontScaleSp = fontScaleSp,
                        fontSliderOffsetSp = fontSliderOffsetSp,
                        showFontSizeSlider = showFontSizeSlider,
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
                            quranPrefs.edit()
                                .putFloat("mushaf_font_slider_offset_sp_v3", quantized)
                                .putFloat("mushaf_font_size_sp_v2", fontScaleSp)
                                .apply()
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
                                AppDiagnosticLogger.logMushaf("الانتقال للصفحة السابقة", "من $pageNum إلى ${pageNum - 1}")
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(pageNum - 2)
                                }
                            }
                        },
                        onNextPage = {
                            if (pageNum < 604) {
                                AppDiagnosticLogger.logMushaf("الانتقال للصفحة التالية", "من $pageNum إلى ${pageNum + 1}")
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
                            quranPrefs.edit()
                                .putString("focused_verse_key_$activeTrackId", clickedKey)
                                .apply()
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
                            quranPrefs.edit()
                                .putString("focused_verse_key_$activeTrackId", clickedKey)
                                .apply()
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
                            text = "توقف الختمة: موضع استكمال القراءة • حفظ للمراجعة: تتبع الآيات المحفوظة",
                            fontSize = 10.sp,
                            color = Color(0xFF5F4B32),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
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

    // Surah Index & Direct Page Jump Dialog
    if (showSurahIndexDialog) {
        var pageJumpInput by remember { mutableStateOf(currentPage.toString()) }
        var surahFilter by remember { mutableStateOf("") }

        val filteredSurahs = remember(surahFilter) {
            if (surahFilter.isBlank()) QuranDataHelper.surahs
            else QuranDataHelper.surahs.filter {
                it.nameArabic.contains(surahFilter.trim()) || it.number.toString() == surahFilter.trim()
            }
        }

        AlertDialog(
            onDismissRequest = { showSurahIndexDialog = false },
            title = {
                Text(
                    text = "فهرس السور والانتقال المباشر",
                    style = MaterialTheme.typography.titleLarge,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Quick Page Jump Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = pageJumpInput,
                            onValueChange = { pageJumpInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("رقم الصفحة (1-604)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val target = pageJumpInput.toIntOrNull()?.coerceIn(1, 604) ?: currentPage
                                coroutineScope.launch {
                                    pagerState.scrollToPage(target - 1)
                                }
                                showSurahIndexDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
                        ) {
                            Text("انتقال", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = surahFilter,
                        onValueChange = { surahFilter = it },
                        label = { Text("ابحث باسم السورة أو رقمها...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredSurahs) { surah ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        coroutineScope.launch {
                                            pagerState.scrollToPage((surah.startPage - 1).coerceIn(0, 603))
                                        }
                                        showSurahIndexDialog = false
                                    }
                                    .border(0.5.dp, GoldBorder, RoundedCornerShape(10.dp)),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = RoyalNavyDark,
                                            border = BorderStroke(0.5.dp, GoldAccent)
                                        ) {
                                            Text(
                                                text = "${surah.number}",
                                                color = GoldAccent,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = "سورة ${surah.nameArabic}",
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "عدد آياتها: ${surah.totalAyahs}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "صفحة ${surah.startPage}",
                                        color = EmeraldGreen,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSurahIndexDialog = false }) {
                    Text("إغلاق", color = GoldAccent)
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
                                            append("\u202F﴿${toArabicIndicDigits(v.ayahNumber)}﴾")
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

private sealed interface MushafRenderEntry {
    data class SurahHeader(val verse: OfflineVerse) : MushafRenderEntry
    data class BasmalahLine(
        val text: AnnotatedString,
        val strokeText: AnnotatedString = stripBackgroundsForStrokeOverlay(text)
    ) : MushafRenderEntry
    data class QuranVerseLine(
        val text: AnnotatedString,
        val groupVerses: List<OfflineVerse>,
        val centerShortEnd: Boolean,
        val strokeText: AnnotatedString = stripBackgroundsForStrokeOverlay(text)
    ) : MushafRenderEntry
}

private data class PageFitCacheKey(
    val pageNumber: Int,
    val textWrapWidthPx: Int,
    val availableHeightPx: Int,
    val effectiveSurahBannerPx: Int
)

private data class PageFitCacheValue(
    val autoFittedBaseSp: Float,
    val metrics: Triple<Int, Int, Float>
)

private data class PageBaseRenderCacheKey(
    val pageNumber: Int,
    val displayFontSp: Float,
    val textWrapWidthPx: Int,
    val availableHeightPx: Int,
    val isNightMode: Boolean
)

private data class PageBaseRenderCacheValue(
    val entries: List<MushafRenderEntry>,
    val displayMetrics: Triple<Int, Int, Float>
)

private data class InlineContentCacheKey(
    val fontSizeSp: Float,
    val isNightMode: Boolean,
    val rubInHizb: Int
)

private data class CachedInlineMaps(
    val inlineMap: Map<String, InlineTextContent>,
    val strokePlaceholderMap: Map<String, InlineTextContent>
)

private val mushafPageFitCache = createBoundedLruCache<PageFitCacheKey, PageFitCacheValue>(256)
private val mushafPageBaseRenderCache = createBoundedLruCache<PageBaseRenderCacheKey, PageBaseRenderCacheValue>(32)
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

private fun applyInteractiveHighlightsToEntries(
    baseEntries: List<MushafRenderEntry>,
    versesOnPage: List<OfflineVerse>,
    isNightMode: Boolean,
    bookmarkedSurah: String,
    bookmarkedAyah: Int,
    memorizedAyahKeys: Set<String>,
    focusedReadingVerseKey: String?,
    selectedVerse: OfflineVerse?,
    activeWordKey: String?,
    activeWordHighlightColor: Color
): List<MushafRenderEntry> {
    val bookmarkedKey = if (bookmarkedAyah > 0 && bookmarkedSurah.isNotBlank()) {
        versesOnPage.firstOrNull {
            it.surahNameAr == bookmarkedSurah && it.ayahNumber == bookmarkedAyah
        }?.let { "${it.surahNumber}:${it.ayahNumber}" }
    } else null

    val selectedKey = selectedVerse?.let { "${it.surahNumber}:${it.ayahNumber}" }

    var anyVerseHighlighted = false
    for (v in versesOnPage) {
        val k = "${v.surahNumber}:${v.ayahNumber}"
        if (k == focusedReadingVerseKey ||
            k == selectedKey ||
            k == bookmarkedKey ||
            memorizedAyahKeys.contains(k) ||
            (activeWordKey != null && activeWordKey.startsWith("$k:"))
        ) {
            anyVerseHighlighted = true
            break
        }
    }
    if (!anyVerseHighlighted) return baseEntries

    return baseEntries.map { entry ->
        if (entry !is MushafRenderEntry.QuranVerseLine) return@map entry
        val ayahAnns = entry.text.getStringAnnotations("AYAH_TAP", 0, entry.text.length)
        val wordAnns = if (activeWordKey != null) {
            entry.text.getStringAnnotations("WORD_TAP", 0, entry.text.length)
                .filter { it.item.startsWith("$activeWordKey|") }
        } else emptyList()

        val hasAyahMatch = ayahAnns.any { ann ->
            ann.item == focusedReadingVerseKey ||
                ann.item == selectedKey ||
                ann.item == bookmarkedKey ||
                memorizedAyahKeys.contains(ann.item)
        }
        if (!hasAyahMatch && wordAnns.isEmpty()) {
            return@map entry
        }

        val raw = entry.text.text
        val highlighted = buildAnnotatedString {
            append(entry.text)
            for (ann in ayahAnns) {
                val key = ann.item
                val isFocusedReading = (focusedReadingVerseKey == key)
                val isSelected = (selectedKey == key)
                val isBookmarked = (bookmarkedKey == key)
                val isMemorized = memorizedAyahKeys.contains(key)
                if (!isFocusedReading && !isSelected && !isBookmarked && !isMemorized) continue

                val bgHighlight = when {
                    isFocusedReading -> if (isNightMode) Color(0xFF1E3A5F).copy(alpha = 0.45f) else Color(0xFFF3E5AB).copy(alpha = 0.42f)
                    isSelected -> GoldAccent.copy(alpha = 0.22f)
                    isBookmarked -> if (isNightMode) EmeraldGreen.copy(alpha = 0.20f) else Color(0xFFD8F3DC).copy(alpha = 0.50f)
                    isMemorized -> GoldAccent.copy(alpha = 0.14f)
                    else -> Color.Transparent
                }
                if (bgHighlight != Color.Transparent) {
                    addStyle(SpanStyle(background = bgHighlight), ann.start, ann.end)
                }

                if (isBookmarked || isMemorized) {
                    val safeEnd = ann.end.coerceAtMost(raw.length)
                    for (idx in ann.start until safeEnd) {
                        if (isAyahRosetteStartChar(raw[idx])) {
                            val ornamentColor = when {
                                isNightMode -> Color.White
                                isBookmarked -> EmeraldGreen
                                else -> GoldAccent
                            }
                            val styleStart = if (idx > ann.start && raw[idx - 1] == ' ') idx - 1 else idx
                            addStyle(SpanStyle(color = ornamentColor), styleStart, idx + 1)
                            if (isBookmarked) {
                                addStringAnnotation(
                                    tag = "BOOKMARKED_AYAH_MARKER",
                                    annotation = key,
                                    start = idx,
                                    end = idx + 1
                                )
                            }
                            break
                        }
                    }
                }
            }
            for (wAnn in wordAnns) {
                addStyle(
                    SpanStyle(
                        color = Color(0xFF064E3B),
                        background = activeWordHighlightColor
                    ),
                    wAnn.start,
                    wAnn.end
                )
            }
        }
        entry.copy(
            text = highlighted,
            strokeText = stripBackgroundsForStrokeOverlay(highlighted)
        )
    }
}

private val MUSHAF_FRAME_GOLD_BRUSH = Brush.verticalGradient(
    colors = listOf(GoldAccent, GoldBorder, GoldAccent)
)
private val MUSHAF_SHAPE_10 = RoundedCornerShape(10.dp)
private val MUSHAF_SHAPE_14 = RoundedCornerShape(14.dp)
private val MUSHAF_SHAPE_12 = RoundedCornerShape(12.dp)
private val MUSHAF_SHAPE_9 = RoundedCornerShape(9.dp)
private val MUSHAF_SHAPE_7 = RoundedCornerShape(7.dp)

@Composable
internal fun MushafPageContent(
    pageNumber: Int,
    verses: List<OfflineVerse>,
    textMeasurer: TextMeasurer = rememberTextMeasurer(),
    isAyahByAyahMode: Boolean,
    fontScaleSp: Float,
    fontSliderOffsetSp: Float = 0f,
    showFontSizeSlider: Boolean = false,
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
    val juzNumber = lastVerse?.juz ?: firstVerse?.juz ?: (((pageNumber - 1) / 20) + 1).coerceIn(1, 30)
    val hizbNumber = lastVerse?.hizb ?: firstVerse?.hizb ?: 1
    val currentRubInHizb = lastVerse?.rubInHizb ?: firstVerse?.rubInHizb ?: 1
    val rubStartVersesOnPage = remember(verses) {
        verses.filter { it.startsNewRub && !(it.surahNumber == 1 && it.ayahNumber == 1) }
    }
    val juzStartVersesOnPage = remember(verses) {
        verses.filter { it.startsNewJuz && !(it.surahNumber == 1 && it.ayahNumber == 1) }
    }
    val juzEndVersesOnPage = remember(verses) {
        verses.filter { it.endsJuz }
    }
    val hasSajdahOnPage = remember(verses) {
        verses.any { it.isSajda || SAJDAH_VERSE_KEYS.contains("${it.surahNumber}:${it.ayahNumber}") }
    }
    // Use Western digits for page numbers and verse markers
    val westernPageNumber = remember(pageNumber) { pageNumber.toString() }

    val divineNameColor = if (isNightMode) Color(0xFFFF5A6E) else Color(0xFFC41E3A)
    val waqfMarkColor = if (isNightMode) Color(0xFF2DD4BF) else Color(0xFF047857)
    // Crisp white verse number in night mode, darker gold (#6B4E00) in light mode
    val verseNumberInnerColor = if (isNightMode) Color.White else Color(0xFF6B4E00)

    val topBarMilestoneInfo = remember(juzEndVersesOnPage, juzStartVersesOnPage, rubStartVersesOnPage, isNightMode) {
        when {
            juzEndVersesOnPage.isNotEmpty() -> {
                val v = juzEndVersesOnPage.first()
                val accent = if (isNightMode) Color(0xFF34D399) else Color(0xFF067A4F)
                "ختام ج ${toArabicIndicDigits(v.juz)}" to accent
            }
            juzStartVersesOnPage.isNotEmpty() -> {
                val v = juzStartVersesOnPage.first()
                val accent = if (isNightMode) Color(0xFF34D399) else Color(0xFF067A4F)
                "بداية ج ${toArabicIndicDigits(v.juz)}" to accent
            }
            rubStartVersesOnPage.isNotEmpty() -> {
                val v = rubStartVersesOnPage.first()
                val accent = rubFractionAccentColor(v.rubInHizb, isNightMode)
                rubFractionShortLabel(v.rubInHizb) to accent
            }
            else -> null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                horizontal = if (isFullScreen) 1.dp else 4.dp,
                vertical = if (isFullScreen) 1.dp else 1.5.dp
            )
            .then(
                if (isFullScreen) {
                    Modifier
                        .border(1.2.dp, GoldAccent.copy(alpha = 0.75f), MUSHAF_SHAPE_10)
                        .clip(MUSHAF_SHAPE_10)
                } else {
                    Modifier
                        .border(
                            width = 1.8.dp,
                            brush = MUSHAF_FRAME_GOLD_BRUSH,
                            shape = MUSHAF_SHAPE_14
                        )
                        .padding(2.dp)
                        .border(1.dp, GoldBorder, MUSHAF_SHAPE_12)
                        .clip(MUSHAF_SHAPE_12)
                }
            )
            .background(pageCardColor),
        contentAlignment = Alignment.TopCenter
    ) {
        // Reading column: minimal horizontal inset (~6-8dp total) to maximize Mushaf line width and default font size
        Column(
            modifier = Modifier
                .widthIn(max = if (isFullScreen) 840.dp else 760.dp)
                .fillMaxSize()
                .padding(
                    horizontal = if (isFullScreen) 2.dp else 4.dp,
                    vertical = if (isFullScreen) 1.dp else 1.5.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Compact Single-Row Header (Surah + Juz/Hizb + Inline Rub'/Juz Milestone + Sajdah + Controls)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.9.dp, GoldBorder, RoundedCornerShape(9.dp))
                    .background(
                        if (isNightMode) Color(0xFF162A3F).copy(alpha = 0.85f)
                        else Color(0xFFFAFBFD),
                        RoundedCornerShape(9.dp)
                    )
                    .padding(horizontal = if (isFullScreen) 5.dp else 7.dp, vertical = if (isFullScreen) 1.dp else 1.5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Right in RTL: Surah Name + Juz/Hizb + Inline Rub'/Juz Milestone + Sajdah badge
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "سُورَةُ $surahName",
                        fontFamily = AmiriFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isFullScreen) 12.5.sp else 13.sp,
                        color = if (isNightMode) GoldAccent else Color(0xFF0F5257),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    Text(
                        text = if (topBarMilestoneInfo != null || hasSajdahOnPage) {
                            "ج$juzNumber • ح$hizbNumber"
                        } else {
                            "الجزء $juzNumber • الحزب $hizbNumber"
                        },
                        fontFamily = AmiriFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = if (isNightMode) Color(0xFFE6F1FF) else Color(0xFF1F2937),
                        maxLines = 1,
                        softWrap = false
                    )

                    if (topBarMilestoneInfo != null) {
                        val (milestoneText, milestoneAccent) = topBarMilestoneInfo
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = milestoneAccent.copy(alpha = if (isNightMode) 0.18f else 0.12f),
                            border = BorderStroke(0.9.dp, milestoneAccent),
                            modifier = Modifier.testTag("header_rub_milestone_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                RubAlHizbStarIcon(
                                    isNightMode = isNightMode,
                                    accentColor = milestoneAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = milestoneText,
                                    fontFamily = AmiriFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                    color = milestoneAccent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (hasSajdahOnPage) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = divineNameColor.copy(alpha = 0.14f),
                            border = BorderStroke(0.9.dp, divineNameColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                SajdahMihrabIcon(
                                    isNightMode = isNightMode,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "سجدة",
                                    fontFamily = AmiriFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                    color = divineNameColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                // Left in RTL: Compact Controls for Font Size, Search, and Fullscreen
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = if (showFontSizeSlider || fontSliderOffsetSp != 0f) EmeraldGreen.copy(alpha = 0.15f) else Color.Transparent,
                        border = BorderStroke(0.8.dp, if (showFontSizeSlider || fontSliderOffsetSp != 0f) EmeraldGreen else GoldBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .clickable(onClick = onToggleFontSizeSlider)
                            .testTag("header_font_size_icon_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FormatSize,
                                contentDescription = "حجم الخط",
                                tint = if (showFontSizeSlider || fontSliderOffsetSp != 0f) EmeraldGreen else GoldAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "حجم الخط",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (showFontSizeSlider || fontSliderOffsetSp != 0f) EmeraldGreen else GoldAccent,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = Color.Transparent,
                        border = BorderStroke(0.8.dp, GoldBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .clickable(onClick = onOpenSearch)
                            .testTag("header_search_icon_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "بحث",
                                tint = GoldAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "بحث",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = GoldAccent,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = Color.Transparent,
                        border = BorderStroke(0.8.dp, GoldBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .clickable(onClick = { if (isFullScreen) onExitFullScreen() else onToggleFullScreen() })
                            .testTag("header_fullscreen_icon_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                contentDescription = if (isFullScreen) "خروج" else "ملء الشاشة",
                                tint = GoldAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isFullScreen) "تصغير" else "ملء",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = GoldAccent,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 1A. Compact Local Font-Size Slider & Quick Enlarge Controls (opened when tapping the aA icon button, saved locally)
            AnimatedVisibility(
                visible = showFontSizeSlider,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isNightMode) Color(0xFF162A3F) else Color(0xFFF8F9FA),
                    border = BorderStroke(1.dp, GoldAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 3.dp)
                        .testTag("mushaf_font_size_slider_panel")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedIconButton(
                                onClick = {
                                    onFontSliderOffsetChange((fontSliderOffsetSp - 1.5f).coerceIn(-6f, 14f))
                                },
                                border = BorderStroke(1.dp, GoldAccent),
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("mushaf_font_decrease_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "تصغير حجم الخط",
                                    tint = GoldAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Slider(
                                value = fontSliderOffsetSp,
                                onValueChange = onFontSliderOffsetChange,
                                valueRange = -6f..14f,
                                steps = 39,
                                colors = SliderDefaults.colors(
                                    thumbColor = EmeraldGreen,
                                    activeTrackColor = EmeraldGreen,
                                    inactiveTrackColor = GoldBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .testTag("mushaf_font_size_slider")
                            )

                            Button(
                                onClick = {
                                    onFontSliderOffsetChange((fontSliderOffsetSp + 1.5f).coerceIn(-6f, 14f))
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldGreen,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("mushaf_font_increase_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "تكبير حجم الخط",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "تكبير",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            IconButton(
                                onClick = { onFontSliderOffsetChange(0f) },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("mushaf_font_reset_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "إعادة ضبط حجم الخط",
                                    tint = if (fontSliderOffsetSp == 0f) GoldAccent.copy(alpha = 0.4f) else EmeraldGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Quick Preset Chips for instant 1-tap font enlargement
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val presets = listOf(
                                0f to "تلقائي (15 سطراً)",
                                2.5f to "كبير (+2.5)",
                                5.5f to "كبير جداً (+5.5)",
                                9.0f to "ضخم (+9)"
                            )
                            presets.forEach { (presetOffset, label) ->
                                val isPresetActive = kotlin.math.abs(fontSliderOffsetSp - presetOffset) < 0.4f
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isPresetActive) EmeraldGreen else Color.Transparent,
                                    border = BorderStroke(
                                        0.9.dp,
                                        if (isPresetActive) EmeraldGreen else GoldBorder
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onFontSliderOffsetChange(presetOffset) }
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPresetActive) Color.White else GoldAccent,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Main Verses Viewport:
            // - Current KFGQPC Madinah Mushaf Uthmani font with SemiBold + crisp 0.55px contour stroke thickening
            // - PlatformTextStyle(includeFontPadding = false) + 1.48x tight lineHeight to enlarge default font size
            // - Strict 15-line Auto-Fit with vertical scroll disabled in default mode (enabled only when user enlarges)
            if (!isAyahByAyahMode) {
                val surahGroups = remember(verses) {
                    val groups = mutableListOf<Pair<OfflineVerse, List<OfflineVerse>>>()
                    var currentList = mutableListOf<OfflineVerse>()
                    var currentSurahNum = -1
                    for (v in verses) {
                        if (v.surahNumber != currentSurahNum) {
                            if (currentList.isNotEmpty()) {
                                groups.add(Pair(currentList.first(), currentList))
                            }
                            currentList = mutableListOf(v)
                            currentSurahNum = v.surahNumber
                        } else {
                            currentList.add(v)
                        }
                    }
                    if (currentList.isNotEmpty()) {
                        groups.add(Pair(currentList.first(), currentList))
                    }
                    groups
                }

                val density = LocalDensity.current
                var measuredSurahBannerHeightPx by remember { mutableIntStateOf(0) }

                // Tight cohesive line spacing (1.48x) with includeFontPadding = false maximizes default font size without clipping harakat.
                val lineHeightMultiplier = 1.48f
                val horizontalSafeInsetDp = 4.dp

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clipToBounds()
                        .testTag("mushaf_verses_viewport"),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val availableWidthPx = constraints.maxWidth
                    val availableHeightPx = constraints.maxHeight
                    val horizontalSafeInsetPx = with(density) { horizontalSafeInsetDp.toPx().toInt() }.coerceAtLeast(6)
                    val textWrapWidthPx = (availableWidthPx - horizontalSafeInsetPx * 2).coerceAtLeast(100)
                    val blockVerticalPadPx = with(density) { 2.dp.toPx().toInt() }
                    val basmalahVerticalPadPx = with(density) { 2.dp.toPx().toInt() }
                    val topSafePadDp = 2.dp
                    val bottomSafePadDp = 3.dp
                    val verticalCushionPx = with(density) { (topSafePadDp + bottomSafePadDp + 3.dp).toPx().toInt() }
                    val defaultSurahBannerPx = with(density) { 46.dp.toPx().toInt() }
                    val effectiveSurahBannerPx = if (measuredSurahBannerHeightPx > 0) {
                        measuredSurahBannerHeightPx + blockVerticalPadPx
                    } else {
                        defaultSurahBannerPx
                    }

                    // Measure exact rendered Column height, total line count, and last-line fill ratio at candidateFontSp.
                    fun measurePageMetrics(candidateFontSp: Float): Triple<Int, Int, Float> {
                        if (availableWidthPx <= 0) return Triple(0, 0, 1f)
                        val candidateStyle = TextStyle(
                            fontFamily = MushafQuranFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = candidateFontSp.sp,
                            lineHeight = (candidateFontSp * lineHeightMultiplier).sp,
                            fontFeatureSettings = QURAN_OPENTYPE_FONT_FEATURES,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.None
                            ),
                            textAlign = TextAlign.Right,
                            textDirection = TextDirection.Rtl
                        )
                        val baseSingleLineH = textMeasurer.measure(
                            text = AnnotatedString("بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ ۝"),
                            style = candidateStyle,
                            maxLines = 1,
                            softWrap = false,
                            constraints = Constraints(maxWidth = Int.MAX_VALUE)
                        ).size.height
                        val waqfInlineLineH = textMeasurer.measure(
                            text = buildAnnotatedString {
                                append("بِسْمِ ")
                                withStyle(SpanStyle(fontSize = (candidateFontSp * 1.08f).sp, fontWeight = FontWeight.Normal)) {
                                    append("ۚ")
                                }
                            },
                            style = candidateStyle,
                            maxLines = 1,
                            softWrap = false,
                            constraints = Constraints(maxWidth = Int.MAX_VALUE)
                        ).size.height
                        val safeBaseLineH = maxOf(
                            baseSingleLineH,
                            with(density) { (candidateFontSp * lineHeightMultiplier).sp.toPx().toInt() }
                        )
                        val safeWaqfOrInlineLineH = maxOf(safeBaseLineH, waqfInlineLineH)

                        var totalHeight = 0
                        var totalLines = 0
                        var lastLineFillRatio = 1f
                        for ((firstV, groupVerses) in surahGroups) {
                            if (firstV.ayahNumber == 1) {
                                totalHeight += effectiveSurahBannerPx
                                totalLines += 1
                                if (firstV.surahNumber != 1 && firstV.surahNumber != 9) {
                                    val basmalahLayout = textMeasurer.measure(
                                        text = AnnotatedString("بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ"),
                                        style = candidateStyle.copy(textAlign = TextAlign.Center),
                                        constraints = Constraints(maxWidth = textWrapWidthPx)
                                    )
                                    totalHeight += basmalahLayout.size.height + basmalahVerticalPadPx + 1
                                    totalLines += basmalahLayout.lineCount
                                }
                            }
                            val groupAnnotated = buildMushafGroupAnnotatedText(
                                groupVerses = groupVerses,
                                fontSizeSp = candidateFontSp,
                                textColor = textColor,
                                divineNameColor = divineNameColor,
                                waqfMarkColor = waqfMarkColor,
                                isNightMode = isNightMode,
                                includeInteractiveAnnotations = false
                            )
                            val placeholders = extractInlinePlaceholdersForFont(groupAnnotated, candidateFontSp)
                            val groupLayout = textMeasurer.measure(
                                text = groupAnnotated,
                                style = candidateStyle,
                                placeholders = placeholders,
                                constraints = Constraints(maxWidth = textWrapWidthPx)
                            )
                            val rawStr = groupAnnotated.text
                            val lineCount = groupLayout.lineCount
                            for (lineIdx in 0 until lineCount) {
                                val lStart = groupLayout.getLineStart(lineIdx).coerceIn(0, rawStr.length)
                                val lEnd = groupLayout.getLineEnd(lineIdx, visibleEnd = true).coerceIn(lStart, rawStr.length)
                                var hasTallToken = false
                                for (idx in lStart until lEnd) {
                                    val ch = rawStr[idx]
                                    if (ch == '\uFFFD' || isUthmaniWaqfChar(ch)) {
                                        hasTallToken = true
                                        break
                                    }
                                }
                                totalHeight += (if (hasTallToken) safeWaqfOrInlineLineH else safeBaseLineH) + 1
                            }
                            if (lineCount > 0) {
                                val lastW = (groupLayout.getLineRight(lineCount - 1) - groupLayout.getLineLeft(lineCount - 1)).coerceAtLeast(0f)
                                lastLineFillRatio = (lastW / textWrapWidthPx.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            }
                            totalLines += lineCount
                        }
                        return Triple(totalHeight, totalLines, lastLineFillRatio)
                    }

                    // Binary-search largest font size (cached per page geometry so page turns never re-measure).
                    val fitCacheResult = remember(
                        pageNumber,
                        surahGroups,
                        textWrapWidthPx,
                        availableHeightPx,
                        effectiveSurahBannerPx
                    ) {
                        if (availableWidthPx <= 0 || availableHeightPx <= 0) {
                            val fallbackSp = (maxWidth.value * 0.058f).coerceIn(18f, 36f)
                            PageFitCacheValue(fallbackSp, Triple(0, 0, 1f))
                        } else {
                            val fitKey = PageFitCacheKey(
                                pageNumber = pageNumber,
                                textWrapWidthPx = textWrapWidthPx,
                                availableHeightPx = availableHeightPx,
                                effectiveSurahBannerPx = effectiveSurahBannerPx
                            )
                            mushafPageFitCache[fitKey] ?: run {
                                val stepSp = 0.25f
                                val safeMaxHeightPx = (availableHeightPx - verticalCushionPx)
                                    .coerceAtLeast(availableHeightPx / 2)
                                val isOpeningCeremonialPage = (pageNumber == 1 || pageNumber == 2)
                                val maxAutoFitCapSp = if (isOpeningCeremonialPage) 26.5f else 44.0f
                                val isStandardSinglePage = surahGroups.size == 1 &&
                                    surahGroups.none { it.first.ayahNumber == 1 } &&
                                    verses.size >= 4
                                val lastGroupVerses = surahGroups.lastOrNull()?.second
                                val lastVerseOnPage = lastGroupVerses?.lastOrNull()
                                val lastSurahTotalAyahs = lastVerseOnPage?.let {
                                    QuranDataHelper.getSurahByNumber(it.surahNumber)?.totalAyahs
                                } ?: Int.MAX_VALUE
                                val pageEndsSurah = lastVerseOnPage != null && lastVerseOnPage.ayahNumber >= lastSurahTotalAyahs

                                fun searchMaxFont(minSp: Float, maxSp: Float, maxLinesCap: Int?): Pair<Float, Triple<Int, Int, Float>>? {
                                    var lIdx = 0
                                    var hIdx = ((maxSp - minSp) / stepSp).toInt()
                                    var bestSp: Float? = null
                                    var bestMetrics: Triple<Int, Int, Float>? = null
                                    while (lIdx <= hIdx) {
                                        val midIdx = (lIdx + hIdx) / 2
                                        val candidate = minSp + midIdx * stepSp
                                        val metrics = measurePageMetrics(candidate)
                                        val fitsHeight = metrics.first <= safeMaxHeightPx
                                        val fitsLines = maxLinesCap == null || metrics.second <= maxLinesCap
                                        if (fitsHeight && fitsLines) {
                                            bestSp = candidate
                                            bestMetrics = metrics
                                            lIdx = midIdx + 1
                                        } else {
                                            hIdx = midIdx - 1
                                        }
                                    }
                                    return if (bestSp != null && bestMetrics != null) bestSp to bestMetrics else null
                                }

                                val capped15Match = if (isStandardSinglePage) {
                                    searchMaxFont(minSp = 12.0f, maxSp = maxAutoFitCapSp, maxLinesCap = 15)
                                } else {
                                    null
                                }

                                var chosenMetrics: Triple<Int, Int, Float>? = null
                                val tuned15Sp = capped15Match?.let { (bestSp, bestMetrics) ->
                                    val (_, bestLines, bestFill) = bestMetrics
                                    chosenMetrics = bestMetrics
                                    if (!pageEndsSurah && bestFill < 0.78f) {
                                        var best15GoodSp: Float? = null
                                        var best15Metrics: Triple<Int, Int, Float>? = null
                                        var best14GoodSp: Float? = null
                                        var best14Metrics: Triple<Int, Int, Float>? = null
                                        var highestFillSp = bestSp
                                        var highestFill = bestFill
                                        var highestFillLines = bestLines
                                        var highestFillMetrics = bestMetrics

                                        for (stepDown in 1..12) {
                                            val candSp = (bestSp - stepDown * stepSp).coerceAtLeast(12.0f)
                                            val m = measurePageMetrics(candSp)
                                            val (cH, cLines, cFill) = m
                                            if (cH <= safeMaxHeightPx && cLines <= 15) {
                                                if (cLines == 15 && cFill >= 0.76f && best15GoodSp == null) {
                                                    best15GoodSp = candSp
                                                    best15Metrics = m
                                                    break
                                                }
                                                if (cLines == 14 && cFill >= 0.80f && best14GoodSp == null) {
                                                    best14GoodSp = candSp
                                                    best14Metrics = m
                                                }
                                                if (cLines in 14..15) {
                                                    val betterFill = cFill > highestFill + 0.04f ||
                                                        (cLines == 15 && highestFillLines != 15 && cFill >= highestFill - 0.04f)
                                                    if (betterFill) {
                                                        highestFill = cFill
                                                        highestFillSp = candSp
                                                        highestFillLines = cLines
                                                        highestFillMetrics = m
                                                    }
                                                }
                                            }
                                        }
                                        when {
                                            best15GoodSp != null -> {
                                                chosenMetrics = best15Metrics
                                                best15GoodSp
                                            }
                                            best14GoodSp != null && bestFill < 0.70f -> {
                                                chosenMetrics = best14Metrics
                                                best14GoodSp
                                            }
                                            highestFill >= bestFill + 0.08f -> {
                                                chosenMetrics = highestFillMetrics
                                                highestFillSp
                                            }
                                            else -> bestSp
                                        }
                                    } else if (pageEndsSurah && bestLines == 15 && bestFill < 0.36f) {
                                        var chosenSp = bestSp
                                        var chosenFill = bestFill
                                        for (stepDown in 1..8) {
                                            val candSp = (bestSp - stepDown * stepSp).coerceAtLeast(12.0f)
                                            val m = measurePageMetrics(candSp)
                                            val (cH, cLines, cFill) = m
                                            if (cH <= safeMaxHeightPx && cLines <= 15) {
                                                if (cLines == 15 && cFill >= 0.48f) {
                                                    chosenSp = candSp
                                                    chosenMetrics = m
                                                    break
                                                } else if (cLines in 14..15 && cFill > chosenFill + 0.12f) {
                                                    chosenSp = candSp
                                                    chosenFill = cFill
                                                    chosenMetrics = m
                                                }
                                            }
                                        }
                                        chosenSp
                                    } else {
                                        bestSp
                                    }
                                }

                                val fallbackMatch = if (tuned15Sp == null) {
                                    searchMaxFont(minSp = 9.0f, maxSp = maxAutoFitCapSp, maxLinesCap = null)
                                } else {
                                    null
                                }

                                val tunedFallbackSp = fallbackMatch?.let { (bestSp, bestMetrics) ->
                                    val (_, bestLines, bestFill) = bestMetrics
                                    chosenMetrics = bestMetrics
                                    if (!isOpeningCeremonialPage && !pageEndsSurah && bestLines >= 6 && bestFill < 0.76f) {
                                        var chosenSp = bestSp
                                        var chosenFill = bestFill
                                        for (stepDown in 1..10) {
                                            val candSp = (bestSp - stepDown * stepSp).coerceAtLeast(10.0f)
                                            val m = measurePageMetrics(candSp)
                                            val (cH, cLines, cFill) = m
                                            if (cH <= safeMaxHeightPx && cLines >= (bestLines - 1).coerceAtLeast(1)) {
                                                if (cFill >= 0.76f) {
                                                    chosenSp = candSp
                                                    chosenMetrics = m
                                                    break
                                                }
                                                if (cFill > chosenFill + 0.10f) {
                                                    chosenSp = candSp
                                                    chosenFill = cFill
                                                    chosenMetrics = m
                                                }
                                            }
                                        }
                                        chosenSp
                                    } else {
                                        bestSp
                                    }
                                }

                                val finalSp = tuned15Sp ?: (tunedFallbackSp ?: 10.0f)
                                val finalMetrics = chosenMetrics ?: measurePageMetrics(finalSp)
                                PageFitCacheValue(finalSp, finalMetrics).also {
                                    mushafPageFitCache[fitKey] = it
                                }
                            }
                        }
                    }
                    val autoFittedBaseSp = fitCacheResult.autoFittedBaseSp

                    // Apply user's manual enlargement / reduction only when explicitly adjusted
                    val isUserEnlarged = fontSliderOffsetSp > 0f
                    val fittedFontSp = remember(autoFittedBaseSp, fontSliderOffsetSp) {
                        if (fontSliderOffsetSp == 0f) {
                            autoFittedBaseSp
                        } else {
                            (((autoFittedBaseSp + fontSliderOffsetSp) * 2f).toInt() / 2f)
                                .coerceIn(9.0f, 46.0f)
                        }
                    }

                    val displayFontSp = if (fontSliderOffsetSp != 0f) {
                        fittedFontSp
                    } else {
                        autoFittedBaseSp
                    }

                    val effectiveLineHeightSp = displayFontSp * lineHeightMultiplier
                    val visualBoldStrokePx = remember(displayFontSp, density) {
                        with(density) {
                            (displayFontSp * 0.025f).coerceIn(0.50f, 0.78f).dp.toPx()
                        }
                    }
                    val isOpeningCeremonialPage = (pageNumber == 1 || pageNumber == 2)
                    val cachedInlineMaps = remember(displayFontSp, isNightMode, currentRubInHizb, juzNumber) {
                        getCachedMushafInlineMaps(
                            fontSizeSp = displayFontSp,
                            isNightMode = isNightMode,
                            rubInHizb = currentRubInHizb,
                            juzNumber = juzNumber
                        )
                    }
                    val inlineContentMap = cachedInlineMaps.inlineMap
                    val strokePlaceholderInlineMap = cachedInlineMaps.strokePlaceholderMap

                    val baseWrapStyle = remember(displayFontSp, effectiveLineHeightSp) {
                        TextStyle(
                            fontFamily = MushafQuranFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = displayFontSp.sp,
                            lineHeight = effectiveLineHeightSp.sp,
                            fontFeatureSettings = QURAN_OPENTYPE_FONT_FEATURES,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.None
                            ),
                            textAlign = TextAlign.Right,
                            textDirection = TextDirection.Rtl
                        )
                    }

                    // Base justified line layout cached per (pageNumber, font, geometry, theme) — independent of selection/bookmark/audio changes.
                    val baseRenderData = remember(
                        pageNumber,
                        surahGroups,
                        textWrapWidthPx,
                        availableHeightPx,
                        isNightMode,
                        displayFontSp
                    ) {
                        val layoutCacheKey = if (availableWidthPx > 0 && availableHeightPx > 0) {
                            PageBaseRenderCacheKey(
                                pageNumber = pageNumber,
                                displayFontSp = displayFontSp,
                                textWrapWidthPx = textWrapWidthPx,
                                availableHeightPx = availableHeightPx,
                                isNightMode = isNightMode
                            )
                        } else null

                        val cached = layoutCacheKey?.let { mushafPageBaseRenderCache[it] }
                        if (cached != null) {
                            cached
                        } else {
                            val entries = mutableListOf<MushafRenderEntry>()
                            surahGroups.forEach { (firstV, groupVerses) ->
                                if (firstV.ayahNumber == 1) {
                                    entries.add(MushafRenderEntry.SurahHeader(firstV))
                                    if (firstV.surahNumber != 1 && firstV.surahNumber != 9) {
                                        val basmalahAnnotated = buildAnnotatedString {
                                            appendShamarlyColoredQuranText(
                                                rawText = "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ",
                                                baseTextColor = if (isNightMode) GoldAccent else Color(0xFF0F5257),
                                                divineNameColor = divineNameColor,
                                                waqfColor = waqfMarkColor,
                                                bgHighlight = Color.Transparent,
                                                fontSizeSp = displayFontSp
                                            )
                                        }
                                        entries.add(MushafRenderEntry.BasmalahLine(basmalahAnnotated))
                                    }
                                }

                                val annotatedGroupText = buildMushafGroupAnnotatedText(
                                    groupVerses = groupVerses,
                                    fontSizeSp = displayFontSp,
                                    textColor = textColor,
                                    divineNameColor = divineNameColor,
                                    waqfMarkColor = waqfMarkColor,
                                    isNightMode = isNightMode,
                                    includeInteractiveAnnotations = true
                                )

                                if (availableWidthPx <= 0) {
                                    entries.add(
                                        MushafRenderEntry.QuranVerseLine(
                                            text = annotatedGroupText,
                                            groupVerses = groupVerses,
                                            centerShortEnd = isOpeningCeremonialPage
                                        )
                                    )
                                } else {
                                    val groupPlaceholders = extractInlinePlaceholdersForFont(annotatedGroupText, displayFontSp)
                                    val wrappedLayout = textMeasurer.measure(
                                        text = annotatedGroupText,
                                        style = baseWrapStyle,
                                        placeholders = groupPlaceholders,
                                        constraints = Constraints(maxWidth = textWrapWidthPx)
                                    )
                                    val lastVerseInGroup = groupVerses.lastOrNull()
                                    val totalSurahAyahs = lastVerseInGroup?.let {
                                        QuranDataHelper.getSurahByNumber(it.surahNumber)?.totalAyahs
                                    } ?: Int.MAX_VALUE
                                    val endsSurah = lastVerseInGroup != null && lastVerseInGroup.ayahNumber >= totalSurahAyahs

                                    val totalWrappedLines = wrappedLayout.lineCount
                                    val targetLineW = (textWrapWidthPx - 2).toFloat().coerceAtLeast(80f)
                                    val maxAllowedW = textWrapWidthPx.toFloat()

                                    for (lineIdx in 0 until totalWrappedLines) {
                                        var lStart = wrappedLayout.getLineStart(lineIdx).coerceIn(0, annotatedGroupText.length)
                                        var lEnd = wrappedLayout.getLineEnd(lineIdx, visibleEnd = true).coerceIn(lStart, annotatedGroupText.length)
                                        val rawGroupStr = annotatedGroupText.text
                                        while (lStart < lEnd && rawGroupStr[lStart] == ' ') lStart++
                                        while (lEnd > lStart && rawGroupStr[lEnd - 1] == ' ') lEnd--

                                        if (lEnd > lStart) {
                                            val slicedLine = annotatedGroupText.subSequence(lStart, lEnd)
                                            val isLastLineOfGroup = (lineIdx == totalWrappedLines - 1)
                                            val naturalW = (wrappedLayout.getLineRight(lineIdx) - wrappedLayout.getLineLeft(lineIdx)).coerceAtLeast(0f)
                                            val shouldJustifyLine = if (isOpeningCeremonialPage) {
                                                false
                                            } else {
                                                when {
                                                    !isLastLineOfGroup -> true
                                                    !endsSurah -> naturalW >= textWrapWidthPx * 0.50f
                                                    else -> naturalW >= textWrapWidthPx * 0.62f
                                                }
                                            }
                                            val (justifiedLine, measuredNatW) = buildJustifiedMushafLine(
                                                lineBase = slicedLine,
                                                targetWidthPx = targetLineW,
                                                maxAllowableWidthPx = maxAllowedW,
                                                singleLineStyle = baseWrapStyle,
                                                inlineContentMap = inlineContentMap,
                                                textMeasurer = textMeasurer,
                                                density = density,
                                                shouldJustify = shouldJustifyLine
                                            )
                                            val centerShortEnd = isOpeningCeremonialPage || (
                                                isLastLineOfGroup && endsSurah && !shouldJustifyLine &&
                                                    measuredNatW < textWrapWidthPx * 0.45f
                                                )
                                            entries.add(
                                                MushafRenderEntry.QuranVerseLine(
                                                    text = justifiedLine,
                                                    groupVerses = groupVerses,
                                                    centerShortEnd = centerShortEnd
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            val computedMetrics = when {
                                availableWidthPx <= 0 || availableHeightPx <= 0 -> Triple(0, 0, 1f)
                                fontSliderOffsetSp == 0f -> fitCacheResult.metrics
                                else -> measurePageMetrics(displayFontSp)
                            }
                            PageBaseRenderCacheValue(entries, computedMetrics).also {
                                if (layoutCacheKey != null) {
                                    mushafPageBaseRenderCache[layoutCacheKey] = it
                                }
                            }
                        }
                    }

                    // Overlay transient highlights (bookmark, memorized, reading focus, active audio word) with zero re-wrapping.
                    val renderEntries = remember(
                        baseRenderData,
                        verses,
                        isNightMode,
                        bookmarkedSurah,
                        bookmarkedAyah,
                        memorizedAyahKeys,
                        focusedReadingVerseKey,
                        selectedVerse,
                        activeWordKey,
                        activeWordHighlightColor
                    ) {
                        applyInteractiveHighlightsToEntries(
                            baseEntries = baseRenderData.entries,
                            versesOnPage = verses,
                            isNightMode = isNightMode,
                            bookmarkedSurah = bookmarkedSurah,
                            bookmarkedAyah = bookmarkedAyah,
                            memorizedAyahKeys = memorizedAyahKeys,
                            focusedReadingVerseKey = focusedReadingVerseKey,
                            selectedVerse = selectedVerse,
                            activeWordKey = activeWordKey,
                            activeWordHighlightColor = activeWordHighlightColor
                        )
                    }

                    val displayMetrics = baseRenderData.displayMetrics

                    // Default mode: vertical scroll completely disabled (15-line fixed page).
                    // Vertical scroll activates ONLY when the user manually enlarges font beyond viewport capacity.
                    val needsVerticalScroll = isUserEnlarged &&
                        (availableHeightPx > 0 && displayMetrics.first > availableHeightPx)

                    val useEvenFullPageDistribution = !needsVerticalScroll && !isOpeningCeremonialPage && (
                        renderEntries.size >= 11 ||
                            surahGroups.size > 1 ||
                            (availableHeightPx > 0 && displayMetrics.first >= availableHeightPx * 0.65f)
                        )
                    val enlargedPageScrollState = rememberScrollState()

                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = if (isFullScreen) 840.dp else 760.dp)
                                .fillMaxSize()
                                .then(
                                    if (needsVerticalScroll) {
                                        Modifier
                                            .verticalScroll(enlargedPageScrollState)
                                            .padding(top = topSafePadDp, bottom = 22.dp)
                                    } else {
                                        Modifier
                                            .clipToBounds()
                                            .padding(top = topSafePadDp, bottom = bottomSafePadDp)
                                    }
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = when {
                                needsVerticalScroll -> Arrangement.spacedBy(2.dp)
                                isOpeningCeremonialPage -> Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
                                useEvenFullPageDistribution -> Arrangement.SpaceBetween
                                else -> Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
                            }
                        ) {
                            renderEntries.forEach { entry ->
                                when (entry) {
                                    is MushafRenderEntry.SurahHeader -> {
                                        SurahOrnamentalBanner(
                                            surahNameAr = entry.verse.surahNameAr,
                                            revelationPlaceAr = entry.verse.revelationPlaceAr,
                                            isNightMode = isNightMode,
                                            onHeightMeasured = { h ->
                                                if (h > 0 && h != measuredSurahBannerHeightPx) {
                                                    measuredSurahBannerHeightPx = h
                                                }
                                            }
                                        )
                                    }

                                    is MushafRenderEntry.BasmalahLine -> {
                                        val basmalahStyle = remember(baseWrapStyle) {
                                            baseWrapStyle.copy(textAlign = TextAlign.Center)
                                        }
                                        val basmalahStrokeStyle = remember(basmalahStyle, visualBoldStrokePx) {
                                            basmalahStyle.copy(
                                                drawStyle = Stroke(
                                                    width = visualBoldStrokePx,
                                                    join = StrokeJoin.Round
                                                )
                                            )
                                        }
                                        val basmalahStrokeText = entry.strokeText
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = horizontalSafeInsetDp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = entry.text,
                                                style = basmalahStyle,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Text(
                                                text = basmalahStrokeText,
                                                style = basmalahStrokeStyle,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }

                                    is MushafRenderEntry.QuranVerseLine -> {
                                        var lineLayoutResult by remember(entry.text) { mutableStateOf<TextLayoutResult?>(null) }
                                        val currentLineText by rememberUpdatedState(entry.text)
                                        val currentLineVerses by rememberUpdatedState(entry.groupVerses)
                                        val currentOnVerseClicked by rememberUpdatedState(onVerseClicked)
                                        val currentOnVerseDoubleTapped by rememberUpdatedState(onVerseDoubleTapped)
                                        val currentOnWordLongPressed by rememberUpdatedState(onWordLongPressed)
                                        val lineStyle = remember(baseWrapStyle, entry.centerShortEnd) {
                                            baseWrapStyle.copy(
                                                textAlign = if (entry.centerShortEnd) TextAlign.Center else TextAlign.Right
                                            )
                                        }
                                        val strokeLineStyle = remember(lineStyle, visualBoldStrokePx) {
                                            lineStyle.copy(
                                                drawStyle = Stroke(
                                                    width = visualBoldStrokePx,
                                                    join = StrokeJoin.Round
                                                )
                                            )
                                        }
                                        val strokeOverlayText = entry.strokeText

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = horizontalSafeInsetDp)
                                        ) {
                                            Text(
                                                text = entry.text,
                                                inlineContent = inlineContentMap,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Visible,
                                                onTextLayout = { lineLayoutResult = it },
                                                style = lineStyle,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .drawWithContent {
                                                        drawContent()
                                                        val layout = lineLayoutResult ?: return@drawWithContent
                                                        drawMushafWordOverlays(
                                                            layout = layout,
                                                            annotatedText = currentLineText,
                                                            isNightMode = isNightMode,
                                                            ribbonHeightFactor = 0.36f
                                                        )
                                                    }
                                                    .pointerInput(entry.groupVerses, entry.text) {
                                                        detectTapGestures(
                                                            onTap = { tapOffset ->
                                                                val layout = lineLayoutResult ?: return@detectTapGestures
                                                                val activeText = currentLineText
                                                                val charOffset = layout.getOffsetForPosition(tapOffset)
                                                                    .coerceIn(0, activeText.length)
                                                                activeText.getStringAnnotations(
                                                                    tag = "AYAH_TAP",
                                                                    start = (charOffset - 1).coerceAtLeast(0),
                                                                    end = (charOffset + 1).coerceAtMost(activeText.length)
                                                                ).firstOrNull()?.let { annotation ->
                                                                    val parts = annotation.item.split(":")
                                                                    val sNum = parts.getOrNull(0)?.toIntOrNull()
                                                                    val aNum = parts.getOrNull(1)?.toIntOrNull()
                                                                    val matched = currentLineVerses.find {
                                                                        it.surahNumber == sNum && it.ayahNumber == aNum
                                                                    }
                                                                    if (matched != null) {
                                                                        currentOnVerseClicked(matched)
                                                                    }
                                                                }
                                                            },
                                                            onDoubleTap = { tapOffset ->
                                                                val layout = lineLayoutResult ?: return@detectTapGestures
                                                                val activeText = currentLineText
                                                                val charOffset = layout.getOffsetForPosition(tapOffset)
                                                                    .coerceIn(0, activeText.length)
                                                                activeText.getStringAnnotations(
                                                                    tag = "AYAH_TAP",
                                                                    start = (charOffset - 1).coerceAtLeast(0),
                                                                    end = (charOffset + 1).coerceAtMost(activeText.length)
                                                                ).firstOrNull()?.let { annotation ->
                                                                    val parts = annotation.item.split(":")
                                                                    val sNum = parts.getOrNull(0)?.toIntOrNull()
                                                                    val aNum = parts.getOrNull(1)?.toIntOrNull()
                                                                    val matched = currentLineVerses.find {
                                                                        it.surahNumber == sNum && it.ayahNumber == aNum
                                                                    }
                                                                    if (matched != null) {
                                                                        currentOnVerseDoubleTapped(matched)
                                                                    }
                                                                }
                                                            },
                                                            onLongPress = { longPressOffset ->
                                                                val layout = lineLayoutResult ?: return@detectTapGestures
                                                                val activeText = currentLineText
                                                                val charOffset = layout.getOffsetForPosition(longPressOffset)
                                                                    .coerceIn(0, activeText.length)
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
                                                                        currentOnWordLongPressed(sNum, aNum, wIdx, totalW, wText)
                                                                    }
                                                                }
                                                            }
                                                        )
                                                    }
                                            )
                                            Text(
                                                text = strokeOverlayText,
                                                inlineContent = strokePlaceholderInlineMap,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Visible,
                                                style = strokeLineStyle,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (needsVerticalScroll && enlargedPageScrollState.canScrollForward) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isNightMode) Color(0xEE162A3F) else Color(0xEEFAF5E8),
                                border = BorderStroke(0.9.dp, GoldAccent),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 3.dp)
                                    .testTag("mushaf_scroll_hint")
                            ) {
                                Text(
                                    text = "مرّر للأسفل للمتابعة ⌄",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isNightMode) GoldAccent else Color(0xFF0F5257),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                )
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
                                        color = if (isNightMode) GoldAccent else Color(0xFF0F5257),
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
                                    inlineContent = mushafInlineContent(
                                        fontSizeSp = clampedCardFontSp,
                                        isNightMode = isNightMode,
                                        rubInHizb = v.rubInHizb,
                                        juzNumber = v.juz
                                    ),
                                    onTextLayout = { ayahTextLayout = it },
                                    style = TextStyle(
                                        fontFamily = MushafQuranFontFamily,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = clampedCardFontSp.sp,
                                        lineHeight = (clampedCardFontSp * 1.78f).sp,
                                        fontFeatureSettings = QURAN_OPENTYPE_FONT_FEATURES,
                                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                                        lineHeightStyle = LineHeightStyle(
                                            alignment = LineHeightStyle.Alignment.Center,
                                            trim = LineHeightStyle.Trim.None
                                        ),
                                        textAlign = TextAlign.Justify,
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
                                                color = if (isNightMode) GoldAccent else Color(0xFF0F5257)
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

            Spacer(modifier = Modifier.height(if (isFullScreen) 0.5.dp else 1.dp))

            // 3. Compact Pinned Ornamental Mushaf Bottom Page Number Medallion + Quick Page-Flip Arrows
            val footerBtnMinHeight = if (isFullScreen) 30.dp else 36.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 0.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Right in RTL: Previous Page Button
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isNightMode) Color(0xFF162A3F) else Color(0xFFFAFBFD),
                    border = BorderStroke(0.8.dp, GoldBorder),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = footerBtnMinHeight)
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = pageNumber > 1) { onPreviousPage() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (isFullScreen) 9.dp else 11.dp, vertical = if (isFullScreen) 2.dp else 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.NavigateNext,
                            contentDescription = "الصفحة السابقة",
                            tint = if (pageNumber > 1) GoldAccent else GoldAccent.copy(alpha = 0.35f),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "السابقة",
                            fontFamily = AmiriFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = if (isNightMode) GoldAccent else Color(0xFF1A1A1A)
                        )
                    }
                }

                // Center: Ornamental Page Number Medallion
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isNightMode) Color(0xFF162A3F) else Color(0xFFFAFBFD),
                    border = BorderStroke(1.1.dp, GoldAccent),
                    modifier = Modifier.defaultMinSize(minHeight = footerBtnMinHeight)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = if (isFullScreen) 12.dp else 14.dp, vertical = if (isFullScreen) 2.dp else 3.dp)
                    ) {
                        Text(
                            text = "━━ ۞ ﴿ $westernPageNumber ﴾ ۞ ━━",
                            fontFamily = AmiriFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (isNightMode) GoldAccent else Color(0xFF1A1A1A)
                        )
                    }
                }

                // Left in RTL: Next Page Button
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isNightMode) Color(0xFF162A3F) else Color(0xFFFAFBFD),
                    border = BorderStroke(0.8.dp, GoldBorder),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = footerBtnMinHeight)
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = pageNumber < 604) { onNextPage() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (isFullScreen) 9.dp else 11.dp, vertical = if (isFullScreen) 2.dp else 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "التالية",
                            fontFamily = AmiriFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = if (isNightMode) GoldAccent else Color(0xFF1A1A1A)
                        )
                        Icon(
                            imageVector = Icons.Default.NavigateBefore,
                            contentDescription = "الصفحة التالية",
                            tint = if (pageNumber < 604) GoldAccent else GoldAccent.copy(alpha = 0.35f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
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
    val goldColor = if (isNightMode) Color(0xFFF5D06B) else Color(0xFFC8961E)
    val emeraldOuter = accentColor ?: if (isNightMode) Color(0xFF10B981) else Color(0xFF066C46)
    val innerFill = if (isNightMode) Color(0xFF0D2137) else Color(0xFFFFFFFF)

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
    drawOctagram(rOuter * 0.80f, emeraldOuter)
    drawOctagram(rOuter * 0.56f, innerFill)
    drawCircle(color = goldColor, radius = rOuter * 0.25f, center = androidx.compose.ui.geometry.Offset(cx, cy))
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


