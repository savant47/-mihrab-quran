package com.example.messages

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBorder
import com.example.ui.theme.ParchmentCard
import kotlinx.coroutines.launch

@Composable
fun IslamicMessagesHomeCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isFridayWindow = remember { IslamicMessagesScheduleHelper.isFridayWindow(java.util.Calendar.getInstance()) }
    var selectedCategory by remember {
        mutableStateOf(IslamicMessagesScheduleHelper.defaultCategory())
    }
    var allMessages by remember { mutableStateOf<List<IslamicMessageItem>>(emptyList()) }
    var cycleIndex by remember { mutableIntStateOf(0) }
    var showFullDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        allMessages = IslamicMessagesRepository.loadAllMessages(context)
        val refreshed = IslamicMessagesRepository.refreshRemoteSilentlyIfNeeded(context)
        if (!refreshed.isNullOrEmpty()) {
            allMessages = refreshed
        }
    }

    val categoryMessages = remember(allMessages, selectedCategory) {
        allMessages.filter { it.category == selectedCategory }
    }
    val featuredMessage = remember(categoryMessages, cycleIndex) {
        if (categoryMessages.isEmpty()) null
        else categoryMessages[cycleIndex % categoryMessages.size]
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ParchmentCard,
        border = BorderStroke(1.2.dp, GoldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = GoldAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "رسائل وحالات إسلامية",
                        fontFamily = AmiriFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.5.sp,
                        color = EmeraldGreen
                    )
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isFridayWindow) Color(0xFF16A34A).copy(alpha = 0.14f) else GoldAccent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (isFridayWindow) "مختارات يوم الجمعة ✨" else selectedCategory.titleAr,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isFridayWindow) Color(0xFF15803D) else GoldAccent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IslamicMessageCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = {
                            selectedCategory = category
                            cycleIndex = 0
                        },
                        label = {
                            Text(
                                text = category.titleAr,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldGreen,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            if (featuredMessage != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFFDF8EC),
                    border = BorderStroke(1.dp, GoldBorder.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = featuredMessage.text,
                                fontFamily = AmiriFontFamily,
                                fontSize = 14.5.sp,
                                lineHeight = 22.sp,
                                color = DeepCharcoal,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (featuredMessage.attribution.isNotBlank()) {
                                Text(
                                    text = "— ${featuredMessage.attribution}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GoldAccent
                                )
                            }
                        }

                        if (categoryMessages.size > 1) {
                            IconButton(
                                onClick = { cycleIndex++ },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "رسالة أخرى",
                                    tint = EmeraldGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { IslamicMessagesRepository.copyMessageToClipboard(context, featuredMessage) },
                        border = BorderStroke(1.dp, GoldBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            tint = EmeraldGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("نسخ", fontSize = 11.sp, color = EmeraldGreen, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { IslamicMessagesRepository.shareToWhatsApp(context, featuredMessage) },
                        border = BorderStroke(1.dp, Color(0xFF16A34A).copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = Color(0xFF15803D),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("واتساب", fontSize = 11.sp, color = Color(0xFF15803D), fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                IslamicCardImageRenderer.renderAndShareCard(context, featuredMessage)
                            }
                        },
                        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.05f)
                    ) {
                        Text("كصورة", fontSize = 11.sp, color = GoldAccent, fontWeight = FontWeight.Bold)
                    }

                    TextButton(
                        onClick = { showFullDialog = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = EmeraldGreen)
                    ) {
                        Text("عرض الكل", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }

    if (showFullDialog) {
        IslamicMessagesDialog(
            initialCategory = selectedCategory,
            messages = allMessages,
            onDismiss = { showFullDialog = false }
        )
    }
}
