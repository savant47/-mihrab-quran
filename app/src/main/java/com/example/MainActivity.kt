package com.example

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.LocalKhatmaStorage
import com.example.permissions.PermissionsOnboardingDialog
import com.example.permissions.PermissionsPreferences
import com.example.ui.screens.MainDashboardScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.KhatmaTheme
import com.example.ui.viewmodel.KhatmaUiState
import com.example.ui.viewmodel.KhatmaViewModel
import com.example.unlock.UnlockAyahOverlayService
import com.example.unlock.UnlockAyahPreferences
import com.example.update.AppUpdateState
import com.example.update.GitHubAppUpdateManager
import com.example.update.ReleaseNotesFormatter

data class MushafOpenRequest(
    val surahNumber: Int,
    val ayahNumber: Int,
    val pageNumber: Int,
    val nonce: Long = System.nanoTime()
)

class MainActivity : ComponentActivity() {

    private val khatmaViewModel: KhatmaViewModel by viewModels()
    private val pendingMushafOpenRequest = mutableStateOf<MushafOpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeMushafOpenIntent(intent)

        // Keep screen on while user is reading Quran
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (UnlockAyahPreferences.isEnabled(this) && PermissionsPreferences.isOverlayGranted(this)) {
            UnlockAyahOverlayService.startService(this)
        }

        setContent {
            KhatmaTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        AppNavigation(
                            khatmaViewModel = khatmaViewModel,
                            mushafOpenRequest = pendingMushafOpenRequest.value,
                            onConsumeMushafOpenRequest = { pendingMushafOpenRequest.value = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeMushafOpenIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        khatmaViewModel.reloadKhatmaStateFromDisk()
    }

    private fun consumeMushafOpenIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(UnlockAyahOverlayService.EXTRA_RESTART_UNLOCK_OVERLAY, false)) {
            intent.removeExtra(UnlockAyahOverlayService.EXTRA_RESTART_UNLOCK_OVERLAY)
            if (UnlockAyahPreferences.isEnabled(this) && PermissionsPreferences.isOverlayGranted(this)) {
                UnlockAyahOverlayService.startService(this)
            }
        }
        val surah = intent.getIntExtra(UnlockAyahOverlayService.EXTRA_OPEN_SURAH, -1)
        val ayah = intent.getIntExtra(UnlockAyahOverlayService.EXTRA_OPEN_AYAH, -1)
        val page = intent.getIntExtra(UnlockAyahOverlayService.EXTRA_OPEN_PAGE, -1)
        if (surah in 1..114 && ayah >= 1 && page in 1..604) {
            pendingMushafOpenRequest.value = MushafOpenRequest(surah, ayah, page)
            intent.removeExtra(UnlockAyahOverlayService.EXTRA_OPEN_SURAH)
            intent.removeExtra(UnlockAyahOverlayService.EXTRA_OPEN_AYAH)
            intent.removeExtra(UnlockAyahOverlayService.EXTRA_OPEN_PAGE)
        }
    }
}

