package com.soultechnologies.soultermx.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.soultechnologies.soultermx.mind.Mind
import com.soultechnologies.soultermx.radio.RadioMemory
import com.soultechnologies.soultermx.radio.wardrive.CaptureVault
import com.soultechnologies.soultermx.radio.wardrive.PcapSink
import com.soultechnologies.soultermx.radio.wardrive.PmkidCapture
import com.soultechnologies.soultermx.tools.Crack
import com.soultechnologies.soultermx.tools.Daily
import com.soultechnologies.soultermx.tools.Security
import com.soultechnologies.soultermx.tools.SysTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.fillMaxWidth().padding(10.dp)) {
            Text(title, color = Mint, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Column(Modifier.padding(top = 6.dp)) { body() }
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
