package com.soultechnologies.soultermx.radio

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.radio.wardrive.Channels
import com.soultechnologies.soultermx.radio.wardrive.RxSignal
import com.soultechnologies.soultermx.radio.wardrive.UsbBeast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One radio the phone has.
 *
 * Four of them, and they are not interchangeable: the phone's own Wi-Fi radio sees what Android
 * exposes and nothing more, Bluetooth sees advertisers, the cellular radio sees towers, and the USB
 * card hears raw 802.11 frames but does not transmit in this path. Each one keeps its own list, so
 * the same network seen by two of them is two rows and he can tell which radio he is reading.
 */
sealed interface Dev {
    val key: String
    val ar: String
    val sub: String

    data object Internal : Dev {
        override val key = "internal"
        override val ar = "راديو الأندرويد"
        override val sub = "wlan0"
    }

    data object Bluetooth : Dev {
        override val key = "bluetooth"
        override val ar = "بلوتوث"
        override val sub = "hci0"
    }

    data object Cell : Dev {
        override val key = "cell"
        override val ar = "شريحة الموبايل"
        override val sub = "—"
    }

    data class Usb(val chipset: String, val name: String, val path: String) : Dev {
        override val key: String get() = "usb:" + path
        override val ar: String get() = "كارت USB"
        override val sub: String get() = chipset.ifBlank { name } + " · " + path.substringAfterLast('/')
    }
}

/** Navigation and observations stay independent of the terminal and outlive the screen. */
object Target {

    enum class Level { DEVICES, DEVICE, NET }

    var level by mutableStateOf(Level.DEVICES)
        private set
    var dev by mutableStateOf<Dev?>(null)
        private set
    var net by mutableStateOf<Obs?>(null)
        private set

    var activeDevice by mutableStateOf<Dev?>(null)
        private set
    var watching by mutableStateOf(false)
        private set
    var devicesRevision by mutableIntStateOf(0)
        private set
    fun refreshDevices() { devicesRevision++ }
    private val deviceNotes = mutableStateMapOf<String, String>()
    fun noteFor(d: Dev): String = deviceNotes[d.key].orEmpty()

    private val scanScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scanJob: Job? = null
    private var busySince = 0L
    fun busyAgeMs(): Long = System.currentTimeMillis() - busySince

    fun scan(d: Dev, ctx: Context, seconds: Int, watch: Boolean = false) {
        if (activeDevice != null) return
        activeDevice = d
        watching = watch
        devicesRevision++
        busySince = System.currentTimeMillis()
        deviceNotes[d.key] = "بمسح على ${d.ar}…"
        val app = ctx.applicationContext
        if (watch) runCatching { WatchService.start(app) }
        scanJob = scanScope.launch {
            try {
                fun display(read: Radio.DeviceRead) {
                    put(d, read.items)
                    runCatching { WatchAlert.seen(app, read.items) }
                    deviceNotes[d.key] = read.reason.ifBlank {
                        if (read.items.isEmpty()) "مفيش نتايج في آخر مسح" else ""
                    }
                }
                if (watch && d is Dev.Usb) {
                    coroutineScope {
                        val updates = Channel<Radio.DeviceRead>(Channel.CONFLATED)
                        launch {
                            try {
                                val final = runInterruptible(Dispatchers.IO) {
                                    Radio.readDevice(d, app, seconds) { updates.trySend(it) }
                                }
                                updates.trySend(final)
                            } finally {
                                updates.close()
                            }
                        }
                        for (read in updates) display(read)
                    }
                } else {
                    do {
                        display(runInterruptible(Dispatchers.IO) { Radio.readDevice(d, app, seconds) })
                        if (!watch) break
                        delay(4_000L)
                    } while (isActive)
                }
            } catch (c: CancellationException) {
                deviceNotes[d.key] = "المسح وقف"
                throw c
            } catch (e: Exception) {
                deviceNotes[d.key] = "المسح وقف. جرّب تاني."
            } finally {
                activeDevice = null
                watching = false
                scanJob = null
                if (watch) runCatching { WatchService.stop(app) }
            }
        }
    }

    fun cancelScan(d: Dev) {
        if (activeDevice == d) {
            scanJob?.cancel()
            devicesRevision++
        }
    }

    private val results = mutableStateMapOf<String, List<Obs>>()
    private val scannedAt = mutableStateMapOf<String, Long>()

    // ------------------------------------------------------------------ navigation

    fun enter(d: Dev) {
        dev = d
        net = null
        level = Level.DEVICE
    }

    fun enter(n: Obs) {
        net = n
        level = Level.NET
    }

