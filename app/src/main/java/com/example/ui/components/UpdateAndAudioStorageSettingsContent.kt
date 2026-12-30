package com.example.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.audio.ExternalSafAudioStorage
import com.example.audio.PublicQuranAudioStorage
import com.example.audio.QuranAudioPlayerManager
import com.example.data.local.AppDiagnosticLogger
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBorder
import com.example.update.AppUpdateState
import com.example.update.GitHubAppUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun UpdateAndAudioStorageSettingsContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val updateState by GitHubAppUpdateManager.updateState.collectAsState()
    val migrationState by ExternalSafAudioStorage.migrationState.collectAsState()
    val downloadStats by QuranAudioPlayerManager.downloadState.collectAsState()

    val installedSnapshot = remember { GitHubAppUpdateManager.getInstalledVersionSnapshot(context) }
    var repoInput by remember { mutableStateOf(GitHubAppUpdateManager.getConfiguredRepo(context)) }
    var autoCheckEnabled by remember { mutableStateOf(GitHubAppUpdateManager.isAutoCheckEnabled(context)) }

    var configuredFolderLabel by remember {
        mutableStateOf(ExternalSafAudioStorage.getConfiguredFolderLabel(context))
    }
    var hasExternalFolder by remember {
        mutableStateOf(ExternalSafAudioStorage.getConfiguredTreeUri(context) != null)
    }
    var hasPublicAudioPermission by remember {
        mutableStateOf(PublicQuranAudioStorage.hasPublicReadPermission(context))
    }
    val publicAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPublicAudioPermission = granted || PublicQuranAudioStorage.hasPublicReadPermission(context)
        PublicQuranAudioStorage.invalidateCache()
        QuranAudioPlayerManager.refreshOfflineStorageStats(context)
    }
    var internalSummary by remember { mutableStateOf(0 to 0L) }
    var deleteSourceAfterVerify by remember { mutableStateOf(true) }
    var migrationJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(migrationState.isMigrating, hasExternalFolder, configuredFolderLabel) {
        internalSummary = withContext(Dispatchers.IO) {
            ExternalSafAudioStorage.inspectInternalAudioSummary(context)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            val saved = ExternalSafAudioStorage.saveExternalFolderUri(context, treeUri)
            if (saved) {
                hasExternalFolder = true
                configuredFolderLabel = ExternalSafAudioStorage.getConfiguredFolderLabel(context)
                QuranAudioPlayerManager.refreshOfflineStorageStats(context)
                Toast.makeText(
                    context,
                    "تم تعيين مجلد الصوتيات الخارجي بنجاح ✓",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    context,
                    "تعذر منح صلاحية الوصول الدائمة للمجلد المحدد",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // =====================================================================
        // PART 1: GitHub Releases In-App Self-Updater
        // =====================================================================
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFDF8EC),
            border = BorderStroke(1.dp, GoldBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = EmeraldGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "التحديث الداخلي المباشر من GitHub",
                        fontFamily = AmiriFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.5.sp,
                        color = EmeraldGreen
                    )
                }

                Text(
                    text = "الإصدار المثبت: ${installedSnapshot.versionName} (Code ${installedSnapshot.versionCode}) • التوقيع: ${installedSnapshot.signingSha256Short}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A110B).copy(alpha = 0.78f)
                )

                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    label = { Text("مستودع GitHub (owner/repo أو الرابط)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("github_repo_input"),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val normalized = GitHubAppUpdateManager.setConfiguredRepo(
                                    context,
                                    repoInput.ifBlank { BuildConfig.GITHUB_UPDATE_REPO }
                                )
                                repoInput = normalized
                                Toast.makeText(context, "تم حفظ المستودع: $normalized", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = "حفظ المستودع",
                                tint = EmeraldGreen
                            )
                        }
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "فحص تلقائي عند فتح التطبيق",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF1A110B)
                    )
                    Switch(
                        checked = autoCheckEnabled,
                        onCheckedChange = { enabled ->
                            autoCheckEnabled = enabled
                            GitHubAppUpdateManager.setAutoCheckEnabled(context, enabled)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = EmeraldGreen
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val normalized = GitHubAppUpdateManager.setConfiguredRepo(context, repoInput)
                            repoInput = normalized
                            GitHubAppUpdateManager.checkForUpdate(context, normalized)
                        },
                        enabled = updateState !is AppUpdateState.Checking && updateState !is AppUpdateState.Downloading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldGreen,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .height(44.dp)
                            .testTag("check_github_update_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "التحقق من التحديثات",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val normalized = GitHubAppUpdateManager.setConfiguredRepo(context, repoInput)
                            repoInput = normalized
                            GitHubAppUpdateManager.openUrlInBrowser(
                                context,
                                "https://github.com/$normalized/releases"
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, GoldAccent),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent),
                        modifier = Modifier
                            .weight(0.85f)
                            .height(44.dp)
                    ) {
                        Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "المتصفح",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                when (val state = updateState) {
                    is AppUpdateState.Idle -> {
                        Text(
                            text = "اضغط «التحقق من التحديثات» لجلب أحدث نسخة APK من مستودعك وتثبيتها مباشرة.",
                            fontSize = 11.sp,
                            color = Color(0xFF1A110B).copy(alpha = 0.68f)
                        )
                    }

                    is AppUpdateState.Checking -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = EmeraldGreen
                            )
                            Text(
                                text = "جاري فحص أحدث إصدار من GitHub Releases...",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = EmeraldGreen
                            )
                        }
                    }

                    is AppUpdateState.UpToDate -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldGreen.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, EmeraldGreen.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "التطبيق محدث بالفعل لأحدث إصدار (${state.latestTag} • v${state.currentVersionName}) ✓",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldGreen,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    is AppUpdateState.Available -> {
                        val sizeMb = String.format(
                            Locale.US,
                            "%.1f MB",
                            state.release.apkSizeBytes.toFloat() / (1024f * 1024f)
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFF3E9D2),
                            border = BorderStroke(1.2.dp, GoldAccent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "🎉 يتوفر إصدار جديد: ${state.release.tagName} ($sizeMb)",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    color = EmeraldGreen
                                )
                                val formattedNotes = remember(state.release.releaseNotes) {
                                    com.example.update.ReleaseNotesFormatter.formatAsDisplayText(state.release.releaseNotes)
                                }
                                if (formattedNotes.isNotBlank()) {
                                    Text(
                                        text = formattedNotes,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        color = Color(0xFF1A110B).copy(alpha = 0.8f),
                                        maxLines = 8,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = {
                                        GitHubAppUpdateManager.downloadAndInstallUpdate(context, state.release)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldGreen,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .testTag("download_install_update_button")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "تنزيل وتثبيت التحديث الآن",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                        }
                    }

                    is AppUpdateState.Downloading -> {
                        val downloadedMb = String.format(Locale.US, "%.1f", state.downloadedBytes / (1024f * 1024f))
                        val totalMb = String.format(Locale.US, "%.1f", state.totalBytes / (1024f * 1024f))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { state.progressFraction },
                                modifier = Modifier.fillMaxWidth(),
                                color = EmeraldGreen
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "جاري تنزيل ${state.release.tagName}: $downloadedMb / $totalMb MB (${state.progressPercent}%)",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldGreen
                                )
                                TextButton(onClick = { GitHubAppUpdateManager.cancelActiveTask() }) {
                                    Text("إلغاء", color = Color(0xFF991B1B), fontSize = 11.5.sp)
                                }
                            }
                        }
                    }

                    is AppUpdateState.ReadyToInstall -> {
                        val canInstall = GitHubAppUpdateManager.canInstallUnknownApps(context)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "اكتمل تنزيل ${state.release.tagName} بنجاح ✓",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldGreen
                            )
                            if (!canInstall) {
                                OutlinedButton(
                                    onClick = { GitHubAppUpdateManager.openInstallUnknownAppsSettings(context) },
                                    border = BorderStroke(1.dp, GoldAccent),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "منح إذن تثبيت التطبيقات من هذا المصدر",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = GoldAccent
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    val launched = GitHubAppUpdateManager.launchApkInstaller(context, state.apkFile)
                                    if (!launched) {
                                        Toast.makeText(
                                            context,
                                            "تأكد من تفعيل إذن التثبيت من المصادر غير المعروفة",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldGreen,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("فتح مثبت التحديث (${state.release.tagName})", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    is AppUpdateState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFFEE2E2),
                            border = BorderStroke(1.dp, Color(0xFFDC2626).copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.messageAr,
                                fontSize = 11.5.sp,
                                color = Color(0xFF991B1B),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "تنبيه مهم: التحديث المباشر يعمل تلقائياً بين النسخ الموقعة بنفس المفتاح. إذا ظهر خطأ تعارض الحزمة مع تثبيت قديم جداً، انقل الصوتيات للمجلد الخارجي أدناه وخذ نسخة احتياطية قبل التثبيت مرة واحدة فقط.",
                    fontSize = 10.5.sp,
                    lineHeight = 16.sp,
                    color = Color(0xFF1A110B).copy(alpha = 0.7f)
                )
            }
        }

        // =====================================================================
        // PART 2: External SAF Audio Folder & 1-Tap Audio Migration (1.85 GB)
        // =====================================================================
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFDF8EC),
            border = BorderStroke(1.dp, GoldBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = EmeraldGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "حماية الصوتيات في مجلد خارجي دائم",
                        fontFamily = AmiriFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.5.sp,
                        color = EmeraldGreen
                    )
                }

                val currentStatsMb = String.format(Locale.US, "%.1f MB", downloadStats.totalStorageMb)
                val internalCount = internalSummary.first
                val internalMbText = String.format(
                    Locale.US,
                    "%.1f MB",
                    internalSummary.second.toFloat() / (1024f * 1024f)
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldGreen.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, EmeraldGreen.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = if (hasExternalFolder) {
                                "📁 المجلد الخارجي المخصص: ${configuredFolderLabel ?: "مجلد محدد"}"
                            } else {
                                "📁 التخزين الدائم التلقائي: ${PublicQuranAudioStorage.getPublicFolderDisplayPath()} (محمي عند التحديث أو إعادة التثبيت)"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = EmeraldGreen
                        )
                        Text(
                            text = "القارئ الحالي: ${downloadStats.downloadedSurahsCount} سورة • ${downloadStats.downloadedAyahsCount} آية ($currentStatsMb)",
                            fontSize = 11.sp,
                            color = Color(0xFF1A110B).copy(alpha = 0.76f)
                        )
                        if (!hasPublicAudioPermission) {
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = {
                                    publicAudioPermissionLauncher.launch(PublicQuranAudioStorage.getRequiredReadPermission())
                                },
                                border = BorderStroke(1.dp, GoldAccent),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "منح إذن قراءة الصوتيات المحفوظة في Music/Mihrabi",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = GoldAccent
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            AppDiagnosticLogger.logClick("الإعدادات", "اختيار مجلد خارجي للصوتيات")
                            folderPickerLauncher.launch(null)
                        },
                        enabled = !migrationState.isMigrating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldGreen,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("pick_external_audio_folder_button")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (hasExternalFolder) "تغيير المجلد الخارجي" else "اختيار مجلد خارجي للصوتيات",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    if (hasExternalFolder && !migrationState.isMigrating) {
                        OutlinedButton(
                            onClick = {
                                ExternalSafAudioStorage.clearExternalFolder(context)
                                hasExternalFolder = false
                                configuredFolderLabel = null
                                QuranAudioPlayerManager.refreshOfflineStorageStats(context)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, GoldBorder),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Text("فصل", fontSize = 11.5.sp, color = Color(0xFF991B1B), fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (internalCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF3E9D2),
                        border = BorderStroke(1.dp, GoldBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "📦 يوجد $internalCount ملف صوتي داخل التطبيق ($internalMbText)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Color(0xFF1A110B)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "حذف النسخة الداخلية بعد النقل لتوفير المساحة",
                                    fontSize = 11.sp,
                                    color = Color(0xFF1A110B).copy(alpha = 0.85f),
                                    modifier = Modifier.weight(1f)
                                )
                                Checkbox(
                                    checked = deleteSourceAfterVerify,
                                    onCheckedChange = { deleteSourceAfterVerify = it },
                                    enabled = !migrationState.isMigrating
                                )
                            }

                            if (!migrationState.isMigrating) {
                                Button(
                                    onClick = {
                                        if (!hasExternalFolder) {
                                            Toast.makeText(
                                                context,
                                                "اختر المجلد الخارجي أولاً ثم اضغط ترحيل",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            folderPickerLauncher.launch(null)
                                        } else {
                                            migrationJob = scope.launch {
                                                ExternalSafAudioStorage.migrateInternalAudioToExternal(
                                                    context = context,
                                                    deleteSourceAfterVerify = deleteSourceAfterVerify
                                                )
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GoldAccent,
                                        contentColor = Color(0xFF1A110B)
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .testTag("migrate_internal_audio_button")
                                ) {
                                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "ترحيل الصوتيات الحالية للمجلد الخارجي ($internalMbText)",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                if (migrationState.isMigrating) {
                    val migratedMb = String.format(Locale.US, "%.1f", migrationState.migratedBytes / (1024f * 1024f))
                    val totalMb = String.format(Locale.US, "%.1f", migrationState.totalBytes / (1024f * 1024f))
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        LinearProgressIndicator(
                            progress = { migrationState.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = EmeraldGreen
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "نقل ${migrationState.completedFiles}/${migrationState.totalFiles} ($migratedMb / $totalMb MB • ${migrationState.progressPercent}%)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldGreen,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { migrationJob?.cancel() }) {
                                Text("إيقاف", color = Color(0xFF991B1B), fontSize = 11.5.sp)
                            }
                        }
                        if (migrationState.currentLabel.isNotBlank()) {
                            Text(
                                text = migrationState.currentLabel,
                                fontSize = 10.5.sp,
                                color = Color(0xFF1A110B).copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                migrationState.statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldGreen
                    )
                }
                migrationState.errorMessage?.let { err ->
                    Text(
                        text = err,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF991B1B)
                    )
                }
            }
        }
    }
}
