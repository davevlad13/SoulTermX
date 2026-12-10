/*
 * SoulTerm - wardriving module.
 * Ported from Wardrive Go (github.com/RocketGod-git/wardrive-go), Copyright RocketGod, GPLv3.
 * This file and the rest of the wardrive/ package are licensed GPLv3; see LICENSE-WARDRIVE-GPL3.txt.
 */
package com.soultechnologies.soultermx.radio.wardrive

/** What kind of radio a sighting came from. */
enum class SignalType(val wigle: String, val label: String) {
    BLE("BLE", "Bluetooth"),
    WIFI("WIFI", "WiFi"),
    CELL("CELL", "Cell"),
}

/** One observation from any radio, shaped the way the ported drivers emit it. */
data class RawObservation(
    val key: String,
    val type: SignalType,
    val name: String?,
    val rssi: Int,
    val companyId: Int? = null,
    val serviceUuids: List<String> = emptyList(),
    val appleType: Int? = null,
    val fmdn: Boolean = false,
    val maker: String? = null,
    val channel: Int? = null,
    val frequency: Int? = null,
    val capabilities: String? = null,
    val connectable: Boolean = false,
    val viaMonitor: Boolean = false,
    val wifiClient: Boolean = false,
    /** The BSSID a client frame was addressed to or from: the network this device is on. */
    val bssid: String? = null,
    val wifiStandard: Int = 0,
    val channelWidthMhz: Int = 0,
    val centerFreqMhz: Int = 0,
    val rttResponder: Boolean = false,
    val flockProbe: Boolean = false,
)

/**
 * Known surveillance hardware. Flock cameras broadcast wildcard probes from a small set of OUIs,
 * which is the only signature a passive receiver can see.
 */
object NotableDevices {
    private val FLOCK_PROBE_OUIS: Set<String> = setOf(
        "b4:1e:52",
        "70:c9:4e", "3c:91:80", "d8:f3:bc", "80:30:49", "b8:35:32", "14:5a:fc", "74:4c:a1", "08:3a:88",
        "9c:2f:9d", "c0:35:32", "94:08:53", "e4:aa:ea", "f4:6a:dd", "f8:a2:d6", "24:b2:b9", "00:f4:8d",
        "d0:39:57", "e8:d0:fc", "e0:4f:43", "b8:1e:a4", "70:08:94", "58:8e:81", "ec:1b:bd", "3c:71:bf",
        "58:00:e3", "90:35:ea", "5c:93:a2", "64:6e:69", "48:27:ea", "a4:cf:12", "82:6b:f2",
    )

    fun isFlockProbeOui(mac: String): Boolean =
        mac.length >= 8 && mac.substring(0, 8).lowercase() in FLOCK_PROBE_OUIS

    fun isFlockWildcardProbe(txMac: String, probeSsid: String?): Boolean =
        probeSsid != null && probeSsid.isEmpty() && isFlockProbeOui(txMac)

    /** Cheap name-based check for the tools people actually carry around. */
    fun matchName(name: String?): String? {
        val l = name?.lowercase() ?: return null
        return when {
            (l.startsWith("flock") && (l.length == 5 || !l[5].isLetter())) ||
                (l.startsWith("penguin") && (l.length == 7 || !l[7].isLetter())) ||
                l.contains("pigvision") || l.contains("fs ext battery") -> "Flock"
            l.contains("pandwarf") || l.contains("rogue pro") -> "PandwaRF"
            l.contains("usbkill") || l.contains("usb killer") -> "USBKill"
            l.contains("pwnagotchi") -> "Pwnagotchi"
            else -> null
        }
    }
}

/** One captured PMKID / handshake row, stored as a hashcat 22000 line. */
data class PmkidEntity(
    val pmkid: String,
    val bssid: String,
    val sta: String,
    val ssid: String?,
    val channel: Int,
    val rssi: Int,
    val time: Long,
    val hashline: String? = null,
)
