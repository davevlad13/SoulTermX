package com.soultechnologies.soultermx.ui

import android.content.Context
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.Debian
import com.soultechnologies.soultermx.radio.Dev
import com.soultechnologies.soultermx.radio.Obs
import com.soultechnologies.soultermx.radio.Radio
import com.soultechnologies.soultermx.radio.RadioMemory
import com.soultechnologies.soultermx.radio.Target
import com.soultechnologies.soultermx.radio.wardrive.Channels
import com.soultechnologies.soultermx.radio.wardrive.Rt3070Monitor
import com.soultechnologies.soultermx.radio.wardrive.RxSignal
import com.soultechnologies.soultermx.radio.wardrive.UsbBeast
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.tools.SysTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The radio, as three levels he can walk into.
 *
 * Level one is the devices the phone actually has. Level two is one device's own list, so the
 * phone's radio and the card never write into the same place again. Level three is one network,
 * with actions scoped to it: the shell and Debian open pinned to it, a command runs against it, the
 * card can sit on its channel. Everything reads [Target], which is an object and not screen state,
 * so leaving the tab and coming back lands him where he was.
 */
@Composable
fun RadioScreen(onOpenTerminal: () -> Unit = {}) {
    BackHandler(enabled = Target.level != Target.Level.DEVICES) { Target.up() }
    when (Target.level) {
        Target.Level.DEVICES -> DevicesLevel()
        Target.Level.DEVICE -> DeviceLevel(onOpenTerminal)
        Target.Level.NET -> NetLevel(onOpenTerminal)
    }
}

// ------------------------------------------------------------------ level 1: the devices

@Composable
private fun DevicesLevel() {
    val ctx = LocalContext.current
    val devices = Target.devices(ctx)

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("الأجهزة", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "كل راديو لوحده، وبقائمة لوحده. دوس على واحد تدخله وتشوف اللي هو شايفه بس.",
            color = Dim, fontSize = 11.sp, lineHeight = 16.sp,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
        )

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(devices) { d ->
                DeviceRow(d) {
                    Target.enter(d)
                    // A device with nothing in it yet gets its first scan without another tap.
                    // The scan belongs to Target, not to this screen: this composition is thrown
                    // away on the next frame when the level changes, and a scan launched from here
                    // was cancelled mid-flight, which left the device screen's button disabled.
                    if (Target.list(d).isEmpty() && !Target.scanning()) Target.scan(d, ctx, 8)
                }
            }
        }

        val memory = RadioMemory.countNets()
        Text(
            "$memory شبكة و${RadioMemory.countDevices()} جهاز في الذاكرة · الأقدم والأحدث محفوظين",
            color = Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp)
        )
        // A card that is not plugged in has no row in this list, and a missing row with no
        // sentence under it is how a loose OTG reads as the app losing the card.
        if (!Target.hasCard(ctx)) {
            Text("مفيش كارت USB موصول · " + UsbBeast.census(ctx), color = Amber, fontSize = 11.sp)
        }
        if (Target.note.isNotBlank()) Text(Target.note, color = Amber, fontSize = 11.sp)
    }
}

@Composable
private fun DeviceRow(d: Dev, onTap: () -> Unit) {
    val ctx = LocalContext.current
    val count = Target.list(d).size
    val age = Target.ageMs(d)
    val (state, color) = when (d) {
        is Dev.Usb -> {
            val perm = Target.cardPermission(ctx)
            if (perm) "متصل" to Mint else "محتاج إذن" to Amber
        }
        Dev.Internal -> "شغال" to Mint
        Dev.Bluetooth -> "شغال" to Mint
        Dev.Cell -> "شغالة" to Mint
    }
    Card(colors = CardDefaults.cardColors(containerColor = PanelHi), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().clickable { onTap() }.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(color, RoundedCornerShape(5.dp)))
                Spacer(Modifier.width(8.dp))
                Text(d.ar, color = Color(0xFFE8EDF9), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                Text(d.sub, color = Dim, fontSize = 10.sp)
                Spacer(Modifier.weight(1f))
                Text(state, color = color, fontSize = 10.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text(capability(d), color = Dim, fontSize = 11.sp, lineHeight = 16.sp)
            if (count > 0) {
                val ago = if (age >= 0) " · قبل ${age / 1000} ثانية" else ""
                Text("$count حاجة في القائمة$ago", color = Violet, fontSize = 10.sp)
            }
        }
    }
}

