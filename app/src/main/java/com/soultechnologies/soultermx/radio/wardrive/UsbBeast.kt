package com.soultechnologies.soultermx.radio.wardrive

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager

data class Adapter(
    val name: String,
    val vid: Int,
    val pid: Int,
    val chipsetName: String,
    val isAr9271: Boolean,
    val supported: Boolean
) {
    val idHex: String get() = String.format("%04x:%04x", vid, pid)
}

sealed interface BeastState {

    data object Internal : BeastState

    data class Awaiting(val adapter: Adapter) : BeastState

    data class Engaged(val adapter: Adapter) : BeastState
}

object UsbBeast {
    const val ACTION_PERMISSION = "com.soultechnologies.soulterm.USB_PERMISSION"

    enum class Chipset { AR9271, RTL8187, RTL8821AU, RTL8814AU, MT7612U, RT3070, KOKO, GHOST, FREEWILI, OTHER }

    fun chipset(d: UsbDevice): Chipset = when {
        d.vendorId == 0x0cf3 && (d.productId == 0x9271 || d.productId == 0x1006) -> Chipset.AR9271
        d.vendorId == 0x0bda && d.productId == 0x8187 -> Chipset.RTL8187

        d.vendorId == 0x0bda && d.productId == 0x0811 -> Chipset.RTL8821AU

        d.vendorId == 0x0bda && d.productId == 0x8813 -> Chipset.RTL8814AU
        d.vendorId == 0x0e8d && (d.productId == 0x7612 || d.productId == 0x7610) -> Chipset.MT7612U

        d.vendorId == 0x148f && (d.productId == 0x3070 || d.productId == 0x5370 || d.productId == 0x5372 || d.productId == 0x5390) -> Chipset.RT3070

        d.vendorId == 0x10c4 && d.productId == 0xea60 -> Chipset.KOKO

        d.vendorId == 0x303a && d.productId == 0x1001 -> Chipset.GHOST

        d.vendorId == 0x093c && d.productId == 0x205a -> Chipset.FREEWILI
        else -> Chipset.OTHER
    }

    private val SUPPORTED: Map<Int, Set<Int>> = mapOf(
        0x0cf3 to setOf(0x9271, 0x1006),
        0x0bda to setOf(0x8187, 0x0811, 0x8812, 0x881a, 0x8813),
        // 0x5390 is the same silicon as the 5370 stick and turns up on cards that relabel
        // themselves after a firmware reset; leaving it out made a working card look absent.
        0x148f to setOf(0x5370, 0x3070, 0x5372, 0x5390),
        0x0e8d to setOf(0x7612, 0x7610),
        0x10c4 to setOf(0xea60),
        0x303a to setOf(0x1001),
        0x093c to setOf(0x205a)
    )

    fun isSupported(d: UsbDevice): Boolean = SUPPORTED[d.vendorId]?.contains(d.productId) == true

    @Volatile var lastFrameMs = 0L

    @Volatile var campBusy = true
    @Volatile var activeChannels: Set<Int> = emptySet()

    @Volatile var lockChannel: Int? = null
    @Volatile var dwellMs: Int = 0

    @Volatile var seenWindowMs: Long = 0

    @Volatile var defaultDwellMs: Int = 150

    @Volatile var currentAdapterKey: String? = null
    @Volatile var settingsPersister: ((dwell: Int, lock: Int) -> Unit)? = null

    fun setDwell(v: Int) { dwellMs = v; settingsPersister?.invoke(dwellMs, lockChannel ?: -1) }

    fun setLock(ch: Int?) { lockChannel = ch; settingsPersister?.invoke(dwellMs, lockChannel ?: -1) }

    fun dwell(default: Long): Long = dwellMs.toLong().takeIf { it > 0 } ?: default

    fun effectiveSweepMs(hop: IntArray, defaultDwell: Long): Long {
        if (hop.isEmpty()) return defaultDwell
        val d = dwell(defaultDwell)
        val visited = when {
            lockChannel?.let { hop.contains(it) } == true -> 1
            campBusy && activeChannels.isNotEmpty() -> hop.count { it in activeChannels }.coerceAtLeast(1)
            else -> hop.size
        }
        return visited * d
    }

