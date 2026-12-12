package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.tools.Crack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 85: the PMKID maths, pinned against a value computed independently with Python. */
class CrackTest {

    private val target = Crack.Target(
        pmkid = "db898864eb1aa1838f8c8410b50e6101",
        ap = "aabbccddeeff",
        sta = "112233445566",
        ssid = "HomeNet",
    )

    @Test
    fun `the pmkid matches the independently computed value`() {
        assertEquals(target.pmkid, Crack.pmkidOf("12345678", "HomeNet", "aabbccddeeff", "112233445566"))
    }

    @Test
    fun `a wordlist finds the password and stops there`() {
        var seen = 0
        val hit = Crack.tryWordlist(listOf("password", "12345678", "never-reached"), target) { seen = it; true }
        assertEquals("12345678", hit)
        assertEquals(2, seen)
    }

    @Test
    fun `a wrong wordlist returns null`() {
        assertNull(Crack.tryWordlist(listOf("a", "b"), target))
    }

    @Test
    fun `the 22000 line is parsed, and anything else is refused`() {
        val line = "WPA*01*" + target.pmkid + "*aabbccddeeff*112233445566*486f6d654e6574***"
        val t = Crack.parse22000(line)
        assertTrue(t != null)
        assertEquals("HomeNet", t!!.ssid)
        assertNull(Crack.parse22000("not a hash"))
    }
}
