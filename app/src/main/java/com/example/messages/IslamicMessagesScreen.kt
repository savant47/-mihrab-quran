package com.example.messages

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AmiriFontFamily
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBorder
import com.example.ui.theme.ParchmentCard
import kotlinx.coroutines.launch

@Composable
fun IslamicMessagesDialog(
    initialCategory: IslamicMessageCategory,
    messages: List<IslamicMessageItem>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showFavoritesOnly by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf(initialCategory) }
    var favoriteIds by remember { mutableStateOf(IslamicMessagesRepository.getFavoriteIds(context)) }

    val visibleMessages = remember(messages, selectedCategory, showFavoritesOnly, favoriteIds) {
        if (showFavoritesOnly) {
            messages.filter { favoriteIds.contains(it.id) }
        } else {
            messages.filter { it.category == selectedCategory }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFFFDF8EC),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 36.dp, start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "رسائل وحالات إسلامية",
                        fontFamily = AmiriFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = EmeraldGreen
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق",
                            tint = DeepCharcoal
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = showFavoritesOnly,
                        onClick = { showFavoritesOnly = true },
                        label = { Text("★ المفضلة (${favoriteIds.size})", fontSize = 11.5.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = GoldAccent,
                            selectedLabelColor = Color.White
                        )
                    )
                    IslamicMessageCategory.entries.forEach { category ->
                        FilterChip(
                            selected = !showFavoritesOnly && selectedCategory == category,
                            onClick = {
                                showFavoritesOnly = false
                                selectedCategory = category
                            },
                            label = { Text(category.titleAr, fontSize = 11.5.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EmeraldGreen,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                if (visibleMessages.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ParchmentCard,
                        border = BorderStroke(1.dp, GoldBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (showFavoritesOnly) {
                                "لا توجد رسائل في المفضلة بعد. اضغط ★ على أي رسالة لحفظها هنا."
                            } else {
                                "لا توجد رسائل متاحة في هذا التصنيف حالياً."
                            },
                            fontSize = 13.sp,
                            color = DeepCharcoal.copy(alpha = 0.78f),
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(visibleMessages, key = { it.id }) { item ->
                            val isFav = favoriteIds.contains(item.id)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ParchmentCard,
                                border = BorderStroke(1.dp, GoldBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = item.text,
                                        fontFamily = AmiriFontFamily,
                                        fontSize = 15.5.sp,
                                        lineHeight = 24.sp,
                                        color = DeepCharcoal
                                    )
                                    if (item.attribution.isNotBlank()) {
                                        Text(
                                            text = "— ${item.attribution}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = GoldAccent
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { IslamicMessagesRepository.copyMessageToClipboard(context, item) },
                                            border = BorderStroke(1.dp, GoldBorder),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("نسخ", fontSize = 11.sp, color = EmeraldGreen, fontWeight = FontWeight.Bold)
                                        }

                                        OutlinedButton(
                                            onClick = { IslamicMessagesRepository.shareToWhatsApp(context, item) },
                                            border = BorderStroke(1.dp, Color(0xFF16A34A).copy(alpha = 0.6f)),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1.1f)
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = null, tint = Color(0xFF15803D), modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("واتساب", fontSize = 11.sp, color = Color(0xFF15803D), fontWeight = FontWeight.Bold)
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    IslamicCardImageRenderer.renderAndShareCard(context, item)
                                                }
                                            },
                                            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.6f)),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1.05f)
                                        ) {
                                            Text("كصورة", fontSize = 11.sp, color = GoldAccent, fontWeight = FontWeight.Bold)
                                        }

                                        IconButton(
                                            onClick = {
                                                favoriteIds = IslamicMessagesRepository.toggleFavorite(context, item.id)
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Star,
                                                contentDescription = "مفضلة",
                                                tint = if (isFav) Color(0xFFD97706) else DeepCharcoal.copy(alpha = 0.3f),
                                                modifier = Modifier.size(20.dp)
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
}
