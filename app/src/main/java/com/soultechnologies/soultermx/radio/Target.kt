package com.soultechnologies.soultermx.radio

import android.content.Context
import androidx.compose.runtime.getValue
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

    data class Usb(val chipset: String, val name: String) : Dev {
        override val key: String get() = "usb:" + (chipset.ifBlank { name })
        override val ar: String get() = "كارت USB"
        override val sub: String get() = chipset.ifBlank { name }
    }
}

/**
 * The one thing he is inside: a device, and inside it a network.
 *
 * An object, not screen state, for the same reason the terminal widget is: the tab is thrown away
 * on every switch, so anything that has to survive a switch cannot live in the composition. That is
 * also what stops the going round in circles - the app remembers where he was, and every action
 * below is evaluated against the pin instead of against everything.
 *
 * Nothing here transmits. The card does not transmit in this path, and the capability answers below
 * say so rather than offering a button that would fail later.
 */
object Target {

    enum class Level { DEVICES, DEVICE, NET }

    /**
     * Every scan here is bounded: twelve seconds on the screen, sixty at the very most. Three
     * minutes therefore cannot trip on a scan that is still working, and it stops a scan that died
     * outside its own finally from holding the button down for the life of the process.
     */
    private const val SCAN_MAX_MS = 180_000L

    var level by mutableStateOf(Level.DEVICES)
        private set
    var dev by mutableStateOf<Dev?>(null)
        private set
    var net by mutableStateOf<Obs?>(null)
        private set

    /** Scanning is one at a time, like the session: the radio cannot be in two places. */
    var busy by mutableStateOf(false)
        private set
    var note by mutableStateOf("")

    /**
     * When the scan started. A scan that dies without finishing must not be able to leave the
     * button disabled forever, which is exactly what happened when the scan was launched from a
     * screen's coroutine scope and that screen was torn down under it.
     */
    private var busySince = 0L

    /** How long the current scan has been running, or -1 when nothing is scanning. */
    fun busyAgeMs(): Long = if (busy) System.currentTimeMillis() - busySince else -1L

    /** True while a scan is running and has not overrun. A stuck scan reads as not scanning. */
    fun scanning(): Boolean = busy && busyAgeMs() <= SCAN_MAX_MS

    private val scanScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var scanJob: Job? = null

    /**
     * Which scan is current. A scan that is cancelled or superseded still runs to the end of its
     * blocking read, and it must not clear the flag of the scan he started after it.
     */
    @Volatile private var scanToken = 0

    /**
     * One scan, owned here and not by a screen.
     *
     * The screen that starts a scan is thrown away on the next frame when the level changes, and a
     * coroutine launched from its scope is cancelled at that point: the blocking scan ran on, but
     * nothing after it did, so the results were dropped and [busy] stayed true for the life of the
     * process. Every scan button after that was disabled and read "listening".
     */
    fun scan(d: Dev, ctx: Context, seconds: Int) {
        if (scanning()) return
        busy = true
        busySince = System.currentTimeMillis()
        note = "بسمح على " + d.ar + "…"
        val token = ++scanToken
        scanJob = scanScope.launch {
            try {
                val items = Radio.scanDevice(d, ctx, seconds)
                if (!isActive) return@launch
                put(d, items)
                note = Radio.note.ifBlank { if (items.isEmpty()) "مفيش نتايج في آخر مسح." else "" }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                // One line, and the full error is on the log screen.
                note = "المسح وقع — جرّب تاني."
            } finally {
                if (scanToken == token) {
                    busy = false
                    busySince = 0L
                    scanJob = null
                }
            }
        }
    }

    /** Stop the scan he can see running. The card is stopped with it; a watch is left alone. */
    fun cancelScan() {
        scanToken++
        scanJob?.cancel()
        scanJob = null
        busy = false
        busySince = 0L
        if (dev is Dev.Usb && !Radio.watchOn) runCatching { Radio.stop(Env.app) }
        note = "وقفت المسح."
    }

    private val results = mutableStateMapOf<String, List<Obs>>()
    private val scannedAt = mutableStateMapOf<String, Long>()

    // ------------------------------------------------------------------ navigation

    fun enter(d: Dev) {
        dev = d
        net = null
        level = Level.DEVICE
        note = ""
    }

    fun enter(n: Obs) {
        net = n
        level = Level.NET
        note = ""
    }

    /** One level up. False means he is already at the top and the back key should do its own thing. */
    fun up(): Boolean = when (level) {
        Level.NET -> {
            net = null
            level = Level.DEVICE
            true
        }
        Level.DEVICE -> {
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
        val usb = runCatching { UsbBeast.findAdapter(ctx) }.getOrNull()
        if (usb != null) {
            out.add(Dev.Usb(UsbBeast.chipsetName(usb), UsbBeast.label(usb)))
        }
        out.add(Dev.Cell)
        return out
    }

    fun hasCard(ctx: Context = Env.app): Boolean =
        runCatching { UsbBeast.findAdapter(ctx) != null }.getOrDefault(false)

    fun cardPermission(ctx: Context = Env.app): Boolean = runCatching {
        val d = UsbBeast.findAdapter(ctx) ?: return false
        UsbBeast.hasPermission(ctx, d)
    }.getOrDefault(false)

    // ------------------------------------------------------------------ what the pin means

    /** True when the current device can sit on one channel instead of hopping. */
    fun canLockChannel(): Boolean = dev is Dev.Usb

    /** True when the current device can join or leave a network. Only Android's own radio can. */
    fun canConnect(): Boolean = dev == Dev.Internal

    /** True when the current device sees raw frames, i.e. clients and hidden networks. */
    fun seesClients(): Boolean = dev is Dev.Usb

    /** One line naming the pin, for the strip above the terminal and for the mind's turn. */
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
     * The pin as environment, so the shell, the command and the mind all mean the same thing by
     * "here". Passed to the pty at start, and used as an `env` prefix for a single command in a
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

    /** Everything about the pin in one block, for the clipboard. */
    fun copyBlock(): String {
        val d = dev ?: return ""
        val sb = StringBuilder()
        sb.append("device: ").append(d.key).append(" (").append(d.ar).append(")\n")
        if (d is Dev.Usb) sb.append("chipset: ").append(d.chipset).append('\n')
        val n = net ?: return sb.toString()
        sb.append("bssid: ").append(n.mac).append('\n')
        sb.append("ssid: ").append(n.ssid?.takeIf { it.isNotBlank() } ?: "(hidden)").append('\n')
        n.channel?.let { sb.append("channel: ").append(it).append('\n') }
        sb.append("rssi: ").append(RxSignal.show(n.rssi)).append('\n')
        sb.append("kind: ").append(n.kind).append(if (n.isAp) " ap" else " device").append('\n')
        val age = ageMs(d)
        if (age >= 0) sb.append("seen: ").append(age / 1000).append("s ago\n")
        val prefix = envPrefix()
        if (prefix.isNotBlank()) sb.append("scoped: ").append(prefix.trim()).append('\n')
        return sb.toString()
    }

    /** The pin in his sentence, for the mind's user turn. Empty when he is not inside anything. */
    fun inject(text: String): String {
        val l = line()
        if (l.isBlank()) return text
        return text + "\n\nهو دلوقتي جوه: " + l
    }
}
