package com.soultechnologies.soultermx.tools

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections

/**
 * Item 100, stage one: the proxy itself.
 *
 * A plain HTTP proxy on loopback. It answers absolute-URI requests by forwarding them to the origin
 * and copies the response back, and it accepts CONNECT by opening a tunnel. Stage one does not look
 * inside TLS: a tunnelled connection is recorded as a host and a byte count, never as content. That
 * is stated on the card, because a request list that silently omits HTTPS bodies would be a lie.
 *
 * Nothing here touches Android, so the whole thing runs under a JVM test against a real local
 * server.
 */
object ProxyCore {

    data class Hit(val method: String, val host: String, val path: String, val status: Int, val bytes: Long, val ms: Long, val tunnel: Boolean)

    private const val MAX_HITS = 500

    @Volatile var running = false
        private set
    @Volatile var port = 0
        private set
    private var server: ServerSocket? = null
    private val hits = Collections.synchronizedList(ArrayList<Hit>())
    private val bodies = Collections.synchronizedList(ArrayList<Triple<String, String, String>>())

    /** Off by default: the TLS half stays a switch until it is proven on the handset. */
    @Volatile var tlsInspect = false
    /** The CA the leaves are signed with, set by the card once it exists. */
    @Volatile var ca: Ca.Material? = null
    /** Test seam: lets a JVM test point the upstream at its own TLS server. */
    @Volatile var upstreamContext: javax.net.ssl.SSLContext? = null
    @Volatile var upstreamPortOverride: Int = 443

    /** method, path, first bytes of the body for connections that really decrypted. */
    fun bodies(): List<Triple<String, String, String>> = synchronized(bodies) { bodies.toList() }

    fun hits(): List<Hit> = synchronized(hits) { hits.toList() }

    fun clearHits() = hits.clear()

    fun clearBodies() = bodies.clear()

    /** Start on [wanted] port (0 picks a free one). Returns the port, or null when it could not bind. */
    @Synchronized
    fun start(wanted: Int = 0, loopbackOnly: Boolean = true): Int? {
        if (running) return port
        return runCatching {
            val addr = if (loopbackOnly) InetAddress.getByName("127.0.0.1") else null
            val s = ServerSocket()
            s.reuseAddress = true
            s.bind(InetSocketAddress(addr, wanted))
            server = s
            port = s.localPort
            running = true
            Thread {
                while (running) {
                    val client = runCatching { s.accept() }.getOrNull() ?: break
                    Thread { runCatching { serve(client) } }.also { it.isDaemon = true }.start()
                }
            }.also { it.isDaemon = true; it.start() }
            port
        }.getOrNull()
    }

    @Synchronized
    fun stop() {
        running = false
        runCatching { server?.close() }
        server = null
    }

    private fun record(h: Hit) {
        synchronized(hits) {
            if (hits.size >= MAX_HITS) hits.removeAt(0)
            hits.add(h)
        }
    }

