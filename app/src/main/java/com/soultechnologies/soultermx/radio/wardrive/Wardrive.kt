/*
 * SoulTerm - wardriving engine.
 * The USB drivers in this package are ported from Wardrive Go
 * (github.com/RocketGod-git/wardrive-go, Copyright RocketGod, GPLv3).
 * See LICENSE-WARDRIVE-GPL3.txt in the repository root.
 */
package com.soultechnologies.soultermx.radio.wardrive

import android.content.Context
import com.soultechnologies.soultermx.Env
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * One place that owns the adapter session: it picks the supported dongle, runs the right
 * userspace driver on a worker thread, folds every frame into a sighting list, and exports it.
 */
object Wardrive {

    data class Net(
        val mac: String,
        val ssid: String?,
        val rssi: Int,
        val channel: Int?,
        val isAp: Boolean,
        val flock: Boolean,
        val lastSeen: Long,
        val bssid: String? = null,
        val kind: String = "WIFI",
        val lat: Double = 0.0,
        val lon: Double = 0.0,
    )

    /** How long a sighting stays "live" in the counters, same window the driver uses. */
    const val FRESH_MS = 12_000L

    var status by mutableStateOf("")
        private set
    var running by mutableStateOf(false)
        private set
    var adapterName by mutableStateOf("")
        private set
    var adapterId by mutableStateOf("")
        private set
    var version by mutableIntStateOf(0)
        private set

    private val nets = ConcurrentHashMap<String, Net>()
    private var worker: Thread? = null
    private var poller: Thread? = null
    private var wake: PowerManager.WakeLock? = null
    @Volatile private var stopWanted = false

    fun postStatus(s: String) { status = s }

    fun reset() { nets.clear(); version++ }

    // ---- feeding sightings ----
    private fun put(
        mac: String,
        ssid: String?,
        rssi: Int,
        channel: Int?,
        isAp: Boolean,
        flock: Boolean,
        bssid: String? = null,
        kind: String = "WIFI",
    ) {
        val key = mac.uppercase(Locale.US)
        val prev = nets[key]
        val fix = Geo.hasFix
        nets[key] = Net(
            mac = key,
            ssid = ssid ?: prev?.ssid,
            rssi = rssi,
            channel = channel ?: prev?.channel,
            isAp = isAp,
            flock = flock || prev?.flock == true,
            lastSeen = System.currentTimeMillis(),
            bssid = bssid ?: prev?.bssid,
            kind = kind,
            lat = if (fix) Geo.lat else prev?.lat ?: 0.0,
            lon = if (fix) Geo.lon else prev?.lon ?: 0.0,
        )
    }

    /** BLE and cell sightings land here so one session, one CSV, one history row set. */
    fun feedExternal(key: String, name: String?, rssi: Int, kind: String) {
        put(mac = key, ssid = name, rssi = rssi, channel = null, isAp = true, flock = false, kind = kind)
        version++
    }

    /** Called by the ported drivers with a fresh batch of decoded frames. */
    fun feed(batch: List<RawObservation>) {
        if (batch.isEmpty()) return
        for (o in batch) {
            put(
                mac = o.key,
                ssid = o.name,
                rssi = o.rssi,
                channel = o.channel,
                isAp = !o.wifiClient,
                flock = o.flockProbe,
                bssid = o.bssid,
            )
        }
        version++
        saveSoon()
    }

    private var lastSave = 0L

    private fun saveSoon() {
        val now = System.currentTimeMillis()
        if (now - lastSave < 5000L) return
        lastSave = now
        // The map is keyed by MAC, so a second sighting of the same address updates its row and can
        // never add one. What it can still do is grow for as long as he leaves the card running, so
        // anything not heard for five minutes is dropped: the store stays proportional to what is
        // around him instead of to how long the app has been open.
        if (nets.size > 256) {
            val cutoff = now - 300_000L
            nets.entries.removeAll { it.value.lastSeen < cutoff }
        }
        runCatching { History.record(Env.app, nets.values.toList()) }
    }

    /** The generic capture path keeps its own map; fold it in as well. */
    private fun foldGeneric() {
        val snap = runCatching { MonitorCapture.snapshotSightings() }.getOrDefault(emptyList())
        if (snap.isEmpty()) return
        for (s in snap) {
            put(
                mac = s.mac,
                ssid = s.ssid,
                rssi = s.rssi,
                channel = s.channel,
                isAp = s.isAp,
                flock = s.flock,
            )
        }
        version++
        saveSoon()
    }

