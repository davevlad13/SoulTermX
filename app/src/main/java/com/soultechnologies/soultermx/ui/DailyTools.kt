package com.soultechnologies.soultermx.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.location.LocationManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.tools.Daily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The everyday tools that work on this phone with nothing else: no model, no Debian, no network.
 *
 * Every one of them degrades to a plain line that says why it is unavailable, instead of a crash
 * or a number that is not true. The pure parts live in [Daily] and are pinned by JVM tests.
 */
@Composable
fun DailyToolsScreen() {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    LazyColumn(
        Modifier.fillMaxSize().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { SpeedCard() }
        item { NetworkCard() }
        item { NotesCard() }
        item { ContactsCard(ctx) }
        item { SmsCard(ctx) }
        item { PermissionsCard(ctx) }
        item { SecurityCard(ctx) { clip.setText(AnnotatedString(it)) } }
        item { CaptureVaultCard() }
        item { PcapCard() }
        item { CrackCard() }
        item { AutomationCard(ctx) }
        item { ServerCard() }
        item { PlacesCard(ctx) }
        item { DeviceCard(ctx) }
        item { ClipboardCard(ctx) }
        item { UsageCard(ctx) }
        item { NfcCard(ctx) }
        item { TrafficCard(ctx) }
        item { RootToolsCard(ctx) }
        item { ScriptsCard(ctx) }
        item { ProxyCard(ctx) }
        item { CampaignCard(ctx) }
        item { HuntCard() }
        item { ApkCard(ctx) }
        item { RfAlarmCard(ctx) }
        item { TowerCard(ctx) }
        item { SightingMapCard(ctx) }
        item { BleCard(ctx) }
        item { MindCard(ctx) }
        item { HashCrackCard() }
        item { TopologyCard() }
        item { ExtrasCard(ctx) }
        item { HomeNetworkCard() }
        item { CalcCard() }
        item { PasswordCard(onCopy = { clip.setText(AnnotatedString(it)) }) }
        item { HashCard(onCopy = { clip.setText(AnnotatedString(it)) }) }
        item { CryptCard(onCopy = { clip.setText(AnnotatedString(it)) }) }
        item { BatteryCard(ctx) }
        item { StorageCard() }
        item { FlashlightCard(ctx) }
        item { LocationCard(ctx) }
        item { SensorsCard(ctx) }
    }
}

@Composable
private fun Panel(title: String, body: @Composable () -> Unit) = PanelBox(title, body)

