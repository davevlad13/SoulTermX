package com.soultechnologies.soultermx.tools

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import androidx.core.app.NotificationCompat
import com.soultechnologies.soultermx.Env
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.Collections

/**
 * Item 100, the VPN half, and it is deliberately narrow: this tunnel carries DNS and nothing else.
 *
 * Every name the phone looks up is forwarded to a real resolver and recorded (or answered with NXDOMAIN
 * when blocked by the user), and the rest of the traffic never enters the tunnel, so nothing about his
 * connection breaks.
 */
class DnsVpnService : VpnService() {

    data class DnsEvent(
        val domain: String,
        val ts: Long = System.currentTimeMillis(),
        val blocked: Boolean = false,
        val suspicious: Boolean = false,
    )

    companion object {
        const val CHANNEL = "soultermx_vpn"
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        private const val PREFS = "soultermx.dns"
        private const val KEY_BLOCKED = "blocked_domains"

        @Volatile var running = false
            private set
        @Volatile var names = 0L
            private set
        private val log = Collections.synchronizedList(ArrayList<String>())
        private val events = Collections.synchronizedList(ArrayList<DnsEvent>())
        private val _eventsFlow = MutableStateFlow<List<DnsEvent>>(emptyList())
        val eventsFlow: StateFlow<List<DnsEvent>> = _eventsFlow.asStateFlow()

        private val blockedDomains = Collections.synchronizedSet(HashSet<String>())
        private val _blockedFlow = MutableStateFlow<Set<String>>(emptySet())
        val blockedFlow: StateFlow<Set<String>> = _blockedFlow.asStateFlow()
        @Volatile private var prefsLoaded = false

        private fun ensureBlockedLoaded() {
            if (prefsLoaded) return
            prefsLoaded = true
            runCatching {
                val p = Env.app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val saved = p.getStringSet(KEY_BLOCKED, emptySet()) ?: emptySet()
                synchronized(blockedDomains) {
                    blockedDomains.clear()
                    blockedDomains.addAll(saved.map { it.lowercase() })
                    _blockedFlow.value = blockedDomains.toSet()
                }
            }
        }

        private fun saveBlocked() {
            runCatching {
                val p = Env.app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val snap = synchronized(blockedDomains) { blockedDomains.toSet() }
                p.edit().putStringSet(KEY_BLOCKED, snap).apply()
            }
        }

        fun blockDomain(domain: String) {
            ensureBlockedLoaded()
            val clean = domain.trim().lowercase().trimEnd('.')
            if (clean.isBlank()) return
            synchronized(blockedDomains) {
                blockedDomains.add(clean)
                _blockedFlow.value = blockedDomains.toSet()
            }
            saveBlocked()
        }

        fun unblockDomain(domain: String) {
            ensureBlockedLoaded()
            val clean = domain.trim().lowercase().trimEnd('.')
            synchronized(blockedDomains) {
                blockedDomains.remove(clean)
                _blockedFlow.value = blockedDomains.toSet()
            }
            saveBlocked()
        }

        fun isBlocked(domain: String): Boolean {
            ensureBlockedLoaded()
            val clean = domain.trim().lowercase().trimEnd('.')
            return synchronized(blockedDomains) {
                blockedDomains.any { b -> clean == b || clean.endsWith(".$b") }
            }
        }

        fun blockedList(): List<String> {
            ensureBlockedLoaded()
            return synchronized(blockedDomains) { blockedDomains.sorted() }
        }

        private val suspiciousTlds = setOf("tk", "ml", "ga", "cf", "gq", "top", "xyz", "zip", "mov", "onion")
        private val trackerHints = listOf("telemetry", "tracker", "metrics", "analytics", "doubleclick", "adservice", "beacon", "spy", "c2", "exfil")

        fun isSuspicious(domain: String): Boolean {
            val d = domain.trim().lowercase().trimEnd('.')
            if (d.isEmpty()) return false
            if (d.length > 48) return true
            val labels = d.split('.')
            val tld = labels.lastOrNull() ?: ""
            if (tld in suspiciousTlds) return true
            if (labels.any { it.length >= 24 && it.count { c -> c.isDigit() } >= 6 }) return true
            if (trackerHints.any { d.contains(it) }) return true
            return false
        }

        fun recent(limit: Int = 50): List<String> = synchronized(log) { log.takeLast(limit) }
        fun recentEvents(limit: Int = 120): List<DnsEvent> = synchronized(events) { events.takeLast(limit).reversed() }

        fun clear() {
            synchronized(log) { log.clear() }
            synchronized(events) { events.clear() }
            _eventsFlow.value = emptyList()
        }

        private fun recordEvent(domain: String, blocked: Boolean) {
            val ev = DnsEvent(domain = domain, blocked = blocked, suspicious = isSuspicious(domain))
            synchronized(log) {
                if (log.size > 500) log.removeAt(0)
                log.add(domain)
            }
            synchronized(events) {
                if (events.size > 300) events.removeAt(0)
                events.add(ev)
                _eventsFlow.value = events.reversed()
            }
        }

        fun start(ctx: Context) {
            ensureBlockedLoaded()
            val i = Intent(ctx, DnsVpnService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, DnsVpnService::class.java).setAction(ACTION_STOP))
        }

        /** The name in a DNS query payload, or null when it is not one. */
        fun queryName(payload: ByteArray, len: Int): String? {
            if (len < 13) return null
            val sb = StringBuilder()
            var at = 12
            while (at < len) {
                val n = payload[at].toInt() and 0xff
                if (n == 0) break
                if (n > 63 || at + 1 + n > len) return null
                if (sb.isNotEmpty()) sb.append('.')
                sb.append(String(payload, at + 1, n, Charsets.US_ASCII))
                at += 1 + n
            }
            return if (sb.isEmpty()) null else sb.toString()
        }

