package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.QuranDataHelper
import com.example.data.QuranTextMatcher
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBorder
import com.example.ui.theme.RoyalNavyDark

data class QuranJuzInfo(
    val number: Int,
    val titleAr: String,
    val startSurahName: String,
    val startAyah: Int,
    val startPage: Int,
    val openingWords: String
)

/**
 * Exact 30-Juz start page mapping verified against the 604-page Madani Mushaf
 * (`app/src/main/assets/quran_full_offline.json`).
 */
val QURAN_JUZ_LIST: List<QuranJuzInfo> = listOf(
    QuranJuzInfo(1, "الجزء الأول", "الفاتحة", 1, 1, "الحمد لله"),
    QuranJuzInfo(2, "الجزء الثاني", "البقرة", 142, 22, "سيقول"),
    QuranJuzInfo(3, "الجزء الثالث", "البقرة", 253, 42, "تلك الرسل"),
    QuranJuzInfo(4, "الجزء الرابع", "آل عمران", 93, 62, "لن تنالوا"),
    QuranJuzInfo(5, "الجزء الخامس", "النساء", 24, 82, "والمحصنات"),
    QuranJuzInfo(6, "الجزء السادس", "النساء", 148, 102, "لا يحب الله"),
    QuranJuzInfo(7, "الجزء السابع", "المائدة", 82, 121, "وإذا سمعوا"),
    QuranJuzInfo(8, "الجزء الثامن", "الأنعام", 111, 142, "ولو أننا"),
    QuranJuzInfo(9, "الجزء التاسع", "الأعراف", 88, 162, "قال الملأ"),
    QuranJuzInfo(10, "الجزء العاشر", "الأنفال", 41, 182, "واعلموا"),
    QuranJuzInfo(11, "الجزء الحادي عشر", "التوبة", 93, 201, "يعتذرون"),
    QuranJuzInfo(12, "الجزء الثاني عشر", "هود", 6, 222, "وما من دابة"),
    QuranJuzInfo(13, "الجزء الثالث عشر", "يوسف", 53, 242, "وما أبرئ"),
    QuranJuzInfo(14, "الجزء الرابع عشر", "الحجر", 1, 262, "ربما"),
    QuranJuzInfo(15, "الجزء الخامس عشر", "الإسراء", 1, 282, "سبحان الذي"),
    QuranJuzInfo(16, "الجزء السادس عشر", "الكهف", 75, 302, "قال ألم"),
    QuranJuzInfo(17, "الجزء السابع عشر", "الأنبياء", 1, 322, "اقترب"),
    QuranJuzInfo(18, "الجزء الثامن عشر", "المؤمنون", 1, 342, "قد أفلح"),
    QuranJuzInfo(19, "الجزء التاسع عشر", "الفرقان", 21, 362, "وقال الذين"),
    QuranJuzInfo(20, "الجزء العشرون", "النمل", 56, 382, "أمن خلق"),
    QuranJuzInfo(21, "الجزء الحادي والعشرون", "العنكبوت", 46, 402, "اتل ما أوحي"),
    QuranJuzInfo(22, "الجزء الثاني والعشرون", "الأحزاب", 31, 422, "ومن يقنت"),
    QuranJuzInfo(23, "الجزء الثالث والعشرون", "يس", 28, 442, "وما لي"),
    QuranJuzInfo(24, "الجزء الرابع والعشرون", "الزمر", 32, 462, "فمن أظلم"),
    QuranJuzInfo(25, "الجزء الخامس والعشرون", "فصلت", 47, 482, "إليه يرد"),
    QuranJuzInfo(26, "الجزء السادس والعشرون", "الأحقاف", 1, 502, "حم"),
    QuranJuzInfo(27, "الجزء السابع والعشرون", "الذاريات", 31, 522, "قال فما خطبكم"),
    QuranJuzInfo(28, "الجزء الثامن والعشرون", "المجادلة", 1, 542, "قد سمع الله"),
    QuranJuzInfo(29, "الجزء التاسع والعشرون", "الملك", 1, 562, "تبارك"),
    QuranJuzInfo(30, "الجزء الثلاثون", "النبأ", 1, 582, "عم")
)

