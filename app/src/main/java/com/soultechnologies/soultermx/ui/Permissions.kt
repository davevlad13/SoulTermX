package com.soultechnologies.soultermx.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.soultechnologies.soultermx.Env

/**
 * The first run asks, with a reason next to each permission.
 *
 * The app used to fire the system dialogs from a LaunchedEffect with nothing on screen, so the
 * first thing he ever saw was five boxes with no explanation and no way to tell which one he
 * needed for what. This is the same five, in the same order, said in his own language. Nothing is
 * blocked if he walks away: the control screen has the same list, one button per permission.
 */
private val ONBOARD = listOf(
    Manifest.permission.ACCESS_FINE_LOCATION to
        "الموقع الدقيق: أسماء شبكات الواي فاي والبلوتوث حواليك. أندرويد ما بيديش الأسماء من غير الإذن ده.",
    Manifest.permission.ACCESS_COARSE_LOCATION to
        "الموقع التقريبي: نفس الحاجة لما الدقيق يكون مقفول من إعدادات الجهاز.",
    Manifest.permission.RECORD_AUDIO to
        "الميكروفون: تتكلم بدل ما تكتب، والكلام بيتحول لنص على الجهاز نفسه.",
    Manifest.permission.READ_EXTERNAL_STORAGE to
        "قراءة التخزين: تقرا ملفات من الموبايل بأمر واحد.",
    Manifest.permission.WRITE_EXTERNAL_STORAGE to
        "الكتابة على التخزين: تصدير WiGLE والنسخة الاحتياطية للبروفايل.",
)

private fun prefs() = Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)

fun onboardingDone(): Boolean = runCatching { prefs().getBoolean("onboarding_done", false) }.getOrDefault(false)

fun markOnboardingDone() {
    runCatching { prefs().edit().putBoolean("onboarding_done", true).apply() }
}

@Composable
fun PermissionsGate(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
    }
    val missing = remember(tick) {
        ONBOARD.filter { ContextCompat.checkSelfPermission(ctx, it.first) != PackageManager.PERMISSION_GRANTED }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("قبل ما نبدأ", color = Mint, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            "التطبيق ده شغال على تليفونك لوحده: مفيش سيرفر ولا حساب. عشان كده كل إذن هنا ليه سبب، " +
                "ومفيش إذن بيتطلب من غير ما تعرف هو لمين. تقدر ترفض أي واحد وترجع له من صفحة التحكم.",
            color = Dim, fontSize = 12.sp, lineHeight = 19.sp
        )
        Spacer(Modifier.height(12.dp))

        ONBOARD.forEach { (perm, why) ->
            val granted = ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .background(if (granted) PanelHi else Panel, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(if (granted) "✓" else "○", color = if (granted) Mint else Dim, fontSize = 14.sp)
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text(why, color = if (granted) Dim else androidx.compose.material3.MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, lineHeight = 17.sp)
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (missing.isNotEmpty()) {
                Button(
                    onClick = { launcher.launch(missing.map { it.first }.toTypedArray()) },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint)
                ) { Text("اسمح بالباقي", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
            TextButton(onClick = { onDone() }) {
                Text(if (missing.isEmpty()) "يلا بينا" else "كمّل من غيرهم", color = if (missing.isEmpty()) Mint else Dim, fontSize = 12.sp)
            }
        }

        if (missing.isNotEmpty()) {
            TextButton(onClick = {
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) { Text("واحد منهم مقفول خالص؟ افتح إعدادات التطبيق", color = Violet, fontSize = 11.sp) }
        }
    }
}