@Composable
fun AppNavigation(
    khatmaViewModel: KhatmaViewModel,
    mushafOpenRequest: MushafOpenRequest? = null,
    onConsumeMushafOpenRequest: () -> Unit = {}
) {
    val context = LocalContext.current
    val localStorage = remember { LocalKhatmaStorage.getInstance(context) }

    val khatmaUiState by khatmaViewModel.uiState.collectAsState()
    val readingLogs by khatmaViewModel.readingLogs.collectAsState()
    val isGeneratingReflection by khatmaViewModel.isGeneratingReflection.collectAsState()
    val showCompletionDialog by khatmaViewModel.showCompletionDialog.collectAsState()
    val postLogReflectionDialogData by khatmaViewModel.postLogReflectionDialogData.collectAsState()

    var showSplashScreen by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(900)
        showSplashScreen = false
    }

    LaunchedEffect(Unit) {
        khatmaViewModel.observeUserData()
    }

    val updateState by GitHubAppUpdateManager.updateState.collectAsState()
    var dismissedUpdateTag by remember { mutableStateOf<String?>(null) }
    var showPermissionsWizard by remember { mutableStateOf(false) }
    LaunchedEffect(showSplashScreen) {
        if (!showSplashScreen) {
            if (PermissionsPreferences.shouldAutoShowWizard(context)) {
                showPermissionsWizard = true
            }
            if (GitHubAppUpdateManager.isAutoCheckEnabled(context) &&
                GitHubAppUpdateManager.updateState.value is AppUpdateState.Idle
            ) {
                GitHubAppUpdateManager.checkForUpdate(context)
            }
        }
    }

    if (showSplashScreen) {
        SplashScreen()
    } else {
        val kState = khatmaUiState
        val activeUser = (kState as? KhatmaUiState.Success)?.user
            ?: com.example.data.model.User(
                uid = "local_quran_reader",
                email = "",
                displayName = localStorage.guestUserFlow.value.displayName.ifBlank { "القارئ المبارك" },
                role = "user",
                currentKhatmaNumber = 1,
                currentSurah = "الفاتحة",
                currentAyah = 1,
                currentPage = 1,
                completedRubCount = 0,
                progressPercentage = 0.0
            )

        val activeTrack = (kState as? KhatmaUiState.Success)?.activeTrack ?: com.example.data.model.KhatmaTrack(
            trackId = "main",
            trackName = "الختمة الرئيسية",
            currentSurah = "الفاتحة",
            currentAyah = 1,
            currentPage = 1,
            completedRubCount = 0,
            progressPercentage = 0.0
        )

        val tracksList = (kState as? KhatmaUiState.Success)?.tracks ?: listOf(activeTrack)
        val activeMetrics = (kState as? KhatmaUiState.Success)?.metrics
            ?: com.example.data.QuranDataHelper.calculateMetrics(activeTrack.currentPage)
        val reflectionText = (kState as? KhatmaUiState.Success)?.latestReflection
            ?: "مرحباً بك في محرابي (إعداد آسر الشربيني). وِردُكَ.. خلوتُكَ.. ومحرابُك. أدخل وردك اليومي للبدء بالتدبر والدعاء."

        MainDashboardScreen(
            user = activeUser,
            activeTrack = activeTrack,
            tracks = tracksList,
            metrics = activeMetrics,
            latestReflection = reflectionText,
            readingLogs = readingLogs,
            isGeneratingReflection = isGeneratingReflection,
            showCompletionDialog = showCompletionDialog,
            postLogReflectionData = postLogReflectionDialogData,
            onDismissPostLogReflectionDialog = { khatmaViewModel.dismissPostLogReflectionDialog() },
            onSelectTrack = { trackId -> khatmaViewModel.selectTrack(trackId) },
            onCreateTrack = { name -> khatmaViewModel.createNewTrack(name) },
            onCreateFixedSurahTrack = { name, surahName, startPage ->
                khatmaViewModel.createNewFixedSurahTrack(name, surahName, startPage)
            },
            onDeleteTrack = { id -> khatmaViewModel.deleteTrack(id) },
            onRenameTrack = { id, name -> khatmaViewModel.renameTrack(id, name) },
            onAutoSaveStopPoint = { surah, ayah, page ->
                khatmaViewModel.autoSaveStopPointSilently(surah, ayah, page)
            },
            onSetKhatmahMarker = { surah, ayah, page ->
                khatmaViewModel.setKhatmahMarkerManually(surah, ayah, page)
            },
            onLogProgress = { surah, ayah, page, pagesRead ->
                khatmaViewModel.logReadingProgress(surah, ayah, page, pagesRead)
            },
            onStartNextKhatma = { khatmaViewModel.startNextKhatma() },
            onDismissCompletionDialog = { khatmaViewModel.dismissCompletionDialog() },
            externalOpenRequest = mushafOpenRequest,
            onConsumeExternalOpenRequest = onConsumeMushafOpenRequest
        )

        if (showPermissionsWizard) {
            PermissionsOnboardingDialog(onDismiss = { showPermissionsWizard = false })
        }

        val availableState = updateState as? AppUpdateState.Available
        if (availableState != null && dismissedUpdateTag != availableState.release.tagName) {
            val formattedNotes = remember(availableState.release.releaseNotes) {
                ReleaseNotesFormatter.formatAsDisplayText(availableState.release.releaseNotes)
            }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dismissedUpdateTag = availableState.release.tagName },
                title = {
                    androidx.compose.material3.Text("تحديث جديد متاح (${availableState.release.tagName})")
                },
                text = {
                    androidx.compose.foundation.layout.Column(
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                    ) {
                        androidx.compose.material3.Text(
                            "يتوفر إصدار أحدث من تطبيق محرابي على GitHub (${availableState.release.remoteVersionName}). هل تريد تنزيله وتثبيته الآن مع الحفاظ على بياناتك؟"
                        )
                        if (formattedNotes.isNotBlank()) {
                            androidx.compose.material3.Text(
                                text = "الجديد في هذا الإصدار:\n$formattedNotes",
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.Button(
                        onClick = {
                            dismissedUpdateTag = availableState.release.tagName
                            GitHubAppUpdateManager.downloadAndInstallUpdate(context, availableState.release)
                        }
                    ) {
                        androidx.compose.material3.Text("تحديث الآن")
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(
                        onClick = { dismissedUpdateTag = availableState.release.tagName }
                    ) {
                        androidx.compose.material3.Text("لاحقاً")
                    }
                }
            )
        }
    }
}