private fun capability(d: Dev): String = when (d) {
    Dev.Internal -> "شبكات ظاهرة بس · مسح جديد كل ٣٠ ثانية · تقدر توصّل وتفصل"
    Dev.Bluetooth -> "إعلانات البلوتوث · الأجهزة حواليها · قراءة بس"
    Dev.Cell -> "أبراج المحمول وإشارتها · قراءة بس"
    is Dev.Usb -> "إطارات خام · البروب والأجهزة المخفية والأجهزة المتصلة · الإرسال مش مدعوم"
}

// ------------------------------------------------------------------ level 2: one device

/** How long a sighting stays on the screen. The history keeps everything; this keeps the screen. */
private const val LIVE_WINDOW_MS = 60_000L

/** The most randomized addresses the list will draw at once, so the tab stays responsive. */
private const val MAX_RANDOM_ROWS = 150

/** True for a locally administered address: a device hiding its own MAC. */
private fun randomAddress(mac: String): Boolean {
    val first = mac.substringBefore(':').toIntOrNull(16) ?: return false
    return (first and 0x02) != 0
}

@Composable
private fun GroupHeader(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun DeviceLevel(onOpenTerminal: () -> Unit) {
    val ctx = LocalContext.current
    val d = Target.dev ?: return
    // The window belongs to a live watch, not to the screen. With the scan stopped, the last
    // results stay and say how old they are: an empty screen a minute after the scan finished
    // looks broken, and it cannot be told apart from "nothing was found".
    val watching = Radio.watchOn
    val scanning = Target.scanning()
    // A watch writes into the radio's own live list, not into the last scan's result, so that is
    // the list to draw while it is running.
    val items = if (watching) Radio.live else Target.list(d)
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(watching, scanning) {
        while (watching || Target.scanning()) {
            delay(1000)
            tick++
        }
    }
    val now = remember(tick) { System.currentTimeMillis() }
    // What is in range now, not everything heard since the card was plugged in. He was looking at
    // 991 rows and could not read them; a row that stops being heard drops off after a minute, and
    // the rest stays in the history.
    val live = if (watching) items.filter { now - it.lastSeen <= LIVE_WINDOW_MS } else items
    val aps = live.filter { it.isAp }.sortedByDescending { it.rssi }
    val devices = live.filter { !it.isAp }.sortedByDescending { it.rssi }
    // A locally administered address is a phone hiding its own MAC. They are the hundreds of rows,
    // they are not hundreds of phones, and they belong in one group with a count rather than in the
    // list he has to scroll.
    val random = devices.filter { randomAddress(it.mac) }
    // Which network a device is on comes from the frames: a client frame names the BSSID it is
    // talking to, so the device belongs under that network. A device we only heard probing names
    // no network, and it belongs in its own group rather than being guessed at.
    val apMacs = aps.map { it.mac.uppercase() }.toSet()
    val byAp = devices
        .filter { d -> d.bssid?.uppercase()?.let { it in apMacs } == true }
        .groupBy { it.bssid!!.uppercase() }
    val loose = devices.filter { d -> d.bssid?.uppercase()?.let { it in apMacs } != true }
    val real = loose.filter { !randomAddress(it.mac) }
    // Bluetooth and cellular have no networks to nest under, so they get one list of their own
    // instead of being forced through the card's three groups.
    val plain = (aps + devices).sortedByDescending { it.rssi }
    val wifiWords = d is Dev.Usb || d == Dev.Internal
    var showRandom by remember { mutableStateOf(false) }
    var exportPath by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { Target.up() }) { Text("←", color = Mint, fontSize = 18.sp) }
            Text(d.ar, color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Text(d.sub, color = Dim, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            val age = Target.ageMs(d)
            if (age >= 0) Text("قبل ${age / 1000}ث", color = Dim, fontSize = 10.sp)
        }
        Text(capability(d), color = Dim, fontSize = 11.sp, lineHeight = 16.sp)

        // What the card is doing right now, before any button: a dead screen with no reason on it
        // is what he was left holding.
        if (d is Dev.Usb) {
            val present = Target.hasCard(ctx)
            val permitted = Target.cardPermission(ctx)
            Text(
                when {
                    !present -> "الكارت مش متوصل"
                    !permitted -> "الكارت محتاج إذن"
                    else -> "الكارت متوصل وجاهز"
                },
                color = if (present && permitted) Mint else Amber,
                fontSize = 10.sp
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            // A control, not a status. It starts a scan, the same button stops it, and it is never
            // disabled: the old one was drawn greyed out and labelled "بسمع…" whenever a scan was
            // in flight, and when a scan died mid-flight it stayed like that for the life of the
            // process, so there was no scan button to press at all.
            Button(
                onClick = {
                    if (scanning) Target.cancelScan() else Target.scan(d, ctx, 12)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (scanning) Amber else Mint,
                    contentColor = Ink
                )
            ) {
                Text(if (scanning) "وقّف المسح" else "امسح ١٢ ثانية", fontSize = 12.sp)
            }

            // Watch is the Wi-Fi poller. On the Bluetooth and cellular screens it would start a
            // Wi-Fi watch and label it as theirs, so it is not offered there until those screens
            // have a watch of their own.
            if (d is Dev.Usb || d == Dev.Internal) {
                Button(
                    onClick = {
                        if (Radio.watchOn) Radio.stop(ctx)
                        else Radio.startWatching(ctx, includeBluetooth = false)
                        Target.note = if (Radio.watchOn) "مراقبة مستمرة شغالة" else "وقفت"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
                ) { Text(if (Radio.watchOn) "وقّف" else "راقب", fontSize = 12.sp) }
            }

            if (d is Dev.Usb || d == Dev.Internal) {
                Button(
                    onClick = { exportPath = Radio.saveCsv() },
                    colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
                ) { Text("WiGLE", fontSize = 12.sp) }
            }
        }
        if (Target.note.isNotBlank()) Text(Target.note, color = Amber, fontSize = 11.sp)
        if (scanning) {
            // No "of twelve" here: the first scan on entering a device is eight seconds, and a
            // count that names the wrong total is worse than one that names none.
            Text("بسمع · ${Target.busyAgeMs() / 1000} ثانية", color = Amber, fontSize = 11.sp)
        }
        exportPath?.let { Text("اتحفظ: $it", color = Mint, fontSize = 10.sp) }

        if (d == Dev.Internal) ConnectRow(ctx)

        Text(
            when (d) {
                is Dev.Usb, Dev.Internal ->
                    "شبكات ${aps.size} · أجهزة ${real.size} · عناوين مخفية ${random.size}"
                // The card's counters on a Bluetooth or SIM screen are the wrong words: a tower is
                // not a network he can join, and an advertiser is not a device on a network.
                Dev.Bluetooth -> "أجهزة بلوتوث ${plain.size}"
                Dev.Cell -> "أبراج ${plain.size}"
            },
            color = Violet, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
        )
        Text(
            if (watching) {
                "اللي في المدى دلوقتي · آخر ٦٠ ثانية · اللي يبعد يسقط من هنا ويفضل في السجل"
            } else {
                val age = Target.ageMs(d)
                if (age >= 0) "آخر مسح قبل ${age / 1000} ثانية · مش بسمع دلوقتي"
                else "لسه مفيش مسح على ${d.ar} · دوس امسح"
            },
            color = Dim, fontSize = 10.sp, modifier = Modifier.padding(bottom = 4.dp)
        )

        val onNetworks = byAp.values.sumOf { it.size }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!wifiWords) {
                if (plain.isEmpty()) {
                    item {
                        GroupHeader(
                            if (d == Dev.Cell) "مفيش أبراج في آخر مسح" else "مفيش إعلانات بلوتوث في آخر مسح",
                            Dim
                        )
                    }
                }
                items(plain) { o -> NetRow(o) { Target.enter(o) } }
            }
            if (wifiWords) {
                if (aps.isEmpty() && real.isEmpty() && random.isEmpty()) {
                    item { GroupHeader("مفيش حاجة في آخر مسح", Dim) }
                }
                if (aps.isNotEmpty()) {
                    item { GroupHeader("شبكات (${aps.size}) · عليها ${onNetworks} جهاز", Mint) }
                    items(aps) { ap ->
                        NetRow(ap) { Target.enter(ap) }
                        byAp[ap.mac.uppercase()].orEmpty().forEach { kid ->
                            NetRow(kid, indent = true) { Target.enter(kid) }
                        }
                    }
                }
                if (real.isNotEmpty()) {
                    item { GroupHeader("مش على شبكة (${real.size})", Violet) }
                    items(real) { o -> NetRow(o) { Target.enter(o) } }
                }
                if (random.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().clickable { showRandom = !showRandom }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "عناوين مخفية (${random.size})",
                                color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.weight(1f))
                            Text(if (showRandom) "اخفي" else "اعرض", color = Dim, fontSize = 11.sp)
                        }
                    }
                    if (showRandom) items(random.take(MAX_RANDOM_ROWS)) { o -> NetRow(o) { Target.enter(o) } }
                }
            }
        }
    }
}