@Composable
private fun NetworkCard() {
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Panel("الشبكة") {
        OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("اسم أو عنوان", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = {
                if (host.isBlank()) { out = "اكتب اسم أو عنوان"; return@Button }
                busy = true
                scope.launch {
                    val ips = withContext(Dispatchers.IO) { Daily.dnsLookup(host) }
                    out = if (ips.isEmpty()) "مفيش نتيجة DNS" else "DNS: " + ips.joinToString(", ")
                    busy = false
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("DNS", color = Ink, fontSize = 11.sp) }
            Button(onClick = {
                if (host.isBlank()) { out = "اكتب اسم أو عنوان"; return@Button }
                busy = true
                scope.launch {
                    val ms = withContext(Dispatchers.IO) { Daily.tcpPing(host, 443) }
                    out = if (ms == null) "مفيش رد على 443" else "443 رد في $ms مللي"
                    busy = false
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("TCP 443", fontSize = 11.sp) }
            Button(onClick = {
                if (host.isBlank()) { out = "اكتب اسم أو عنوان"; return@Button }
                busy = true
                out = "بمسح…"
                scope.launch {
                    val ports = listOf(21, 22, 23, 25, 53, 80, 110, 143, 443, 445, 3306, 3389, 8080, 8443)
                    val open = withContext(Dispatchers.IO) { Daily.portScan(host, ports) }
                    out = if (open.isEmpty()) "مفيش بورت مفتوح من ${ports.size}" else "مفتوح: " + open.joinToString(", ")
                    busy = false
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("بورتات", fontSize = 11.sp) }
            Button(onClick = {
                if (host.isBlank()) { out = "اكتب اسم أو عنوان"; return@Button }
                busy = true
                out = "بسأل whois…"
                scope.launch {
                    val text = withContext(Dispatchers.IO) { Daily.whois(host) }
                    out = if (text.isBlank()) "مفيش رد من whois" else text.take(600)
                    busy = false
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("whois", fontSize = 11.sp) }
        }
        if (busy) Text("شغال…", color = Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun CalcCard() {
    var expr by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    Panel("الحاسبة") {
        OutlinedTextField(value = expr, onValueChange = { expr = it }, label = { Text("2+3*4", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = { out = Daily.calc(expr)?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() } ?: "مش فاهم التعبير" },
                colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("احسب", color = Ink, fontSize = 12.sp) }
        }
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun PasswordCard(onCopy: (String) -> Unit) {
    var len by remember { mutableStateOf("20") }
    var out by remember { mutableStateOf("") }
    Panel("كلمة سر") {
        OutlinedTextField(value = len, onValueChange = { len = it.filter { c -> c.isDigit() } }, label = { Text("الطول", fontSize = 11.sp) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = { out = Daily.password(len.toIntOrNull() ?: 20) },
                colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("اعمل واحدة", color = Ink, fontSize = 12.sp) }
            if (out.isNotBlank()) Button(onClick = { onCopy(out) }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("انسخ", fontSize = 12.sp) }
        }
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun HashCard(onCopy: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    var alg by remember { mutableStateOf("sha256") }
    var out by remember { mutableStateOf("") }
    Panel("بصمة نص") {
        OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("النص", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            listOf("md5", "sha1", "sha256").forEach { a ->
                Button(onClick = { alg = a; out = if (text.isBlank()) "" else Daily.hashText(text, a) },
                    colors = ButtonDefaults.buttonColors(containerColor = if (alg == a) Mint else PanelHi)) {
                    Text(a.uppercase(), color = if (alg == a) Ink else Dim, fontSize = 11.sp)
                }
            }
        }
        if (out.isNotBlank()) {
            Text(out, color = Body, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
            Button(onClick = { onCopy(out) }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("انسخ", fontSize = 11.sp) }
        }
    }
}

@Composable
private fun CryptCard(onCopy: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    Panel("تشفير نص") {
        OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("النص", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("كلمة السر", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = { out = if (text.isBlank() || pass.isBlank()) "اكتب النص وكلمة السر" else Daily.encrypt(text, pass) },
                colors = ButtonDefaults.buttonColors(containerColor = Mint)) { Text("شفّر", color = Ink, fontSize = 12.sp) }
            Button(onClick = { out = if (text.isBlank() || pass.isBlank()) "اكتب النص وكلمة السر" else Daily.decrypt(text, pass) ?: "مش قادر أفكها: كلمة السر غلط أو النص مش مشفّر هنا" },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("فك", fontSize = 12.sp) }
            if (out.isNotBlank()) Button(onClick = { onCopy(out) }, colors = ButtonDefaults.buttonColors(containerColor = PanelHi)) { Text("انسخ", fontSize = 11.sp) }
        }
        if (out.isNotBlank()) Text(out, color = Body, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun BatteryCard(ctx: Context) {
    val bm = remember { ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager }
    val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
    Panel("البطارية") {
        Text(
            if (level >= 0) "$level٪" else "مش متاح: النظام مش راجع نسبة البطارية",
            color = Body, fontSize = 13.sp
        )
    }
}

@Composable
private fun StorageCard() {
    val line = remember {
        runCatching {
            val st = StatFs(Environment.getDataDirectory().path)
            val free = st.availableBytes
            val total = st.totalBytes
            "فاضي ${Daily.humanBytes(free)} من ${Daily.humanBytes(total)}"
        }.getOrElse { "مش متاح: مقدرتش أقرا مساحة التخزين" }
    }
    Panel("التخزين") { Text(line, color = Body, fontSize = 13.sp) }
}

@Composable
private fun FlashlightCard(ctx: Context) {
    var on by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val cm = remember { ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager }
    val id = remember { runCatching { cm?.cameraIdList?.firstOrNull { c -> cm.getCameraCharacteristics(c).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } }.getOrNull() }
    Panel("الكشاف") {
        if (cm == null || id == null) {
            Text("مش متاح: الجهاز ده مفيهوش فلاش", color = Dim, fontSize = 12.sp)
        } else {
            Button(onClick = {
                runCatching { cm.setTorchMode(id, !on); on = !on }
                    .onFailure { note = "مش متاح: الكاميرا مشغولة أو مرفوضة" }
            }, colors = ButtonDefaults.buttonColors(containerColor = if (on) Mint else PanelHi)) {
                Text(if (on) "اقفله" else "شغّله", color = if (on) Ink else Dim, fontSize = 12.sp)
            }
            if (note.isNotBlank()) Text(note, color = Amber, fontSize = 11.sp)
        }
    }
}

@Composable
private fun LocationCard(ctx: Context) {
    val line = remember {
        runCatching {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return@runCatching "مش متاح: مفيش خدمة موقع"
            val fine = ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!fine) return@runCatching "مش متاح: صلاحية الموقع مرفوضة — امنحها من التحكم"
            val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: return@runCatching "مش متاح: مفيش قراءة موقع محفوظة"
            String.format("%.5f, %.5f", last.latitude, last.longitude)
        }.getOrElse { "مش متاح: مقدرتش أقرا الموقع" }
    }
    Panel("الموقع") { Text(line, color = Body, fontSize = 13.sp) }
}

@Composable
private fun SensorsCard(ctx: Context) {
    val list = remember {
        runCatching {
            val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                ?: return@runCatching emptyList<String>()
            sm.getSensorList(Sensor.TYPE_ALL).map { it.name }.distinct().take(12)
        }.getOrDefault(emptyList())
    }
    Panel("الحساسات (${list.size})") {
        if (list.isEmpty()) Text("مش متاح: مفيش حساسات ظاهرة", color = Dim, fontSize = 12.sp)
        else list.forEach { Text("· $it", color = Body, fontSize = 11.sp) }
    }
}
