package com.soultechnologies.soultermx.radio.wardrive

import android.content.Context
import com.soultechnologies.soultermx.Diag
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps what the card caught: PMKIDs and handshakes, with the network they belong to.
 *
 * It saves the capture result, not the raw frames. The card hands us the EAPOL exchange and the
 * PMKID, and that is what is written: a .22000 line hashcat can read for a PMKID, and a text
 * summary with the time, the network, the channel and the signal. Nothing here invents a pcap the
 * phone never kept.
 */
object CaptureVault {

    fun dir(): File = File("/sdcard/SoulTermX/captures").apply { mkdirs() }

    /** Writes one session file pair and returns the text file, or null when there was nothing to keep. */
    fun save(hits: List<PmkidCapture.Hit>): File? {
        if (hits.isEmpty()) return null
        return runCatching {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val d = dir()
            val txt = File(d, "capture-$stamp.txt")
            val sb = StringBuilder()
            sb.append("# SoulTerm X capture\n")
            sb.append("# time: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())).append('\n')
            sb.append("# hits: ").append(hits.size).append("\n\n")
            for (h in hits) {
                sb.append(if (h.kind == 2) "handshake" else "pmkid")
                    .append("  ssid=").append(h.ssid ?: "<hidden>")
                    .append("  ap=").append(h.bssid)
                    .append("  sta=").append(h.sta)
                    .append("  ch=").append(h.channel)
                    .append("  rssi=").append(h.rssi)
                    .append('\n')
            }
            txt.writeText(sb.toString())
            val pmkids = hits.filter { it.kind == 1 }
            if (pmkids.isNotEmpty()) {
                val hc = File(d, "capture-$stamp.22000")
                hc.writeText(pmkids.joinToString("\n") { h ->
                    val ssidHex = (h.ssid ?: "").toByteArray().joinToString("") { "%02x".format(it) }
                    "WPA*01*" + h.pmkid + "*" + h.bssid.replace(":", "") + "*" + h.sta.replace(":", "") + "*" + ssidHex + "***"
                } + "\n")
            }
            Diag.log("Capture", "اتحفظ ${hits.size} في ${txt.path}")
            txt
        }.getOrNull()
    }

    fun files(): List<File> = runCatching {
        dir().listFiles()?.sortedByDescending { it.lastModified() }?.take(30) ?: emptyList()
    }.getOrDefault(emptyList())
}
