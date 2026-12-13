package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsVpnTest {

    private fun query(name: String): ByteArray {
        val out = ArrayList<Byte>()
        repeat(12) { out.add(0) }
        for (label in name.split(".")) {
            out.add(label.length.toByte())
            label.forEach { out.add(it.code.toByte()) }
        }
        out.add(0); out.add(1); out.add(0); out.add(1)
        return out.toByteArray()
    }

    @Test
    fun theNameIsReadOutOfAQuery() {
        val q = query("example.com")
        assertEquals("example.com", DnsVpnService.queryName(q, q.size))
    }

    @Test
    fun aTruncatedOrEmptyQueryHasNoName() {
        assertNull(DnsVpnService.queryName(ByteArray(4), 4))
        assertNull(DnsVpnService.queryName(ByteArray(20), 20))
    }

    @Test
    fun theAnswerPacketSwapsTheEndpoints() {
        val payload = byteArrayOf(1, 2, 3, 4)
        val p = DnsVpnService().wrapUdp(payload, byteArrayOf(1, 1, 1, 1), byteArrayOf(10, 8, 0, 2), 53, 40000)
        assertEquals(32, p.size)
        assertEquals(0x45, p[0].toInt())
        assertEquals(17, p[9].toInt())
        assertEquals(1, p[12].toInt())
        assertEquals(10, p[16].toInt())
        assertEquals(53, ((p[20].toInt() and 0xff) shl 8) or (p[21].toInt() and 0xff))
        assertEquals(40000, ((p[22].toInt() and 0xff) shl 8) or (p[23].toInt() and 0xff))
        // Header checksum must verify: summing all 20 header bytes gives 0xFFFF.
        var sum = 0
        for (i in 0 until 20 step 2) sum += ((p[i].toInt() and 0xff) shl 8) or (p[i + 1].toInt() and 0xff)
        while (sum shr 16 != 0) sum = (sum and 0xffff) + (sum shr 16)
        assertEquals(0xffff, sum)
        assertTrue(p.copyOfRange(28, 32).contentEquals(payload))
    }
}
