package com.soultechnologies.soultermx.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.Debian
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.mind.Engine
import com.soultechnologies.soultermx.mind.LlamaCpp
import com.soultechnologies.soultermx.term.Pty
import com.soultechnologies.soultermx.tools.CaStore
import com.soultechnologies.soultermx.tools.DebianTools
import com.soultechnologies.soultermx.tools.Device
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Self-Diagnostics & Repair Hub:
 * Displays live status for PTY, JNI LlamaCpp + RAM, Debian rootfs/apt cache, CaStore CA trust,
 * and recent Diag logs, with 1-tap repair actions.
 */
@Composable
fun HealthScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ptyOk by remember { mutableStateOf(false) }
    var llamaOk by remember { mutableStateOf(false) }
    var ramLine by remember { mutableStateOf("") }
    var debianSize by remember { mutableStateOf("") }
    var caExists by remember { mutableStateOf(false) }
    var caTrusted by remember { mutableStateOf(false) }
    var diagText by remember { mutableStateOf("") }

    fun refresh() {
        scope.launch {
            val snap = withContext(Dispatchers.IO) {
                val pty = Pty.available()
                val llama = LlamaCpp.available()
                val m = Device.mem()
                val ram = if (m == null) "غير متاح" else "${Device.human(m.usedKb * 1024)} / ${Device.human(m.totalKb * 1024)} (${m.usedPercent()}%)"
                val (debBytes, debFiles) = DebianTools.rootfsStats()
                val deb = if (Debian.isInstalled()) "${DebianTools.humanBytes(debBytes)} ($debFiles ملف)" else "غير مثبت"
                val caEx = CaStore.exists(ctx)
                val caTr = CaStore.installedInTrustStore(ctx)
                val logs = Diag.read(35)
                listOf(pty, llama, ram, deb, caEx, caTr, logs)
            }
            ptyOk = snap[0] as Boolean
            llamaOk = snap[1] as Boolean
            ramLine = snap[2] as String
            debianSize = snap[3] as String
            caExists = snap[4] as Boolean
            caTrusted = snap[5] as Boolean
            diagText = snap[6] as String
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("فحص صحة وإصلاح التطبيق", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Button(
                onClick = { refresh() },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                modifier = Modifier.testTag("health_refresh_btn"),
            ) { Text("تحديث", color = Body, fontSize = 11.sp) }
        }

        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            StatusRow("الطرفية الحقيقية (PTY)", if (ptyOk) "متاح ✓" else "غير متاح (Pipe)", ptyOk)
            StatusRow("مكتبة الموديل (LlamaCpp JNI)", if (llamaOk) "متاح ✓" else "غير محمّلة", llamaOk)
            StatusRow("حالة العقل المحلي", if (Engine.ready) "محمّل وجاهز ✓" else "مش محمّل حالياً", Engine.ready)
            StatusRow("الذاكرة (RAM)", ramLine, true)
            StatusRow("بيئة ديبيان", debianSize, Debian.isInstalled())
            StatusRow("شهادة الفحص (CaStore)", if (caTrusted) "مثبتة وموثوقة ✓" else if (caExists) "موجودة (غير مثبتة بالنظام)" else "مش مولّدة", caExists)
        }

        Text("إصلاح سريع بضغطة واحدة", color = Violet, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val app = ctx.applicationContext as? Application
                    if (app != null) Env.init(app)
                    Debian.refresh()
                    Debian.ensureAptNet()
                    Toasts.say("اتجددت السكربتات وإعدادات apt")
                    refresh()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Mint),
                modifier = Modifier.weight(1f).testTag("health_repair_env_btn"),
            ) { Text("تحديث سكربتات النظام", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp) }

            Button(
                onClick = {
                    scope.launch {
                        val freed = withContext(Dispatchers.IO) { DebianTools.cleanAptCache() }
                        Toasts.say("اتمسح ${DebianTools.humanBytes(freed)} من كاش apt")
                        refresh()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                modifier = Modifier.weight(1f).testTag("health_clean_cache_btn"),
            ) { Text("تنظيف كاش apt", color = Body, fontSize = 11.sp) }
        }

        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("آخر سجل التشخيص (Diag)", color = Mint, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Button(
                    onClick = { Diag.clear(); diagText = "" },
                    colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                ) { Text("مسح", color = Danger, fontSize = 10.sp) }
            }
            Text(
                diagText.ifBlank { "مفيش أخطاء أو أحداث مسجلة." },
                color = Body3,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                lineHeight = 13.sp,
            )
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(label, color = Body2, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.padding(horizontal = 4.dp))
        Text(value, color = if (ok) Mint else Amber, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
