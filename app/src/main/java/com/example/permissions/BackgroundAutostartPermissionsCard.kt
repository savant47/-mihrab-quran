package com.example.permissions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.DeepCharcoal
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBorder

@Composable
fun BackgroundAutostartPermissionsCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val batteryIgnored = remember(refreshTick) {
        OemAutostartHelper.isBatteryOptimizationIgnored(context)
    }
    val hasDedicatedAutostart = remember {
        OemAutostartHelper.hasDedicatedAutostartSettings(context)
    }
    val autostartLabel = remember {
        OemAutostartHelper.findAutostartSpec(context)?.label
    }
    val showMiuiPopupButton = remember {
        OemAutostartHelper.isMiuiPermissionEditorAvailable(context)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFFFF7E6),
        border = BorderStroke(1.dp, GoldBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "⚡ صلاحيات العمل في الخلفية بعد إعادة التشغيل",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = EmeraldGreen
            )
            Text(
                text = "لضمان عودة بطاقة آية فتح الشاشة تلقائياً بعد إيقاف الهاتف وتشغيله أو تحديث التطبيق.",
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = DeepCharcoal.copy(alpha = 0.8f)
            )

            // 1) Autostart status + button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hasDedicatedAutostart && !autostartLabel.isNullOrBlank()) {
                        "إعدادات الجهاز: $autostartLabel"
                    } else {
                        "إعدادات التطبيق في النظام"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DeepCharcoal.copy(alpha = 0.78f)
                )
                Text(
                    text = if (batteryIgnored) "البطارية: مُفعّل ✅" else "البطارية: غير مُفعّل ⚠️",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (batteryIgnored) Color(0xFF15803D) else Color(0xFFB45309)
                )
            }

            Button(
                onClick = { OemAutostartHelper.openAutostartSettings(context) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldGreen,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "التشغيل التلقائي (Autostart)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // 2) Xiaomi / MIUI / POCO dedicated button
            if (showMiuiPopupButton) {
                OutlinedButton(
                    onClick = { OemAutostartHelper.openMiuiBackgroundPopupSettings(context) },
                    border = BorderStroke(1.dp, GoldAccent),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "أذونات النوافذ في الخلفية (شاومي/بوكو)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 3) Battery optimization exemption button
            OutlinedButton(
                onClick = { OemAutostartHelper.openBatteryOptimizationSettings(context) },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (batteryIgnored) Color(0xFF16A34A) else Color(0xFFB45309)
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = if (batteryIgnored) Color(0xFF15803D) else Color(0xFFB45309)
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (batteryIgnored) {
                        "لا توجد قيود للبطارية • مُفعّل ✅"
                    } else {
                        "لا توجد قيود للبطارية • غير مُفعّل ⚠️"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
