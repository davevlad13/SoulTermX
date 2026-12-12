package com.soultechnologies.soultermx.tools

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import androidx.core.app.NotificationCompat
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.Collections

/**
 * Item 100, the VPN half, and it is deliberately narrow: this tunnel carries DNS and nothing else.
 *
 * Every name the phone looks up is forwarded to a real resolver and recorded, and the rest of the
 * traffic never enters the tunnel, so nothing about his connection breaks. That is a real VPN with
 * a small, stated job, not a capture of everything with a proxy that cannot forward it yet.
 */
class DnsVpnService : VpnService() {

    companion object {
        const val CHANNEL = "soultermx_vpn"
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        @Volatile var running = false
            private set
        @Volatile var names = 0L
            private set
        private val log = Collections.synchronizedList(ArrayList<String>())

        fun recent(limit: Int = 50): List<String> = synchronized(log) { log.takeLast(limit) }
        fun clear() = log.clear()

        fun start(ctx: Context) {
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
    }

    private var thread: Thread? = null
    private var tun: android.os.ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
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

    /** Parses one IPv4/UDP DNS packet, forwards the query, and returns a packet with the answer. */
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
        queryName(payload, payload.size)?.let { name ->
            names++
            synchronized(log) { if (log.size > 500) log.removeAt(0); log.add(name) }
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
