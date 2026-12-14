package com.soultechnologies.soultermx.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.soultechnologies.soultermx.mind.Mind
import com.soultechnologies.soultermx.radio.RadioMemory
import com.soultechnologies.soultermx.radio.wardrive.CaptureVault
import com.soultechnologies.soultermx.radio.wardrive.PcapSink
import com.soultechnologies.soultermx.radio.wardrive.PmkidCapture
import com.soultechnologies.soultermx.tools.Automation
import com.soultechnologies.soultermx.tools.ApkInspect
import com.soultechnologies.soultermx.mind.Budget
import com.soultechnologies.soultermx.mind.Planner
import com.soultechnologies.soultermx.mind.Retrieval
import com.soultechnologies.soultermx.bubble.BubbleService
import com.soultechnologies.soultermx.tools.Ble
import com.soultechnologies.soultermx.tools.Qr
import com.soultechnologies.soultermx.tools.HashCrack
import com.soultechnologies.soultermx.tools.Topology
import com.soultechnologies.soultermx.tools.Campaign
import com.soultechnologies.soultermx.tools.Towers
import com.soultechnologies.soultermx.tools.RfAlarm
import com.soultechnologies.soultermx.tools.PcapHunt
import com.soultechnologies.soultermx.tools.CaStore
import com.soultechnologies.soultermx.tools.Connections
import com.soultechnologies.soultermx.tools.DnsVpnService
import com.soultechnologies.soultermx.tools.Har
import com.soultechnologies.soultermx.tools.Crack
import com.soultechnologies.soultermx.tools.ProxyCore
import com.soultechnologies.soultermx.tools.RootCheck
import com.soultechnologies.soultermx.tools.Scripts
import com.soultechnologies.soultermx.tools.LocalServer
import com.soultechnologies.soultermx.tools.Mqtt
import com.soultechnologies.soultermx.tools.Nfc
import com.soultechnologies.soultermx.tools.Usage
import com.soultechnologies.soultermx.tools.Places
import com.soultechnologies.soultermx.tools.Daily
import com.soultechnologies.soultermx.tools.Device
import com.soultechnologies.soultermx.tools.Security
import com.soultechnologies.soultermx.tools.SysTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

/**
 * The rest of the daily tools: a speed test that asks first, an auditor of this app's own
 * permissions, notes, contacts, and a message that shows the exact text before it sends.
 *
 * Nothing here repeats a question it already answered, and the message asks every single time:
 * each one costs him money.
 */
@Composable
fun SpeedCard() {
    var confirm by remember { mutableStateOf(false) }
    var out by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PanelBox("سرعة النت") {
        Text("بينزّل ٥ ميجا من نتك ويقيس. مش هيعمل حاجة غير لما توافق.", color = Dim, fontSize = 11.sp)
        Button(onClick = { confirm = true }, colors = ButtonDefaults.buttonColors(containerColor = Mint), modifier = Modifier.padding(top = 6.dp)) {
            Text(if (busy) "بيقس…" else "قس السرعة", color = Ink, fontSize = 12.sp)
        }
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("تنزيل ٥ ميجا؟") },
            text = { Text("ده بيستهلك من باقة النت بتاعتك. تحب أكمل؟") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    busy = true
                    scope.launch {
                        val mbps = withContext(Dispatchers.IO) { speedMbps() }
                        out = if (mbps == null) "مش قادر أقيس دلوقتي — اتأكد إن فيه نت." else String.format("%.2f ميجابت/ثانية", mbps)
                        busy = false
                    }
                }) { Text("أيوه") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("لأ") } }
        )
    }
}

private fun speedMbps(): Double? = runCatching {
    val bytes = 5_000_000
    val url = URL("https://speed.cloudflare.com/__down?bytes=$bytes")
    val conn = url.openConnection() as java.net.HttpURLConnection
    conn.connectTimeout = 10_000
    conn.readTimeout = 20_000
    conn.setRequestProperty("User-Agent", "SoulTermX/1.0 (Android)")
    val t0 = System.currentTimeMillis()
    var read = 0L
    conn.inputStream.use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            read += n
        }
    }
    conn.disconnect()
    val ms = (System.currentTimeMillis() - t0).coerceAtLeast(1)
    if (read <= 0) null else (read * 8.0 / 1000.0 / (ms / 1000.0))
}.getOrNull()

@Composable
fun PermissionsCard(ctx: Context) {
    val rows = remember {
        listOf(
            Manifest.permission.ACCESS_FINE_LOCATION to "الموقع (أسماء الشبكات)",
            Manifest.permission.RECORD_AUDIO to "الميكروفون (الكلام)",
            Manifest.permission.CAMERA to "الكاميرا",
            Manifest.permission.READ_CONTACTS to "جهات الاتصال",
            Manifest.permission.SEND_SMS to "إرسال رسالة",
            Manifest.permission.WRITE_EXTERNAL_STORAGE to "التخزين (التصدير)",
        ).map { (p, label) ->
            val granted = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
            label to granted
        }
    }
    val apps = remember { runCatching { ctx.packageManager.getInstalledPackages(0).size }.getOrDefault(0) }
    PanelBox("أذونات التطبيق") {
        rows.forEach { (label, granted) ->
            Text((if (granted) "✓ " else "✗ ") + label, color = if (granted) Mint else Amber, fontSize = 11.sp)
        }
        Text("تطبيقات على الجهاز: $apps", color = Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        Text("الصلاحيات دي مالهاش علاقة بأذونات التطبيقات التانية — أندرويد ١٠ مابيديش حد يشوف أذونات غيره.", color = Dim, fontSize = 10.sp)
    }
}

@Composable
fun NotesCard() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(loadNotes(ctx)) }
    PanelBox("ملاحظات") {
        OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("ملاحظة", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = {
                if (text.isNotBlank()) {
                    saveNote(ctx, text.trim())
                    saved = loadNotes(ctx)
                    text = ""
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("احفظ", color = Ink, fontSize = 12.sp) }
            Button(onClick = {
                val all = saved.joinToString("\n")
                if (all.isNotBlank()) Mind.ask("لخّص الملاحظات دي في ٣ سطور:\n$all")
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("لخّص في الشات", fontSize = 12.sp) }
        }
        saved.take(4).forEach { Text("· $it", color = Body, fontSize = 11.sp) }
        if (saved.isEmpty()) Text("مفيش ملاحظات لسه", color = Dim, fontSize = 11.sp)
    }
}

private fun prefs(ctx: Context) = ctx.getSharedPreferences("daily", Context.MODE_PRIVATE)

private fun loadNotes(ctx: Context): List<String> =
    (prefs(ctx).getString("notes", "") ?: "").split("\u0001").filter { it.isNotBlank() }.reversed()

private fun saveNote(ctx: Context, note: String) {
    val old = prefs(ctx).getString("notes", "") ?: ""
    val all = (old + "\u0001" + note).split("\u0001").filter { it.isNotBlank() }.takeLast(50)
    prefs(ctx).edit().putString("notes", all.joinToString("\u0001")).apply()
}

@Composable
fun ContactsCard(ctx: Context) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    PanelBox("جهات الاتصال") {
        if (!granted) {
            Text("مش متاح: محتاج إذن جهات الاتصال", color = Dim, fontSize = 11.sp)
            Button(onClick = { ask.launch(Manifest.permission.READ_CONTACTS) }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi), modifier = Modifier.padding(top = 4.dp)) {
                Text("امنح الإذن", fontSize = 12.sp)
            }
        } else {
            OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("اسم أو رقم", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                results = searchContacts(ctx, query)
                note = if (results.isEmpty()) "مفيش نتيجة" else ""
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint), modifier = Modifier.padding(top = 6.dp)) { Text("ابحث", color = Ink, fontSize = 12.sp) }
            if (note.isNotBlank()) Text(note, color = Dim, fontSize = 11.sp)
            results.take(8).forEach { (name, number) -> Text("· $name — $number", color = Body, fontSize = 11.sp) }
        }
    }
}

private fun searchContacts(ctx: Context, q: String): List<Pair<String, String>> = runCatching {
    val out = ArrayList<Pair<String, String>>()
    val cursor = ctx.contentResolver.query(
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
        if (q.isBlank()) null else ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
        if (q.isBlank()) null else arrayOf("%$q%"),
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
    )
    cursor?.use { c ->
        while (c.moveToNext() && out.size < 30) {
            out.add((c.getString(0) ?: "?") to (c.getString(1) ?: "?"))
        }
    }
    out
}.getOrDefault(emptyList())

@Composable
fun SmsCard(ctx: Context) {
    var to by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    PanelBox("رسالة") {
        OutlinedTextField(value = to, onValueChange = { to = it }, label = { Text("الرقم", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("نص الرسالة", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            if (!granted) { ask.launch(Manifest.permission.SEND_SMS); return@Button }
            if (to.isBlank() || body.isBlank()) { note = "اكتب الرقم والنص"; return@Button }
            confirm = true
        }, colors = ButtonDefaults.buttonColors(containerColor = Mint), modifier = Modifier.padding(top = 6.dp)) {
            Text("ابعت", color = Ink, fontSize = 12.sp)
        }
        if (note.isNotBlank()) Text(note, color = Amber, fontSize = 11.sp)
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("هتبعت الرسالة دي؟") },
            text = { Text("إلى: $to\n\n$body\n\nكل رسالة بتتكلف فلوس، ومفيش «متسألش تاني».") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    val ok = runCatching {
                        @Suppress("DEPRECATION")
                        SmsManager.getDefault().sendTextMessage(to.trim(), null, body, null, null)
                    }.isSuccess
                    note = if (ok) "اتبعتت" else "مش قادر أبعت — الإذن أو الرقم"
                    if (ok) body = ""
                }) { Text("ابعت فعلًا") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("لأ") } }
        )
    }
}

@Composable
internal fun PanelBox(title: String, body: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(Space.corner)) {
        Column(Modifier.fillMaxWidth().padding(Space.m)) {
            Text(title, color = Mint, fontWeight = FontWeight.Bold, fontSize = Type.card)
            Column(Modifier.padding(top = Space.s)) { body() }
        }
    }
}