        /** Builds a minimal NXDOMAIN (RCODE=3) DNS response for a blocked domain query. */
        fun nxdomainResponse(query: ByteArray): ByteArray? {
            if (query.size < 12) return null
            val resp = query.copyOf()
            // Set QR=1 (response), preserve RD/OPCODE, set RA=1 and RCODE=3 (NXDOMAIN)
            resp[2] = ((resp[2].toInt() and 0x79) or 0x80).toByte()
            resp[3] = 0x83.toByte()
            // ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
            for (i in 6 until 12) resp[i] = 0
            return resp
        }
    }

    private var thread: Thread? = null
    private var tun: android.os.ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        ensureBlockedLoaded()
        startForeground(4242, notification())
        if (running) return START_STICKY
        val builder = Builder()
            .setSession("SoulTermX DNS")
            .addAddress("10.8.0.2", 32)
            .addDnsServer("10.8.0.1")
            .addRoute("10.8.0.1", 32)
        val pfd = runCatching { builder.establish() }.getOrNull()
        if (pfd == null) { stopSelf(); return START_NOT_STICKY }
        tun = pfd
        running = true
        thread = Thread { pump(pfd) }.also { it.isDaemon = true; it.start() }
        return START_STICKY
    }

    private fun notification() = runCatching {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "DNS", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, Class.forName("com.soultechnologies.soultermx.MainActivity")), PendingIntent.FLAG_IMMUTABLE)
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("بيسجل أسماء المواقع")
            .setContentText("$names اسم — VPN للـDNS بس")
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }.getOrNull() ?: throw IllegalStateException("no notification")

    private fun pump(pfd: android.os.ParcelFileDescriptor) {
        val input = java.io.FileInputStream(pfd.fileDescriptor)
        val output = java.io.FileOutputStream(pfd.fileDescriptor)
        val buf = ByteArray(32767)
        while (running) {
            val n = runCatching { input.read(buf) }.getOrDefault(-1)
            if (n <= 0) break
            val reply = runCatching { handlePacket(buf, n) }.getOrNull() ?: continue
            runCatching { output.write(reply) }
        }
    }

    /** Parses one IPv4/UDP DNS packet, blocks or forwards the query, and returns the reply packet. */
    fun handlePacket(packet: ByteArray, len: Int): ByteArray? {
        if (len < 28) return null
        if ((packet[0].toInt() and 0xf0) != 0x40) return null      // IPv4 only
        if ((packet[9].toInt() and 0xff) != 17) return null          // UDP only
        val ihl = (packet[0].toInt() and 0x0f) * 4
        if (len < ihl + 8) return null
        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        val srcPort = ((packet[ihl].toInt() and 0xff) shl 8) or (packet[ihl + 1].toInt() and 0xff)
        val dstPort = ((packet[ihl + 2].toInt() and 0xff) shl 8) or (packet[ihl + 3].toInt() and 0xff)
        if (dstPort != 53) return null
        val payload = packet.copyOfRange(ihl + 8, len)
        val qName = queryName(payload, payload.size)
        val blocked = qName != null && isBlocked(qName)
        if (qName != null) {
            names++
            recordEvent(qName, blocked)
        }
        if (blocked) {
            val nx = nxdomainResponse(payload) ?: return null
            return wrapUdp(nx, dstIp, srcIp, dstPort, srcPort)
        }
        val answer = runCatching {
            DatagramSocket().use { s ->
                protect(s)
                s.soTimeout = 4000
                s.send(DatagramPacket(payload, payload.size, InetAddress.getByName("1.1.1.1"), 53))
                val out = ByteArray(4096)
                val p = DatagramPacket(out, out.size)
                s.receive(p)
                out.copyOfRange(0, p.length)
            }
        }.getOrNull() ?: return null
        return wrapUdp(answer, dstIp, srcIp, dstPort, srcPort)
    }

    /** Builds an IPv4/UDP packet around [payload], swapping the endpoints back. */
    fun wrapUdp(payload: ByteArray, srcIp: ByteArray, dstIp: ByteArray, srcPort: Int, dstPort: Int): ByteArray {
        val total = 20 + 8 + payload.size
        val p = ByteArray(total)
        p[0] = 0x45
        p[2] = ((total shr 8) and 0xff).toByte(); p[3] = (total and 0xff).toByte()
        p[8] = 64                                   // TTL
        p[9] = 17                                   // UDP
        System.arraycopy(srcIp, 0, p, 12, 4)
        System.arraycopy(dstIp, 0, p, 16, 4)
        p[20] = ((srcPort shr 8) and 0xff).toByte(); p[21] = (srcPort and 0xff).toByte()
        p[22] = ((dstPort shr 8) and 0xff).toByte(); p[23] = (dstPort and 0xff).toByte()
        val udpLen = 8 + payload.size
        p[24] = ((udpLen shr 8) and 0xff).toByte(); p[25] = (udpLen and 0xff).toByte()
        System.arraycopy(payload, 0, p, 28, payload.size)
        // IPv4 header checksum: UDP's own checksum stays zero, which IPv4 permits.
        var sum = 0
        for (i in 0 until 20 step 2) sum += ((p[i].toInt() and 0xff) shl 8) or (p[i + 1].toInt() and 0xff)
        while (sum shr 16 != 0) sum = (sum and 0xffff) + (sum shr 16)
        val check = sum.inv() and 0xffff
        p[10] = ((check shr 8) and 0xff).toByte(); p[11] = (check and 0xff).toByte()
        return p
    }

    override fun onRevoke() { stopSelf() }

    override fun onDestroy() {
        running = false
        runCatching { tun?.close() }
        tun = null
        super.onDestroy()
    }
}