@Composable
@Suppress("DEPRECATION")
private fun ConnectRow(ctx: Context) {
    val wm = remember {
        runCatching { ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager }.getOrNull()
    }
    val current = remember {
        runCatching { wm?.connectionInfo?.ssid?.trim('"') }.getOrNull()?.takeIf { it.isNotBlank() }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
        Text(
            if (current != null) "متصل بـ: $current" else "مش متصل بأي شبكة",
            color = if (current != null) Mint else Dim, fontSize = 11.sp
        )
        Spacer(Modifier.weight(1f))
        if (current != null) {
            TextButton(onClick = {
                val ok = runCatching { wm?.disconnect() ?: false }.getOrDefault(false)
                Target.note = if (ok) "اتبعت طلب الفصل عن $current" else "أندرويد رفض الفصل"
            }) { Text("افصل", color = Amber, fontSize = 11.sp) }
        }
        TextButton(onClick = {
            val on = runCatching { wm?.isWifiEnabled ?: false }.getOrDefault(false)
            val ok = runCatching { wm?.setWifiEnabled(!on) ?: false }.getOrDefault(false)
            Target.note = when {
                !ok -> "أندرويد رفض ${if (on) "يقفل" else "يفتح"} الواي فاي"
                on -> "اتبعت طلب قفل الواي فاي"
                else -> "اتبعت طلب فتح الواي فاي"
            }
        }) { Text(if (runCatching { wm?.isWifiEnabled ?: false }.getOrDefault(false)) "اقفل الواي فاي" else "افتح الواي فاي", color = Mint, fontSize = 11.sp) }
    }
}

