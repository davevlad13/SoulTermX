package com.soultechnologies.soultermx.radio.wardrive

import com.soultechnologies.soultermx.Diag
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes what the card receives into a pcap file.
 *
 * The design is deliberately small: a fixed 4 MB ring buffer, flushed to disk as it fills, and a
 * hard cap per session so it can never eat his storage. The cost is one memcpy per frame on the
 * thread that already parses them, and nothing at all while it is off.
 *
 * Link type 105, raw IEEE 802.11, because these are the frames the card hands over; there is no
 * radiotap header to write and inventing one would make the file lie about signal and channel.
 *
 * NOT verified on the handset yet. The screen that starts it says so in one line.
 */
object PcapSink {

    private const val RING = 4 * 1024 * 1024
    private const val FLUSH_AT = 512 * 1024
    private const val SESSION_MAX = 64L * 1024 * 1024
    private const val LINKTYPE_IEEE802_11 = 105

    @Volatile var running = false
        private set
    @Volatile var frames = 0L
        private set
    @Volatile var bytes = 0L
        private set
    @Volatile var path = ""
        private set
    @Volatile var full = false
        private set
    @Volatile var skipped = 0L
        private set

    /**
     * Item 70: capture everything the card hands over, and keep only the frames that carry this
     * address. This is a filter in the app, not a hardware capture, and the screen says so.
     */
    @Volatile var filter: ByteArray? = null
        private set

    private var out: BufferedOutputStream? = null
    private val ring = ByteArray(RING)
    private var ringLen = 0

    /** Start a session. Returns the file path, or null when it could not be created. */
    @Synchronized
    fun start(dir: File = File("/sdcard/SoulTermX/captures")): String? {
        if (running) return path
        return runCatching {
            dir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val f = File(dir, "pcap-$stamp.pcap")
            val stream = BufferedOutputStream(FileOutputStream(f), 64 * 1024)
            stream.write(globalHeader())
            out = stream
            path = f.path
            frames = 0; bytes = 0; ringLen = 0; full = false
            running = true
            Diag.log("Pcap", "بدأ التسجيل في ${f.path}")
            f.path
        }.getOrNull()
    }

    @Synchronized
    fun stop(): String? {
        if (!running) return path
        running = false
        flush()
        runCatching { out?.flush(); out?.close() }
        out = null
        Diag.log("Pcap", "وقف التسجيل: $frames فريم، $bytes بايت، ${path}")
        return path
    }

    fun setFilter(mac: String?): Boolean {
        val bytes = parseMac(mac)
        filter = bytes
        return bytes != null || mac.isNullOrBlank()
    }

    /** "aa:bb:cc:dd:ee:ff" to six bytes, or null when it is not a MAC. */
    fun parseMac(mac: String?): ByteArray? {
        if (mac == null) return null
        val parts = mac.trim().split(":", "-", ".")
        if (parts.size != 6) return null
        val out = ByteArray(6)
        for (i in 0 until 6) {
            val v = parts[i].toIntOrNull(16) ?: return null
            if (v !in 0..255) return null
            out[i] = v.toByte()
        }
        return out
    }

    /** True when one of the three address fields of an 802.11 header equals [mac]. */
    fun frameTouches(buf: ByteArray, off: Int, n: Int, mac: ByteArray): Boolean {
        for (at in intArrayOf(4, 10, 16)) {
            if (at + 6 > n) continue
            var same = true
            for (i in 0 until 6) {
                if (buf[off + at + i] != mac[i]) { same = false; break }
            }
            if (same) return true
        }
        return false
    }

    /** One received frame. Cheap when off: a volatile read and a return. */
    fun feed(buf: ByteArray, off: Int, n: Int, ch: Int, rssi: Int) {
        if (!running || n <= 0) return
        val mac = filter
        if (mac != null && !frameTouches(buf, off, n, mac)) { skipped++; return }
        synchronized(this) {
            if (!running) return
            if (bytes + n + 16 > SESSION_MAX) { full = true; return }
            if (ringLen + n + 16 > RING) flush()
            if (n + 16 > RING) return
            val now = System.currentTimeMillis()
            putInt(ring, ringLen, (now / 1000).toInt()); ringLen += 4
            putInt(ring, ringLen, ((now % 1000) * 1000).toInt()); ringLen += 4
            putInt(ring, ringLen, n); ringLen += 4
            putInt(ring, ringLen, n); ringLen += 4
            System.arraycopy(buf, off, ring, ringLen, n)
            ringLen += n
            frames++
            bytes += n + 16L
            if (ringLen >= FLUSH_AT) flush()
        }
    }

    private fun flush() {
        val o = out ?: return
        if (ringLen == 0) return
        runCatching { o.write(ring, 0, ringLen) }
        ringLen = 0
    }

    private fun globalHeader(): ByteArray {
        val h = ByteArray(24)
        putInt(h, 0, 0xa1b2c3d4.toInt())
        putShort(h, 4, 2); putShort(h, 6, 4)
        putInt(h, 8, 0); putInt(h, 12, 0)
        putInt(h, 16, 65535)
        putInt(h, 20, LINKTYPE_IEEE802_11)
        return h
    }

    private fun putInt(a: ByteArray, at: Int, v: Int) {
        a[at] = (v and 0xff).toByte()
        a[at + 1] = ((v shr 8) and 0xff).toByte()
        a[at + 2] = ((v shr 16) and 0xff).toByte()
        a[at + 3] = ((v shr 24) and 0xff).toByte()
    }

    private fun putShort(a: ByteArray, at: Int, v: Int) {
        a[at] = (v and 0xff).toByte()
        a[at + 1] = ((v shr 8) and 0xff).toByte()
    }
}