    // ---- reading ----
    fun snapshot(freshOnly: Boolean = false): List<Net> {
        val now = System.currentTimeMillis()
        val all = nets.values.filter { !freshOnly || now - it.lastSeen <= FRESH_MS }
        return all.sortedByDescending { it.rssi }
    }

    fun total(): Int = nets.size

    /** Captured PMKID / handshake count, parsed passively from EAPOL frames. */
    fun pmkidCount(): Int = runCatching { PmkidCapture.total }.getOrDefault(0)

    fun counters(): Triple<Int, Int, Int> {
        val now = System.currentTimeMillis()
        var ap = 0
        var client = 0
        var flock = 0
        for (n in nets.values) {
            if (n.flock) flock++
            if (now - n.lastSeen > FRESH_MS) continue
            if (n.isAp) ap++ else client++
        }
        return Triple(ap, client, flock)
    }

    // ---- session control ----
    fun startSelected(ctx: Context, path: String): Boolean {
        if (worker?.isAlive == true || poller?.isAlive == true) {
            status = "الكارت لسه بيوقف. جرّب تاني."
            return false
        }
        status = ""
        return try {
            startGuarded(ctx, path)
        } catch (e: Exception) {
            CrashGuard.record("Wardrive.start", e)
            running = false
            status = "خطأ في بدء الالتقاط"
            false
        }
    }

    private fun startGuarded(ctx: Context, path: String): Boolean {
        val d = UsbBeast.resolve(ctx, path)
        if (d == null) {
            status = "مفيش كارت مدعوم موصول. وصّل الكارت وجرّب تاني."
            return false
        }
        if (!UsbBeast.hasPermission(ctx, d)) {
            status = "مستني إذن أندرويد للكارت…"
            runCatching { UsbBeast.requestPermission(ctx, d) }
            return false
        }
        reset()
        synchronized(MonitorCapture.sightings) { MonitorCapture.sightings.clear() }
        stopWanted = false
        CrashGuard.checkpoint("start: adapter found " + String.format(Locale.US, "%04x:%04x", d.vendorId, d.productId))
        adapterName = UsbBeast.chipsetName(d)
        CrashGuard.checkpoint("start: before History.startSession")
        runCatching { History.startSession(ctx, adapterName) }
        CrashGuard.checkpoint("start: before Geo.start")
        runCatching { Geo.start(ctx) }
        adapterId = String.format(Locale.US, "%04x:%04x", d.vendorId, d.productId)
        running = true
        keepAwake(ctx)
        val chip = UsbBeast.chipset(d)
        CrashGuard.checkpoint("start: before worker thread")
        worker = Thread {
            runCatching {
                CrashGuard.checkpoint("worker: begin, chip=$chip")
                when (chip) {
                    UsbBeast.Chipset.RT3070 -> {
                        CrashGuard.checkpoint("worker: before firmware upload")
                        if (Rt3070Loader.upload(ctx, d) { s -> status = s }) {
                            CrashGuard.checkpoint("worker: firmware upload returned true")
                            // The stick resets once the new firmware is in: re-acquire the handle
                            // instead of reusing the pre-firmware one, or every register write
                            // times out while the dongle still looks present.
                            Thread.sleep(1500)
                            val booted = if (stopWanted) null else UsbBeast.rebooted(ctx, d)
                            if (booted == null) {
                                status = "الكارت اتعاد تعريفه. اختاره تاني."
                            } else if (!UsbBeast.hasPermission(ctx, booted)) {
                                status = "الكارت اتعاد تعريفه بعد الفيرموير — وافق على إذن USB تاني."
                                runCatching { UsbBeast.requestPermission(ctx, booted) }
                            } else {
                                CrashGuard.checkpoint("worker: before monitor run")
                                Rt3070Monitor.run(ctx, booted, { s -> status = s }) { b -> feed(b) }
                                CrashGuard.checkpoint("worker: monitor run returned")
                            }
                        }
                    }
                    UsbBeast.Chipset.MT7612U -> {
                        if (Mt7612uLoader.upload(ctx, d) { s -> status = s }) {
                            Thread.sleep(300)
                            Mt7612uMonitor.run(ctx, d, { s -> status = s }) { b -> feed(b) }
                        }
                    }
                    UsbBeast.Chipset.RTL8821AU -> Rtl8821auMonitor.run(ctx, d, { s -> status = s }) { b -> feed(b) }
                    UsbBeast.Chipset.RTL8814AU -> Rtl8814auMonitor.run(ctx, d, { s -> status = s }) { b -> feed(b) }
                    UsbBeast.Chipset.RTL8187 -> Rtl8187.probe(ctx, d) { s -> status = s }
                    UsbBeast.Chipset.AR9271 -> {
                        Ar9271Loader.upload(ctx, d) { s -> status = s }
                        Thread.sleep(3500)
                        val booted = if (stopWanted) null else UsbBeast.rebooted(ctx, d)
                        if (booted == null) {
                            status = "الكارت اتعاد تعريفه. اختاره تاني."
                        } else if (UsbBeast.hasPermission(ctx, booted)) {
                            MonitorCapture.probe(ctx, booted) { s -> status = s }
                        } else {
                            status = "الكارت اتعاد تعريفه — وافق على إذن USB تاني."
                            runCatching { UsbBeast.requestPermission(ctx, booted) }
                        }
                    }
                    else -> status = "الكارت " + adapterId + " متعرّف لكن مفيش درايفر ليه."
                }
                Unit
            }.onFailure {
                CrashGuard.record("worker", it)
                status = "خطأ: " + (it.message ?: it.javaClass.simpleName)
            }
            running = false
            runCatching { History.endSession(ctx, nets.size, pmkidCount()) }
            releaseWake()
        }.also { it.start() }

        if (chip == UsbBeast.Chipset.AR9271) {
            poller = Thread {
                while (!stopWanted && running) {
                    runCatching { foldGeneric() }
                    runCatching { Thread.sleep(1000) }
                }
            }.also { it.start() }
        }
        return true
    }

