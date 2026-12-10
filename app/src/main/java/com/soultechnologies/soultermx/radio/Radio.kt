package com.soultechnologies.soultermx.radio

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.radio.wardrive.CellScan
import com.soultechnologies.soultermx.radio.wardrive.UsbBeast
import com.soultechnologies.soultermx.radio.wardrive.Wardrive
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The radio, with two eyes.
 *
 * With a supported adapter plugged in, the userspace driver hears raw frames: probe
 * requests, hidden networks, clients that never join, handshake material. Without one,
 * the phone's own radio still sees what Android exposes: visible access points with
 * their names and signal, and Bluetooth devices around. The mind always says which eye
 * it is using, because the two see very different amounts.
 */
object Radio {

    enum class Eye(val ar: String, val short: String) {
        USB("العين: محول USB — إطارات خام (بيسمع البروب والديفايسز المخفية)", "محول USB"),
        ANDROID("العين: راديو الأندرويد — الشبكات الظاهرة والبلوتوث بس", "راديو الأندرويد"),
        NONE("مفيش راديو متاح", "مفيش"),
    }

    var live by mutableStateOf<List<Obs>>(emptyList())
        private set
    var running by mutableStateOf(false)
        private set

    /**
     * True only while the continuous watch loop is running. [running] also goes true during a
     * one-shot scan, so it cannot be used to decide whether rows should be dropping off a screen.
     */
    var watchOn by mutableStateOf(false)
        private set
    var eyeNow by mutableStateOf(Eye.NONE)
        private set
    var note by mutableStateOf("")
        private set
    var adapterName by mutableStateOf("")
        private set

    /** How old the Wi-Fi list on screen is, whether this turn asked for a new scan, and whether
     *  Android refused one. A second scan inside thirty seconds is cached, and says so. */
    var wifiAgeMs by mutableStateOf(-1L)
        private set
    var wifiFresh by mutableStateOf(false)
        private set
    var wifiThrottled by mutableStateOf(false)
        private set

    private var sessionId = 0L
    private var poller: Thread? = null
    @Volatile private var stopPoll = false

    fun eye(ctx: Context = Env.app): Eye = runCatching {
        val d = UsbBeast.findAdapter(ctx)
        if (d != null) Eye.USB else Eye.ANDROID
    }.getOrDefault(Eye.ANDROID)

    fun hasAdapter(ctx: Context = Env.app): Boolean = runCatching { UsbBeast.findAdapter(ctx) != null }.getOrDefault(false)

