package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.radio.Duplicates
import com.soultechnologies.soultermx.radio.Obs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Items 82 and 83: one name on two radios, and whether they come from different makers. */
class DuplicatesTest {

    private fun ap(mac: String, ssid: String?) = Obs(mac, ssid, -50, 6, "WIFI", true)

    @Test
    fun `one name on two radios is reported with both macs`() {
        val s = Duplicates.sameName(listOf(ap("AA:BB:CC:00:00:01", "Cafe"), ap("AA:BB:CC:00:00:02", "Cafe")))
        assertEquals(1, s.size)
        assertEquals("Cafe", s[0].ssid)
        assertEquals(2, s[0].macs.size)
        assertEquals(1, s[0].ouiCount)
    }

    @Test
    fun `two different makers behind one name counts as two ouis`() {
        val s = Duplicates.sameName(listOf(ap("AA:BB:CC:00:00:01", "Cafe"), ap("11:22:33:00:00:02", "Cafe")))
        assertEquals(2, s[0].ouiCount)
    }

    @Test
    fun `unique names and hidden networks are not suspects`() {
        val s = Duplicates.sameName(listOf(ap("AA:BB:CC:00:00:01", "One"), ap("AA:BB:CC:00:00:02", "Two"), ap("AA:BB:CC:00:00:03", null)))
        assertTrue(s.isEmpty())
    }

    @Test
    fun `clients are ignored`() {
        val client = Obs("AA:BB:CC:00:00:09", "Cafe", -60, 6, "WIFI", false)
        assertTrue(Duplicates.sameName(listOf(ap("AA:BB:CC:00:00:01", "Cafe"), client)).isEmpty())
    }
}
