package com.soultechnologies.soultermx.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.Debian
import com.soultechnologies.soultermx.radio.Dev
import com.soultechnologies.soultermx.radio.Duplicates
import com.soultechnologies.soultermx.radio.Obs
import com.soultechnologies.soultermx.radio.RadioMemory
import com.soultechnologies.soultermx.radio.Target
import com.soultechnologies.soultermx.radio.wardrive.Channels
import com.soultechnologies.soultermx.radio.wardrive.RxSignal
import com.soultechnologies.soultermx.radio.wardrive.UsbBeast
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.tools.SysTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

import androidx.compose.ui.platform.testTag

private enum class RadioSubView { NONE, TOPOLOGY, BLE_GATT }

@Composable
fun RadioScreen(onOpenTerminal: () -> Unit = {}) {
    var subView by remember { mutableStateOf(RadioSubView.NONE) }
    BackHandler(enabled = subView == RadioSubView.NONE && Target.level != Target.Level.DEVICES) { Target.up() }
    when (subView) {
        RadioSubView.TOPOLOGY -> TopologyScreen(
            onBack = { subView = RadioSubView.NONE },
            onOpenTerminal = onOpenTerminal,
        )
        RadioSubView.BLE_GATT -> BleGattScreen(
            onBack = { subView = RadioSubView.NONE },
        )
        RadioSubView.NONE -> when (Target.level) {
            Target.Level.DEVICES -> DevicesLevel(onOpenTopology = { subView = RadioSubView.TOPOLOGY })
            Target.Level.DEVICE -> DeviceLevel(
                onOpenTopology = { subView = RadioSubView.TOPOLOGY },
                onOpenGatt = { subView = RadioSubView.BLE_GATT },
            )
            Target.Level.NET -> NetLevel(onOpenTerminal)
        }
    }
}

// ------------------------------------------------------------------ level 1: the devices

