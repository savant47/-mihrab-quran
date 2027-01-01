package com.example.unlock

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun UnlockCardReadingLogSettingsSection() {
    val context = LocalContext.current
    val snapshot by remember {
        UnlockCardReadingLogStorage.observeSnapshot(context)
    }.collectAsState()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            UnlockCardReadingLogStorage.reloadFromDisk(context)
        }
    }

    val todayKey = remember(snapshot) { UnlockCardReadingLogStorage.currentDateKey() }
    val todayStats = snapshot.todayStats(todayKey)
    val dayGroups = remember(snapshot, todayKey) { snapshot.groupedDays(todayKey) }

    // Today is expanded by default; previous days are collapsed by default.
    var expandedDays by remember(todayKey) {
        mutableStateOf(mapOf(todayKey to true))
    }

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

        // Grouped Daily Expandable Accordions
        dayGroups.forEach { dayGroup ->
            val isToday = dayGroup.dateKey == todayKey
            val isExpanded = expandedDays[dayGroup.dateKey] ?: isToday
            UnlockLogDayAccordionCard(
                dayGroup = dayGroup,
                isToday = isToday,
                isExpanded = isExpanded,
                onToggle = {
                    expandedDays = expandedDays.toMutableMap().apply {
                        put(dayGroup.dateKey, !isExpanded)
                    }
                }
            )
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
private fun UnlockLogDayAccordionCard(
    dayGroup: UnlockCardDayGroup,
    isToday: Boolean,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    val bgColor = if (isToday) Color(0xFFFDF8EC) else Color(0xFFFAF6EE)
    val borderColor = if (isToday) GoldBorder.copy(alpha = 0.75f) else GoldBorder.copy(alpha = 0.55f)
    val headerAccent = if (isToday) EmeraldGreen else GoldAccent

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Accordion Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isToday) "اليوم • ${dayGroup.dateKey}" else dayGroup.dateKey,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = headerAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${dayGroup.dateKey} • ${dayGroup.total.ayahsCount} آية • ${dayGroup.total.sessionsCount} مرة",
                        fontSize = 11.sp,
                        color = DeepCharcoal.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = headerAccent.copy(alpha = 0.1f),
                    border = BorderStroke(0.5.dp, headerAccent.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = "${dayGroup.total.ayahsCount} آية",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerAccent,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Icon(
                    imageVector = if (isExpanded) {
                        Icons.Default.KeyboardArrowUp
                    } else {
                        Icons.Default.KeyboardArrowDown
                    },
                    contentDescription = if (isExpanded) "طي اليوم" else "فتح تفاصيل اليوم",
                    tint = headerAccent,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                ) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = GoldBorder.copy(alpha = 0.45f),
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    when {
                        dayGroup.sessions.isEmpty() && isToday -> {
                            Text(
                                text = "لا توجد جلسات مسجلة اليوم من الكروت العائمة بعد. عند الضغط على «✓ تمت القراءة» ستظهر تفاصيل كل جلسة هنا.",
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = DeepCharcoal.copy(alpha = 0.65f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        dayGroup.sessions.isEmpty() -> {
                            Text(
                                text = "ملخص محفوظ من إصدار سابق (${dayGroup.total.ayahsCount} آية • ${dayGroup.total.sessionsCount} مرة) قبل تفعيل الحفظ التفصيلي لكل آية.",
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = DeepCharcoal.copy(alpha = 0.65f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        dayGroup.sessions.size > 15 -> {
                            // Use bounded LazyColumn for large days to keep scrolling silky smooth inside parent ScrollableColumn.
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                itemsIndexed(
                                    items = dayGroup.sessions,
                                    key = { idx, s -> "${s.timestampMillis}_${s.startSurah}_${s.startAyah}_${s.endSurah}_${s.endAyah}_$idx" }
                                ) { index, session ->
                                    if (index > 0) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = GoldBorder.copy(alpha = 0.35f)
                                        )
                                    }
                                    UnlockLogSessionRow(orderNumber = index + 1, session = session)
                                }
                            }
                        }

                        else -> {
                            dayGroup.sessions.forEachIndexed { index, session ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = GoldBorder.copy(alpha = 0.35f)
                                    )
                                }
                                UnlockLogSessionRow(orderNumber = index + 1, session = session)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnlockLogSessionRow(
    orderNumber: Int,
    session: UnlockCardReadingSession
) {
    val detailParts = buildList {
        add(UnlockCardReadingLogStorage.formatExactTimeAr(session.timestampMillis))
        if (session.pageLabelAr.isNotBlank()) add(session.pageLabelAr)
        if (session.sourceLabel.isNotBlank()) add(session.sourceLabel)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = GoldAccent.copy(alpha = 0.14f)
        ) {
            Text(
                text = "$orderNumber",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = GoldAccent,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (session.startSurah == session.endSurah) {
                    "سورة ${session.startSurahName} (${session.startSurah}) • ${session.rangeLabelAr}"
                } else {
                    "${session.rangeLabelAr} (${session.startSurah}←${session.endSurah})"
                },
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = DeepCharcoal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = detailParts.joinToString(" • "),
                fontSize = 10.5.sp,
                color = DeepCharcoal.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = EmeraldGreen.copy(alpha = 0.12f),
            border = BorderStroke(0.5.dp, EmeraldGreen.copy(alpha = 0.35f))
        ) {
            Text(
                text = "${session.ayahCount} آية",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = EmeraldGreen,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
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