    fun nextHop(cur: Int, hop: IntArray): Int {
        if (hop.isEmpty()) return cur
        lockChannel?.let { lc -> val i = hop.indexOf(lc); if (i >= 0) return i }
        if (!campBusy || activeChannels.isEmpty()) return (cur + 1) % hop.size
        for (step in 1..hop.size) {
            val i = (cur + step) % hop.size
            if (hop[i] in activeChannels) return i
        }
        return (cur + 1) % hop.size
    }

    fun lockableChannels(dualBand: Boolean): List<Int> {
        val g24 = (1..13).toList()
        val g5 = listOf(36, 40, 44, 48, 52, 56, 60, 64, 100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144, 149, 153, 157, 161, 165)
        return if (dualBand) g24 + g5 else g24
    }

    fun manager(ctx: Context): UsbManager = ctx.getSystemService(Context.USB_SERVICE) as UsbManager

    fun adapterPriority(d: UsbDevice): Int = when (chipset(d)) {
        Chipset.MT7612U -> 100
        Chipset.AR9271 -> 90
        Chipset.RTL8814AU -> 80
        Chipset.RT3070 -> 70
        Chipset.GHOST -> 60
        Chipset.KOKO -> 55
        Chipset.FREEWILI -> 50
        Chipset.RTL8187 -> 40
        Chipset.RTL8821AU -> 10
        else -> -1
    }

    fun adapters(ctx: Context): List<UsbDevice> = runCatching {
        manager(ctx).deviceList.values.filter { isSupported(it) }
            .sortedWith(compareByDescending<UsbDevice> { adapterPriority(it) }.thenByDescending { it.deviceId })
    }.getOrDefault(emptyList())

    fun findAdapter(ctx: Context, path: String? = null): UsbDevice? =
        if (path == null) adapters(ctx).firstOrNull() else adapters(ctx).firstOrNull { it.deviceName == path }

    /**
     * The card a scan should use. The path he picked wins; if that path is gone and the phone has
     * exactly one supported card, that card is the one. Two cards and a stale path is ambiguous,
     * and then nothing is chosen rather than the wrong one.
     */
    fun resolve(ctx: Context, path: String?): UsbDevice? {
        val list = adapters(ctx)
        if (path != null) list.firstOrNull { it.deviceName == path }?.let { return it }
        return list.singleOrNull()
    }

    /**
     * The card as it comes back after its firmware upload. A Ralink resets into new firmware and
     * re-enumerates, sometimes under a new product id (5370 -> 5390) and a new path, so the handle
     * from before the upload is dead. Same path first, then the same ids, then the only card on the
     * port: that is still the same card, and stopping there left a working card looking broken.
     */
    fun rebooted(ctx: Context, before: UsbDevice): UsbDevice? {
        val list = adapters(ctx)
        list.firstOrNull { it.deviceName == before.deviceName }?.let { return it }
        list.firstOrNull { it.vendorId == before.vendorId && it.productId == before.productId }?.let { return it }
        return list.singleOrNull()
    }

    /** What the port holds, as four states that look identical from the screen otherwise. */
    enum class Port { NOTHING, UNSUPPORTED, NEEDS_PERMISSION, READY }

    data class PortState(val port: Port, val vid: Int = 0, val pid: Int = 0)

    /** Pure, so the four states can be tested without a phone. */
    fun classify(ids: List<Pair<Int, Int>>, permitted: Boolean): PortState {
        if (ids.isEmpty()) return PortState(Port.NOTHING)
        val card = ids.firstOrNull { SUPPORTED[it.first]?.contains(it.second) == true }
            ?: return PortState(Port.UNSUPPORTED, ids[0].first, ids[0].second)
        return PortState(if (permitted) Port.READY else Port.NEEDS_PERMISSION, card.first, card.second)
    }

    fun port(ctx: Context): PortState {
        val list = runCatching { manager(ctx).deviceList.values.toList() }.getOrElse { emptyList() }
        val card = list.firstOrNull { isSupported(it) }
        return classify(list.map { it.vendorId to it.productId }, card != null && hasPermission(ctx, card))
    }

