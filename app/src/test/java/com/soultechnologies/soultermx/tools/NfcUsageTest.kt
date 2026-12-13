package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NfcUsageTest {

    @Test
    fun ndefTextDropsTheLanguageCode() {
        // 0x02 = UTF-8, one byte of language, "en", then the text.
        val payload = byteArrayOf(0x02, 'e'.code.toByte(), 'n'.code.toByte()) + "hello".toByteArray()
        assertEquals("hello", Nfc.textOfPayload(payload))
    }

    @Test
    fun anEmptyRecordHasNoText() {
        assertNull(Nfc.textOfPayload(ByteArray(0)))
        assertNull(Nfc.textOfPayload(null))
        assertNull(Nfc.textOf(null))
    }

    @Test
    fun tagIdReadsAsBytesWithColons() {
        assertEquals("0A:1B:FF", Nfc.hex(byteArrayOf(0x0A, 0x1B, 0xFF.toByte())))
        assertEquals("", Nfc.hex(null))
    }

    @Test
    fun usageTimeReadsInMinutesAndHours() {
        assertEquals("أقل من دقيقة", Usage.human(30_000))
        assertEquals("5 د", Usage.human(5 * 60_000))
        assertEquals("2س 5د", Usage.human((2 * 60 + 5) * 60_000))
    }
}
