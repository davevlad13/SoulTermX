package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.radio.Dev
import com.soultechnologies.soultermx.radio.Obs
import com.soultechnologies.soultermx.radio.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioDrillDownTest {
    @Test fun identicalAdaptersKeepSeparateResults() {
        val first = Dev.Usb("Same chipset", "Same model", "/dev/bus/usb/001/005")
        val second = first.copy(path = "/dev/bus/usb/001/006")
        val row = Obs("00:11:22:33:44:55", "Example", -60, 1, "WIFI", true)
        Target.put(first, listOf(row))
        Target.put(second, emptyList())
        assertEquals(listOf(row), Target.list(first))
        assertTrue(Target.list(second).isEmpty())
    }

    @Test fun copiedDetailsComeFromTheSelectedObservation() {
        val selected = Obs("00:11:22:33:44:55", "Example", -60, 1, "WIFI", true)
        val block = Target.copyBlock(Dev.Internal, selected)
        assertTrue(block.contains("bssid: 00:11:22:33:44:55"))
        assertTrue(block.contains("name: Example"))
        assertFalse(block.contains("ST_BSSID"))
        assertFalse(block.contains("scoped:"))
    }
}