private fun normalizeIndexDigits(input: String): String {
    val sb = StringBuilder(input.length)
    for (ch in input) {
        when (ch) {
            in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
            in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

@Composable
fun MushafIndexDialog(
    currentPage: Int,
    currentSurahName: String,
    isFixedSurahWerd: Boolean,
    khatmahProgressPage: Int,
    isKhatmahCompleted: Boolean,
    onJumpToPage: (Int) -> Unit,
    onSetKhatmahMarkerHere: () -> Unit,
    onDismiss: () -> Unit
) {
    var pageJumpInput by remember(currentPage) { mutableStateOf(currentPage.toString()) }
    var activeTab by remember { mutableIntStateOf(0) } // 0: السور (114), 1: الأجزاء (30)
    var surahFilter by remember { mutableStateOf("") }
    var juzFilter by remember { mutableStateOf("") }

    val filteredSurahs = remember(surahFilter) {
        val raw = normalizeIndexDigits(surahFilter.trim())
        if (raw.isBlank()) {
            QuranDataHelper.surahs
        } else {
            val normQ = QuranTextMatcher.normalizeArabic(raw)
            QuranDataHelper.surahs.filter {
                it.nameArabic.contains(raw) ||
                    QuranTextMatcher.normalizeArabic(it.nameArabic).contains(normQ) ||
                    it.number.toString() == raw
            }
        }
    }

    val filteredJuzList = remember(juzFilter) {
        val raw = normalizeIndexDigits(juzFilter.trim())
        if (raw.isBlank()) {
            QURAN_JUZ_LIST
        } else {
            val normQ = QuranTextMatcher.normalizeArabic(raw)
            QURAN_JUZ_LIST.filter { juz ->
                juz.number.toString() == raw ||
                    juz.startPage.toString() == raw ||
                    QuranTextMatcher.normalizeArabic(juz.titleAr).contains(normQ) ||
                    QuranTextMatcher.normalizeArabic(juz.openingWords).contains(normQ) ||
                    QuranTextMatcher.normalizeArabic(juz.startSurahName).contains(normQ) ||
                    QuranTextMatcher.normalizeArabic("جزء ${juz.number}").contains(normQ)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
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
                // Quick Page Jump Row (intact)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = pageJumpInput,
                        onValueChange = { input ->
                            pageJumpInput = normalizeIndexDigits(input).filter { ch -> ch.isDigit() }
                        },
                        label = { Text("رقم الصفحة (1-604)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val target = pageJumpInput.toIntOrNull()?.coerceIn(1, 604) ?: currentPage
                            onJumpToPage(target)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
                    ) {
                        Text("انتقال", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 2-Tab Switcher: السور (114) | الأجزاء (30)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val tabs = listOf("السور (114)", "الأجزاء (30)")
                    tabs.forEachIndexed { idx, label ->
                        val isSelected = activeTab == idx
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { activeTab = idx }
                                .border(
                                    width = if (isSelected) 1.4.dp else 0.7.dp,
                                    color = if (isSelected) EmeraldGreen else GoldBorder,
                                    shape = RoundedCornerShape(10.dp)
                                ),
                            color = if (isSelected) EmeraldGreen else MaterialTheme.colorScheme.surface
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (activeTab == 0) {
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
                            .height(290.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = filteredSurahs,
                            key = { it.number }
                        ) { surah ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onJumpToPage(surah.startPage)
                                        onDismiss()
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
                } else {
                    OutlinedTextField(
                        value = juzFilter,
                        onValueChange = { juzFilter = it },
                        label = { Text("ابحث برقم الجزء أو اسمه (مثال: 30، عم، تبارك)...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = filteredJuzList,
                            key = { it.number }
                        ) { juz ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onJumpToPage(juz.startPage)
                                        onDismiss()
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
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = RoyalNavyDark,
                                            border = BorderStroke(0.5.dp, GoldAccent)
                                        ) {
                                            Text(
                                                text = "${juz.number}",
                                                color = GoldAccent,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = "${juz.titleAr} • ${juz.openingWords}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "بداية من سورة ${juz.startSurahName} (آية ${juz.startAyah})",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "صفحة ${juz.startPage}",
                                        color = EmeraldGreen,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isFixedSurahWerd) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            onSetKhatmahMarkerHere()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, GoldAccent),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bookmark,
                            contentDescription = null,
                            tint = GoldAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "تعيين موضع الختمة هنا (ص $currentPage • $currentSurahName)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = GoldAccent,
                            maxLines = 1
                        )
                    }
                    if (isKhatmahCompleted || currentPage < khatmahProgressPage) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (isKhatmahCompleted) {
                                "الختمة مكتملة 100% — التصفح لا يغير تقدمها إلا بهذا الزر"
                            } else {
                                "موضع الختمة الحالي: ص $khatmahProgressPage — التصفح للخلف لا ينقصه"
                            },
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق", color = GoldAccent)
            }
        }
    )
}
