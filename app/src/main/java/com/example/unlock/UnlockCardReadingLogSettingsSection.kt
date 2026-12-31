package com.example.unlock

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBorder

@Composable
fun UnlockCardReadingLogSettingsSection() {
    val context = LocalContext.current
    val snapshot by remember {
        UnlockCardReadingLogStorage.observeSnapshot(context)
    }.collectAsState()

    LaunchedEffect(Unit) {
        UnlockCardReadingLogStorage.reloadFromDisk(context)
    }

    val todayKey = UnlockCardReadingLogStorage.currentDateKey()
    val todayStats = snapshot.todayStats(todayKey)
    val todaySessions = snapshot.todaySessions(todayKey)
    val previousDays = snapshot.previousDays(todayKey)

    var showConfirmResetDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top Summary Cards (3 compact pills)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            UnlockLogSummaryPill(
                label = "آيات اليوم",
                value = "${todayStats.ayahsCount} آية",
                accentColor = EmeraldGreen,
                modifier = Modifier.weight(1f)
            )
            UnlockLogSummaryPill(
                label = "مرات الفتح اليوم",
                value = "${todayStats.sessionsCount} مرة",
                accentColor = GoldAccent,
                modifier = Modifier.weight(1f)
            )
            UnlockLogSummaryPill(
                label = "الإجمالي الكلي",
                value = "${snapshot.lifetimeAyahsCount} آية",
                accentColor = Color(0xFF0F766E),
                modifier = Modifier.weight(1f)
            )
        }

        // Today's Sessions List
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFFFDF8EC),
            border = BorderStroke(1.dp, GoldBorder.copy(alpha = 0.7f)),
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
                        text = "جلسات اليوم",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = EmeraldGreen
                    )
                    Text(
                        text = todayKey,
                        fontSize = 10.5.sp,
                        color = DeepCharcoal.copy(alpha = 0.55f)
                    )
                }

                if (todaySessions.isEmpty()) {
                    Text(
                        text = "لا توجد جلسات مسجلة اليوم من الكروت العائمة بعد. عند الضغط على «✓ تمت القراءة» ستظهر تفاصيل كل جلسة هنا.",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = DeepCharcoal.copy(alpha = 0.65f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    todaySessions.take(30).forEachIndexed { index, session ->
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = GoldBorder.copy(alpha = 0.4f)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (session.startSurah == session.endSurah) {
                                        "سورة ${session.startSurahName} • ${session.rangeLabelAr}"
                                    } else {
                                        session.rangeLabelAr
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = DeepCharcoal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = UnlockCardReadingLogStorage.formatTimeAr(session.timestampMillis),
                                    fontSize = 10.5.sp,
                                    color = DeepCharcoal.copy(alpha = 0.58f)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = EmeraldGreen.copy(alpha = 0.12f),
                                border = BorderStroke(0.5.dp, EmeraldGreen.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "${session.ayahCount} آية",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldGreen,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    if (todaySessions.size > 30) {
                        Text(
                            text = "عرض أحدث 30 جلسة من أصل ${todaySessions.size} جلسة اليوم.",
                            fontSize = 10.5.sp,
                            color = DeepCharcoal.copy(alpha = 0.55f),
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }

        // Previous Days Summary
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFFFAF6EE),
            border = BorderStroke(1.dp, GoldBorder.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "الأيام السابقة",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = GoldAccent
                )

                if (previousDays.isEmpty()) {
                    Text(
                        text = "سيظهر هنا ملخص الأيام السابقة تلقائياً لمتابعة استمراريتك اليومية.",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = DeepCharcoal.copy(alpha = 0.6f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                } else {
                    previousDays.take(30).forEachIndexed { index, day ->
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = GoldBorder.copy(alpha = 0.35f)
                            )
                        }
                        Text(
                            text = "${day.dateKey} • ${day.ayahsCount} آية • ${day.sessionsCount} مرة",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = DeepCharcoal.copy(alpha = 0.85f),
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }

        // Subtle Reset Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            OutlinedButton(
                onClick = { showConfirmResetDialog = true },
                border = BorderStroke(1.dp, Color(0xFFB45309).copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Color(0xFFB45309)
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "تصفير سجل الكروت",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showConfirmResetDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmResetDialog = false },
            title = {
                Text(
                    text = "تصفير سجل الكروت العائمة؟",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = DeepCharcoal
                )
            },
            text = {
                Text(
                    text = "سيتم حذف إحصائيات وجلسات الكروت العائمة فقط (اليومية والإجمالية). لن يتأثر تقدم الختمة الرئيسية أو سجل قراءة المصحف.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = DeepCharcoal.copy(alpha = 0.85f)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        UnlockCardReadingLogStorage.clearAll(context)
                        showConfirmResetDialog = false
                        Toast.makeText(
                            context,
                            "تم تصفير سجل الكروت العائمة بنجاح",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text(
                        text = "تصفير",
                        color = Color(0xFFDC2626),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmResetDialog = false }) {
                    Text(
                        text = "إلغاء",
                        color = EmeraldGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        )
    }
}

@Composable
private fun UnlockLogSummaryPill(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accentColor.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = accentColor,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Text(
                text = label,
                fontSize = 10.sp,
                color = DeepCharcoal.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}
