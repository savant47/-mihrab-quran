package com.example.unlock

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.permissions.BackgroundAutostartPermissionsCard
import com.example.permissions.PermissionsOnboardingDialog
import com.example.permissions.PermissionsPreferences
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBorder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnlockAyahSettingsSection() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(UnlockAyahPreferences.isEnabled(context)) }
    var cooldownMinutes by remember { mutableIntStateOf(UnlockAyahPreferences.getCooldownMinutes(context)) }
    var showCustomInput by remember { mutableStateOf(UnlockAyahPreferences.isCustomInterval(context)) }
    var customValueText by remember { mutableStateOf(cooldownMinutes.coerceAtLeast(1).toString()) }
    var customInHours by remember { mutableStateOf(false) }
    var showPermissionsWizard by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFFFDF8EC),
            border = BorderStroke(1.dp, GoldBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "تفعيل عرض آية الختمة عند فتح الشاشة",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = DeepCharcoal
                    )
                    Text(
                        text = "يعرض الآية التالية من الختمة الرئيسية (أو السورة القصيرة كاملة) بعد فتح قفل الهاتف",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = DeepCharcoal.copy(alpha = 0.72f)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        enabled = checked
                        UnlockAyahPreferences.setEnabled(context, checked)
                        if (checked) {
                            if (!PermissionsPreferences.isOverlayGranted(context)) {
                                showPermissionsWizard = true
                                Toast.makeText(
                                    context,
                                    "يرجى تفعيل إذن الظهور فوق التطبيقات الأخرى",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                UnlockAyahOverlayService.startService(context)
                            }
                        } else {
                            UnlockAyahOverlayService.stopService(context)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = EmeraldGreen
                    )
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "الفاصل الزمني بين كل ظهور وآخر: ${UnlockAyahPreferences.formatCooldownLabel(cooldownMinutes)}",
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                color = EmeraldGreen
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                UnlockAyahPreferences.presetCooldownMinutes.forEach { (mins, label) ->
                    val selected = !showCustomInput && cooldownMinutes == mins
                    FilterChip(
                        selected = selected,
                        onClick = {
                            showCustomInput = false
                            cooldownMinutes = mins
                            UnlockAyahPreferences.setCooldownMinutes(context, mins, isCustom = false)
                        },
                        label = { Text(label, fontSize = 11.5.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldGreen,
                            selectedLabelColor = Color.White
                        )
                    )
                }
                FilterChip(
                    selected = showCustomInput,
                    onClick = {
                        showCustomInput = true
                        customValueText = if (customInHours) {
                            (cooldownMinutes / 60).coerceAtLeast(1).toString()
                        } else {
                            cooldownMinutes.coerceAtLeast(1).toString()
                        }
                    },
                    label = { Text("مدة مخصصة", fontSize = 11.5.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = GoldAccent,
                        selectedLabelColor = Color.White
                    )
                )
            }

            if (showCustomInput) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customValueText,
                        onValueChange = { raw ->
                            customValueText = raw.filter { it.isDigit() }.take(4)
                        },
                        label = { Text(if (customInHours) "ساعات" else "دقائق", fontSize = 11.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !customInHours,
                        onClick = { customInHours = false },
                        label = { Text("دقيقة", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = customInHours,
                        onClick = { customInHours = true },
                        label = { Text("ساعة", fontSize = 11.sp) }
                    )
                    Button(
                        onClick = {
                            val parsed = customValueText.toIntOrNull() ?: 30
                            val rawMinutes = if (customInHours) parsed * 60 else parsed
                            val clamped = UnlockKhatmaCardResolver.clampCustomCooldownMinutes(rawMinutes)
                            cooldownMinutes = clamped
                            UnlockAyahPreferences.setCooldownMinutes(context, clamped, isCustom = true)
                            Toast.makeText(
                                context,
                                "تم حفظ الفاصل الزمني: ${UnlockAyahPreferences.formatCooldownLabel(clamped)}",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldGreen,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("حفظ", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                    if (!PermissionsPreferences.isOverlayGranted(context)) {
                        showPermissionsWizard = true
                    } else {
                        UnlockAyahOverlayService.previewNow(context)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldGreen,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Text(
                    text = "معاينة النافذة العائمة الآن",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = { showPermissionsWizard = true },
                border = BorderStroke(1.dp, GoldAccent),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "إدارة الصلاحيات",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        BackgroundAutostartPermissionsCard()
    }

    if (showPermissionsWizard) {
        PermissionsOnboardingDialog(onDismiss = { showPermissionsWizard = false })
    }
}