    /**
     * One line about what the phone itself enumerates: nothing on the port, a device that is not in
     * the table above (with its ids), or a card that is waiting for the Android permission. Those
     * used to read the same from the screen, which is why the card looked absent.
     */
    fun census(state: PortState): String = when (state.port) {
        Port.NOTHING -> "الموبايل مش شايف أي USB — اتأكد من الوصلة والـOTG"
        Port.UNSUPPORTED ->
            "جهاز USB مش مدعوم %04x:%04x — مش من الكروت اللي التطبيق بيعرفها".format(state.vid, state.pid)
        Port.NEEDS_PERMISSION -> "الكارت متوصل ومستني إذن أندرويد — دوس عليه"
        Port.READY -> "الكارت متوصل وجاهز"
    }

    fun census(ctx: Context): String = census(port(ctx))

    fun hasPermission(ctx: Context, d: UsbDevice): Boolean =
        runCatching { manager(ctx).hasPermission(d) }.getOrDefault(false)

    fun scanLog(ctx: Context): String {
        val list = runCatching { manager(ctx).deviceList.values.toList() }.getOrElse { emptyList() }
        if (list.isEmpty()) return "USB scan: no devices enumerated (check OTG cable / adapter power)"
        return "USB scan: " + list.joinToString("; ") { d ->
            val cls = d.deviceClass
            val tag = when {
                isSupported(d) -> "SUPPORTED[${chipsetName(d)}]"
                cls == 8 -> "MASS-STORAGE(needs mode-switch?)"
                else -> "unrecognized cls=%02x".format(cls)
            }
            "%04x:%04x %s".format(d.vendorId, d.productId, tag)
        }
    }

    fun requestPermission(ctx: Context, d: UsbDevice) {
        val intent = Intent(ACTION_PERMISSION).setPackage(ctx.packageName)
        val pi = PendingIntent.getBroadcast(ctx, 0, intent, PendingIntent.FLAG_MUTABLE)
        runCatching { manager(ctx).requestPermission(d, pi) }
    }

    fun label(d: UsbDevice): String = d.productName ?: d.deviceName ?: "USB adapter"

    fun chipsetName(d: UsbDevice): String = when {
        d.vendorId == 0x0cf3 && (d.productId == 0x9271 || d.productId == 0x1006) -> "Atheros AR9271 · ath9k_htc"
        d.vendorId == 0x0bda && d.productId == 0x8187 -> "Realtek RTL8187"
        d.vendorId == 0x0bda && d.productId == 0x0811 -> "Realtek RTL8821AU · 88xxau"
        d.vendorId == 0x0bda && d.productId == 0x8813 -> "Realtek RTL8814AU · AWUS1900"
        d.vendorId == 0x0bda && (d.productId == 0x8812 || d.productId == 0x881a) -> "Realtek RTL8812AU"
        d.vendorId == 0x148f && d.productId == 0x5370 -> "Ralink RT5370"
        d.vendorId == 0x148f && d.productId == 0x3070 -> "Ralink RT3070"
        d.vendorId == 0x148f && d.productId == 0x5372 -> "Ralink RT5372"
        d.vendorId == 0x148f && d.productId == 0x5390 -> "Ralink RT5390"
        d.vendorId == 0x0e8d && d.productId == 0x7612 -> "MediaTek MT7612U · mt76x2u"
        d.vendorId == 0x0e8d && d.productId == 0x7610 -> "MediaTek MT7610U · mt76x0u"

        d.vendorId == 0x10c4 && d.productId == 0xea60 -> "USB serial · CP210x"

        d.vendorId == 0x303a && d.productId == 0x1001 -> "USB serial · ESP32 native"
        d.vendorId == 0x093c && d.productId == 0x205a -> "FREE-WILi 2 console · ESP32-C5 Wi-Fi"
        else -> "Unknown chipset"
    }

    fun describe(d: UsbDevice): Adapter =
        Adapter(label(d), d.vendorId, d.productId, chipsetName(d), chipset(d) == Chipset.AR9271, isSupported(d))
}