    /** Refresh the "what can I see right now" view without starting a session. */
    fun peek(ctx: Context = Env.app) {
        eyeNow = eye(ctx)
        adapterName = runCatching {
            UsbBeast.findAdapter(ctx)?.let { UsbBeast.chipsetName(it) } ?: ""
        }.getOrDefault("")
        if (eyeNow == Eye.USB && Wardrive.running) {
            live = Wardrive.snapshot(freshOnly = false).map {
                Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen, bssid = it.bssid)
            }
        }
    }

    /**
     * One scan. With the adapter in, this starts the userspace driver and lets it listen.
     * Without it, this asks Android for a scan and listens for Bluetooth advertisements.
     */
    fun scanOnce(ctx: Context = Env.app, seconds: Int = 15, includeBluetooth: Boolean = true): Pair<Eye, List<Obs>> {
        val e = eye(ctx)
        eyeNow = e
        if (e == Eye.USB) {
            if (!Wardrive.running) {
                Wardrive.start(ctx)
                sessionId = RadioMemory.startSession(UsbBeast.findAdapter(ctx)?.let { UsbBeast.chipsetName(it) } ?: "USB")
            }
            running = true
            adapterName = runCatching { UsbBeast.findAdapter(ctx)?.let { UsbBeast.chipsetName(it) } ?: "" }.getOrDefault("")
            val end = System.currentTimeMillis() + seconds * 1000L
            while (System.currentTimeMillis() < end) {
                val snap = Wardrive.snapshot(freshOnly = false)
                if (snap.isNotEmpty()) {
                    live = snap.map { Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen, bssid = it.bssid) }
                }
                note = Wardrive.status
                Thread.sleep(700)
            }
            val snap = Wardrive.snapshot(freshOnly = false).map {
                Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen, bssid = it.bssid)
            }
            live = snap
            RadioMemory.record(snap.filter { !it.isAp })
            RadioMemory.record(snap.filter { it.isAp })
            return Eye.USB to snap
        }

        // Android's own radio: visible access points, then Bluetooth neighbours.
        val out = ArrayList<Obs>()
        val scan = scanWifi(ctx)
        wifiAgeMs = scan.ageMs
        wifiFresh = scan.fresh
        wifiThrottled = scan.throttled
        val wifi = scan.nets
        out.addAll(wifi)
        if (includeBluetooth) out.addAll(bluetoothScan(ctx, seconds.coerceAtMost(12)))
        live = out
        RadioMemory.record(out)
        note = when {
            wifi.isEmpty() -> scan.why.ifBlank {
                "أندرويد مارجّعش شبكات — اتأكد إن صلاحية الموقع مفعّلة وإن الواي فاي شغال."
            }
            scan.fresh -> "مسح براديو الأندرويد: ${wifi.size} شبكة"
            scan.ageMs >= 0 ->
                "الشبكات دي من آخر مسح عند أندرويد، عمرها ${scan.ageMs / 1000} ثانية — مش مسح جديد."
            else -> "مسح براديو الأندرويد: ${wifi.size} شبكة (من غير وقت معروف)."
        }
        return Eye.ANDROID to out
    }

    fun startWatching(ctx: Context = Env.app, includeBluetooth: Boolean = true) {
        if (running) return
        running = true
        watchOn = true
        stopPoll = false
        eyeNow = eye(ctx)
        if (eyeNow == Eye.USB) {
            Wardrive.start(ctx)
            sessionId = RadioMemory.startSession("USB")
        } else {
            sessionId = RadioMemory.startSession("ANDROID")
        }
        poller = Thread {
            while (!stopPoll) {
                runCatching {
                    if (eyeNow == Eye.USB) {
                        val snap = Wardrive.snapshot(freshOnly = false).map {
                            Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen, bssid = it.bssid)
                        }
                        live = snap
                        note = Wardrive.status
                        if (snap.isNotEmpty()) RadioMemory.record(snap)
                    } else {
                        val scan = scanWifi(ctx)
                        wifiAgeMs = scan.ageMs
                        wifiFresh = scan.fresh
                        wifiThrottled = scan.throttled
                        val snap = scan.nets
                        val ble = if (includeBluetooth) bluetoothScan(ctx, 3) else emptyList()
                        val all = snap + ble
                        live = all
                        RadioMemory.record(all)
                    }
                }
                var slept = 0
                while (!stopPoll && slept < 4000) { Thread.sleep(250); slept += 250 }
            }
        }.also { it.start() }
    }

    fun stop(ctx: Context = Env.app) {
        stopPoll = true
        running = false
        watchOn = false
        runCatching { poller?.join(1500) }
        poller = null
        if (eyeNow == Eye.USB) runCatching { Wardrive.stop() }
        if (sessionId != 0L) {
            RadioMemory.endSession(sessionId, RadioMemory.countNets(), RadioMemory.countDevices())
            sessionId = 0L
        }
        note = "المسح وقف — اللي اتشاف محفوظ"
    }

    /** What Android's own radio answered, and how old that answer is. */
    data class WifiScan(
        val nets: List<Obs>,
        val ageMs: Long,
        val fresh: Boolean,
        val throttled: Boolean,
        val why: String = "",
    )

    /** Android allows a foreground scan about once every thirty seconds. */
    private const val SCAN_THROTTLE_MS = 30_000L

    /** How long to wait for the results broadcast before giving up on this turn. */
    private const val SCAN_WAIT_MS = 12_000L

    @Volatile private var lastScanAt = 0L

    /**
     * Ask Android for a scan and wait for the answer.
     *
     * This used to call startScan() and read scanResults on the next line, which returns the
     * previous scan - or nothing at all on a first run - and then told him Android had no networks.
     * Now the scan waits for SCAN_RESULTS_AVAILABLE_ACTION, and whatever comes back carries its own
     * age and whether it is really fresh, because inside Android's thirty-second window a second
     * scan is answered from the cache and that must not look like a new one.
     */
    private fun scanWifi(ctx: Context): WifiScan {
        val fine = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine) {
            return WifiScan(
                emptyList(), -1L, false, false,
                "صلاحية الموقع مرفوضة — أندرويد مش هيدّي أسماء الشبكات من غيرها."
            )
        }
        val wm = runCatching {
            ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        }.getOrNull() ?: return WifiScan(emptyList(), -1L, false, false, "مفيش واي فاي على الجهاز ده.")

        val since = if (lastScanAt == 0L) Long.MAX_VALUE else System.currentTimeMillis() - lastScanAt
        val mayAsk = since >= SCAN_THROTTLE_MS
        var fresh = false
        var refused = false
        if (mayAsk) {
            val latch = CountDownLatch(1)
            val rx = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    if (i?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) latch.countDown()
                }
            }
            val registered = runCatching {
                ctx.applicationContext.registerReceiver(
                    rx, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
                )
                true
            }.getOrDefault(false)
            try {
                val started = runCatching { wm.startScan() }.getOrDefault(false)
                if (!started) {
                    refused = true
                } else {
                    fresh = runCatching { latch.await(SCAN_WAIT_MS, TimeUnit.MILLISECONDS) }
                        .getOrDefault(false)
                    if (fresh) lastScanAt = System.currentTimeMillis()
                }
            } finally {
                if (registered) runCatching { ctx.applicationContext.unregisterReceiver(rx) }
            }
        }

        val results = runCatching { wm.scanResults }.getOrNull() ?: emptyList()
        val nets = ArrayList<Obs>()
        for (r in results) {
            val ssid = runCatching { r.SSID }.getOrNull()
            val bssid = runCatching { r.BSSID }.getOrNull() ?: continue
            val freq = runCatching { r.frequency }.getOrDefault(0)
            val ch = when {
                freq in 2412..2484 -> (freq - 2407) / 5
                freq in 5150..5900 -> (freq - 5000) / 5
                else -> 0
            }
            nets.add(Obs(bssid, ssid?.takeIf { it.isNotBlank() }, r.level, ch.takeIf { it > 0 }, "WIFI", true))
        }
        if (nets.isNotEmpty() && lastScanAt == 0L) lastScanAt = System.currentTimeMillis()

        val age = if (lastScanAt == 0L) -1L else System.currentTimeMillis() - lastScanAt
        val why = when {
            nets.isNotEmpty() -> ""
            refused -> "أندرويد رفض يبدأ مسح جديد دلوقتي — جرّب بعد ٣٠ ثانية."
            !mayAsk -> "مفيش نتايج لسه، وأندرويد مش بيسمح بمسح جديد قبل ٣٠ ثانية من اللي قبله."
            fresh -> "أندرويد رد بمسح فاضي — مفيش شبكات ظاهرة دلوقتي."
            else -> "أندرويد ما ردّش بنتايج المسح في الوقت المتوقع."
        }
        return WifiScan(nets, age, fresh, throttled = !fresh, why = why)
    }

    private fun bluetoothScan(ctx: Context, seconds: Int): List<Obs> {
        val out = ArrayList<Obs>()
        val found = CopyOnWriteArrayList<Obs>()
        runCatching {
            // Every early return here used to be silent, so "permission refused", "no Bluetooth"
            // and "nothing out there" all reached the screen as the same 0.
            if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                note = "صلاحية الموقع مرفوضة"
                return out
            }
            val bm = ctx.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            if (bm == null) { note = "الجهاز مش فيه بلوتوث."; return out }
            val ad = bm.adapter
            if (ad == null) { note = "الجهاز مش فيه بلوتوث."; return out }
            if (!ad.isEnabled) { note = "البلوتوث مقفول — شغّله"; return out }
            // Already-known devices still count as "around" for the census.
            ad.bondedDevices?.forEach { d ->
                found.add(Obs(d.address ?: return@forEach, d.name, 0, null, "BLE", false))
            }
            val cb = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult?) {
                    val d = result?.device ?: return
                    val name = runCatching { result.scanRecord?.deviceName }.getOrNull() ?: d.name
                    found.add(Obs(d.address ?: return, name, result.rssi, null, "BLE", false))
                }
                override fun onBatchScanResults(results: MutableList<ScanResult>?) {
                    results?.forEach { onScanResult(0, it) }
                }
            }
            val scanner = ad.bluetoothLeScanner
            runCatching { scanner?.startScan(cb) }
            Thread.sleep((seconds.coerceIn(2, 15) * 1000).toLong())
            runCatching { scanner?.stopScan(cb) }
        }.onFailure { Diag.error("Radio", "مسح البلوتوث فشل", it) }
        out.addAll(found.distinctBy { it.mac })
        return out
    }

    /**
     * One device, on its own.
     *
     * The old entry point picked whichever eye was present and wrote both radios into one list,
     * which is why he could not tell the phone's card from the OTG one. This one takes the device
     * he tapped and returns only what that device sees.
     */
    fun scanDevice(which: Dev, ctx: Context = Env.app, seconds: Int = 12): List<Obs> {
        val secs = seconds.coerceIn(3, 60)
        return when (which) {
            is Dev.Usb -> {
                if (!Wardrive.running) {
                    Wardrive.start(ctx)
                    sessionId = RadioMemory.startSession(which.chipset.ifBlank { "USB" })
                }
                running = true
                eyeNow = Eye.USB
                adapterName = which.chipset
                val end = System.currentTimeMillis() + secs * 1000L
                while (System.currentTimeMillis() < end) {
                    note = Wardrive.status
                    Thread.sleep(500)
                }
                val snap = Wardrive.snapshot(freshOnly = false)
                    .filter { it.kind == "WIFI" }
                    .map { Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen, bssid = it.bssid) }
                if (snap.isNotEmpty()) RadioMemory.record(snap)
                note = Wardrive.status.ifBlank {
                    if (snap.isEmpty()) "الكارت شغال ومفيش إطارات" else "${snap.size} شبكة من الكارت"
                }
                snap
            }

            Dev.Internal -> {
                eyeNow = Eye.ANDROID
                val scan = scanWifi(ctx)
                wifiAgeMs = scan.ageMs
                wifiFresh = scan.fresh
                wifiThrottled = scan.throttled
                note = when {
                    scan.nets.isNotEmpty() && scan.fresh -> "مسح جديد من راديو الأندرويد: ${scan.nets.size} شبكة"
                    scan.nets.isNotEmpty() && scan.ageMs >= 0 ->
                        "دي آخر نتايج عند أندرويد، عمرها ${scan.ageMs / 1000} ثانية — مش مسح جديد."
                    scan.why.isNotBlank() -> scan.why
                    else -> "مفيش شبكات ظاهرة دلوقتي."
                }
                if (scan.nets.isNotEmpty()) RadioMemory.record(scan.nets)
                scan.nets
            }

            Dev.Bluetooth -> {
                note = "بسمع البلوتوث $secs ثانية…"
                val out = bluetoothScan(ctx, secs)
                note = if (out.isEmpty()) "مفيش أجهزة بلوتوث ظاهرة دلوقتي." else "${out.size} جهاز بلوتوث"
                out
            }

            Dev.Cell -> {
                CellScan.start(ctx)
                Thread.sleep(minOf(secs, 8) * 1000L)
                // Read the reason before stopping: stop() writes its own note, and that used to
                // overwrite "permission refused" or "location is off" with "scan stopped", which is
                // how a refused read reached the screen looking like a quiet empty one.
                val why = CellScan.reason()
                // One-shot scan: the reader's own loop would otherwise keep polling for as long as
                // the app lives, writing towers he never asked for.
                CellScan.stop()
                val snap = Wardrive.snapshot(freshOnly = false)
                    .filter { it.kind == "CELL" }
                    .map { Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen, bssid = it.bssid) }
                note = when {
                    why.isNotBlank() -> why
                    snap.isEmpty() -> "مفيش أبراج"
                    else -> "أبراج المحمول: ${snap.size}"
                }
                snap
            }
        }
    }

    /**
     * Sit on one channel instead of hopping, for a network he is inside. The card only: Android's
     * own radio cannot dwell, and Bluetooth and cellular have no channels to sit on.
     */
    fun lockChannel(ch: Int?): Boolean {
        if (ch == null || ch <= 0) return false
        return runCatching {
            UsbBeast.setLock(ch)
            true
        }.getOrDefault(false)
    }

    fun unlockChannel() {
        runCatching { UsbBeast.setLock(null) }
    }

    fun csv(): String = RadioMemory.wigleCsv()

    fun saveCsv(): String? = runCatching {
        val dir = java.io.File("/sdcard/SoulTermX").apply { mkdirs() }
        val f = java.io.File(dir, "wigle-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".csv")
        f.writeText(csv())
        f.path
    }.getOrNull()
}