@Composable
private fun NetRow(o: Obs, indent: Boolean = false, onTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .padding(start = if (indent) 18.dp else 0.dp)
            .background(Panel, RoundedCornerShape(10.dp))
            .clickable { onTap() }.padding(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            // No name is better than the same placeholder on every row: he asked for the probe
            // name when there is one and nothing when there is not.
            val name = o.ssid?.takeIf { it.isNotBlank() } ?: if (o.isAp) "شبكة مخفية" else null
            if (name != null) Text(name, color = Color(0xFFE8EDF9), fontSize = 13.sp)
            // The whole line is isolated, not just the number: in the Arabic layout a MAC's last
            // octet was being torn off and moved to the end of the line, which is what "ch 11:34"
            // was - the 34 belonged to the address, never to the channel.
            Text(
                Bidi.isolate("${o.mac} · ${o.kind}" + (Channels.legal(o.channel ?: 0)?.let { " · ch $it" } ?: "")),
                color = Dim, fontSize = 10.sp
            )
        }
        Text(
            Bidi.isolate(RxSignal.show(o.rssi)),
            color = when {
                !RxSignal.known(o.rssi) -> Dim
                o.rssi > -70 -> Mint
                else -> Amber
            },
            fontSize = 11.sp
        )
    }
}

// ------------------------------------------------------------------ level 3: one network

