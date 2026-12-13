package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcapHuntTest {

    /** One raw-802.11 data frame carrying an IPv4/TCP packet with [payload]. */
    private fun frame(payload: String): ByteArray {
        val body = payload.toByteArray()
        val tcpLen = 20 + body.size
        val ipLen = 20 + tcpLen
        val f = ByteArray(24 + 8 + ipLen)
        f[0] = 0x08.toByte()                              // data frame
        var at = 24
        f[at] = 0xAA.toByte(); f[at + 1] = 0xAA.toByte()  // SNAP
        at += 8
        f[at] = 0x45                                      // IPv4, IHL 5
        f[at + 2] = ((ipLen shr 8) and 0xff).toByte(); f[at + 3] = (ipLen and 0xff).toByte()
        f[at + 9] = 6                                     // TCP
        val l4 = at + 20
        f[l4 + 12] = 0x50                                 // data offset 5
        System.arraycopy(body, 0, f, l4 + 20, body.size)
        return f
    }

    @Test
    fun thePayloadOfATcpFrameIsFound() {
        val f = frame("GET / HTTP/1.1\r\nHost: x\r\n\r\n")
        val p = PcapHunt.payloadOf(f)
        assertTrue(String(p!!).contains("GET / HTTP/1.1"))
    }

    @Test
    fun aShortOrNonDataFrameHasNoPayload() {
        assertNull(PcapHunt.payloadOf(ByteArray(10)))
        val control = ByteArray(40).also { it[0] = 0x04 }   // control frame
        assertNull(PcapHunt.payloadOf(control))
    }

    @Test
    fun credentialsInTheClearAreFound() {
        val auth = "Authorization: Basic dXNlcjpwYXNz\r\n"
        val form = "POST /login HTTP/1.1\r\n\r\nusername=ahmed&password=hunter2\r\n"
        val found = PcapHunt.hunt(listOf(auth.toByteArray(), form.toByteArray()))
        assertTrue(found.any { it.kind == "Basic auth" && it.value == "dXNlcjpwYXNz" })
        assertTrue(found.any { it.kind == "password field" && it.value == "hunter2" })
        assertTrue(found.any { it.kind == "username field" && it.value == "ahmed" })
    }

    @Test
    fun theSameCredentialIsReportedOnce() {
        val p = "password=abc123".toByteArray()
        val found = PcapHunt.hunt(listOf(p, p, p))
        assertEquals(1, found.count { it.kind == "password field" })
    }
}
