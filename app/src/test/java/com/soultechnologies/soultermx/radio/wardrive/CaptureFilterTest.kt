package com.soultechnologies.soultermx.radio.wardrive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureFilterTest {

    @Test
    fun aMacParsesOnlyWhenItIsSixBytes() {
        val m = PcapSink.parseMac("aa:bb:cc:dd:ee:ff")
        assertTrue(m != null && m.size == 6 && m[0] == 0xAA.toByte())
        assertTrue(PcapSink.parseMac("AA-BB-CC-DD-EE-FF") != null)
        assertNull(PcapSink.parseMac("aa:bb:cc"))
        assertNull(PcapSink.parseMac("gg:bb:cc:dd:ee:ff"))
        assertNull(PcapSink.parseMac(null))
    }

    @Test
    fun aFrameMatchesOnAnyOfItsThreeAddresses() {
        val frame = ByteArray(24)
        val mac = byteArrayOf(1, 2, 3, 4, 5, 6)
        System.arraycopy(mac, 0, frame, 16, 6)
        assertTrue(PcapSink.frameTouches(frame, 0, frame.size, mac))
        assertFalse(PcapSink.frameTouches(frame, 0, frame.size, byteArrayOf(9, 9, 9, 9, 9, 9)))
        assertFalse(PcapSink.frameTouches(frame, 0, 8, mac))
    }
}