/** Item 103: name a hash from its shape. Item 104: write up what was found. */
@Composable
fun SecurityCard(ctx: Context, onCopy: (String) -> Unit) {
    var hash by remember { mutableStateOf("") }
    var guess by remember { mutableStateOf<List<String>>(emptyList()) }
    var report by remember { mutableStateOf("") }
    PanelBox("أمن") {
        OutlinedTextField(value = hash, onValueChange = { hash = it }, label = { Text("بصمة تحب تعرف نوعها", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { guess = Security.identifyHash(hash) }, colors = ButtonDefaults.buttonColors(containerColor = Mint), modifier = Modifier.padding(top = 6.dp)) {
            Text("اعرف النوع", color = Ink, fontSize = 12.sp)
        }
        if (guess.isNotEmpty()) Text("ممكن تكون: " + guess.joinToString(" / "), color = Body, fontSize = 12.sp)
        else if (hash.isNotBlank()) Text("مش شكل بصمة معروفة", color = Dim, fontSize = 11.sp)
        Button(onClick = {
            val nets = runCatching { RadioMemory.countNets() }.getOrDefault(0)
            val devs = runCatching { RadioMemory.countDevices() }.getOrDefault(0)
            report = Security.report(
                "الجهاز نفسه",
                listOf(
                    "الراديو" to listOf("شبكات محفوظة: $nets", "أجهزة محفوظة: $devs"),
                    "الملاحظات" to loadNotes(ctx).take(10),
                )
            )
        }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi), modifier = Modifier.padding(top = 6.dp)) {
            Text("اعمل تقرير", fontSize = 12.sp)
        }
        if (report.isNotBlank()) {
            Text(report.take(800), color = Body, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
            Button(onClick = { onCopy(report) }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("انسخ التقرير", fontSize = 11.sp) }
        }
    }
}


/** Item 79: what the card caught, kept where he can find it. */
@Composable
fun CaptureVaultCard() {
    var saved by remember { mutableStateOf("") }
    val hits = remember { PmkidCapture.history.toList() }
    val files = remember { CaptureVault.files() }
    PanelBox("خزنة الكابتشر (${hits.size})") {
        Text(
            "بيحفظ الـPMKID والـhandshake اللي الكارت لقطهم: ملف نصي بالتفاصيل، وملف 22000 للـPMKID.",
            color = Dim, fontSize = 11.sp
        )
        Button(onClick = {
            val now = PmkidCapture.history.toList()
            val f = CaptureVault.save(now)
            saved = if (f == null) "مفيش حاجة اتلقطت لسه" else "اتحفظ في ${f.path}"
        }, colors = ButtonDefaults.buttonColors(containerColor = Mint), modifier = Modifier.padding(top = 6.dp)) {
            Text("احفظ اللي اتلقط", color = Ink, fontSize = 12.sp)
        }
        if (saved.isNotBlank()) Text(saved, color = Body, fontSize = 11.sp)
        if (files.isNotEmpty()) Text("آخر ملفات: " + files.take(3).joinToString(" · ") { it.name }, color = Dim, fontSize = 10.sp)
        Text("مش بيتحفظ pcap خام: الكارت بيدينا نتيجة الالتقاط مش كل الفريمات.", color = Dim, fontSize = 10.sp)
    }
}


/**
 * Items 87 to 91 as recipes over Debian, never as model tools: the command library is part of the
 * prompt, and adding to it would move the pinned bytes. Every one of these names its target in a
 * confirm before it runs, every time, with no "don't ask again" anywhere.
 */
@Composable
fun HomeNetworkCard() {
    var target by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<String, String>?>(null) }
    var out by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    PanelBox("شبكة البيت") {
        OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("عنوان أو اسم", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = {
                val t = target.trim().ifBlank { "192.168.1.1" }
                pending = ("شهادة TLS على $t" to "echo | openssl s_client -connect $t:443 -servername $t 2>/dev/null | openssl x509 -noout -subject -issuer -dates")
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("شهادة TLS", fontSize = 11.sp) }
            Button(onClick = {
                val t = target.trim().ifBlank { "example.com" }
                pending = ("سجلات DNS لـ$t" to "for r in A MX TXT NS; do echo \"== \$r\"; dig +short \$r $t; done")
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("سجلات DNS", fontSize = 11.sp) }
            Button(onClick = {
                pending = ("المسارات والجيت واي" to "ip -brief addr; echo; ip route")
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("المسارات", fontSize = 11.sp) }
            Button(onClick = {
                pending = ("الأجهزة المجاورة" to "ip neigh show")
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("الجيران", fontSize = 11.sp) }
        }
        if (out.isNotBlank()) Text(out.take(800), color = Body, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
        Text("بيشتغل جوه ديبيان، والهدف بيبان في التأكيد قبل التنفيذ.", color = Dim, fontSize = 10.sp)
    }
    val p = pending
    if (p != null) {
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(p.first) },
            text = { Text("هيشتغل الأمر ده على الهدف ده:\n\n" + p.second) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    out = "بشتغل…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { SysTools.debian(p.second) }
                        out = if (r.ar.isBlank()) "مفيش مخرجات" else r.ar
                    }
                }) { Text("شغّله") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("لأ") } }
        )
    }
}


/** Item 93: a pcap of what the card hears. Says plainly that it is not device-verified yet. */
@Composable
fun PcapCard() {
    var on by remember { mutableStateOf(PcapSink.running) }
    var info by remember { mutableStateOf(PcapSink.path) }
    var tick by remember { mutableStateOf(0) }
    var mac by remember { mutableStateOf("") }
    var filterOn by remember { mutableStateOf(PcapSink.filter != null) }
    LaunchedEffect(on) {
        while (on) { delay(1000); tick++ }
    }
    val frames = remember(tick, on) { PcapSink.frames }
    val bytes = remember(tick, on) { PcapSink.bytes }
    PanelBox("تسجيل pcap") {
        Text("بيسجل الفريمات اللي الكارت بيستقبلها في ملف pcap (رينج ٤ ميجا، وحد أقصى ٦٤ ميجا للجلسة).", color = Dim, fontSize = 11.sp)
        Text("لسه مااتجربش على الجهاز ده — جرّبه مرة وقولّي.", color = Amber, fontSize = 10.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = {
                if (on) { info = PcapSink.stop() ?: ""; on = false }
                else { info = PcapSink.start() ?: "مش قادر أفتح ملف — التخزين؟"; on = PcapSink.running }
            }, colors = ButtonDefaults.buttonColors(containerColor = if (on) Amber else Mint)) {
                Text(if (on) "وقّف" else "سجّل", color = Ink, fontSize = 12.sp)
            }
            if (on) Text("$frames فريم · ${Daily.humanBytes(bytes)}", color = Body, fontSize = 11.sp)
        }
        OutlinedTextField(value = mac, onValueChange = { mac = it.trim() }, label = { Text("BSSID للفلتر (اختياري)", fontSize = 10.sp) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (PcapSink.setFilter(mac)) { filterOn = PcapSink.filter != null; info = if (filterOn) "بيسجل الفريمات اللي فيها $mac بس" else "الفلتر اتشال" }
                else info = "العنوان مش MAC صحيح"
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("طبّق الفلتر", fontSize = 11.sp) }
            if (filterOn) Text("${PcapSink.skipped} فريم مستبعد", color = Dim, fontSize = 10.sp)
        }
        Text("الفلتر ده في التطبيق: الكارت بياخد كل الفريمات وانا بكتب اللي فيها العنوان بس. مش التقاط موجّه من الكارت.", color = Dim, fontSize = 10.sp)
        if (info.isNotBlank()) Text(info, color = Body, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
    }
}


/**
 * Item 85: a wordlist against a PMKID he already holds. Nothing leaves the phone, nothing is sent,
 * and the card says how slow this is on a phone CPU and that a handshake cannot be checked here.
 */