    private fun serve(client: Socket) {
        client.use { c ->
            val input = BufferedInputStream(c.getInputStream())
            val out = BufferedOutputStream(c.getOutputStream())
            val head = readHead(input) ?: return
            val lines = head.split("\r\n")
            val first = lines.firstOrNull()?.split(" ") ?: return
            if (first.size < 2) return
            val method = first[0].uppercase()
            val target = first[1]
            val started = System.currentTimeMillis()

            if (method == "CONNECT") {
                val hostPort = target
                val host = hostPort.substringBefore(':')
                val p = hostPort.substringAfter(':', "443").toIntOrNull() ?: 443
                val material = ca
                if (tlsInspect && material != null) {
                    out.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray()); out.flush()
                    val r = runCatching {
                        TlsMitm.handle(c, host, material, upstreamContext, 4096, if (upstreamPortOverride != 443) upstreamPortOverride else p)
                    }.getOrNull()
                    if (r != null) {
                        synchronized(bodies) { if (bodies.size > 200) bodies.removeAt(0); bodies.add(Triple(r.method + " " + host + r.path, host, r.body)) }
                        record(Hit(r.method, host, r.path, r.status, r.bytes, System.currentTimeMillis() - started, false))
                        return
                    }
                    // Handshake did not complete. The 200 has already gone out, so the only honest
                    // thing left is to close: the client sees a failed handshake, which is exactly
                    // what "this app does not trust the CA" looks like.
                    return
                }
                val upstream = runCatching { Socket().also { it.connect(InetSocketAddress(host, p), 8000) } }.getOrNull()
                if (upstream == null) { out.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray()); out.flush(); return }
                out.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray()); out.flush()
                var up = 0L
                val t = Thread {
                    runCatching {
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            upstream.getOutputStream().write(buf, 0, n)
                            upstream.getOutputStream().flush()
                        }
                    }
                }
                t.isDaemon = true; t.start()
                runCatching {
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = upstream.getInputStream().read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n); out.flush()
                        up += n
                    }
                }
                runCatching { upstream.close() }
                record(Hit(method, host, "", 0, up, System.currentTimeMillis() - started, true))
                return
            }

            val url = parseAbsolute(target) ?: run {
                out.write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n".toByteArray()); out.flush(); return
            }
            val upstream = runCatching { Socket().also { it.connect(InetSocketAddress(url.host, url.port), 8000) } }.getOrNull()
            if (upstream == null) {
                out.write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n\r\n".toByteArray()); out.flush()
                record(Hit(method, url.host, url.path, 502, 0, System.currentTimeMillis() - started, false))
                return
            }
            upstream.use { u ->
                val req = StringBuilder()
                req.append(method).append(' ').append(url.path).append(" HTTP/1.1\r\n")
                for (line in lines.drop(1)) {
                    if (line.isBlank()) continue
                    val k = line.substringBefore(':').lowercase()
                    if (k == "proxy-connection" || k == "proxy-authorization") continue
                    req.append(line).append("\r\n")
                }
                if (lines.drop(1).none { it.lowercase().startsWith("host:") }) req.append("Host: ").append(url.host).append("\r\n")
                req.append("Connection: close\r\n\r\n")
                u.getOutputStream().write(req.toString().toByteArray())
                u.getOutputStream().flush()
                val (status, size) = copyResponse(u.getInputStream(), out)
                record(Hit(method, url.host, url.path, status, size, System.currentTimeMillis() - started, false))
            }
        }
    }

    data class Url(val host: String, val port: Int, val path: String)

    /** "http://host:port/path?q" to its parts; null when it is not an absolute http URL. */
    fun parseAbsolute(target: String): Url? {
        if (!target.startsWith("http://", ignoreCase = true)) return null
        val rest = target.substring(7)
        val hostPort = rest.substringBefore('/')
        val path = "/" + rest.substringAfter('/', "")
        if (hostPort.isBlank()) return null
        val host = hostPort.substringBefore(':')
        val port = hostPort.substringAfter(':', "80").toIntOrNull() ?: 80
        return Url(host, port, path)
    }

    private fun readHead(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            sb.append(b.toChar())
            if (sb.endsWith("\r\n\r\n")) return sb.toString()
            if (sb.length > 64 * 1024) return null
        }
    }

    private fun copyResponse(input: InputStream, out: OutputStream): Pair<Int, Long> {
        var status = 0
        var total = 0L
        val buf = ByteArray(16 * 1024)
        var first = true
        val head = StringBuilder()
        // Read the status line first so the list can show it, then stream the rest untouched.
        while (true) {
            val b = input.read()
            if (b < 0) break
            head.append(b.toChar())
            out.write(b)
            if (head.endsWith("\r\n")) {
                if (first) {
                    status = head.trim().split(" ").getOrNull(1)?.toIntOrNull() ?: 0
                    first = false
                    head.setLength(0)
                } else if (head.toString() == "\r\n") {
                    break
                } else head.setLength(0)
            }
        }
        out.flush()
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
            out.flush()
            total += n
        }
        return status to total
    }
}
