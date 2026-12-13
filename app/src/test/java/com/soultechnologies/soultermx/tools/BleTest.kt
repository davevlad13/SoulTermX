package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BleTest {

    private fun payload(vararg parts: ByteArray): ByteArray = parts.fold(ByteArray(0)) { a, b -> a + b }

    private fun adv(type: Int, body: ByteArray): ByteArray =
        byteArrayOf((body.size + 1).toByte(), type.toByte()) + body

    @Test
    fun aCompleteLocalNameIsRead() {
        val d = payload(adv(0x09, "SoulTerm".toByteArray()))
        assertEquals("SoulTerm", Ble.name(d))
    }

    @Test
    fun sixteenBitServicesComeOutAsHex() {
        val d = payload(adv(0x03, byteArrayOf(0x0F, 0x18, 0x0A, 0x18)))   // 0x180F, 0x180A
        val s = Ble.services(d)
        assertEquals(listOf("180F", "180A"), s)
    }

    @Test
    fun anIBeaconBlockDecodesItsNumbers() {
        val uuid = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10)
        val body = byteArrayOf(0x4C, 0x00, 0x02, 0x15) + uuid + byteArrayOf(0x00, 0x01, 0x00, 0x02, 0xC5.toByte())
        val d = payload(adv(0x16, body))
        val ib = Ble.ibeacon(d)
        assertNotNull(ib)
        assertEquals("01020304-0506-0708-090a-0b0c0d0e0f10", ib!!.uuid)
        assertEquals(1, ib.major)
        assertEquals(2, ib.minor)
        assertEquals(-59, ib.refPower)
    }

    @Test
    fun aNonAppleManufacturerBlockIsNotAnIBeacon() {
        val body = byteArrayOf(0x59, 0x00, 0x02, 0x15) + ByteArray(21)
        assertNull(Ble.ibeacon(payload(adv(0x16, body))))
    }

    @Test
    fun distanceGrowsAsSignalDrops() {
        assertTrue(Ble.metres(-59) < 1.5)
        assertTrue(Ble.metres(-80) > Ble.metres(-70))
        assertTrue(Ble.distanceLine(-60).contains("تقدير"))
    }
}