@Composable
fun CrackCard() {
    var line by remember { mutableStateOf("") }
    var words by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    PanelBox("كسر PMKID") {
        OutlinedTextField(value = line, onValueChange = { line = it }, label = { Text("سطر 22000", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = words, onValueChange = { words = it }, label = { Text("كلمات، واحدة في كل سطر", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Text("بطيء على الموبايل: كل كلمة PBKDF2 4096 لفة. بيشتغل على PMKID بس، مش على handshake.", color = Dim, fontSize = 10.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = {
                val t = Crack.parse22000(line)
                val list = words.lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (t == null) { out = "السطر مش سطر 22000 صحيح"; return@Button }
                if (list.isEmpty()) { out = "اكتب كلمات"; return@Button }
                running = true; tried = 0; out = "بجرب…"
                scope.launch {
                    val hit = withContext(Dispatchers.Default) {
                        Crack.tryWordlist(list, t) { n -> tried = n; running }
                    }
                    out = when {
                        hit != null -> "لقيتها: $hit"
                        !running -> "وقفت عند $tried كلمة"
                        else -> "مفيش واحدة منهم نافعة ($tried كلمة)"
                    }
                    running = false
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("جرّب", color = Ink, fontSize = 12.sp) }
            if (running) Button(onClick = { running = false }, colors = ButtonDefaults.buttonColors(containerColor = Amber)) { Text("وقّف", color = Ink, fontSize = 12.sp) }
        }
        if (out.isNotBlank()) Text(out + if (tried > 0) " · $tried" else "", color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}


/** Items 107, 109, 111 and 115: backup, a webhook he aims himself, and local rules. */
@Composable
fun AutomationCard(ctx: Context) {
    var out by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var ruleText by remember { mutableStateOf("") }
    var afterHour by remember { mutableStateOf("") }
    var onCharge by remember { mutableStateOf(false) }
    var rules by remember { mutableStateOf(loadRules(ctx)) }
    var confirmUrl by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    PanelBox("أتمتة") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val root = ctx.dataDir
                val files = listOf(ctx.filesDir, File(root, "databases"), File(root, "shared_prefs"))
                    .flatMap { d -> d.walkTopDown().filter { it.isFile }.toList() }
                val outFile = File("/sdcard/SoulTermX/backup-" + System.currentTimeMillis() + ".zip")
                val ok = Automation.backup(files, root, outFile)
                out = if (ok) "اتحفظ: ${outFile.path} (${files.size} ملف)" else "مش قادر أحفظ — التخزين؟"
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("احفظ نسخة", color = Ink, fontSize = 11.sp) }
            Button(onClick = {
                val newest = File("/sdcard/SoulTermX").listFiles()?.filter { it.name.startsWith("backup-") && it.name.endsWith(".zip") }
                    ?.maxByOrNull { it.lastModified() }
                out = if (newest == null) "مفيش نسخة محفوظة"
                else {
                    val n = Automation.restore(newest, ctx.dataDir)
                    "اترجّع $n ملف من ${newest.name} — اقفل التطبيق وافتحه تاني."
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("ارجّع نسخة", fontSize = 11.sp) }
        }
        OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Webhook URL", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("JSON", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { if (url.isBlank()) out = "اكتب اللينك" else confirmUrl = url },
            colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("ابعت", fontSize = 11.sp) }
        Text("قواعد", color = Mint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        OutlinedTextField(value = ruleText, onValueChange = { ruleText = it }, label = { Text("التنبيه", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value = afterHour, onValueChange = { afterHour = it.filter { c -> c.isDigit() } }, label = { Text("بعد الساعة", fontSize = 10.sp) }, modifier = Modifier.width(120.dp))
            Button(onClick = { onCharge = !onCharge }, colors = ButtonDefaults.buttonColors(containerColor = if (onCharge) Mint else PanelHi)) {
                Text(if (onCharge) "على الشاحن ✓" else "على الشاحن", color = if (onCharge) Ink else Dim, fontSize = 10.sp)
            }
        }
        Button(onClick = {
            if (ruleText.isBlank()) { out = "اكتب نص التنبيه"; return@Button }
            val r = Automation.Rule(
                id = (System.currentTimeMillis() and 0x7fffffff).toInt(),
                text = ruleText.trim(),
                afterHour = afterHour.toIntOrNull() ?: -1,
                onlyOnCharge = onCharge,
            )
            rules = rules + r
            saveRules(ctx, rules)
            ruleText = ""; afterHour = ""; onCharge = false
            out = "اتحفظت القاعدة"
        }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("احفظ القاعدة", color = Ink, fontSize = 11.sp) }
        Button(onClick = {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val charging = bm?.isCharging ?: false
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val due = Automation.due(rules, hour, charging)
            due.forEach { postRule(ctx, it.text) }
            out = if (due.isEmpty()) "مفيش قاعدة مستحقة دلوقتي (الساعة $hour، شاحن: $charging)" else "اطلقت ${due.size}: " + due.joinToString(" · ") { it.text }
        }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("افحص دلوقتي", fontSize = 11.sp) }
        if (rules.isNotEmpty()) Text("${rules.size} قاعدة محفوظة", color = Dim, fontSize = 10.sp)
        Text("القواعد بتتفحص وانت فاتح التطبيق — أندرويد ١٠ مش بيسيب مؤقت شغال في الخلفية.", color = Dim, fontSize = 10.sp)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
    val cu = confirmUrl
    if (cu != null) {
        AlertDialog(
            onDismissRequest = { confirmUrl = null },
            title = { Text("هيبعت JSON للعنوان ده؟") },
            text = { Text(cu + "\n\n" + body.take(300)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmUrl = null
                    out = "بيبعت…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { Automation.postJson(cu, body.ifBlank { "{}" }) }
                        out = if (r == null) "فشل الإرسال" else "رد ${r.first}: " + r.second
                    }
                }) { Text("ابعت") }
            },
            dismissButton = { TextButton(onClick = { confirmUrl = null }) { Text("لأ") } }
        )
    }
}

private fun rulesPrefs(ctx: Context) = ctx.getSharedPreferences("rules", Context.MODE_PRIVATE)

private fun loadRules(ctx: Context): List<Automation.Rule> =
    (rulesPrefs(ctx).getString("rules", "") ?: "").split("\n").mapNotNull { line ->
        val p = line.split("|")
        if (p.size < 4) null else Automation.Rule(p[0].toIntOrNull() ?: return@mapNotNull null, p[1], p[2].toIntOrNull() ?: -1, p[3] == "1")
    }

private fun saveRules(ctx: Context, rules: List<Automation.Rule>) {
    rulesPrefs(ctx).edit().putString("rules", rules.joinToString("\n") { "${it.id}|${it.text}|${it.afterHour}|${if (it.onlyOnCharge) 1 else 0}" }).apply()
}

private fun postRule(ctx: Context, text: String) {
    runCatching {
        com.soultechnologies.soultermx.radio.WatchAlert.channel(ctx)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val n = androidx.core.app.NotificationCompat.Builder(ctx, com.soultechnologies.soultermx.radio.WatchAlert.CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("قاعدة اشتغلت")
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        nm.notify(9000 + (text.hashCode() and 0xff), n)
    }
}

/** Items 110, 112, 113 and 114: the phone as a small server on his own network. */
@Composable
fun ServerCard() {
    var out by remember { mutableStateOf("") }
    var on by remember { mutableStateOf(LocalServer.running) }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("1883") }
    var topic by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf("") }
    var confirmMqtt by remember { mutableStateOf(false) }
    var confirmSsh by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val sshCmd = "apt-get install -y openssh-server && ssh-keygen -A && mkdir -p /run/sshd && /usr/sbin/sshd -p 8022; echo exit=$?"
    PanelBox("سيرفر الموبايل") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (on) { LocalServer.stop(); on = false; out = "وقّفت السيرفر" }
                else {
                    val ok = LocalServer.start(8080)
                    on = ok
                    out = if (!ok) "مش قادر أفتح البورت ٨٠٨٠"
                    else "شغال: http://" + (LocalServer.lanAddress() ?: "127.0.0.1") + ":8080"
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = if (on) Amber else Mint)) {
                Text(if (on) "وقّف السيرفر" else "شغّل السيرفر", color = Ink, fontSize = 11.sp)
            }
            if (on) Text("/ بيوري الحالة، /files بيوري /sdcard", color = Dim, fontSize = 10.sp)
        }
        Text("السيرفر ده HTTP على شبكتك المحلية، مش SMB ولا FTP. بيقف لما التطبيق يتقفل.", color = Dim, fontSize = 10.sp)
        Text("MQTT", color = Mint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value = host, onValueChange = { host = it.trim() }, label = { Text("Broker", fontSize = 10.sp) }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = port, onValueChange = { port = it.filter { c -> c.isDigit() } }, label = { Text("Port", fontSize = 10.sp) }, modifier = Modifier.width(80.dp))
        }
        OutlinedTextField(value = topic, onValueChange = { topic = it.trim() }, label = { Text("Topic", fontSize = 10.sp) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = payload, onValueChange = { payload = it }, label = { Text("Payload", fontSize = 10.sp) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            if (host.isBlank() || topic.isBlank()) { out = "اكتب العنوان وال topic"; return@Button }
            confirmMqtt = true
        }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("انشر", fontSize = 11.sp) }
        Text("SSH", color = Mint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        Button(onClick = { confirmSsh = true }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("شغّل sshd على 8022", fontSize = 11.sp) }
        Text("بيفتح sshd جوه ديبيان. بروتوس مش بيشغّل خدمة دايمة، فلو التطبيق اتقفل الخدمة بتقف معاه.", color = Dim, fontSize = 10.sp)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
    if (confirmMqtt) {
        val line = host + ":" + port + " → " + topic + " · " + payload
        AlertDialog(
            onDismissRequest = { confirmMqtt = false },
            title = { Text("هينشر الرسالة دي؟") },
            text = { Text(line) },
            confirmButton = {
                TextButton(onClick = {
                    confirmMqtt = false
                    out = "بينشر…"
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { Mqtt.publish(host, port.toIntOrNull() ?: 1883, topic, payload) }
                        out = if (ok) "اتبعتت" else "فشل الاتصال بالـ broker"
                    }
                }) { Text("انشر") }
            },
            dismissButton = { TextButton(onClick = { confirmMqtt = false }) { Text("لأ") } }
        )
    }
    if (confirmSsh) {
        AlertDialog(
            onDismissRequest = { confirmSsh = false },
            title = { Text("هينفذ الأمر ده جوه ديبيان؟") },
            text = { Text(sshCmd) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSsh = false
                    out = "بينفذ…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { SysTools.debian(sshCmd) }
                        out = (if (r.ok) "شغال على 8022. " else "فشل. ") + r.ar.take(400)
                    }
                }) { Text("نفّذ") }
            },
            dismissButton = { TextButton(onClick = { confirmSsh = false }) { Text("لأ") } }
        )
    }
}

/** Item 108: named places with a radius, and whether he is inside one right now. */
@Composable
fun PlacesCard(ctx: Context) {
    var out by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var radius by remember { mutableStateOf("200") }
    var lat by remember { mutableStateOf("") }
    var lon by remember { mutableStateOf("") }
    var places by remember { mutableStateOf(loadPlaces(ctx)) }
    var here by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    val scope = rememberCoroutineScope()

    fun refresh() {
        out = "بقرأ الموقع…"
        scope.launch {
            val loc = withContext(Dispatchers.IO) { Daily.lastLocation(ctx) }
            if (loc == null) {
                here = null
                out = "مش متاح: مفيش قراية موقع حديثة. افتح الموقع من إعدادات أندرويد أو استنى ثانية في مكان مفتوح."
                return@launch
            }
            here = loc
            lat = String.format("%.5f", loc.first)
            lon = String.format("%.5f", loc.second)
            out = if (places.isEmpty()) "قرأت موقعك. احفظ مكان الأول."
            else places.joinToString("\n") { Places.line(it, loc.first, loc.second) }
        }
    }

    PanelBox("أماكن") {
        Text("احفظ مكان بنص قطر، والتطبيق يقولك انت جواه ولا بره.", color = Dim, fontSize = 10.sp)
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("الاسم", fontSize = 10.sp) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value = lat, onValueChange = { lat = it }, label = { Text("Lat", fontSize = 10.sp) }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = lon, onValueChange = { lon = it }, label = { Text("Lon", fontSize = 10.sp) }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = radius, onValueChange = { radius = it.filter { c -> c.isDigit() } }, label = { Text("متر", fontSize = 10.sp) }, modifier = Modifier.width(80.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { refresh() }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("موقعي دلوقتي", fontSize = 11.sp) }
            Button(onClick = {
                val la = lat.toDoubleOrNull(); val lo = lon.toDoubleOrNull()
                if (name.isBlank() || la == null || lo == null) { out = "اكتب الاسم والإحداثيات"; return@Button }
                val p = Places.Place((System.currentTimeMillis() and 0x7fffffff).toInt(), name.trim(), la, lo, radius.toIntOrNull() ?: 200)
                places = places + p
                savePlaces(ctx, places)
                name = ""
                out = "اتحفظ ${p.name}"
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("احفظ المكان", color = Ink, fontSize = 11.sp) }
        }
        if (places.isNotEmpty()) {
            Text("${places.size} مكان محفوظ", color = Dim, fontSize = 10.sp)
            places.forEach { p ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(p.name + " · " + p.radiusM + "م", color = Body, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        places = places.filter { it.id != p.id }
                        savePlaces(ctx, places)
                        out = "اتشال ${p.name}"
                    }) { Text("امسح", color = Amber, fontSize = 10.sp) }
                }
            }
        }
        Text("الفحص بيحصل وانت فاتح الشاشة دي بس. أندرويد ١٠ مش بيسيب التطبيق يراقب الموقع في الخلفية من غير إذن مش مطلوب لسه.", color = Dim, fontSize = 10.sp)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun placesPrefs(ctx: Context) = ctx.getSharedPreferences("places", Context.MODE_PRIVATE)

private fun loadPlaces(ctx: Context): List<Places.Place> = Places.decode(placesPrefs(ctx).getString("list", "") ?: "")

private fun savePlaces(ctx: Context, list: List<Places.Place>) {
    placesPrefs(ctx).edit().putString("list", Places.encode(list)).apply()
}

/** Items 40 and 42: what the phone is doing, and the biggest files he can clear out. */
@Composable
fun DeviceCard(ctx: Context) {
    var memLine by remember { mutableStateOf("") }
    var cpuLine by remember { mutableStateOf("") }
    var files by remember { mutableStateOf(listOf<Device.Big>()) }
    var out by remember { mutableStateOf("") }
    var doomed by remember { mutableStateOf<Device.Big?>(null) }
    val scope = rememberCoroutineScope()

    fun refresh() {
        scope.launch {
            val m = withContext(Dispatchers.IO) { Device.mem() }
            memLine = if (m == null) "مش متاح: مقدرتش أقرا /proc/meminfo"
            else "ذاكرة: ${Device.human(m.usedKb * 1024)} من ${Device.human(m.totalKb * 1024)} (${m.usedPercent()}%)"
            val a = withContext(Dispatchers.IO) { Device.cpuTicks() }
            delay(500)
            val b = withContext(Dispatchers.IO) { Device.cpuTicks() }
            val pct = Device.cpuPercent(a, b)
            val load = Device.loadAverage()
            cpuLine = when {
                pct == null -> "مش متاح: /proc/stat مش بيقرا"
                load == null -> "معالج: $pct%"
                else -> "معالج: $pct% · الحمل: $load"
            }
            files = withContext(Dispatchers.IO) { Device.bigFiles(File("/sdcard")) }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    PanelBox("جهاز") {
        Text(memLine, color = Body, fontSize = 11.sp)
        Text(cpuLine, color = Body, fontSize = 11.sp)
        Button(onClick = { refresh() }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("حدّث", fontSize = 11.sp) }
        Text("أكبر ملفات على /sdcard", color = Mint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        if (files.isEmpty()) Text("مفيش ملفات فوق ٢٠ ميجا", color = Dim, fontSize = 10.sp)
        files.forEach { f ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(Device.human(f.bytes) + " · " + f.path.substringAfterLast('/'), color = Body, fontSize = 11.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { doomed = f }) { Text("امسح", color = Amber, fontSize = 10.sp) }
            }
        }
        Text("المعالج هنا للموبايل كله. نسبة كل تطبيق لوحده مش مقروءة على أندرويد ١٠ من غير روت.", color = Dim, fontSize = 10.sp)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
    val d = doomed
    if (d != null) {
        AlertDialog(
            onDismissRequest = { doomed = null },
            title = { Text("هيمسح الملف ده؟") },
            text = { Text(d.path + "\n" + Device.human(d.bytes)) },
            confirmButton = {
                TextButton(onClick = {
                    doomed = null
                    val ok = File(d.path).delete()
                    out = if (ok) "اتمسح: " + d.path.substringAfterLast('/') else "مقدرتش أمسحه"
                    files = files.filter { it.path != d.path }
                }) { Text("امسح") }
            },
            dismissButton = { TextButton(onClick = { doomed = null }) { Text("لأ") } }
        )
    }
}

/** Item 43: the clipboard he already has, read and written in one place. */
@Composable
fun ClipboardCard(ctx: Context) {
    var shown by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    val cm = remember { ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager }

    fun read() {
        val clip = runCatching { cm?.primaryClip }.getOrNull()
        val text = if (clip == null || clip.itemCount == 0) null else clip.getItemAt(0).coerceToText(ctx)?.toString()
        shown = text ?: ""
        out = if (text.isNullOrBlank()) "الحافظة فاضية" else "مقروءة (${text.length} حرف)"
    }

    PanelBox("الحافظة") {
        Button(onClick = { read() }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("اقرا الحافظة", fontSize = 11.sp) }
        if (shown.isNotBlank()) {
            Text(shown.take(400), color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            TextButton(onClick = { draft = shown }) { Text("انقلها للمربع تحت", color = Mint, fontSize = 10.sp) }
        }
        OutlinedTextField(value = draft, onValueChange = { draft = it }, label = { Text("تكتب هنا وتنسخ", fontSize = 10.sp) }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        Button(onClick = {
            if (draft.isBlank()) { out = "مفيش حاجة تنسخ"; return@Button }
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("SoulTermX", draft))
            out = "اتنسخ (${draft.length} حرف)"
        }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("انسخ", color = Ink, fontSize = 11.sp) }
        Text("أندرويد ١٠ بيمنع قراءة الحافظة من غير ما تكون فاتح التطبيق، وده اللي بيحصل هنا.", color = Dim, fontSize = 10.sp)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Item 41: which apps he has used, behind the one permission that makes it readable. */
@Composable
fun UsageCard(ctx: Context) {
    var granted by remember { mutableStateOf(Usage.hasAccess(ctx)) }
    var apps by remember { mutableStateOf(listOf<Usage.App>()) }
    var out by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load() {
        scope.launch {
            granted = Usage.hasAccess(ctx)
            apps = if (granted) withContext(Dispatchers.IO) { Usage.top(ctx) } else emptyList()
            if (!granted) out = ""
        }
    }

    LaunchedEffect(Unit) { load() }

    PanelBox("استخدام التطبيقات") {
        if (!granted) {
            Text("محتاج إذن الوصول للاستخدام، ومن غير كده أندرويد ١٠ بيوريني التطبيق ده بس.", color = Amber, fontSize = 11.sp)
            Button(onClick = {
                val i = android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { ctx.startActivity(i) }.onFailure { out = "مقدرتش أفتح الإعدادات" }
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("افتح الإعدادات", color = Ink, fontSize = 11.sp) }
        } else {
            Button(onClick = { load() }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("حدّث", fontSize = 11.sp) }
            if (apps.isEmpty()) Text("مفيش استخدام مسجل في آخر ٢٤ ساعة", color = Dim, fontSize = 10.sp)
            apps.forEach { a ->
                Row {
                    Text(a.pkg, color = Body, fontSize = 10.sp, modifier = Modifier.weight(1f))
                    Text(Usage.human(a.ms), color = Mint, fontSize = 10.sp)
                }
            }
        }
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Item 97: NFC where the phone has it, and a plain line where it does not. */
@Composable
fun NfcCard(ctx: Context) {
    var state by remember { mutableStateOf(Nfc.state(ctx)) }
    var line by remember { mutableStateOf("") }
    val activity = remember(ctx) { ctx as? android.app.Activity }

    fun startReading() {
        val adapter = android.nfc.NfcAdapter.getDefaultAdapter(ctx)
        if (adapter == null || activity == null) { line = "مفيش NFC على الجهاز ده"; return }
        runCatching {
            adapter.enableReaderMode(activity, { tag ->
                val id = Nfc.hex(tag.id)
                val ndef = android.nfc.tech.Ndef.get(tag)
                val text = Nfc.textOf(ndef?.cachedNdefMessage?.records?.firstOrNull())
                line = "تاج $id" + if (text.isNullOrBlank()) "" else " · $text"
            }, android.nfc.NfcAdapter.FLAG_READER_NFC_A or android.nfc.NfcAdapter.FLAG_READER_NFC_B or android.nfc.NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS, null)
            line = "قرا… قرّب التاج من ضهر الموبايل"
        }.onFailure { line = "مقدرتش أبدأ القراية" }
    }

    PanelBox("NFC") {
        state = Nfc.state(ctx)
        Text(state.reason, color = if (state.present && state.enabled) Mint else Amber, fontSize = 11.sp)
        if (state.present && state.enabled) {
            Button(onClick = { startReading() }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("اقرا تاج", fontSize = 11.sp) }
            Text("الكتابة على التاج مش هنا: محتاجة تاج قابل للكتابة وتأكيد بالنص، وهتتضاف لما يكون فيه تاج حقيقي في إيدك.", color = Dim, fontSize = 10.sp)
        }
        if (line.isNotBlank()) Text(line, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Item 100: what is connected right now, and the one line saying what content capture needs. */
@Composable
fun TrafficCard(ctx: Context) {
    var conns by remember { mutableStateOf(listOf<Connections.Conn>()) }
    var out by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(tick) {
        conns = withContext(Dispatchers.IO) { Connections.open() }
    }

    PanelBox("الاتصالات") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { tick++ }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("حدّث", fontSize = 11.sp) }
            Button(onClick = {
                val i = android.content.Intent("android.settings.SECURITY_SETTINGS")
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { ctx.startActivity(i) }.onFailure { out = "مقدرتش أفتح إعدادات الأمان" }
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("شهادات الجهاز", fontSize = 11.sp) }
        }
        if (conns.isEmpty()) Text("مفيش اتصالات مقروءة دلوقتي", color = Dim, fontSize = 10.sp)
        conns.take(12).forEach { c ->
            Text(c.proto + " " + Connections.uidOf(ctx, c.uid), color = Mint, fontSize = 10.sp)
            Text(c.local + " ← " + c.remote + " · " + c.state, color = Body, fontSize = 10.sp)
        }
        Text("ده بيوري الوجهة والتطبيق صاحب الاتصال. قراءة المحتوى نفسه محتاجة شهادة CA تثبتها انت على الموبايل وبروكسي شغال، ولسه مش في النسخة دي — البطاقة بتقول كده بدل ما تعرض قائمة فاضية.", color = Amber, fontSize = 10.sp)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Items 86 and 101: root-only tools that check for root when the card opens. */
@Composable
fun RootToolsCard(ctx: Context) {
    var rooted by remember { mutableStateOf<Boolean?>(null) }
    var out by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        rooted = withContext(Dispatchers.IO) { RootCheck.hasRoot() }
    }

    PanelBox("أدوات محتاجة روت") {
        when (rooted) {
            null -> Text("بيسأل لو الجهاز متجذر…", color = Dim, fontSize = 10.sp)
            false -> {
                Text("الجهاز مش متجذر — WPS pin testing وFrida مش هتشتغل.", color = Amber, fontSize = 11.sp)
                Text(RootCheck.why(), color = Dim, fontSize = 10.sp)
                Text("اللي يتغير: تفك بوت لودر الموبايل وتعمل روت، وبعدها البطاقة دي هتلاقي su وتشتغل.", color = Dim, fontSize = 10.sp)
            }
            true -> {
                Text("الجهاز متجذر — الأمرين متاحين.", color = Mint, fontSize = 11.sp)
                Button(onClick = {
                    out = "بيسأل su…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { SysTools.run(listOf("su", "-c", "id")) }
                        out = if (r.first == 0) r.second.trim().take(120) else "su رجّع ${r.first}"
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("اختبر su", fontSize = 11.sp) }
                Button(onClick = {
                    out = "بيدور على frida-server…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { SysTools.run(listOf("su", "-c", "ls /data/local/tmp | grep -i frida")) }
                        out = if (r.second.isBlank()) "مفيش frida-server في /data/local/tmp — حطّه الأول" else r.second.trim()
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("دور على frida", fontSize = 11.sp) }
            }
        }
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Items 77 and 78: his own one-press commands, and the same thing pasted in as JSON. */
@Composable
fun ScriptsCard(ctx: Context) {
    var list by remember { mutableStateOf(loadScripts(ctx)) }
    var name by remember { mutableStateOf("") }
    var command by remember { mutableStateOf("") }
    var debian by remember { mutableStateOf(true) }
    var json by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var running by remember { mutableStateOf<Scripts.Script?>(null) }
    val scope = rememberCoroutineScope()

    PanelBox("سكربتات") {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("الاسم", fontSize = 10.sp) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = command, onValueChange = { command = it }, label = { Text("الأمر", fontSize = 10.sp) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { debian = true }, colors = ButtonDefaults.buttonColors(containerColor = if (debian) Mint else PanelHi)) {
                Text("ديبيان", color = if (debian) Ink else Dim, fontSize = 10.sp)
            }
            Button(onClick = { debian = false }, colors = ButtonDefaults.buttonColors(containerColor = if (!debian) Mint else PanelHi)) {
                Text("أندرويد", color = if (!debian) Ink else Dim, fontSize = 10.sp)
            }
            Button(onClick = {
                if (name.isBlank() || command.isBlank()) { out = "اكتب الاسم والأمر"; return@Button }
                list = list + Scripts.Script((System.currentTimeMillis() and 0x7fffffff).toInt(), name.trim(), command.trim(), debian)
                saveScripts(ctx, list); name = ""; command = ""; out = "اتحفظ"
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("احفظ", color = Ink, fontSize = 11.sp) }
        }
        list.forEach { sc ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(sc.name + (if (sc.debian) " · ديبيان" else " · أندرويد"), color = Body, fontSize = 11.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { running = sc }) { Text("شغّل", color = Mint, fontSize = 10.sp) }
                TextButton(onClick = { list = list.filter { it.id != sc.id }; saveScripts(ctx, list) }) { Text("امسح", color = Amber, fontSize = 10.sp) }
            }
        }
        OutlinedTextField(value = json, onValueChange = { json = it }, label = { Text("JSON: name / command / shell", fontSize = 10.sp) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Button(onClick = {
            val (sc, why) = Scripts.fromJson(json)
            if (sc == null) { out = why; return@Button }
            list = list + sc; saveScripts(ctx, list); json = ""; out = "اتحفظ ${sc.name}"
        }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("ضيف من JSON", fontSize = 11.sp) }
        Text("الأوامر دي مش من العقل: مش في قائمة الأدوات اللي الموديل بيشوفها، وبتشتغل بس لما تضغط وتأكد الأمر زي ما هو مكتوب.", color = Dim, fontSize = 10.sp)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }

    val r = running
    if (r != null) {
        AlertDialog(
            onDismissRequest = { running = null },
            title = { Text("هينفذ الأمر ده في " + (if (r.debian) "ديبيان" else "أندرويد") + "؟") },
            text = { Text(r.command) },
            confirmButton = {
                TextButton(onClick = {
                    running = null
                    out = "بينفذ…"
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            if (r.debian) SysTools.debian(r.command) else SysTools.shell(r.command)
                        }
                        out = (if (res.ok) "تم. " else "فشل (${res.data.optInt("exit")}). ") + res.ar.take(400)
                    }
                }) { Text("نفّذ") }
            },
            dismissButton = { TextButton(onClick = { running = null }) { Text("لأ") } }
        )
    }
}

private fun scriptsPrefs(ctx: Context) = ctx.getSharedPreferences("scripts", Context.MODE_PRIVATE)

private fun loadScripts(ctx: Context): List<Scripts.Script> = Scripts.decode(scriptsPrefs(ctx).getString("list", "") ?: "")

private fun saveScripts(ctx: Context, list: List<Scripts.Script>) {
    scriptsPrefs(ctx).edit().putString("list", Scripts.encode(list)).apply()
}

/**
 * Item 100: the CA, the DNS tunnel, the proxy, the request list and the export.
 *
 * Every line on this card is something that was checked, and every limit is stated in his words:
 * the tunnel carries DNS only, a user CA is ignored by most apps on Android 7 and later, and apps
 * that pin their certificates stay encrypted whatever we do.
 */
@Composable
fun ProxyCard(ctx: Context) {
    var on by remember { mutableStateOf(ProxyCore.running) }
    var tick by remember { mutableStateOf(0) }
    var out by remember { mutableStateOf("") }
    var caReady by remember { mutableStateOf(CaStore.exists(ctx)) }
    var caInstalled by remember { mutableStateOf(false) }
    var vpnOn by remember { mutableStateOf(DnsVpnService.running) }
    var names by remember { mutableStateOf(DnsVpnService.recent(20)) }
    var tlsOn by remember { mutableStateOf(ProxyCore.tlsInspect) }
    var bodies by remember { mutableStateOf(ProxyCore.bodies()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        caInstalled = withContext(Dispatchers.IO) { CaStore.installedInTrustStore(ctx) }
    }
    LaunchedEffect(on, vpnOn) {
        while (on || vpnOn) {
            delay(1500); tick++
            names = DnsVpnService.recent(20)
            bodies = ProxyCore.bodies()
        }
    }
    val hits = remember(tick, on) { ProxyCore.hits() }

    PanelBox("مراقب الترافيك") {
        Text("الشهادة", color = Mint, fontSize = Type.label)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val m = CaStore.ensure(ctx)
                caReady = m != null
                out = if (m == null) "مقدرتش أعمل الشهادة" else "الشهادة اتعملت"
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text(if (caReady) "الشهادة موجودة" else "أنشئ الشهادة", fontSize = 11.sp) }
            Button(onClick = {
                val path = CaStore.exportToDownloads(ctx)
                out = if (path == null) "مقدرتش أصدّرها" else "اتصدّرت في $path — ثبّتها من الإعدادات"
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("صدّرها", fontSize = 11.sp) }
            Button(onClick = {
                val i = android.content.Intent("android.settings.SECURITY_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { ctx.startActivity(i) }.onFailure { out = "مقدرتش أفتح الإعدادات" }
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("إعدادات الشهادات", fontSize = 11.sp) }
        }
        Text(if (caInstalled) "الشهادة مثبتة في مخزن المستخدم ✓" else "الشهادة مش مثبتة في مخزن المستخدم — ثبّتها من الإعدادات وارجع.", color = if (caInstalled) Mint else Amber, fontSize = Type.meta)
        Text(CaStore.removalNote(), color = Dim, fontSize = Type.meta)

        Text("DNS", color = Mint, fontSize = Type.label, modifier = Modifier.padding(top = Space.s))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val prep = android.net.VpnService.prepare(ctx)
                if (prep != null) {
                    prep.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { ctx.startActivity(prep) }.onFailure { out = "محتاج توافق على الـVPN" }
                    out = "وافق على الـVPN وارجع، وبعدها شغّله تاني"
                } else {
                    DnsVpnService.start(ctx)
                    vpnOn = true
                    out = "بيسجل أسماء المواقع"
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = if (vpnOn) Amber else Mint)) {
                Text(if (vpnOn) "شغال" else "شغّل تسجيل DNS", color = Ink, fontSize = 11.sp)
            }
            if (vpnOn) Button(onClick = { DnsVpnService.stop(ctx); vpnOn = false; out = "وقّف" }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) {
                Text("وقّف", fontSize = 11.sp)
            }
        }
        names.reversed().take(8).forEach { Text(it, color = Body, fontSize = Type.meta) }

        Text("TLS", color = Mint, fontSize = Type.label, modifier = Modifier.padding(top = Space.s))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (tlsOn) {
                    ProxyCore.tlsInspect = false; tlsOn = false; out = "قفلت فتح TLS"
                } else {
                    val m = CaStore.load(ctx)
                    if (m == null) { out = "اعمل الشهادة الأول"; return@Button }
                    ProxyCore.ca = m
                    ProxyCore.tlsInspect = true
                    tlsOn = true
                    out = "فتح TLS شغال — التطبيقات اللي واثقة في الشهادة بس"
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = if (tlsOn) Amber else PanelHi)) {
                Text(if (tlsOn) "اقفل فتح TLS" else "افتح TLS (افتراضيًا مقفول)", fontSize = 11.sp)
            }
        }
        Text("لسه مااتجربش على الجهاز ده — لو شغّلته وقولتلي النتيجة أقولك هو بيفتح فعلاً ولا لأ.", color = Amber, fontSize = Type.meta)
        Text("البروكسي", color = Mint, fontSize = Type.label, modifier = Modifier.padding(top = Space.s))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (on) { ProxyCore.stop(); on = false; out = "وقّف" }
                else {
                    val p = ProxyCore.start(8888)
                    on = p != null
                    out = if (p == null) "مش قادر أفتح البورت ٨٨٨٨" else "شغال على 127.0.0.1:8888"
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = if (on) Amber else Mint)) {
                Text(if (on) "وقّف البروكسي" else "شغّل البروكسي", color = Ink, fontSize = 11.sp)
            }
            Button(onClick = {
                scope.launch {
                    val path = withContext(Dispatchers.IO) { Har.write(File("/sdcard/SoulTermX"), ProxyCore.hits(), ProxyCore.bodies()) }
                    out = if (path == null) "مقدرتش أكتب الملف" else "اتحفظ: $path"
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("صدّر HAR", fontSize = 11.sp) }
        }
        hits.takeLast(8).reversed().forEach { h ->
            Text(h.method + " " + h.host + h.path + (if (h.tunnel) " (نفق)" else ""), color = Mint, fontSize = Type.meta)
            Text("${h.status} · ${Daily.humanBytes(h.bytes)} · ${h.ms}ms", color = Body, fontSize = Type.meta)
            val key = h.method + " " + h.host + h.path
            bodies.firstOrNull { it.first == key }?.let { b ->
                Text(b.third.take(300), color = Dim, fontSize = Type.meta)
            }
        }

        Text("الحدود بصراحة: الـVPN بيمسك DNS بس، مش كل الترافيك. والبروكسي بيمرر HTTP وCONNECT، ومش بيفتح TLS لسه، فمحتوى HTTPS مش ظاهر. وأي تطبيق مش واثق في شهادة المستخدم — وأغلب التطبيقات على أندرويد ٧ وطالع — هيفضل مشفر.", color = Amber, fontSize = Type.meta)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
    }
}

/** Items 105 and 106: a named campaign with its own steps, run one at a time with a confirm each. */
@Composable
fun CampaignCard(ctx: Context) {
    var list by remember { mutableStateOf(loadCampaigns(ctx)) }
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var running by remember { mutableStateOf<Campaign.Step?>(null) }
    var adding by remember { mutableStateOf<Int?>(null) }
    var stepTitle by remember { mutableStateOf("") }
    var stepCmd by remember { mutableStateOf("") }
    var stepDebian by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    PanelBox("حملة") {
        Text("حملة = اسم وهدف وخطوات انت كتبتها. كل خطوة بتسأل قبل ما تشتغل.", color = Dim, fontSize = Type.meta)
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم الحملة", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("الهدف (اختياري)", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            if (name.isBlank()) { out = "اكتب اسم"; return@Button }
            list = list + Campaign.Profile((System.currentTimeMillis() and 0x7fffffff).toInt(), name.trim(), target.trim(), emptyList())
            saveCampaigns(ctx, list); name = ""; target = ""; out = "اتحفظت الحملة"
        }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("احفظ الحملة", color = Ink, fontSize = Type.body) }

        list.forEach { p ->
            Text(p.name + (if (p.target.isBlank()) "" else " · " + p.target) + " (" + p.steps.size + " خطوة)", color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { adding = p.id }) { Text("زود خطوة", color = Mint, fontSize = Type.meta) }
                TextButton(onClick = { list = list.filter { it.id != p.id }; saveCampaigns(ctx, list) }) { Text("امسح", color = Amber, fontSize = Type.meta) }
            }
            p.steps.forEach { s ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(s.title, color = Dim, fontSize = Type.meta, modifier = Modifier.weight(1f))
                    TextButton(onClick = { running = s }) { Text("نفّذ", color = Mint, fontSize = Type.meta) }
                }
            }
        }
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
    }

    val addingTo = adding
    if (addingTo != null) {
        AlertDialog(
            onDismissRequest = { adding = null },
            title = { Text("خطوة جديدة") },
            text = {
                Column {
                    OutlinedTextField(value = stepTitle, onValueChange = { stepTitle = it }, label = { Text("العنوان", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = stepCmd, onValueChange = { stepCmd = it }, label = { Text("الأمر", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { stepDebian = true }) { Text(if (stepDebian) "ديبيان ✓" else "ديبيان", fontSize = Type.meta) }
                        TextButton(onClick = { stepDebian = false }) { Text(if (!stepDebian) "أندرويد ✓" else "أندرويد", fontSize = Type.meta) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val s = Campaign.Step(stepTitle.ifBlank { stepCmd.take(20) }, stepCmd, stepDebian)
                    list = list.map { if (it.id == addingTo) it.copy(steps = it.steps + s) else it }
                    saveCampaigns(ctx, list)
                    adding = null; stepTitle = ""; stepCmd = ""
                    out = "اتضافت الخطوة"
                }) { Text("ضيف") }
            },
            dismissButton = { TextButton(onClick = { adding = null }) { Text("لأ") } }
        )
    }

    val r = running
    if (r != null) {
        AlertDialog(
            onDismissRequest = { running = null },
            title = { Text("هينفذ الخطوة دي؟") },
            text = { Text(Campaign.describe(r)) },
            confirmButton = {
                TextButton(onClick = {
                    running = null
                    out = "بينفذ…"
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { if (r.debian) SysTools.debian(r.command) else SysTools.shell(r.command) }
                        out = (if (res.ok) "تم. " else "فشل. ") + res.ar.take(300)
                    }
                }) { Text("نفّذ") }
            },
            dismissButton = { TextButton(onClick = { running = null }) { Text("لأ") } }
        )
    }
}

private fun campaignPrefs(ctx: Context) = ctx.getSharedPreferences("campaigns", Context.MODE_PRIVATE)

private fun loadCampaigns(ctx: Context): List<Campaign.Profile> = Campaign.decode(campaignPrefs(ctx).getString("list", "") ?: "")

private fun saveCampaigns(ctx: Context, list: List<Campaign.Profile>) {
    campaignPrefs(ctx).edit().putString("list", Campaign.encode(list)).apply()
}

/** Item 94: what is still in the clear inside a capture he already holds. */
@Composable
fun HuntCard() {
    var findings by remember { mutableStateOf(listOf<PcapHunt.Finding>()) }
    var out by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    PanelBox("بص في الكابتشر") {
        Button(onClick = {
            if (busy) return@Button
            busy = true
            out = "بيقرا…"
            scope.launch {
                val f = withContext(Dispatchers.IO) {
                    val file = PcapHunt.newestCapture()
                    if (file == null) null else PcapHunt.hunt(PcapHunt.payloads(file))
                }
                findings = f ?: emptyList()
                out = when {
                    f == null -> "مفيش كابتشر محفوظ في /sdcard/SoulTermX/captures"
                    f.isEmpty() -> "مفيش حاجة واضحة في آخر كابتشر"
                    else -> "${f.size} حاجة ظاهرة"
                }
                busy = false
            }
        }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("افحص آخر كابتشر", color = Ink, fontSize = Type.body) }
        findings.forEach { f ->
            Text(f.kind + ": " + f.value, color = Amber, fontSize = Type.meta)
        }
        Text("بيدور على اللي لسه بيتكتب صريح: Basic auth، وحقول password وusername، ومفاتيح في اللينك. مش بيفك تشفير، فكابتشر HTTPS مش هيدي حاجة — وده سبب حقيقي مش عيب.", color = Dim, fontSize = Type.meta)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
    }
}

/** Item 98: what an APK declares, read from the file, without running it. */
@Composable
fun ApkCard(ctx: Context) {
    var path by remember { mutableStateOf("") }
    var lines by remember { mutableStateOf(listOf<String>()) }
    var out by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun inspect(p: String) {
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(p)
                    if (!f.isFile) return@runCatching null
                    val pm = ctx.packageManager
                    val info = pm.getPackageArchiveInfo(p, android.content.pm.PackageManager.GET_PERMISSIONS or android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
                        ?: return@runCatching null
                    val perms = info.requestedPermissions?.toList() ?: emptyList()
                    val exported = ArrayList<String>()
                    info.activities?.filter { it.exported }?.forEach { exported.add("activity " + it.name.substringAfterLast('.')) }
                    info.services?.filter { it.exported }?.forEach { exported.add("service " + it.name.substringAfterLast('.')) }
                    info.receivers?.filter { it.exported }?.forEach { exported.add("receiver " + it.name.substringAfterLast('.')) }
                    val signing = info.signingInfo?.apkContentsSigners?.firstOrNull()
                    val sha = signing?.let {
                        java.security.MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
                            .joinToString(":") { b -> String.format("%02x", b) }.take(23)
                    } ?: "?"
                    ApkInspect.Summary(
                        pkg = info.packageName,
                        versionName = info.versionName ?: "?",
                        targetSdk = info.applicationInfo?.targetSdkVersion ?: 0,
                        permissions = perms,
                        exported = exported,
                        signerSha256 = sha,
                    )
                }.getOrNull()
            }
            if (r == null) { lines = emptyList(); out = "مش قادر أقرا الملف ده كـAPK" }
            else { lines = ApkInspect.highlights(r); out = ApkInspect.count(r) + " · توقيع " + r.signerSha256 }
        }
    }

    PanelBox("تحليل APK") {
        OutlinedTextField(value = path, onValueChange = { path = it }, label = { Text("مسار الملف", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { if (path.isBlank()) out = "اكتب مسار APK" else { out = "بيقرا…"; inspect(path.trim()) } },
                colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("افحص", color = Ink, fontSize = Type.body) }
            Button(onClick = {
                val dl = File("/sdcard/Download")
                val first = dl.listFiles()?.filter { it.name.endsWith(".apk") }?.maxByOrNull { it.lastModified() }
                if (first == null) out = "مفيش APK في Download" else { path = first.path; out = "بيقرا…"; inspect(first.path) }
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("آخر APK في Download", fontSize = Type.body) }
        }
        lines.forEach { Text(it, color = Body, fontSize = Type.meta) }
        Text("بيقرا البيان والتوقيع بس. مش بيفك كود ومش بيدّعي إنه بيعرف سلوك التطبيق.", color = Dim, fontSize = Type.meta)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
    }
}

/** Item 71: one signal alarm, set here and fired from the scan the app already runs. */
@Composable
fun RfAlarmCard(ctx: Context) {
    val prefs = remember { ctx.getSharedPreferences("rf_alarm", Context.MODE_PRIVATE) }
    var rule by remember { mutableStateOf(RfAlarm.decode(prefs.getString("rule", "") ?: "")) }
    var ssid by remember { mutableStateOf(rule?.ssid ?: "") }
    var threshold by remember { mutableStateOf(rule?.thresholdDbm?.toString() ?: "-70") }
    var stronger by remember { mutableStateOf(rule?.stronger ?: true) }
    var out by remember { mutableStateOf("") }

    PanelBox("إنذار إشارة") {
        OutlinedTextField(value = ssid, onValueChange = { ssid = it }, label = { Text("اسم الشبكة", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value = threshold, onValueChange = { threshold = it.filter { c -> c.isDigit() || c == '-' } }, label = { Text("الحد dBm", fontSize = Type.meta) }, modifier = Modifier.width(110.dp))
            Button(onClick = { stronger = true }, colors = ButtonDefaults.buttonColors(containerColor = if (stronger) Mint else PanelHi)) {
                Text("أقوى من", color = if (stronger) Ink else Dim, fontSize = Type.meta)
            }
            Button(onClick = { stronger = false }, colors = ButtonDefaults.buttonColors(containerColor = if (!stronger) Mint else PanelHi)) {
                Text("أضعف من", color = if (!stronger) Ink else Dim, fontSize = Type.meta)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val t = threshold.toIntOrNull()
                if (ssid.isBlank() || t == null) { out = "اكتب الشبكة والحد"; return@Button }
                val r = RfAlarm.Rule(ssid.trim(), t, stronger)
                prefs.edit().putString("rule", RfAlarm.encode(r)).apply()
                rule = r
                out = "اتحفظ: ${r.ssid} ${if (r.stronger) "≥" else "≤"} ${r.thresholdDbm} dBm"
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("احفظ", color = Ink, fontSize = Type.body) }
            Button(onClick = { prefs.edit().remove("rule").apply(); rule = null; ssid = ""; out = "اتشال" },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("امسح", fontSize = Type.body) }
        }
        Text(if (rule == null) "مفيش إنذار متظبط." else "شغال على ${rule!!.ssid} عند ${rule!!.thresholdDbm} dBm", color = if (rule == null) Dim else Mint, fontSize = Type.meta)
        Text("الإنذار بيشتغل من المسح اللي التطبيق بيعمله أصلاً — يعني وانت على شاشة الراديو أو الخدمة شغالة. مش دايمون في الخلفية.", color = Dim, fontSize = Type.meta)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
    }
}

/** Item 65: what the serving cell is, decoded from the small table we bundle. */
@Composable
fun TowerCard(ctx: Context) {
    var line by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun read() {
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
                        ?: return@runCatching "مش متاح: مفيش خدمة تليفون" to ""
                    val cells = tm.allCellInfo ?: return@runCatching "مش متاح: مفيش قراية برج" to ""
                    val lte = cells.filterIsInstance<android.telephony.CellInfoLte>().firstOrNull()
                    if (lte == null) {
                        val gsm = cells.filterIsInstance<android.telephony.CellInfoGsm>().firstOrNull()
                            ?: return@runCatching "مش متاح: مفيش برج LTE أو GSM مقروء (محتاج صلاحية الموقع)" to ""
                        val id = gsm.cellIdentity
                        val mcc = id.mcc.takeIf { it > 0 } ?: 602
                        val mnc = id.mnc.takeIf { it > 0 } ?: 1
                        "GSM · ${Towers.operator(mcc, mnc)} · ${id.lac} · ${id.cid}" to ""
                    } else {
                        val id = lte.cellIdentity
                        val mcc = id.mcc.takeIf { it > 0 } ?: 602
                        val mnc = id.mnc.takeIf { it > 0 } ?: 1
                        val band = Towers.lteBand(id.earfcn)
                        "LTE · ${Towers.operator(mcc, mnc)} · ${id.earfcn} · نطاق ${band ?: "؟"} · ${id.ci}" to ""
                    }
                }.getOrElse { "مش متاح: ${it.message}" to "" }
            }
            line = r.first
            val loc = withContext(Dispatchers.IO) { Daily.lastLocation(ctx) }
            extra = if (loc == null) "مفيش قراية موقع حديثة، فمش هقدر أقول أقرب مدينة."
            else Towers.nearest(loc.first, loc.second)?.let { (c, d) -> "أقرب نقطة مرجعية: ${c.name} (${(d / 1000).toInt()} كم)" } ?: ""
        }
    }

    LaunchedEffect(Unit) { read() }

    PanelBox("برج الشبكة") {
        Button(onClick = { read() }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("اقرا البرج", fontSize = Type.body) }
        if (line.isNotBlank()) Text(line, color = Body, fontSize = Type.body)
        if (extra.isNotBlank()) Text(extra, color = Mint, fontSize = Type.meta)
        Text(Towers.coverageCell(), color = Dim, fontSize = Type.meta)
    }
}

/** Item 68: the sightings we actually have coordinates for, drawn on a bare plot. */
@Composable
fun SightingMapCard(ctx: Context) {
    var points by remember { mutableStateOf(listOf<Triple<String, Double, Double>>()) }
    var out by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load() {
        scope.launch {
            val here = withContext(Dispatchers.IO) { Daily.lastLocation(ctx) }
            val places = withContext(Dispatchers.IO) {
                Places.decode(ctx.getSharedPreferences("places", Context.MODE_PRIVATE).getString("list", "") ?: "")
            }
            val list = ArrayList<Triple<String, Double, Double>>()
            here?.let { list.add(Triple("انت هنا", it.first, it.second)) }
            places.forEach { list.add(Triple(it.name, it.lat, it.lon)) }
            points = list
            out = if (list.isEmpty()) "مفيش نقطة واحدة عندها إحداثيات — افتح الموقع أو احفظ مكان." else "${list.size} نقطة"
        }
    }

    LaunchedEffect(Unit) { load() }

    PanelBox("خريطة اللي شفته") {
        Button(onClick = { load() }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("حدّث", fontSize = Type.body) }
        if (points.isNotEmpty()) {
            val minLat = points.minOf { it.second } - 0.2
            val maxLat = points.maxOf { it.second } + 0.2
            val minLon = points.minOf { it.third } - 0.2
            val maxLon = points.maxOf { it.third } + 0.2
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(180.dp)) {
                drawRect(color = com.soultechnologies.soultermx.ui.PanelHi)
                points.forEach { p ->
                    val x = ((p.third - minLon) / (maxLon - minLon)).toFloat() * size.width
                    val y = (1f - ((p.second - minLat) / (maxLat - minLat)).toFloat()) * size.height
                    drawCircle(color = if (p.first == "انت هنا") com.soultechnologies.soultermx.ui.Amber else com.soultechnologies.soultermx.ui.Mint, radius = 6f, center = androidx.compose.ui.geometry.Offset(x, y))
                }
            }
        }
        points.take(6).forEach { Text(it.first, color = Body, fontSize = Type.meta) }
        Text(Towers.coverageMap(), color = Dim, fontSize = Type.meta)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body)
    }
}

/** Items 64, 95 and 96: Bluetooth LE, what it is advertising, and a read from a device he picks. */
@Composable
fun BleCard(ctx: Context) {
    var rows by remember { mutableStateOf(listOf<Triple<String, String, Int>>()) }
    var out by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var gatt by remember { mutableStateOf<android.bluetooth.BluetoothGatt?>(null) }
    val scope = rememberCoroutineScope()
    val adapter = remember { runCatching { (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager).adapter }.getOrNull() }

    fun scan() {
        if (adapter == null || !adapter.isEnabled) { out = "مش متاح: البلوتوث مقفول"; return }
        if (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            out = "مش متاح: محتاج صلاحية الموقع عشان أندرويد ١٠ يسمح بالمسح"
            return
        }
        rows = emptyList()
        out = "بيمسح ٦ ثواني…"
        scanning = true
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) { out = "مش متاح: مفيش ماسح LE"; scanning = false; return }
        val found = java.util.LinkedHashMap<String, Triple<String, String, Int>>()
        val cb = object : android.bluetooth.le.ScanCallback() {
            override fun onScanResult(callbackType: Int, result: android.bluetooth.le.ScanResult) {
                val rec = result.scanRecord
                val adv = if (rec == null) null else Ble.decode(rec.bytes, result.isConnectable)
                val name = result.device?.name ?: adv?.name ?: "(بدون اسم)"
                val detail = buildString {
                    adv?.ibeacon?.let { append("iBeacon ${it.uuid.take(8)}… ${it.major}/${it.minor} · ") }
                    if (!adv?.services.isNullOrEmpty()) append(adv!!.services.joinToString(",") + " · ")
                    append(Ble.distanceLine(result.rssi, adv?.txPower ?: -59))
                }
                found[result.device.address] = Triple(result.device.address, name + " · " + detail, result.rssi)
            }
            override fun onScanFailed(errorCode: Int) { out = "المسح فشل ($errorCode)"; scanning = false }
        }
        runCatching { scanner.startScan(cb) }.onFailure { out = "مش قادر أبدأ المسح"; scanning = false }
        scope.launch {
            delay(6000)
            runCatching { scanner.stopScan(cb) }
            rows = found.values.toList()
            scanning = false
            out = if (rows.isEmpty()) "مفيش أجهزة LE حواليك" else "${rows.size} جهاز"
        }
    }

    fun readName(address: String) {
        if (adapter == null) return
        out = "بيتصل بـ $address…"
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        val cb = object : android.bluetooth.BluetoothGattCallback() {
            override fun onConnectionStateChange(g: android.bluetooth.BluetoothGatt, status: Int, newState: Int) {
                if (newState == android.bluetooth.BluetoothProfile.STATE_CONNECTED) {
                    gatt = g
                    g.discoverServices()
                } else if (newState == android.bluetooth.BluetoothProfile.STATE_DISCONNECTED) {
                    out = "الاتصال اتقفل"
                }
            }
            override fun onServicesDiscovered(g: android.bluetooth.BluetoothGatt, status: Int) {
                val ch = g.getService(java.util.UUID.fromString("00001800-0000-1000-8000-00805f9b34fb"))
                    ?.getCharacteristic(java.util.UUID.fromString("00002a00-0000-1000-8000-00805f9b34fb"))
                if (ch == null) { out = "الجهاز مش بيعلن اسمه (0x2A00)"; g.disconnect(); return }
                g.readCharacteristic(ch)
            }
            override fun onCharacteristicRead(g: android.bluetooth.BluetoothGatt, ch: android.bluetooth.BluetoothGattCharacteristic, status: Int) {
                val name = runCatching { ch.getStringValue(0) }.getOrNull() ?: runCatching { ch.value?.toString(Charsets.UTF_8) }.getOrNull()
                out = "اسم الجهاز: ${name ?: "?"}"
                g.disconnect()
            }
        }
        runCatching { device.connectGatt(ctx, false, cb, android.bluetooth.BluetoothDevice.TRANSPORT_LE) }
            .onFailure { out = "مقدرتش أفتح اتصال" }
    }

    PanelBox("بلوتوث LE") {
        Button(onClick = { scan() }, colors = ButtonDefaults.buttonColors(containerColor = if (scanning) Amber else Mint)) {
            Text(if (scanning) "بيمسح…" else "امسح ٦ ثواني", color = Ink, fontSize = Type.body)
        }
        rows.take(10).forEach { r ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(r.second, color = Body, fontSize = Type.meta, modifier = Modifier.weight(1f))
                TextButton(onClick = { readName(r.first) }) { Text("اقرا اسمه", color = Mint, fontSize = Type.meta) }
            }
        }
        Text("المسافة تقدير من الإشارة مش قياس. القراءة (96) بتقرا اسم الجهاز (0x2A00) بس، وعلى أجهزتك انت.", color = Dim, fontSize = Type.meta)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
    }
}

/** Items 1, 5, 6 and 18: a local planner, the token budget in force, and a search over his own files. */
@Composable
fun MindCard(ctx: Context) {
    var request by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf(listOf<Planner.Step>()) }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(listOf<Retrieval.Chunk>()) }
    var out by remember { mutableStateOf("") }
    var battery by remember { mutableStateOf(100) }
    var charging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
        battery = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
        charging = bm?.isCharging ?: false
    }

    PanelBox("عقل") {
        Text("خطة", color = Mint, fontSize = Type.label)
        OutlinedTextField(value = request, onValueChange = { request = it }, label = { Text("اكتب الطلب", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            steps = Planner.plan(request)
            out = if (steps.isEmpty()) "اكتب حاجة الأول" else "${steps.size} خطوة — كل واحدة تبعتها في الشات زي ما هي"
        }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("اقسم لخطوات", fontSize = Type.body) }
        steps.forEach { s ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(Planner.line(s), color = Body, fontSize = Type.meta, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    clip?.setPrimaryClip(android.content.ClipData.newPlainText("step", s.text))
                    out = "اتنسخت الخطوة ${s.index}"
                }) { Text("انسخ", color = Mint, fontSize = Type.meta) }
            }
        }
        Text(Budget.describe(Budget.kind(request), battery, charging), color = Dim, fontSize = Type.meta)
        Text("التقسيم محلي من صياغة الطلب نفسها — مش بيغير البرومبت المثبت ولا قائمة الأدوات اللي الموديل بيشوفها.", color = Dim, fontSize = Type.meta)

        Text("بحث في ملفاتك", color = Mint, fontSize = Type.label, modifier = Modifier.padding(top = Space.s))
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("كلمة البحث", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            if (query.isBlank()) { out = "اكتب كلمة"; return@Button }
            out = "بيدور…"
            scope.launch {
                val found = withContext(Dispatchers.IO) {
                    val roots = listOf(
                        File("/sdcard/SoulTermX"),
                        File(ctx.filesDir, "logs"),
                        File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "logs"),
                    )
                    Retrieval.search(Retrieval.index(roots), query, 6)
                }
                hits = found
                out = if (found.isEmpty()) "مفيش نتيجة في ملفاتك" else "${found.size} نتيجة"
            }
        }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("ابحث", color = Ink, fontSize = Type.body) }
        hits.forEach { h ->
            Text(h.source.substringAfterLast('/'), color = Mint, fontSize = Type.meta)
            Text(h.text.take(200), color = Body, fontSize = Type.meta)
        }
        Text("بحث BM25 محلي على txt وlog وmd وjson وcsv. مفيش نت ومفيش موديل في الطريق.", color = Dim, fontSize = Type.meta)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
    }
}

