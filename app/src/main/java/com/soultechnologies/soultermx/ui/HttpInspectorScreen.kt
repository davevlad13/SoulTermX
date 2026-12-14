package com.soultechnologies.soultermx.ui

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.soultechnologies.soultermx.tools.CaStore
import com.soultechnologies.soultermx.tools.Device
import com.soultechnologies.soultermx.tools.Har
import com.soultechnologies.soultermx.tools.ProxyCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Interactive HTTP Proxy Inspector & Request Replay studio:
 * - Toggle local HTTP/CONNECT proxy on 127.0.0.1:8888 (+ optional TLS MITM via CaStore)
 * - Inspect recorded requests and tap any hit to load it into an editable Replay form
 * - Export recorded traffic to `.har` via Storage Access Framework (CreateDocument)
 */
@Composable
fun HttpInspectorScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(ProxyCore.running) }
    var port by remember { mutableStateOf(ProxyCore.port) }
    var tlsOn by remember { mutableStateOf(ProxyCore.tlsInspect) }
    var hits by remember { mutableStateOf(ProxyCore.hits().reversed()) }
    var bodies by remember { mutableStateOf(ProxyCore.bodies()) }

    var replayOpen by remember { mutableStateOf(false) }
    var reqMethod by remember { mutableStateOf("GET") }
    var reqUrl by remember { mutableStateOf("https://example.com/") }
    var reqHeaders by remember { mutableStateOf("User-Agent: SoulTermX-Replay/1.0") }
    var reqBody by remember { mutableStateOf("") }
    var replayResp by remember { mutableStateOf("") }
    var replaying by remember { mutableStateOf(false) }

    val exportHarLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/har+json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val content = Har.build(ProxyCore.hits(), ProxyCore.bodies())
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray()) }
                }.isSuccess
            }
            if (ok) Toasts.say("اتصدّر ملف HAR بنجاح") else Toasts.error("فشل تصدير ملف HAR")
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("فاحص HTTP وإعادة الإرسال", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    if (running) "شغال على 127.0.0.1:$port · ${hits.size} طلب" else "متوقف — اضغط تشغيل للبداية",
                    color = if (running) Mint else Dim,
                    fontSize = 11.sp,
                )
            }
            Button(
                onClick = {
                    if (ProxyCore.running) {
                        ProxyCore.stop()
                        running = false
                    } else {
                        val p = ProxyCore.start(8888)
                        if (p != null) {
                            port = p
                            running = true
                        } else {
                            Toasts.error("تعذر فتح البورت 8888")
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = if (running) Amber else Mint),
                modifier = Modifier.testTag("http_proxy_toggle_btn"),
            ) {
                Text(if (running) "إيقاف" else "تشغيل 8888", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }

        Row(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("فحص HTTPS (TLS MITM)", color = Body, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text("بيستخدم شهادة CaStore المحلية — التطبيقات اللي بتعمل Pinning هتقفله.", color = Dim, fontSize = 10.sp)
            }
            Switch(
                checked = tlsOn,
                onCheckedChange = { want ->
                    if (want && ProxyCore.ca == null) {
                        ProxyCore.ca = CaStore.ensure(ctx)
                    }
                    ProxyCore.tlsInspect = want
                    tlsOn = want
                },
                modifier = Modifier.testTag("http_tls_switch"),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = {
                    hits = ProxyCore.hits().reversed()
                    bodies = ProxyCore.bodies()
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                modifier = Modifier.testTag("http_refresh_btn"),
            ) { Text("حدّث", color = Body, fontSize = 11.sp) }
            Button(
                onClick = { replayOpen = !replayOpen },
                colors = ButtonDefaults.buttonColors(containerColor = if (replayOpen) Violet else PanelHi),
                modifier = Modifier.testTag("http_replay_toggle_btn"),
            ) { Text(if (replayOpen) "إخفاء Replay" else "طلب Replay", color = Body, fontSize = 11.sp) }
            Button(
                onClick = {
                    if (hits.isEmpty()) Toasts.say("مفيش طلبات متسجلة للتصدير")
                    else exportHarLauncher.launch("soultermx-${System.currentTimeMillis()}.har")
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                modifier = Modifier.testTag("http_export_har_btn"),
            ) { Text("تصدير HAR", color = Mint, fontSize = 11.sp) }
            if (hits.isNotEmpty()) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    ProxyCore.clearHits()
                    ProxyCore.clearBodies()
                    hits = emptyList()
                    bodies = emptyList()
                }) { Text("مسح", color = Danger, fontSize = 11.sp) }
            }
        }

        if (replayOpen) {
            Column(
                Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = reqMethod,
                        onValueChange = { reqMethod = it.uppercase().take(10) },
                        label = { Text("Method", fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.width(100.dp),
                    )
                    OutlinedTextField(
                        value = reqUrl,
                        onValueChange = { reqUrl = it },
                        label = { Text("URL", fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("http_replay_url"),
                    )
                }
                OutlinedTextField(
                    value = reqHeaders,
                    onValueChange = { reqHeaders = it },
                    label = { Text("Headers (Key: Value per line)", fontSize = 10.sp) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (reqMethod != "GET" && reqMethod != "HEAD") {
                    OutlinedTextField(
                        value = reqBody,
                        onValueChange = { reqBody = it },
                        label = { Text("Body", fontSize = 10.sp) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Button(
                    enabled = !replaying,
                    onClick = {
                        replaying = true
                        replayResp = "بيبعت الطلب…"
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { executeReplay(reqMethod, reqUrl, reqHeaders, reqBody) }
                            replayResp = res
                            replaying = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                    modifier = Modifier.testTag("http_replay_send_btn"),
                ) { Text(if (replaying) "شغال…" else "إرسال الطلب", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                if (replayResp.isNotBlank()) {
                    Text(
                        replayResp.take(1500),
                        color = Body2,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                    )
                }
            }
        }

        if (hits.isEmpty()) {
            EmptyState(
                title = "مفيش طلبات HTTP لسه",
                body = "شغّل البروكسي واضبط إعدادات شبكة الواي فاي أو curl على 127.0.0.1:8888، واضغط على أي طلب هنا عشان تعيد إرساله وتعدل هيدراته.",
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(hits) { h ->
                    val bodyPreview = bodies.firstOrNull { it.first == "${h.method} ${h.host}${h.path}" }?.third
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Panel, RoundedCornerShape(10.dp))
                            .clickable {
                                val scheme = if (h.tunnel) "https://" else "http://"
                                reqMethod = if (h.method == "CONNECT") "GET" else h.method
                                reqUrl = "$scheme${h.host}${h.path.ifBlank { "/" }}"
                                replayOpen = true
                            }
                            .padding(9.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(h.method, color = Mint, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Text(h.host + h.path, color = Body, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1)
                            if (h.status > 0) {
                                Text(
                                    "${h.status}",
                                    color = if (h.status < 400) Mint else Danger,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Text(
                            "${Device.human(h.bytes)} · ${h.ms} ms" + if (h.tunnel) " · نفق مشفّر (اضغط للـ Replay)" else " · اضغط للـ Replay",
                            color = Dim,
                            fontSize = 10.sp,
                        )
                        if (!bodyPreview.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                bodyPreview.take(220),
                                color = Body3,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun executeReplay(method: String, rawUrl: String, headersText: String, body: String): String = runCatching {
    val conn = URL(rawUrl.trim()).openConnection() as HttpURLConnection
    conn.requestMethod = method.ifBlank { "GET" }
    conn.connectTimeout = 8000
    conn.readTimeout = 10000
    headersText.lines().forEach { line ->
        val idx = line.indexOf(':')
        if (idx > 0) {
            conn.setRequestProperty(line.substring(0, idx).trim(), line.substring(idx + 1).trim())
        }
    }
    if (body.isNotEmpty() && method != "GET" && method != "HEAD") {
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
    }
    val code = conn.responseCode
    val msg = conn.responseMessage ?: ""
    val stream = if (code >= 400) conn.errorStream else conn.inputStream
    val respBody = stream?.bufferedReader()?.use { it.readText() } ?: ""
    conn.disconnect()
    "HTTP $code $msg\n\n$respBody"
}.getOrElse { "فشل الإرسال: ${it.message ?: it.javaClass.simpleName}" }
