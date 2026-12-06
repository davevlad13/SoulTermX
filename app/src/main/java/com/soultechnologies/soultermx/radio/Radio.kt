package com.soultechnologies.soultermx.radio

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.radio.wardrive.UsbBeast
import com.soultechnologies.soultermx.radio.wardrive.Wardrive
import java.util.concurrent.CopyOnWriteArrayList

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
    var eyeNow by mutableStateOf(Eye.NONE)
        private set
    var note by mutableStateOf("")
        private set
    var adapterName by mutableStateOf("")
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
                Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen)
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
                    live = snap.map { Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen) }
                }
                note = Wardrive.status
                Thread.sleep(700)
            }
            val snap = Wardrive.snapshot(freshOnly = false).map {
                Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen)
            }
            live = snap
            RadioMemory.record(snap.filter { !it.isAp })
            RadioMemory.record(snap.filter { it.isAp })
            return Eye.USB to snap
        }

        // Android's own radio: visible access points, then Bluetooth neighbours.
        val out = ArrayList<Obs>()
        val wifi = wifiScan(ctx)
        out.addAll(wifi)
        if (includeBluetooth) out.addAll(bluetoothScan(ctx, seconds.coerceAtMost(12)))
        live = out
        RadioMemory.record(out)
        note = if (wifi.isEmpty()) "أندرويد مارجّعش شبكات — اتأكد إن صلاحية الموقع مفعّلة وإن الواي فاي شغال." else "مسح براديو الأندرويد: ${wifi.size} شبكة"
        return Eye.ANDROID to out
    }

    fun startWatching(ctx: Context = Env.app, includeBluetooth: Boolean = true) {
        if (running) return
        running = true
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
                            Obs(it.mac, it.ssid, it.rssi, it.channel, it.kind, it.isAp, it.flock, it.lastSeen)
                        }
                        live = snap
                        note = Wardrive.status
                        if (snap.isNotEmpty()) RadioMemory.record(snap)
                    } else {
                        val snap = wifiScan(ctx)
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
        runCatching { poller?.join(1500) }
        poller = null
        if (eyeNow == Eye.USB) runCatching { Wardrive.stop() }
        if (sessionId != 0L) {
            RadioMemory.endSession(sessionId, RadioMemory.countNets(), RadioMemory.countDevices())
            sessionId = 0L
        }
        note = "المسح وقف. اللي اتشاف محفوظ في السجل."
    }

    private fun wifiScan(ctx: Context): List<Obs> {
        val out = ArrayList<Obs>()
        val fine = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine) {
            note = "صلاحية الموقع مرفوضة — أندرويد مش هيدّي أسماء الشبكات من غيرها."
            return out
        }
        runCatching {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            runCatching { wm.startScan() }
            val results = wm.scanResults ?: emptyList()
            for (r in results) {
                val ssid = runCatching { r.SSID }.getOrNull()
                val bssid = runCatching { r.BSSID }.getOrNull() ?: continue
                val freq = runCatching { r.frequency }.getOrDefault(0)
                val ch = when {
                    freq in 2412..2484 -> (freq - 2407) / 5
                    freq in 5150..5900 -> (freq - 5000) / 5
                    else -> 0
                }
                out.add(Obs(bssid, ssid?.takeIf { it.isNotBlank() }, r.level, ch.takeIf { it > 0 }, "WIFI", true))
            }
        }.onFailure { Diag.error("Radio", "مسح الواي فاي فشل", it) }
        return out
    }

    private fun bluetoothScan(ctx: Context, seconds: Int): List<Obs> {
        val out = ArrayList<Obs>()
        val found = CopyOnWriteArrayList<Obs>()
        runCatching {
            if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return out
            val bm = ctx.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return out
            val ad = bm.adapter ?: return out
            if (!ad.isEnabled) return out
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

    fun csv(): String = RadioMemory.wigleCsv()

    fun saveCsv(): String? = runCatching {
        val dir = java.io.File("/sdcard/SoulTermX").apply { mkdirs() }
        val f = java.io.File(dir, "wigle-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".csv")
        f.writeText(csv())
        f.path
    }.getOrNull()
}
