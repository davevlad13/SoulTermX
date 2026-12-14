package com.soultechnologies.soultermx.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.soultechnologies.soultermx.tools.PcapHunt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Built-in PCAP analyzer: opens a `.pcap` via SAF (zero storage permissions) or loads the latest
 * capture saved by the wardrive sink, extracts IPv4 TCP/UDP payloads, filters text, and runs
 * [PcapHunt.hunt] credential detection.
 */
@Composable
fun PcapViewerScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileLabel by remember { mutableStateOf("") }
    var totalPayloads by remember { mutableIntStateOf(0) }
    var findings by remember { mutableStateOf<List<PcapHunt.Finding>>(emptyList()) }
    var previews by remember { mutableStateOf<List<String>>(emptyList()) }
    var filter by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun inspectFile(f: File, displayName: String) {
        busy = true
        fileLabel = displayName
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val payloads = PcapHunt.payloads(f, limit = 3000)
                val hits = PcapHunt.hunt(payloads, max = 60)
                val ascii = payloads.mapNotNull { bytes ->
                    val s = String(bytes, Charsets.ISO_8859_1)
                        .replace(Regex("[^\\x20-\\x7E\\n]"), ".")
                        .trim()
                    if (s.length >= 8) s.take(260) else null
                }.take(150)
                Triple(payloads.size, hits, ascii)
            }
            totalPayloads = result.first
            findings = result.second
            previews = result.third
            busy = false
        }
    }

    val openPcapLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val tmp = withContext(Dispatchers.IO) {
                runCatching {
                    val out = File(Env.tmp, "inspect-${System.currentTimeMillis()}.pcap")
                    ctx.contentResolver.openInputStream(uri)?.use { i ->
                        out.outputStream().use { o -> i.copyTo(o) }
                    }
                    out
                }.getOrNull()
            }
            if (tmp != null && tmp.length() > 24) {
                inspectFile(tmp, uri.lastPathSegment ?: tmp.name)
            } else {
                Toasts.error("تعذر قراءة ملف PCAP")
            }
        }
    }

    val filteredPreviews = remember(previews, filter) {
        val q = filter.trim().lowercase()
        if (q.isEmpty()) previews else previews.filter { it.lowercase().contains(q) }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("عارض وباحث ملفات PCAP", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { openPcapLauncher.launch(arrayOf("*/*")) },
                colors = ButtonDefaults.buttonColors(containerColor = Mint),
                modifier = Modifier.testTag("pcap_open_btn"),
            ) { Text("اختر ملف PCAP", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
            Button(
                onClick = {
                    val f = PcapHunt.newestCapture()
                    if (f == null) Toasts.say("مفيش ملفات pcap محفوظة لسه")
                    else inspectFile(f, f.name)
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                modifier = Modifier.testTag("pcap_latest_btn"),
            ) { Text("آخر التقاط", color = Body, fontSize = 11.sp) }
        }

        if (fileLabel.isNotBlank()) {
            Text(
                if (busy) "بفحص $fileLabel…" else "$fileLabel · $totalPayloads حزمة مقروءة · ${findings.size} نتيجة حساسة",
                color = if (findings.isNotEmpty()) Amber else Dim,
                fontSize = 11.sp,
            )
        }

        OutlinedTextField(
            value = filter,
            onValueChange = { filter = it },
            placeholder = { Text("فلتر جوه محتوى الحزم (مثال: GET أو Cookie)…", fontSize = 11.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("pcap_filter_input"),
        )

        if (fileLabel.isBlank()) {
            EmptyState(
                title = "افتح ملف PCAP للتحليل",
                body = "تقدر تختار أي ملف .pcap من جهازك أو تفتح آخر ملف سجله كارت الواي فاي، وهستخرج الـ HTTP / كلمات السر الواضحة فيه من غير أي اتصال بالنت.",
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (findings.isNotEmpty()) {
                    item {
                        Text("نتائج حساسة مكتشفة (${findings.size})", color = Danger, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    items(findings) { f ->
                        Column(Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(10.dp)).padding(9.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(f.kind, color = Danger, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                Spacer(Modifier.weight(1f))
                                Text(f.value, color = Mint, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }
                            Text(f.where, color = Body2, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                        }
                    }
                }
                if (filteredPreviews.isNotEmpty()) {
                    item {
                        Text("مقتطفات الحزم (${filteredPreviews.size})", color = Violet, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    items(filteredPreviews) { line ->
                        Text(
                            line,
                            color = Body2,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Panel, RoundedCornerShape(8.dp))
                                .padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}
