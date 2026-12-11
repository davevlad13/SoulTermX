package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.radio.wardrive.PcapSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Item 93: the file it writes is a real pcap, checked byte by byte on the JVM. */
class PcapSinkTest {

    @Test
    fun `the header and one frame land in the file`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "pcaptest-" + System.nanoTime())
        val path = PcapSink.start(dir)
        assertNotNull(path)
        val frame = ByteArray(32) { 0x11 }
        PcapSink.feed(frame, 0, frame.size, 6, -50)
        val stopPath = PcapSink.stop()
        assertEquals(path, stopPath)
        val bytes = File(path!!).readBytes()
        // 24-byte global header, then a 16-byte record header and the frame itself.
        assertEquals(24 + 16 + 32, bytes.size)
        // Little-endian pcap magic: the bytes on disk are d4 c3 b2 a1.
        assertEquals(0xd4.toByte(), bytes[0])
        assertEquals(0xa1.toByte(), bytes[3])
        assertEquals(105, (bytes[20].toInt() and 0xff) or ((bytes[21].toInt() and 0xff) shl 8))
        assertEquals(32, (bytes[32].toInt() and 0xff) or ((bytes[33].toInt() and 0xff) shl 8))
        assertTrue(File(path).delete())
    }
}
