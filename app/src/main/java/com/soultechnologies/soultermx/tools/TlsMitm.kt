package com.soultechnologies.soultermx.tools

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Item 100, the TLS half: terminate the client's TLS with a leaf signed by our CA, and open a
 * separate verified connection to the real host.
 *
 * Off unless the switch is on. Two limits are real and stated on the card: a client that does not
 * trust a user-installed CA fails the handshake and stays encrypted, and a client that pins its
 * certificate fails it too. When either happens the tunnel is left alone and recorded as encrypted.
 */
object TlsMitm {

    /** The last reason the bridge gave up, so a screen or a test can say why instead of guessing. */
    @Volatile var lastError: String? = null

    /** A server context that presents [leaf] and its CA as the chain. */
    fun serverContext(ca: Ca.Material, leaf: Ca.Material): SSLContext? = runCatching {
        val pass = PASS.toCharArray()
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, pass)
            setKeyEntry("leaf", leaf.keyPair.private, pass, arrayOf(leaf.cert, ca.cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, pass)
        SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, null, null) }
    }.onFailure { lastError = "server context: " + it.message }.getOrNull()

    private const val PASS = "soultermx"

    /** Upstream context that verifies the real server normally. Tests may pass their own. */
    fun verifyingContext(): SSLContext? = runCatching {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(null as KeyStore?)
        SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }
    }.getOrNull()

    fun trustingAllContext(): SSLContext = runCatching {
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(tm), null) }
    }.getOrThrow()

    data class Result(val host: String, val method: String, val path: String, val status: Int, val bytes: Long, val body: String)

    /**
     * One request over the intercepted TLS stream. Returns null when the handshake did not complete,
     * which is the honest answer for a pinning or untrusting client.
     */
    fun handle(
        client: Socket,
        host: String,
        ca: Ca.Material,
        upstream: SSLContext? = verifyingContext(),
        maxBody: Int = 4096,
        upstreamPort: Int = 443,
    ): Result? {
        lastError = null
        val leaf = Ca.makeLeaf(ca, host)
        val ctx = serverContext(ca, leaf) ?: run { lastError = "server context: " + (lastError ?: "?"); return null }
        val tlsIn = runCatching {
            val s = ctx.socketFactory.createSocket(client, host, upstreamPort, false) as SSLSocket
            s.useClientMode = false
            s.soTimeout = 15000
            s.startHandshake()
            s
        }.onFailure { lastError = "handshake: " + it.message }.getOrNull() ?: return null

        val request = readHead(BufferedInputStream(tlsIn.inputStream)) ?: return null
        val lines = request.split("\r\n")
        val first = lines.firstOrNull()?.split(" ") ?: return null
        if (first.size < 2) return null
        val method = first[0]
        val path = first[1]

        val up = runCatching {
            (upstream ?: return null).socketFactory.createSocket() as SSLSocket
        }.getOrNull() ?: return null
        runCatching { up.connect(InetSocketAddress(host, upstreamPort), 15000); up.startHandshake() }
            .onFailure { lastError = "upstream: " + it.message; return null }

        up.use {
            val out = BufferedOutputStream(up.outputStream)
            val sb = StringBuilder()
            sb.append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
            for (l in lines.drop(1)) if (l.isNotBlank()) sb.append(l).append("\r\n")
            if (lines.drop(1).none { it.lowercase().startsWith("host:") }) sb.append("Host: ").append(host).append("\r\n")
            sb.append("Connection: close\r\n\r\n")
            out.write(sb.toString().toByteArray()); out.flush()

            val answer = readAll(up.inputStream, maxBody)
            val status = answer.first
            val bytes = answer.second
            val bodyText = answer.third
            val clientOut = BufferedOutputStream(tlsIn.outputStream)
            clientOut.write(answer.fourth)
            clientOut.flush()
            runCatching { tlsIn.close() }
            return Result(host, method, path, status, bytes, bodyText)
        }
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

    /** status, body bytes, body text (first [maxBody]), and the raw response to hand back. */
    private fun readAll(input: InputStream, maxBody: Int): Quadruple {
        val head = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) break
            head.append(b.toChar())
            if (head.endsWith("\r\n\r\n")) break
        }
        val status = head.lineSequence().firstOrNull()?.split(" ")?.getOrNull(1)?.toIntOrNull() ?: 0
        val raw = java.io.ByteArrayOutputStream()
        raw.write(head.toString().toByteArray())
        val captured = java.io.ByteArrayOutputStream()
        var total = 0L
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            raw.write(buf, 0, n)
            if (captured.size() < maxBody) captured.write(buf, 0, minOf(n, maxBody - captured.size()))
            total += n
        }
        val text = runCatching { String(captured.toByteArray(), Charsets.UTF_8) }.getOrDefault("")
        return Quadruple(status, total, text, raw.toByteArray())
    }

    data class Quadruple(val first: Int, val second: Long, val third: String, val fourth: ByteArray)
}
