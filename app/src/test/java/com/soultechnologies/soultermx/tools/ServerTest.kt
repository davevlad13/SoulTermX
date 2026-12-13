package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ServerTest {

    @Test
    fun fileServerRefusesToLeaveItsRoot() {
        val root = File("/tmp/soultermx-server-root").apply { mkdirs() }
        assertNotNull(LocalServer.resolve(root, "Download/a.txt"))
        assertNotNull(LocalServer.resolve(root, ""))
        assertNull(LocalServer.resolve(root, "../etc/passwd"))
        assertNull(LocalServer.resolve(root, "a/../../b"))
        // A leading slash is not an escape: Java reads it as a child name, and the result stays under root.
        val absoluteLooking = LocalServer.resolve(root, "/data/data/com.soultechnologies.soultermx/databases/mind.db")
        assertNotNull(absoluteLooking)
        assertTrue(absoluteLooking!!.canonicalPath.startsWith(root.canonicalPath))
    }

    @Test
    fun mqttVarintMatchesTheSpec() {
        // 0 and 127 fit in one byte; 128 and 321 need two, the second with the top bit set on the first.
        assertEquals(listOf<Byte>(0), Mqtt.varintForTest(0).toList())
        assertEquals(listOf<Byte>(127), Mqtt.varintForTest(127).toList())
        assertEquals(listOf<Byte>(0x80.toByte(), 0x01), Mqtt.varintForTest(128).toList())
        assertEquals(listOf<Byte>(0xC1.toByte(), 0x02), Mqtt.varintForTest(321).toList())
    }

    @Test
    fun connectPacketCarriesProtocolNameAndClientId() {
        val p = Mqtt.connectForTest("stx")
        assertEquals(0x10, p[0].toInt())
        val text = String(p, Charsets.ISO_8859_1)
        assertTrue(text.contains("MQTT"))
        assertTrue(text.endsWith("stx"))
        // [0] type, [1] remaining length, [2..3] protocol name length, [4..7] "MQTT",
        // [8] protocol level 4, [9] connect flags with clean-session set, [10..11] keep-alive.
        assertEquals(0x04.toByte(), p[8])
        assertEquals(0x02.toByte(), p[9])
    }

    @Test
    fun publishPacketIsQos0WithTheTopicLength() {
        val p = Mqtt.publishForTest("a/b", "hi")
        assertEquals(0x30, p[0].toInt())
        val text = String(p, Charsets.ISO_8859_1)
        assertTrue(text.contains("a/b"))
        assertTrue(text.endsWith("hi"))
        assertFalse(text.contains("MQTT"))
    }
}
