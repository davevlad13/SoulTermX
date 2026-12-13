package com.soultechnologies.soultermx.tools

import java.io.File

/**
 * Item 94: look for credentials in a capture he already holds.
 *
 * This reads the pcap our own sink writes (link type 105, raw 802.11), walks to the IP layer, and
 * reads the TCP or UDP payloads looking for the things that are still sent in the clear: HTTP basic
 * authentication, form fields named password or user, and API keys in query strings. It never sends
 * anything and never decrypts TLS, so an HTTPS capture finds nothing and the card says why.
 */
object PcapHunt {

    data class Finding(val kind: String, val value: String, val where: String)

    /** Extracts the payloads of a pcap written with link type 105 (raw 802.11). */
    fun payloads(file: File, limit: Int = 4000): List<ByteArray> {
        if (!file.isFile) return emptyList()
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return emptyList()
        val out = ArrayList<ByteArray>()
        var at = 24                                     // global header
        while (at + 16 <= bytes.size) {
            val caplen = le32(bytes, at + 8)
            if (caplen <= 0 || at + 16 + caplen > bytes.size) break
            val frame = bytes.copyOfRange(at + 16, at + 16 + caplen)
            payloadOf(frame)?.let { out.add(it) }
            if (out.size >= limit) break
            at += 16 + caplen
        }
        return out
    }

    /** Walks 802.11 -> LLC/SNAP -> IPv4 -> TCP/UDP and returns the payload, or null. */
    fun payloadOf(frame: ByteArray): ByteArray? {
        var at = 0
        if (frame.size < 24) return null
        val fc = frame[0].toInt() and 0xff
        val type = (fc shr 2) and 0x3
        if (type != 2) return null                       // data frames only
        val subtype = (fc shr 4) and 0xf
        at = 24
        if (subtype and 0x8 != 0) at += 2                 // QoS
        if (frame.size <= at + 8) return null
        if (frame[at].toInt() and 0xff != 0xaa || frame[at + 1].toInt() and 0xff != 0xaa) return null
        at += 8                                           // SNAP header
        if (frame.size <= at + 20) return null
        if ((frame[at].toInt() and 0xf0) != 0x40) return null   // IPv4 only
        val ihl = (frame[at].toInt() and 0x0f) * 4
        val proto = frame[at + 9].toInt() and 0xff
        val totalLen = ((frame[at + 2].toInt() and 0xff) shl 8) or (frame[at + 3].toInt() and 0xff)
        val l4 = at + ihl
        if (frame.size <= l4) return null
        val headerLen = when (proto) {
            6 -> ((frame[l4 + 12].toInt() and 0xff) shr 4) * 4   // TCP data offset
            17 -> 8
            else -> return null
        }
        val start = l4 + headerLen
        val end = minOf(frame.size, at + totalLen)
        if (start >= end) return null
        return frame.copyOfRange(start, end)
    }

    private fun le32(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8) or
            ((b[at + 2].toInt() and 0xff) shl 16) or ((b[at + 3].toInt() and 0xff) shl 24)

    private val patterns = listOf(
        Regex("(?i)authorization:\\s*basic\\s+([A-Za-z0-9+/=]{8,})") to "Basic auth",
        Regex("(?i)(?:password|passwd|pwd)=([^&\\s]{3,60})") to "password field",
        Regex("(?i)(?:user|username|email)=([^&\\s]{2,60})") to "username field",
        Regex("(?i)apikey=([A-Za-z0-9_\\-]{8,})") to "api key",
        Regex("(?i)set-cookie:\\s*([^\\r\\n]{6,80})") to "cookie",
    )

    fun hunt(payloads: List<ByteArray>, max: Int = 40): List<Finding> {
        val out = ArrayList<Finding>()
        val seen = HashSet<String>()
        for (p in payloads) {
            val text = runCatching { String(p, Charsets.ISO_8859_1) }.getOrNull() ?: continue
            if (text.isBlank()) continue
            for ((re, kind) in patterns) {
                for (m in re.findAll(text)) {
                    val value = m.groupValues.getOrNull(1) ?: continue
                    val key = kind + ":" + value
                    if (!seen.add(key)) continue
                    out.add(Finding(kind, value.take(80), m.value.take(120)))
                    if (out.size >= max) return out
                }
            }
        }
        return out
    }

    fun newestCapture(): File? =
        File("/sdcard/SoulTermX/captures").listFiles()
            ?.filter { it.name.endsWith(".pcap") }
            ?.maxByOrNull { it.lastModified() }
}
