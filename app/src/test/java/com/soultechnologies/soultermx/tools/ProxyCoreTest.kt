package com.soultechnologies.soultermx.tools

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.URL

class ProxyCoreTest {

    private lateinit var origin: ServerSocket
    private var originPort = 0

    /** A two-line origin server: answer anything with the same 200 and body, then close. */
    @Before
    fun setUp() {
        // The proxy is a singleton: without this, one test's hits are the next test's surprise.
        ProxyCore.stop(); ProxyCore.clearHits(); ProxyCore.clearBodies()
        ProxyCore.tlsInspect = false; ProxyCore.ca = null
        origin = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        originPort = origin.localPort
        Thread {
            while (!origin.isClosed) {
                val c = runCatching { origin.accept() }.getOrNull() ?: break
                Thread {
                    runCatching {
                        val input = BufferedReader(InputStreamReader(c.getInputStream()))
                        while (true) { val l = input.readLine() ?: break; if (l.isEmpty()) break }
                        val body = "hi from origin"
                        c.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n" + body).toByteArray())
                        c.getOutputStream().flush()
                        c.close()
                    }
                }.also { it.isDaemon = true }.start()
            }
        }.also { it.isDaemon = true }.start()
    }

    @After
    fun tearDown() {
        runCatching { origin.close() }
        ProxyCore.stop()
    }

    @Test
    fun anAbsoluteUriRequestIsForwardedAndRecorded() {
        val port = ProxyCore.start(0)
        assertNotNull(port)
        val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", port!!))
        val url = URL("http://127.0.0.1:$originPort/hello")
        val text = url.openConnection(proxy).getInputStream().bufferedReader().readText()
        assertEquals("hi from origin", text)
        // The proxy records after it has streamed the response, so give it a moment to land.
        var hits = ProxyCore.hits()
        var waited = 0
        while (hits.isEmpty() && waited < 2000) { Thread.sleep(50); waited += 50; hits = ProxyCore.hits() }
        assertEquals(1, hits.size)
        assertEquals("GET", hits[0].method)
        assertEquals("/hello", hits[0].path)
        assertEquals(200, hits[0].status)
        assertTrue(hits[0].bytes > 0)
        assertTrue(!hits[0].tunnel)
    }

    @Test
    fun connectIsTunnelledAndRecordedAsATunnel() {
        val port = ProxyCore.start(0)!!
        Socket("127.0.0.1", port).use { s ->
            s.getOutputStream().write("CONNECT 127.0.0.1:$originPort HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray())
            s.getOutputStream().flush()
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val status = reader.readLine()
            assertTrue(status.contains("200"))
            // Drain the blank line, then speak plain HTTP through the tunnel.
            while (reader.readLine().isNotEmpty()) { }
            s.getOutputStream().write("GET /hello HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n".toByteArray())
            s.getOutputStream().flush()
            val body = reader.readText()
            assertTrue(body.contains("hi from origin"))
        }
        var all = ProxyCore.hits()
        var waited = 0
        while (all.none { it.tunnel } && waited < 2000) { Thread.sleep(50); waited += 50; all = ProxyCore.hits() }
        val tunnels = all.filter { it.tunnel }
        assertEquals(1, tunnels.size)
        assertEquals("CONNECT", tunnels[0].method)
    }

    @Test
    fun onlyAbsoluteHttpUrlsParse() {
        val u = ProxyCore.parseAbsolute("http://example.com:8080/a/b?c=1")
        assertEquals("example.com", u!!.host)
        assertEquals(8080, u.port)
        assertEquals("/a/b?c=1", u.path)
        assertNull(ProxyCore.parseAbsolute("https://example.com/"))
        assertNull(ProxyCore.parseAbsolute("/relative"))
    }
}
