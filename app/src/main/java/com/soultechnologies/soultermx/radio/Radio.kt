package com.soultechnologies.soultermx.radio

import android.Manifest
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
    @Synchronized
    fun scanOnce(ctx: Context = Env.app, seconds: Int = 15, includeBluetooth: Boolean = true): Pair<Eye, List<Obs>> {
        val e = eye(ctx)
        eyeNow = e
        if (e == Eye.USB) {
            val usb = UsbBeast.findAdapter(ctx)
                ?: return Eye.USB to emptyList()
            val result = readDevice(Dev.Usb(UsbBeast.chipsetName(usb), UsbBeast.label(usb), usb.deviceName), ctx, seconds)
            live = result.items
            note = result.reason
            return Eye.USB to result.items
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
                    if (i?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION &&
                        i?.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false) == true) latch.countDown()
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
                    lastScanAt = System.currentTimeMillis()
                    fresh = latch.await(SCAN_WAIT_MS, TimeUnit.MILLISECONDS)
                }
            } finally {
                if (registered) runCatching { ctx.applicationContext.unregisterReceiver(rx) }
            }
        }

        val results = runCatching { wm.scanResults }.getOrNull() ?: emptyList()
        val nets = ArrayList<Obs>()
        val wall = System.currentTimeMillis()
        val elapsed = android.os.SystemClock.elapsedRealtime()
        for (r in results) {
            val ssid = runCatching { r.SSID }.getOrNull()
            val bssid = runCatching { r.BSSID }.getOrNull() ?: continue
            val freq = runCatching { r.frequency }.getOrDefault(0)
            val ch = when {
                freq in 2412..2484 -> (freq - 2407) / 5
                freq in 5150..5900 -> (freq - 5000) / 5
                else -> 0
            }
            nets.add(Obs(bssid, ssid?.takeIf { it.isNotBlank() }, r.level, ch.takeIf { it > 0 }, "WIFI", true, lastSeen =
                if (r.timestamp > 0) wall - (elapsed - r.timestamp / 1000).coerceAtLeast(0) else 0L))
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
            if (scanner == null) { note = "مسح البلوتوث مش متاح"; return out }
            scanner.startScan(cb)
            try {
                Thread.sleep(seconds.coerceIn(2, 15) * 1000L)
            } finally {
                runCatching { scanner.stopScan(cb) }
            }
        }.onFailure {
            if (it is InterruptedException) throw it
            note = "مسح البلوتوث فشل"
            Diag.error("Radio", "مسح البلوتوث فشل", it)
        }
        out.addAll(found.asReversed().distinctBy { it.mac })
        return out
    }

    data class DeviceRead(val items: List<Obs>, val reason: String)

    /** The selected device is explicit, and an absent card never falls back to another. */
    private val deviceGate = java.util.concurrent.locks.ReentrantLock()

    fun readDevice(which: Dev, ctx: Context, seconds: Int, onUsbUpdate: ((DeviceRead) -> Unit)? = null): DeviceRead {
        if (!deviceGate.tryLock()) return DeviceRead(emptyList(), "في مسح تاني شغال")
        try {
            val secs = seconds.coerceIn(3, 60)
            return when (which) {
                is Dev.Usb -> readUsb(which, ctx, secs, onUsbUpdate)
                Dev.Internal -> {
                    val scan = scanWifi(ctx)
                    wifiAgeMs = scan.ageMs
                    wifiFresh = scan.fresh
                    wifiThrottled = scan.throttled
                    if (scan.nets.isNotEmpty()) RadioMemory.record(scan.nets)
                    DeviceRead(scan.nets, when {
                        scan.fresh -> "مسح جديد من راديو الموبايل"
                        scan.nets.isNotEmpty() -> "دي آخر نتايج عند أندرويد"
                        else -> scan.why
                    })
                }
                Dev.Bluetooth -> {
                    note = ""
                    val rows = bluetoothScan(ctx, secs)
                    DeviceRead(rows, note.ifBlank { if (rows.isEmpty()) "مفيش أجهزة بلوتوث في آخر مسح" else "" })
                }
                Dev.Cell -> CellScan.read(ctx)
            }
        } finally {
            deviceGate.unlock()
        }
    }

    /** How long the driver gets to come up before the read is called stuck. */
    private const val USB_START_MS = 25_000L

    /** Grace on top of the scan window before a one-shot read is called stuck. */
    private const val USB_READ_GRACE_MS = 15_000L

    /**
     * One USB read with a hard deadline.
     *
     * The driver runs on its own thread, and a driver call that never returns used to hold this
     * gate forever: every radio then answered "في مسح تاني شغال" until the app was restarted. The
     * deadline is checked here, the session is abandoned, and the screen says it timed out.
     */
    private fun readUsb(which: Dev.Usb, ctx: Context, secs: Int, onUsbUpdate: ((DeviceRead) -> Unit)?): DeviceRead {
        val path = UsbBeast.resolve(ctx, which.path)?.deviceName ?: which.path
        val started = java.util.concurrent.atomic.AtomicBoolean(false)
        val out = java.util.concurrent.atomic.AtomicReference<DeviceRead>()
        val work = Thread {
            out.set(runCatching { usbSession(ctx, path, secs, started, onUsbUpdate) }.getOrElse { e ->
                DeviceRead(emptyList(), "المسح وقف على الكارت: " + (e.message ?: e.javaClass.simpleName))
            })
        }
        work.isDaemon = true
        work.start()
        work.join(USB_START_MS)
        if (work.isAlive && !started.get()) {
            Wardrive.abandon()
            return DeviceRead(emptyList(), "الكارت مردّش وهو بيبدأ (${USB_START_MS / 1000} ثانية). وقفت المحاولة — جرّب تاني.")
        }
        if (onUsbUpdate == null) {
            work.join(secs * 1000L + USB_READ_GRACE_MS)
            if (work.isAlive) {
                Wardrive.abandon()
                return DeviceRead(emptyList(), "المسح على الكارت عدّى وقته من غير رد. وقفته — جرّب تاني.")
            }
        } else {
            work.join()
        }
        return out.get() ?: DeviceRead(emptyList(), "المسح مردّش بحاجة. جرّب تاني.")
    }

    private fun usbSession(
        ctx: Context,
        path: String,
        secs: Int,
        started: java.util.concurrent.atomic.AtomicBoolean,
        onUsbUpdate: ((DeviceRead) -> Unit)?,
    ): DeviceRead {
        if (!Wardrive.startSelected(ctx, path)) return DeviceRead(emptyList(), Wardrive.status)
        started.set(true)
        try {
            fun snapshot(): DeviceRead {
                val rows = Wardrive.snapshot().filter { it.kind == "WIFI" }.map {
                    Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen, bssid = it.bssid)
                }
                if (rows.isNotEmpty()) RadioMemory.record(rows)
                return DeviceRead(rows, if (rows.isEmpty()) Wardrive.status.ifBlank { "مفيش نتايج من الكارت" } else "")
            }
            val end = android.os.SystemClock.elapsedRealtime() + secs * 1000L
            while (Wardrive.running && (onUsbUpdate != null || android.os.SystemClock.elapsedRealtime() < end)) {
                if (onUsbUpdate != null) onUsbUpdate(snapshot())
                Thread.sleep(if (onUsbUpdate == null) 200L else 2_000L)
            }
            return snapshot()
        } finally {
            Wardrive.stop()
        }
    }

    fun scanDevice(which: Dev, ctx: Context = Env.app, seconds: Int = 12): List<Obs> =
        readDevice(which, ctx, seconds).items

    fun csv(): String = RadioMemory.wigleCsv()

    fun saveCsv(): String? = runCatching {
        val dir = java.io.File("/sdcard/SoulTermX").apply { mkdirs() }
        val f = java.io.File(dir, "wigle-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".csv")
        f.writeText(csv())
        f.path
    }.getOrNull()
}