@Composable
private fun DevicesLevel(onOpenTopology: () -> Unit) {
    val ctx = LocalContext.current
    val rev = Target.devicesRevision
    val devices = remember(rev) { Target.devices(ctx) }
    val port = remember(rev) { UsbBeast.port(ctx) }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الأجهزة", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            TextButton(
                onClick = onOpenTopology,
                modifier = Modifier.testTag("radio_open_topology_btn"),
            ) { Text("خريطة الشبكة", color = Violet, fontSize = 11.sp) }
            TextButton(
                onClick = { Target.refreshDevices() },
                modifier = Modifier.testTag("radio_refresh_devices_btn"),
            ) { Text("حدّث", color = Mint, fontSize = 11.sp) }
        }
        Text(
            "كل راديو لوحده، وبقائمة لوحده. دوس على واحد تدخله وتشوف اللي هو شايفه بس.",
            color = Dim, fontSize = 11.sp, lineHeight = 16.sp,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
        )

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(devices, key = { it.key }) { d ->
                DeviceRow(d) {
                    Target.enter(d)
                    // Tapping the card asks Android for USB permission and starts the first scan,
                    // which is what he expects from a tap: the dialog used to appear right here.
                    if (d is Dev.Usb && Target.list(d).isEmpty() && Target.activeDevice == null) {
                        Target.scan(d, ctx, 12)
                    }
                }
            }
        }

        val memory = RadioMemory.countNets()
        Text(
            "$memory شبكة و${RadioMemory.countDevices()} جهاز في الذاكرة · الأقدم والأحدث محفوظين",
            color = Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp)
        )
        // One line that names the state of the port, always: nothing plugged in, a USB device that
        // is not one of our cards (with its ids), a card waiting for permission, or a ready card.
        Text(
            UsbBeast.census(port),
            color = if (port.port == UsbBeast.Port.READY) Dim else Amber,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun DeviceRow(d: Dev, onTap: () -> Unit) {
    val ctx = LocalContext.current
    val count = Target.list(d).size
    val age = Target.ageMs(d)
    val (state, color) = when (d) {
        is Dev.Usb -> {
            val perm = Target.cardPermission(ctx, d)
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
                Text(d.ar, color = Body, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
    Dev.Internal -> "الشبكات الظاهرة · أندرويد بيتحكم في توقيت المسح"
    Dev.Bluetooth -> "إعلانات البلوتوث · الأجهزة حواليها · قراءة بس"
    Dev.Cell -> "أبراج المحمول وإشارتها · قراءة بس"
    is Dev.Usb -> "استقبال بس · مسح من الكارت ده"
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
private fun DeviceLevel(
    onOpenTopology: () -> Unit,
    onOpenGatt: () -> Unit,
) {
    val ctx = LocalContext.current
    val d = Target.dev ?: return
    val active = Target.activeDevice
    val scanning = active == d
    val watching = scanning && Target.watching
    val items = Target.list(d)
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(d, scanning) {
        while (scanning) {
            delay(1000)
            tick++
        }
    }
    var quickFilter by remember { mutableIntStateOf(0) } // 0=الكل, 1=قوية >= -65, 2=ظاهرة بس, 3=آخر ساعة
    val now = remember(tick, items, quickFilter) { System.currentTimeMillis() }
    val baseLive = if (watching) items.filter { now - it.lastSeen <= LIVE_WINDOW_MS } else items
    val live = remember(baseLive, quickFilter, now) {
        when (quickFilter) {
            1 -> baseLive.filter { RxSignal.known(it.rssi) && it.rssi >= -65 }
            2 -> baseLive.filter { !it.ssid.isNullOrBlank() }
            3 -> baseLive.filter { it.lastSeen <= 0 || now - it.lastSeen <= 3_600_000L }
            else -> baseLive
        }
    }
    val aps = live.filter { it.isAp }.sortedByDescending { it.rssi }
    val devices = live.filter { !it.isAp }.sortedByDescending { it.rssi }
    val random = devices.filter { randomAddress(it.mac) }
    val apMacs = aps.map { it.mac.uppercase() }.toSet()
    val byAp = devices
        .filter { dev -> dev.bssid?.uppercase()?.let { it in apMacs } == true }
        .groupBy { it.bssid!!.uppercase() }
    val loose = devices.filter { dev -> dev.bssid?.uppercase()?.let { it in apMacs } != true }
    val real = loose.filter { !randomAddress(it.mac) }
    val plain = (aps + devices).sortedByDescending { it.rssi }
    val wifiWords = d is Dev.Usb || d == Dev.Internal
    var showRandom by remember { mutableStateOf(false) }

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
            val present = UsbBeast.findAdapter(ctx, d.path) != null
            val permitted = Target.cardPermission(ctx, d)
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

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { if (scanning) Target.cancelScan(d) else Target.scan(d, ctx, 12) },
                enabled = active == null || scanning,
                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)
            ) { Text(if (scanning) "وقّف المسح" else "امسح", fontSize = 12.sp) }

            if (d is Dev.Usb || d == Dev.Internal) {
                Button(
                    onClick = { Target.scan(d, ctx, 12, watch = true) },
                    enabled = active == null,
                    colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
                ) { Text("راقب", fontSize = 12.sp) }
                Button(
                    onClick = onOpenTopology,
                    colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                    modifier = Modifier.testTag("device_open_topology_btn"),
                ) { Text("خريطة", color = Violet, fontSize = 12.sp) }
            }
            if (d == Dev.Bluetooth) {
                Button(
                    onClick = onOpenGatt,
                    colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                    modifier = Modifier.testTag("device_open_gatt_btn"),
                ) { Text("فحص خدمات GATT", color = Violet, fontSize = 12.sp) }
            }
        }
        // Quick filter bar
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("الكل", "إشارة قوية ≥ -65", "ظاهرة بس", "آخر ساعة").forEachIndexed { idx, label ->
                val on = quickFilter == idx
                Box(
                    Modifier
                        .background(if (on) PanelHi else Panel, RoundedCornerShape(20.dp))
                        .clickable { quickFilter = idx }
                        .heightIn(min = 38.dp)
                        .padding(horizontal = 11.dp)
                        .testTag("radio_filter_$idx"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (on) Mint else Body2, fontSize = 11.sp)
                }
            }
        }
        if (active != null && active != d) {
            Text("المسح شغال على ${active.ar}", color = Amber, fontSize = 11.sp)
        }
        val status = Target.noteFor(d)
        if (status.isNotBlank()) Text(status, color = Amber, fontSize = 11.sp)
        if (scanning) Text("${Target.busyAgeMs() / 1000} ثانية", color = Amber, fontSize = 11.sp)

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

        // One name on two radios: a repeater does it honestly, an evil twin does it to be trusted.
        // The app reports the fact and the manufacturer count, and does not pretend to know which.
        if (d is Dev.Usb && wifiWords) {
            val suspects = Duplicates.sameName(live)
            if (suspects.isNotEmpty()) {
                Text(
                    suspects.take(3).joinToString(" · ") { s ->
                        "«${s.ssid}» على ${s.macs.size} راديو" + if (s.ouiCount > 1) " من ${s.ouiCount} مصنّع مختلف" else ""
                    },
                    color = Amber, fontSize = 10.sp, lineHeight = 15.sp,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
        }
        // What the room is asking for. Read from the devices table, which is the only place the
        // probe names survive, and refreshed on its own so it does not touch the scan thread.
        var probes by remember(d) { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
        LaunchedEffect(d) {
            while (true) {
                probes = withContext(Dispatchers.IO) { RadioMemory.probeSummary() }
                delay(4_000L)
            }
        }
        if (d is Dev.Usb && probes.isNotEmpty()) {
            val visible = aps.mapNotNull { it.ssid?.takeIf { s -> s.isNotBlank() }?.uppercase() }.toSet()
            Text(
                "الأجهزة بتسأل عن: " + probes.take(6).joinToString(" · ") { (name, n) ->
                    if (name.uppercase() in visible) "$name ($n)" else "$name ($n، مش ظاهرة)"
                },
                color = Dim, fontSize = 10.sp, lineHeight = 15.sp,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        // One bar per 2.4 GHz channel, as tall as the strongest network heard there. Not a radio
        // spectrum analyser: it is what the card has heard on each channel, which is what he can act on.
        if (d is Dev.Usb && wifiWords && live.isNotEmpty()) {
            val bestPerCh = live.filter { it.isAp && it.channel != null }
                .groupBy { it.channel!! }
                .mapValues { e -> e.value.maxOf { it.rssi } }
            Canvas(Modifier.fillMaxWidth().height(54.dp).padding(vertical = 4.dp)) {
                val channels = (1..13)
                val bw = size.width / 13f
                channels.forEachIndexed { i, ch ->
                    val best = bestPerCh[ch]
                    if (best != null) {
                        val h = size.height * ((-best).coerceIn(30, 95) - 30) / 65f
                        drawRect(
                            color = Mint,
                            topLeft = Offset(i * bw + 1f, size.height - h),
                            size = Size(bw - 2f, h)
                        )
                    }
                }
            }
            Text("قنوات ٢.٤ جيجا · الطول على حسب أقوى شبكة على القناة", color = Dim, fontSize = 9.sp)
        }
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
            if (name != null) Text(name, color = Body, fontSize = 13.sp)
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
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val d = Target.dev ?: return
    val n = Target.net ?: return
    var copied by remember(n) { mutableStateOf(false) }
    var asking by remember(n) { mutableStateOf(false) }
    var command by remember(n) { mutableStateOf("") }
    var note by remember(n) { mutableStateOf("") }
    // Which channel the card is pinned to, if any. It lives in UsbBeast, so the screen reads it
    // back on every visit instead of keeping a second copy that can drift.
    var lockedCh by remember(n) { mutableStateOf(UsbBeast.lockChannel) }
    // The line is read from the table 1.0.13 made writeable, so an empty graph means nothing has
    // been recorded for this network yet, not that the screen failed to draw.
    var samples by remember(n.mac) { mutableStateOf<List<Pair<Long, Int>>>(emptyList()) }
    LaunchedEffect(n.mac) {
        while (true) {
            samples = withContext(Dispatchers.IO) { RadioMemory.rssiHistory(n.mac) }
            delay(3_000L)
        }
    }
    val title = n.ssid?.takeIf { it.isNotBlank() } ?: when {
        n.kind == "CELL" -> "برج محمول"
        n.kind == "BLE" -> "جهاز بلوتوث"
        n.isAp -> "شبكة مخفية"
        else -> "جهاز واي فاي"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        TextButton(onClick = { Target.up() }) { Text("← ${d.ar}", color = Mint) }
        Text(title, color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(d.sub, color = Dim, fontSize = 11.sp)
        Text(Bidi.isolate(n.mac), color = Dim, fontSize = 12.sp)
        Text(Bidi.isolate(RxSignal.show(n.rssi)), color = Dim, fontSize = 12.sp)
        if (n.kind == "WIFI") Channels.legal(n.channel ?: 0)?.let {
            Text("قناة $it", color = Dim, fontSize = 11.sp)
        }
        if (n.probes.isNotEmpty()) {
            Text(
                "بيسأل عن: " + n.probes.take(6).joinToString(" · "),
                color = Dim, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (n.kind == "WIFI") {
            Text("الإشارة آخر ساعة", color = Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            if (samples.size < 2) {
                Text("لسه مفيش قراءات كفاية — سيب المسح شغال شوية والخط هيظهر.", color = Dim, fontSize = 11.sp)
            } else {
                Canvas(Modifier.fillMaxWidth().height(88.dp).padding(top = 4.dp)) {
                    val lo = -95f
                    val hi = -25f
                    fun px(i: Int) = size.width * i / (samples.size - 1).toFloat()
                    fun py(r: Int) = size.height * (1f - ((r.coerceIn(-95, -25) - lo) / (hi - lo)))
                    val path = Path()
                    samples.forEachIndexed { i, s ->
                        val x = px(i)
                        val y = py(s.second)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = Mint, style = Stroke(width = 3f))
                }
                val newest = samples.last().second
                Text(Bidi.isolate(RxSignal.show(newest)) + " · ${samples.size} قراءة", color = Dim, fontSize = 10.sp)
            }
        }
        val age = ((System.currentTimeMillis() - n.lastSeen).coerceAtLeast(0)) / 1000
        Text(if (n.lastSeen > 0) "اتشاف قبل $age ثانية" else "وقت الرصد مش معروف", color = Dim, fontSize = 11.sp)
        // What the buttons below act on, said on the screen instead of assumed: this network, seen
        // through this device. Every action underneath is pinned to exactly that.
        val ch = if (n.kind == "WIFI") Channels.legal(n.channel ?: 0) else null
        Text(
            "الجلسة متثبتة على $title · ${d.ar}" + (ch?.let { " · قناة $it" } ?: ""),
            color = Violet, fontSize = 11.sp, lineHeight = 16.sp,
            modifier = Modifier.padding(top = 6.dp)
        )

        // Pin the card to this network's channel instead of letting it sweep. On one channel it
        // hears every frame there and misses nothing by being somewhere else, which is what makes
        // watching a single network worth anything.
        if (d is Dev.Usb && n.kind == "WIFI") {
            val lockCh = Channels.legal(n.channel ?: 0)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Button(
                    onClick = { if (lockCh != null) { UsbBeast.setLock(lockCh); lockedCh = lockCh } },
                    colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
                ) {
                    Text(
                        when {
                            lockCh == null -> "القناة مش معروفة"
                            lockedCh == lockCh -> "مقفول على قناة $lockCh"
                            else -> "اقفل الكارت على قناة $lockCh"
                        },
                        color = Mint, fontSize = 12.sp
                    )
                }
                if (lockedCh != null) {
                    TextButton(onClick = { UsbBeast.setLock(null); lockedCh = null }) {
                        Text("فك القفل", color = Dim, fontSize = 12.sp)
                    }
                }
            }
            if (lockedCh != null) {
                Text(
                    "الكارت قافل على قناة $lockedCh ومش بيتنقل. الشبكات على قنوات تانية مش هتظهر لحد ما تفك القفل.",
                    color = Amber, fontSize = 11.sp, lineHeight = 16.sp
                )
            }
            // How long the card stays on each channel before moving on. Long dwell hears more on a
            // channel and takes longer to come back round; short dwell sweeps fast and hears less.
            var dwellMs by remember(n) { mutableStateOf(UsbBeast.dwellMs) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                Text("وقفة الكارت", color = Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                listOf(150 to "سريع", 300 to "متوسط", 600 to "بطيء").forEach { (ms, label) ->
                    Button(
                        onClick = { UsbBeast.setDwell(ms); dwellMs = ms },
                        colors = ButtonDefaults.buttonColors(containerColor = if (dwellMs == ms) Mint else PanelHi)
                    ) { Text(label, color = if (dwellMs == ms) Ink else Dim, fontSize = 11.sp) }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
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
                onClick = {
                    // The box opens with the pin already in it, so what runs is what he can see.
                    command = Target.envPrefix()
                    asking = !asking
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text("شغّل أمر…", fontSize = 12.sp) }

            Button(
                onClick = {
                    clipboard.setText(AnnotatedString(Target.copyBlock(d, n)))
                    copied = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text(if (copied) "اتنسخت التفاصيل" else "انسخ التفاصيل", color = Mint, fontSize = 12.sp) }
        }

        if (asking) {
            OutlinedTextField(
                value = command,
                onValueChange = { command = it },
                label = { Text("الأمر، بيشتغل على $title", fontSize = 10.sp) },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val cmd = command.trim()
                        if (cmd.isNotBlank()) {
                            scope.launch { withContext(Dispatchers.IO) { Session.runMine(cmd) } }
                            note = "اتبعت للطرفية، مربوط بـ $title."
                            asking = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint)
                ) { Text("شغّل", color = Ink, fontSize = 12.sp) }
                TextButton(onClick = { asking = false }) { Text("إلغاء", color = Dim, fontSize = 12.sp) }
            }
        }

        if (note.isNotBlank()) {
            Text(note, color = Amber, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