@Composable
private fun NetLevel(onOpenTerminal: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val d = Target.dev ?: return
    val n = Target.net ?: return
    var asking by remember { mutableStateOf(false) }
    var command by remember { mutableStateOf("") }
    var passAsk by remember { mutableStateOf(false) }
    var pass by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val name = n.ssid?.takeIf { it.isNotBlank() } ?: if (n.isAp) "شبكة مخفية" else "جهاز"

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { Target.up() }) { Text("←", color = Mint, fontSize = 18.sp) }
            Text(name, color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Text(d.ar, color = Dim, fontSize = 10.sp)
        }

        Card(colors = CardDefaults.cardColors(containerColor = PanelHi), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text(n.mac, color = Color(0xFFE8EDF9), fontSize = 12.sp)
                val line2 = buildString {
                    append("${n.kind}")
                    if (n.isAp) append(" · شبكة") else append(" · جهاز")
                    Channels.legal(n.channel ?: 0)?.let { append(" · قناة $it") }
                    append(" · ").append(RxSignal.show(n.rssi))
                }
                Text(line2, color = Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                val age = Target.ageMs(d)
                Text(
                    "شوهدت من ${d.ar}${if (age >= 0) " · قبل ${age / 1000} ثانية" else ""}",
                    color = Dim, fontSize = 10.sp
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    // Starting a shell touches the filesystem and the pty: never on the main thread.
                    scope.launch {
                        if (Debian.isInstalled()) Session.shell = SysTools.Shell.DEBIAN
                        withContext(Dispatchers.IO) { Session.start() }
                        onOpenTerminal()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Mint)
            ) { Text("افتح شل هنا", color = Ink, fontSize = 12.sp) }

            Button(
                onClick = {
                    if (!Debian.isInstalled()) {
                        note = "ديبيان مش متثبت على الجهاز — ثبّته من تبويب التحكم الأول."
                    } else {
                        scope.launch {
                            Session.shell = SysTools.Shell.DEBIAN
                            withContext(Dispatchers.IO) { Session.start(SysTools.Shell.DEBIAN) }
                            onOpenTerminal()
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text("افتح ديبيان هنا", fontSize = 12.sp) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            Button(
                onClick = { asking = !asking; command = Target.envPrefix() },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text("شغّل أمر…", fontSize = 12.sp) }

            Button(
                onClick = {
                    val block = Target.copyBlock()
                    if (block.isNotBlank()) {
                        clipboard.setText(AnnotatedString(block))
                        note = "اتنسخ — فيه الجهاز والشبكة والأمر اللي يخصها."
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text("انسخ", fontSize = 12.sp) }
        }

        if (asking) {
            OutlinedTextField(
                value = command,
                onValueChange = { command = it },
                label = { Text("الأمر، بيشتغل على الشبكة دي", fontSize = 10.sp) },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val cmd = command.trim()
                        if (cmd.isNotBlank()) {
                            scope.launch {
                                withContext(Dispatchers.IO) { Session.runMine(cmd) }
                            }
                            note = "اتبعت للطرفية: ده أمرك انت، مفيش كارت عليه."
                            asking = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint)
                ) { Text("شغّل", color = Ink, fontSize = 12.sp) }
                TextButton(onClick = { asking = false }) { Text("إلغاء", color = Dim, fontSize = 12.sp) }
            }
        }

        Spacer(Modifier.height(8.dp))
        // The two watch buttons he asked for: one that tells him when it shows up again, and one
        // that keeps listening on it until he stops it.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val ssid = n.ssid
                    if (ssid.isNullOrBlank()) note = "الشبكة دي مخفية، مفيش اسم أراقبه."
                    else {
                        RadioMemory.watch(ssid)
                        note = "هقولك لما $ssid تظهر تاني."
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text("نبّهني لما تظهر تاني", fontSize = 11.sp) }

            Button(
                onClick = {
                    if (!Target.canLockChannel()) {
                        note = "الأفضل تسمع عليها من الكارت: الراديو الداخلي مش بيقف على قناة."
                    } else if (n.channel == null) {
                        note = "مفيش قناة معروفة للشبكة دي."
                    } else if (!Radio.lockChannel(n.channel)) {
                        note = "مش عارف أقفل على القناة ${n.channel}."
                    } else {
                        Radio.startWatching(ctx)
                        note = "قافل على قناة ${n.channel} وبسمع عليها. وقّفني من فوق."
                    }
                },
                enabled = Target.canLockChannel(),
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text("افضل اسمع عليها", fontSize = 11.sp) }

            if (Radio.running) {
                TextButton(onClick = {
                    Radio.unlockChannel()
                    Radio.stop(ctx)
                    note = "وقفت وفتحت القناة."
                }) { Text("وقّف", color = Amber, fontSize = 11.sp) }
            }
        }

        if (Target.canConnect() && n.isAp && !n.ssid.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            if (!passAsk) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { passAsk = true },
                        colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
                    ) { Text("وصّل الشبكة دي", fontSize = 12.sp) }
                    TextButton(onClick = { note = forget(ctx, n.ssid ?: "") }) {
                        Text("انسى الشبكة دي", color = Dim, fontSize = 11.sp)
                    }
                }
            } else {
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("كلمة السر (سيبها فاضية لو مفتوحة)", fontSize = 10.sp) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            note = connect(ctx, n.ssid ?: "", pass)
                            passAsk = false
                            pass = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Mint)
                    ) { Text("وصّل", color = Ink, fontSize = 12.sp) }
                    TextButton(onClick = { passAsk = false; pass = "" }) {
                        Text("إلغاء", color = Dim, fontSize = 12.sp)
                    }
                }
            }
        }

        if (d is Dev.Usb) {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val ch = n.channel
                    if (ch == null) {
                        note = "مفيش قناة معروفة للشبكة دي، فمش عارف أرسل عليها."
                    } else {
                        Radio.lockChannel(ch)
                        scope.launch {
                            note = "بجرّب أبعت ٤ إطارات على قناة $ch…"
                            val out = withContext(Dispatchers.IO) {
                                Thread.sleep(300)
                                Rt3070Monitor.txTest(ch, n.mac, 4)
                            }
                            note = out.line
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text("اختبر الإرسال", fontSize = 12.sp) }
            Text(
                "بيبعت ٤ إطارات deauth على قناة الشبكة دي، على شبكتك انت بس. التجربة على ٢.٤ جيجا بس، فلازم تكون الشبكة ٢.٤ مش ٥. النتيجة في السطر اللي تحت وفي السجل.",
                color = Dim, fontSize = 10.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp)
            )
        }

        Spacer(Modifier.weight(1f))
        if (note.isNotBlank()) {
            Text(note, color = Amber, fontSize = 11.sp, lineHeight = 16.sp)
        }
        if (d is Dev.Usb) {
            Text(
                "مش متاح على الكارت ده: إرسال، حقن، فصل عميل. الكارت مش بترسل على المسار ده.",
                color = Dim, fontSize = 10.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

/**
 * Join a network with Android's own radio.
 *
 * The app targets API 28 on purpose, which keeps the legacy connect API available on Android 10;
 * it is deprecated at 29 and restricted for apps targeting Q and above. Android can still refuse,
 * so the answer says what happened instead of showing it as done.
 */
/** Take a saved network off the phone. Android's own radio only: the card has no saved networks. */
@Suppress("DEPRECATION")
private fun forget(ctx: Context, ssid: String): String {
    if (ssid.isBlank()) return "مفيش اسم شبكة."
    val wm = runCatching {
        ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    }.getOrNull() ?: return "مفيش واي فاي على الجهاز ده."
    val id = runCatching {
        wm.configuredNetworks?.firstOrNull { it.SSID == "\"" + ssid + "\"" }?.networkId
    }.getOrNull() ?: return "الشبكة دي مش محفوظة على التلفون."
    val ok = runCatching { wm.removeNetwork(id) && wm.saveConfiguration() }.getOrDefault(false)
    return if (ok) "اتنسيت $ssid" else "أندرويد رفض ينسى الشبكة."
}

@Suppress("DEPRECATION")
private fun connect(ctx: Context, ssid: String, password: String): String {
    if (ssid.isBlank()) return "مفيش اسم شبكة."
    val wm = runCatching {
        ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    }.getOrNull() ?: return "مفيش واي فاي على الجهاز ده."
    // The key-management bits are indexes into WifiConfiguration.KeyMgmt.strings: 0 is NONE,
    // 1 is WPA_PSK. Set as a fresh BitSet so this cannot fail on a null field.
    val cfg = WifiConfiguration().apply {
        SSID = "\"" + ssid + "\""
        if (password.isBlank()) {
            allowedKeyManagement = java.util.BitSet().apply { set(0) }
        } else {
            preSharedKey = "\"" + password + "\""
            allowedKeyManagement = java.util.BitSet().apply { set(1) }
        }
    }
    val id = runCatching { wm.addNetwork(cfg) }.getOrDefault(-1)
    if (id < 0) return "أندرويد رفض إضافة $ssid — جرّب من إعدادات الواي فاي."
    runCatching {
        wm.disconnect()
        wm.enableNetwork(id, true)
        wm.reconnect()
    }.onFailure { return "أندرويد رفض التوصيل: " + (it.message ?: "سبب مش معروف") }
    return "اتبعت طلب التوصيل بـ $ssid. لو ما اتوصلش، الإعدادات هي الحكم."
}