    /**
     * A read that passed its deadline. The worker may still be sitting in a USB call that never
     * returned, so it is not joined: its references are dropped and the session is marked over, or
     * one stuck transfer would refuse every later scan until the app restarted.
     */
    fun abandon() {
        stopWanted = true
        running = false
        runCatching { Rt3070Monitor.abort() }
        runCatching { Mt7612uMonitor.abort() }
        runCatching { Rtl8821auMonitor.abort() }
        runCatching { Rtl8814auMonitor.abort() }
        runCatching { MonitorCapture.abort() }
        worker = null
        poller = null
        runCatching { History.endSession(Env.app, nets.size, pmkidCount()) }
        runCatching { Geo.stop() }
        releaseWake()
        status = "المسح على الكارت اتعلّق ومردّش. وقفته — جرّب تاني."
    }

    fun stop() {
        stopWanted = true
        runCatching { Rt3070Monitor.abort() }
        runCatching { Mt7612uMonitor.abort() }
        runCatching { Rtl8821auMonitor.abort() }
        runCatching { Rtl8814auMonitor.abort() }
        runCatching { MonitorCapture.abort() }
        running = false
        runCatching { History.endSession(Env.app, nets.size, pmkidCount()) }
        runCatching { Geo.stop() }
        status = "الالتقاط وقف. اللي اتجمع فضل في السجل."
        releaseWake()
    }

    private fun keepAwake(ctx: Context) {
        runCatching {
            if (wake == null) {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
                wake = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE, "SoulTerm:wardrive")
            }
            if (wake?.isHeld != true) wake?.acquire(60 * 60 * 1000L)
        }
    }

    private fun releaseWake() {
        runCatching { if (wake?.isHeld == true) wake?.release() }
    }

    // ---- export ----
    fun csv(): String {
        val sb = StringBuilder()
        sb.append("# SoulTerm wardriving export, dt=")
        sb.append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(java.util.Date()))
        sb.append('\n')
        sb.append("MAC,SSID,AuthMode,FirstSeen,Channel,Frequency,RSSI,CurrentLatitude,CurrentLongitude,AltitudeMeters,AccuracyMeters,Type\n")
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        for (n in snapshot()) {
            val freq = n.channel?.let { if (it == 14) 2484 else 2407 + it * 5 } ?: 0
            val ssid = (n.ssid ?: "").replace(",", " ").replace("\"", " ")
            sb.append(n.mac).append(',')
                .append(ssid).append(',')
                .append(if (n.isAp) "[ESS]" else "[IBSS]").append(',')
                .append(stamp.format(java.util.Date(n.lastSeen))).append(',')
                .append(n.channel ?: 0).append(',')
                .append(freq).append(',')
                .append(n.rssi).append(',')
                .append(if (n.lat != 0.0) String.format(Locale.US, "%.6f", n.lat) else "").append(',')
                .append(if (n.lon != 0.0) String.format(Locale.US, "%.6f", n.lon) else "").append(',')
                .append(if (n.lat != 0.0) String.format(Locale.US, "%.0f", Geo.alt) else "").append(',')
                .append(if (n.lat != 0.0) String.format(Locale.US, "%.0f", Geo.acc) else "").append(',')
                .append(if (n.kind == "CELL") "GSM" else n.kind).append('\n')
        }
        return sb.toString()
    }
}
