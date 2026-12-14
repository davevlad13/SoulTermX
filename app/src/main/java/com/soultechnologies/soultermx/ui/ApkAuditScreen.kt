package com.soultechnologies.soultermx.ui

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.tools.ApkInspect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * APK Manifest & Signature Auditor:
 * - Inspects an `.apk` file picked via SAF (zero storage permissions)
 * - Or audits installed packages visible to the app via [PackageManager]
 */
@Composable
fun ApkAuditScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) } // packageName to label
    var query by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf<ApkInspect.Summary?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            runCatching {
                val pm = ctx.packageManager
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
                    .map { pi -> pi.packageName to (pi.applicationInfo?.loadLabel(pm)?.toString() ?: pi.packageName) }
                    .sortedBy { it.second.lowercase() }
            }.getOrDefault(emptyList())
        }
    }

    val pickApkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val s = withContext(Dispatchers.IO) {
                val tmp = File(Env.tmp, "audit-${System.currentTimeMillis()}.apk")
                try {
                    ctx.contentResolver.openInputStream(uri)?.use { i ->
                        tmp.outputStream().use { o -> i.copyTo(o) }
                    }
                    extractArchiveSummary(ctx.packageManager, tmp.path)
                } finally {
                    runCatching { tmp.delete() }
                }
            }
            busy = false
            if (s == null) Toasts.error("ملف APK غير صالح") else summary = s
        }
    }

    val filtered = remember(apps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) apps else apps.filter { it.first.lowercase().contains(q) || it.second.lowercase().contains(q) }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("مدقق ملفات APK والتطبيقات", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("بيفحص الأذونات، المكونات المكشوفة، targetSdk، وبصمة التوقيع.", color = Dim, fontSize = 10.sp)
            }
            Button(
                onClick = { pickApkLauncher.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                colors = ButtonDefaults.buttonColors(containerColor = Mint),
                modifier = Modifier.testTag("apk_pick_file_btn"),
            ) { Text("اختر APK", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
        }

        val current = summary
        if (current != null) {
            val highlights = remember(current) { ApkInspect.highlights(current) }
            Column(
                Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(10.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(ApkInspect.count(current), color = Mint, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { summary = null }) { Text("إغلاق", color = Dim, fontSize = 11.sp) }
                }
                Text("SHA-256: ${current.signerSha256}", color = Dim, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                highlights.forEach { h ->
                    val col = if (h.startsWith("صلاحية") || h.startsWith("targetSdk")) Amber else Body2
                    Text("• $h", color = col, fontSize = 11.sp)
                }
            }
        }

        if (busy) Text("جاري قراءة البيان والتوقيع…", color = Mint, fontSize = 11.sp)

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("ابحث باسم التطبيق أو الحزمة (${apps.size})…", fontSize = 11.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("apk_search_input"),
        )

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(filtered, key = { it.first }) { (pkg, label) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Panel, RoundedCornerShape(10.dp))
                        .clickable {
                            busy = true
                            scope.launch {
                                val s = withContext(Dispatchers.IO) { extractInstalledSummary(ctx.packageManager, pkg) }
                                busy = false
                                if (s == null) Toasts.error("تعذر فحص $pkg") else summary = s
                            }
                        }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(label, color = Body, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                        Text(pkg, color = Dim, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                    }
                    Text("افحص ←", color = Mint, fontSize = 11.sp)
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun packageFlags(): Int {
    var flags = PackageManager.GET_PERMISSIONS or
        PackageManager.GET_ACTIVITIES or
        PackageManager.GET_SERVICES or
        PackageManager.GET_RECEIVERS
    flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        flags or PackageManager.GET_SIGNING_CERTIFICATES
    } else {
        flags or PackageManager.GET_SIGNATURES
    }
    return flags
}

private fun extractInstalledSummary(pm: PackageManager, pkg: String): ApkInspect.Summary? = runCatching {
    val pi = pm.getPackageInfo(pkg, packageFlags())
    buildSummary(pi)
}.getOrNull()

private fun extractArchiveSummary(pm: PackageManager, path: String): ApkInspect.Summary? = runCatching {
    val pi = pm.getPackageArchiveInfo(path, packageFlags()) ?: return null
    buildSummary(pi)
}.getOrNull()

@Suppress("DEPRECATION")
private fun buildSummary(pi: PackageInfo): ApkInspect.Summary {
    val perms = pi.requestedPermissions?.toList() ?: emptyList()
    val exported = ArrayList<String>()
    pi.activities?.filter { it.exported }?.forEach { exported.add("Activity: ${it.name.substringAfterLast('.')}") }
    pi.services?.filter { it.exported }?.forEach { exported.add("Service: ${it.name.substringAfterLast('.')}") }
    pi.receivers?.filter { it.exported }?.forEach { exported.add("Receiver: ${it.name.substringAfterLast('.')}") }

    val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        pi.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
    } else {
        pi.signatures?.firstOrNull()?.toByteArray()
    }
    val sha = if (sigBytes != null) {
        MessageDigest.getInstance("SHA-256").digest(sigBytes).joinToString(":") { "%02X".format(it) }
    } else "غير متاح"

    return ApkInspect.Summary(
        pkg = pi.packageName ?: "?",
        versionName = pi.versionName ?: "?",
        targetSdk = pi.applicationInfo?.targetSdkVersion ?: 0,
        permissions = perms,
        exported = exported.take(25),
        signerSha256 = sha,
    )
}
