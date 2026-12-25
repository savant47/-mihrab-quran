package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBorder
import com.example.ui.theme.MushafQuranFontFamily

private val SecondaryButtonContainer = Color(0xFFF3E9D2)
private val SecondaryTextMuted = Color(0xFF5F4B32)
private val StopRedColor = Color(0xFFB3261E)

/**
 * Floating action popover shown when the user double-taps an ayah in the Mushaf.
 * Supports separate "سماع الآية فقط" and "استماع للسورة" controls when stopped,
 * and Pause/Resume + Stop controls while active.
 */
@Composable
fun FloatingAyahPopoverDialog(
    headerTitle: String,
    headerSubtitle: String,
    ayahAnnotatedText: AnnotatedString,
    ayahInlineContent: Map<String, InlineTextContent>,
    isPlaybackActive: Boolean,
    isPlayingNow: Boolean,
    isThisVerseLoading: Boolean,
    isStopBookmark: Boolean,
    isMemorized: Boolean,
    onDismiss: () -> Unit,
    onPlaySingleAyahOnly: () -> Unit,
    onPlaySurahFromAyah: () -> Unit,
    onPauseOrResumeClick: () -> Unit,
    onStopPlayback: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onKhatmahClick: () -> Unit,
    onToggleMemorized: () -> Unit,
    onOpenTafsir: () -> Unit,
    onCopyAyah: () -> Unit,
    onShareAyah: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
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
                // Header: Clean title + page subtitle + close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = headerTitle,
                            color = DeepCharcoal,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = headerSubtitle,
                            color = SecondaryTextMuted,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(SecondaryButtonContainer)
                            .border(1.dp, GoldBorder, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق المربع العائم",
                            tint = DeepCharcoal,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Vocalized Ayah Text Preview Box (scrollable for long ayahs, full text, zero clipping)
                val ayahScrollState = rememberScrollState()
                LaunchedEffect(headerTitle, headerSubtitle) {
                    ayahScrollState.scrollTo(0)
                }
                val scrollbarTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                val scrollbarThumbColor = GoldAccent.copy(alpha = 0.72f)

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SecondaryButtonContainer,
                    border = BorderStroke(1.dp, GoldBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp, max = 220.dp)
                        .drawWithContent {
                            drawContent()
                            val maxScroll = ayahScrollState.maxValue
                            if (maxScroll > 0) {
                                val trackPaddingV = 8.dp.toPx()
                                val barWidth = 3.5.dp.toPx()
                                val barX = 4.dp.toPx()
                                val trackHeight = (size.height - trackPaddingV * 2f).coerceAtLeast(0f)
                                if (trackHeight > 0f) {
                                    val visibleFraction = (trackHeight / (trackHeight + maxScroll)).coerceIn(0.16f, 0.92f)
                                    val thumbHeight = (trackHeight * visibleFraction).coerceAtLeast(24.dp.toPx())
                                    val scrollFraction = (ayahScrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
                                    val thumbY = trackPaddingV + (trackHeight - thumbHeight) * scrollFraction
                                    val radius = CornerRadius(barWidth / 2f, barWidth / 2f)

                                    drawRoundRect(
                                        color = scrollbarTrackColor,
                                        topLeft = Offset(barX, trackPaddingV),
                                        size = Size(barWidth, trackHeight),
                                        cornerRadius = radius
                                    )
                                    drawRoundRect(
                                        color = scrollbarThumbColor,
                                        topLeft = Offset(barX, thumbY),
                                        size = Size(barWidth, thumbHeight),
                                        cornerRadius = radius
                                    )
                                }
                            }
                        }
                ) {
                    Text(
                        text = ayahAnnotatedText,
                        inlineContent = ayahInlineContent,
                        fontFamily = MushafQuranFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 21.sp,
                        lineHeight = 35.sp,
                        color = DeepCharcoal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(ayahScrollState)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }

                // Row 1: Recitation controls
                if (isPlaybackActive) {
                    // Active playback (either single ayah or surah): Pause/Resume + Stop
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onPauseOrResumeClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldGreen,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1.15f)
                                .height(44.dp)
                                .testTag("popover_pause_resume_button")
                        ) {
                            if (isThisVerseLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = if (isPlayingNow) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlayingNow) "إيقاف مؤقت" else "استكمال",
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isPlayingNow) "إيقاف مؤقت" else "استكمال",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = onStopPlayback,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error.takeIf { it != Color.Unspecified } ?: StopRedColor,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(0.85f)
                                .height(44.dp)
                                .testTag("popover_stop_playback_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "إيقاف",
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "إيقاف",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    // Stopped state: Single Ayah Only + Continue Surah
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onPlaySingleAyahOnly,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldGreen,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("popover_play_ayah_button")
                        ) {
                            if (isThisVerseLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(15.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "سماع الآية فقط",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "سماع الآية فقط",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = onPlaySurahFromAyah,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldAccent,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("popover_play_surah_from_ayah_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "استماع للسورة",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "استماع للسورة",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Reciter & Repeat settings button (always clear and unclipped)
                PopoverSecondaryOrActiveButton(
                    text = "القارئ والتكرار",
                    icon = Icons.Default.Headphones,
                    isActive = false,
                    onClick = onOpenAudioSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("popover_audio_settings_button")
                )

                // Row 2: Bookmarks (Smart Khatmah Position + Memorized for Review)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PopoverSecondaryOrActiveButton(
                        text = if (isStopBookmark) "موضع الختمة ✓" else "تعيين للختمة",
                        icon = if (isStopBookmark) Icons.Default.BookmarkAdded else Icons.Default.Bookmark,
                        isActive = isStopBookmark,
                        onClick = onKhatmahClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                    )

                    PopoverSecondaryOrActiveButton(
                        text = if (isMemorized) "محفوظة ✓" else "حفظ للمراجعة",
                        icon = Icons.Default.Star,
                        isActive = isMemorized,
                        onClick = onToggleMemorized,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                    )
                }

                // Row 3: Tafsir Al-Muyassar (Full width, Secondary style)
                PopoverSecondaryOrActiveButton(
                    text = "التفسير الميسر",
                    icon = Icons.Default.MenuBook,
                    isActive = false,
                    onClick = onOpenTafsir,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .testTag("popover_tafsir_muyassar_button")
                )

                // Row 4: Quick Actions (Identical Copy & Share buttons)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PopoverSecondaryOrActiveButton(
                        text = "نسخ",
                        icon = Icons.Default.ContentCopy,
                        isActive = false,
                        onClick = onCopyAyah,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("popover_copy_ayah_button")
                    )

                    PopoverSecondaryOrActiveButton(
                        text = "مشاركة",
                        icon = Icons.Default.Share,
                        isActive = false,
                        onClick = onShareAyah,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("popover_share_ayah_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun PopoverSecondaryOrActiveButton(
    text: String,
    icon: ImageVector,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isActive) GoldAccent else SecondaryButtonContainer
    val contentColor = if (isActive) Color.White else DeepCharcoal
    val border = if (isActive) BorderStroke(1.dp, GoldAccent) else BorderStroke(1.dp, GoldBorder)

    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        border = border,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        modifier = modifier
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