/** Item 102: a wordlist against a hash, on the CPU, with a stop button. */
@Composable
fun HashCrackCard() {
    var hash by remember { mutableStateOf("") }
    var words by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    PanelBox("كسر هاش") {
        OutlinedTextField(value = hash, onValueChange = { hash = it.trim() }, label = { Text("الهاش", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = words, onValueChange = { words = it }, label = { Text("كلمات، كل واحدة في سطر", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
        val algo = HashCrack.guess(hash)
        Text(if (algo == null) "النوع مش معروف من الطول" else "النوع: ${algo.label}", color = if (algo == null) Dim else Mint, fontSize = Type.meta)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val a = algo ?: run { out = "اكتب هاش صحيح"; return@Button }
                val list = words.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
                if (list.isEmpty()) { out = "مفيش كلمات"; return@Button }
                running = true; tried = 0; out = "بيجرب…"
                scope.launch {
                    val hit = withContext(Dispatchers.Default) {
                        HashCrack.tryWordlist(list, hash, a, { n -> tried = n }, { running })
                    }
                    running = false
                    out = when {
                        hit != null -> "لقيتها: $hit"
                        else -> "مفيش واحدة منهم نافعة ($tried كلمة)"
                    }
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("جرّب", color = Ink, fontSize = Type.body) }
            if (running) Button(onClick = { running = false }, colors = ButtonDefaults.buttonColors(containerColor = Amber)) { Text("وقّف", color = Ink, fontSize = Type.body) }
        }
        Text("MD5 وSHA-1 وSHA-256 وSHA-512 وNTLM. مفيش bcrypt ولا scrypt: على معالج موبايل بياخدوا أيام، ومش هقولك غير كده.", color = Dim, fontSize = Type.meta)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
    }
}

/** Item 92: his network as recorded, drawn as a ring around the gateway. */
@Composable
fun TopologyCard() {
    var labels by remember { mutableStateOf(listOf<String>()) }
    var summary by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load() {
        scope.launch {
            val devices = withContext(Dispatchers.IO) {
                runCatching { com.soultechnologies.soultermx.radio.RadioMemory.devices(12) }.getOrDefault(emptyList<com.soultechnologies.soultermx.radio.HistRow>())
            }
            val names = devices.map { d -> d.ssid?.takeIf { it.isNotBlank() } ?: (d.kind + " · " + d.mac.takeLast(5)) }.take(11)
            labels = listOf("الموبايل ده") + names
            summary = Topology.summary(null, devices.size, null)
        }
    }

    LaunchedEffect(Unit) { load() }

    PanelBox("شبكتك") {
        Button(onClick = { load() }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("حدّث", fontSize = Type.body) }
        if (labels.isNotEmpty()) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(200.dp)) {
                val nodes = Topology.layout(labels, size.width, size.height)
                val cx = size.width / 2f
                val cy = size.height / 2f
                nodes.forEach { n ->
                    drawLine(color = com.soultechnologies.soultermx.ui.Dim, start = androidx.compose.ui.geometry.Offset(cx, cy), end = androidx.compose.ui.geometry.Offset(n.x, n.y), strokeWidth = 2f)
                    drawCircle(color = if (n.self) com.soultechnologies.soultermx.ui.Amber else com.soultechnologies.soultermx.ui.Mint, radius = 8f, center = androidx.compose.ui.geometry.Offset(n.x, n.y))
                }
                drawCircle(color = com.soultechnologies.soultermx.ui.Mint, radius = 12f, center = androidx.compose.ui.geometry.Offset(cx, cy))
            }
        }
        Text(summary, color = Dim, fontSize = Type.meta)
        if (labels.size <= 1) Text("مفيش أجهزة متسجلة لسه — امسح من شاشة الراديو الأول.", color = Dim, fontSize = Type.meta)
    }
}

/** Items 27, 30 and 46: the bubble, the widget, and a QR he can make or read from a picture. */
@Composable
fun ExtrasCard(ctx: Context) {
    var out by remember { mutableStateOf("") }
    var qrText by remember { mutableStateOf("") }
    var decoded by remember { mutableStateOf("") }
    var bitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var bubbleOn by remember { mutableStateOf(BubbleService.running) }
    val scope = rememberCoroutineScope()

    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = android.provider.MediaStore.Images.Media.getBitmap(ctx.contentResolver, uri)
                    Qr.decode(bmp)
                }.getOrNull()
            }
            decoded = text ?: ""
            out = if (text == null) "مفيش QR واضح في الصورة دي" else "اللي في الصورة: $text"
        }
    }

    PanelBox("زيادات") {
        Text("الفقاعة", color = Mint, fontSize = Type.label)
        if (!BubbleService.canDraw(ctx)) {
            Text("محتاج إذن الظهور فوق التطبيقات — من غيره مفيش فقاعة.", color = Amber, fontSize = Type.meta)
            Button(onClick = {
                runCatching { ctx.startActivity(BubbleService.permissionIntent(ctx)) }.onFailure { out = "مقدرتش أفتح الإعدادات" }
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("افتح الإذن", color = Ink, fontSize = Type.body) }
        } else {
            Button(onClick = {
                if (bubbleOn) { BubbleService.stop(ctx); bubbleOn = false; out = "الفقاعة وقفت" }
                else { BubbleService.start(ctx); bubbleOn = true; out = "الفقاعة شغالة — اسحبها زي ما تحب" }
            }, colors = ButtonDefaults.buttonColors(containerColor = if (bubbleOn) Amber else Mint)) {
                Text(if (bubbleOn) "وقّف الفقاعة" else "شغّل الفقاعة", color = Ink, fontSize = Type.body)
            }
        }
        Text("الفقاعة بتفتح التطبيق بس — مش بتسمع المايك لوحدها.", color = Dim, fontSize = Type.meta)

        Text("QR", color = Mint, fontSize = Type.label, modifier = Modifier.padding(top = Space.s))
        OutlinedTextField(value = qrText, onValueChange = { qrText = it }, label = { Text("نص أو لينك", fontSize = Type.meta) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (qrText.isBlank()) { out = "اكتب حاجة"; return@Button }
                val bmp = Qr.encode(qrText)
                bitmap = bmp
                out = if (bmp == null) "مقدرتش أرسم الـQR" else "جاهز — احفظه من الصورة"
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("اعمل QR", fontSize = Type.body) }
            Button(onClick = {
                val bmp = bitmap ?: return@Button
                scope.launch {
                    val path = withContext(Dispatchers.IO) {
                        runCatching {
                            val dir = File("/sdcard/SoulTermX").apply { mkdirs() }
                            val f = File(dir, Qr.fileName())
                            f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                            f.path
                        }.getOrNull()
                    }
                    out = if (path == null) "مقدرتش أحفظ الصورة" else "اتحفظ: $path"
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("احفظ", color = Ink, fontSize = Type.body) }
            Button(onClick = { picker.launch("image/*") }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("اقرا من صورة", fontSize = Type.body) }
        }
        bitmap?.let {
            androidx.compose.foundation.Image(
                bitmap = it.asImageBitmap(),
                contentDescription = "رمز الاستجابة السريعة QR",
                modifier = Modifier.fillMaxWidth().height(180.dp).padding(top = Space.xs),
            )
        }
        if (decoded.isNotBlank()) Text(decoded, color = Body, fontSize = Type.body)
        Text("القراية من صورة انت تختارها، مش من الكاميرا — ده اللي اتبنى هنا.", color = Dim, fontSize = Type.meta)
        if (out.isNotBlank()) Text(out, color = Body, fontSize = Type.body, modifier = Modifier.padding(top = Space.xs))
    }
}
