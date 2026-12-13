package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.radio.wardrive.UsbBeast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The port line has four states, and three of them used to look the same from the screen. */
class UsbPortStateTest {
    @Test fun anEmptyPortIsNotACard() {
        assertEquals(UsbBeast.Port.NOTHING, UsbBeast.classify(emptyList(), permitted = false).port)
    }

    @Test fun anUnknownDeviceNamesItsOwnIds() {
        val p = UsbBeast.classify(listOf(0x1234 to 0x5678), permitted = false)
        assertEquals(UsbBeast.Port.UNSUPPORTED, p.port)
        assertTrue(p.vid == 0x1234 && p.pid == 0x5678)
    }

    @Test fun aSupportedCardSaysWhetherItHasPermission() {
        val card = listOf(0x148f to 0x5390)
        assertEquals(UsbBeast.Port.NEEDS_PERMISSION, UsbBeast.classify(card, permitted = false).port)
        assertEquals(UsbBeast.Port.READY, UsbBeast.classify(card, permitted = true).port)
    }

    @Test fun aSupportedCardWinsOverSomethingElseOnThePort() {
        val p = UsbBeast.classify(listOf(0x1234 to 0x5678, 0x148f to 0x5370), permitted = true)
        assertEquals(UsbBeast.Port.READY, p.port)
        assertTrue(p.pid == 0x5370)
    }
}
