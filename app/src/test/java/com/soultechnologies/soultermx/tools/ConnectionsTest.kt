package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionsTest {

    @Test
    fun aProcAddressDecodesToHostAndPort() {
        assertEquals("127.0.0.1:8080", Connections.decodeAddr("0100007F:1F90"))
        assertEquals("192.168.1.5:443", Connections.decodeAddr("0501A8C0:01BB"))
    }

    @Test
    fun aProcLineBecomesAConnection() {
        val line = "  3: 0100007F:1F90 0501A8C0:01BB 01 00000000:00000000 00:00000000 00000000  1014        0 12345 1 0000000000000000 20 4 30 10 -1"
        val c = Connections.parseLine(line, "TCP")
        assertEquals("TCP", c!!.proto)
        assertEquals("127.0.0.1:8080", c.local)
        assertEquals("192.168.1.5:443", c.remote)
        assertEquals("مفتوح", c.state)
        assertEquals(1014, c.uid)
    }

    @Test
    fun theHeaderIsNotAConnection() {
        assertNull(Connections.parseLine("  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode", "TCP"))
        assertNull(Connections.parseLine("", "TCP"))
    }
}