    /** One level up. False means he is already at the top and the back key should do its own thing. */
    fun up(): Boolean = when (level) {
        Level.NET -> {
            net = null
            level = Level.DEVICE
            true
        }
        Level.DEVICE -> {
            dev?.let(::cancelScan)
            dev = null
            net = null
            level = Level.DEVICES
            true
        }
        Level.DEVICES -> false
    }

    // ------------------------------------------------------------------ results

    fun list(d: Dev): List<Obs> = results[d.key].orEmpty()

    fun put(d: Dev, items: List<Obs>) {
        results[d.key] = items
        scannedAt[d.key] = System.currentTimeMillis()
        devicesRevision++
    }

    fun ageMs(d: Dev): Long = scannedAt[d.key]?.let { System.currentTimeMillis() - it } ?: -1L

    // ------------------------------------------------------------------ what the phone has

    /**
     * The devices this phone actually has, right now. The card is in the list only while it is
     * plugged in: an empty row for hardware that is not there is worse than no row.
     */
    fun devices(ctx: Context = Env.app): List<Dev> {
        val out = ArrayList<Dev>()
        out.add(Dev.Internal)
        out.add(Dev.Bluetooth)
        UsbBeast.adapters(ctx).forEach { usb ->
            out.add(Dev.Usb(UsbBeast.chipsetName(usb), UsbBeast.label(usb), usb.deviceName))
        }
        out.add(Dev.Cell)
        return out
    }

    fun cardPermission(ctx: Context, d: Dev.Usb): Boolean =
        UsbBeast.findAdapter(ctx, d.path)?.let { UsbBeast.hasPermission(ctx, it) } ?: false

    /** The pin in his words: the device, and the network when he is inside one. */
    fun line(): String {
        val d = dev ?: return ""
        val n = net
        if (n == null) return d.ar + " · " + d.sub
        val name = n.ssid?.takeIf { it.isNotBlank() } ?: if (n.isAp) "شبكة مخفية" else "جهاز"
        val sb = StringBuilder()
        sb.append(d.ar).append(" · ").append(name)
        sb.append(" (").append(n.mac).append(")")
        Channels.legal(n.channel ?: 0)?.let { sb.append(" · ch ").append(it) }
        return sb.toString()
    }

    /**
     * The pin as environment, so the shell, a command and the mind all mean the same thing by
     * "here". Passed to the pty when it starts, and used as an `env` prefix for one command in a
     * session that was already running before he picked this network.
     */
    fun env(): Array<String> {
        val d = dev ?: return emptyArray()
        val out = ArrayList<String>()
        out.add("ST_DEVICE=" + d.key)
        if (d is Dev.Usb && d.chipset.isNotBlank()) out.add("ST_CHIP=" + d.chipset)
        val n = net ?: return out.toTypedArray()
        n.ssid?.takeIf { it.isNotBlank() }?.let { out.add("ST_SSID=" + it) }
        out.add("ST_BSSID=" + n.mac)
        Channels.legal(n.channel ?: 0)?.let { out.add("ST_CH=" + it) }
        if (RxSignal.known(n.rssi)) out.add("ST_RSSI=" + n.rssi)
        return out.toTypedArray()
    }

    /** The same pin as a prefix for one command: `env ST_BSSID=… ST_CH=… <his command>`. */
    fun envPrefix(): String {
        val vars = env()
        if (vars.isEmpty()) return ""
        return "env " + vars.joinToString(" ") + " "
    }

    /** The pin appended to the mind's user turn, so a scoped question gets a scoped answer. */
    fun inject(text: String): String {
        val l = line()
        if (l.isBlank()) return text
        return text + "\n\nهو دلوقتي جوه: " + l
    }

    /** Plain observation metadata, not a command. */
    fun copyBlock(d: Dev, n: Obs): String = buildString {
        appendLine("radio: ${d.ar} (${d.sub})")
        appendLine("type: ${n.kind}")
        if (n.kind == "WIFI") {
            appendLine("${if (n.isAp) "bssid" else "address"}: ${n.mac}")
            n.ssid?.let { appendLine("name: $it") }
            Channels.legal(n.channel ?: 0)?.let { appendLine("channel: $it") }
        } else {
            appendLine("id: ${n.mac}")
            n.ssid?.let { appendLine("name: $it") }
        }
        appendLine("signal: ${RxSignal.show(n.rssi)}")
        if (n.lastSeen > 0) appendLine("observed: ${java.util.Date(n.lastSeen)}")
        // Deliberately no session variables and no wrapper here: this block is what he pastes
        // somewhere else, so it stays plain metadata about the thing he selected.
    }
}
