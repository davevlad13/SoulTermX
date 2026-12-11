package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.tools.Daily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Items 51 and 53, pinned on the JVM: no device, no permission, no network. */
class DailyTest {

    @Test
    fun `hashes match the published values`() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", Daily.hashText("abc", "md5"))
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", Daily.hashText("abc", "sha1"))
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Daily.hashText("abc", "sha256")
        )
    }

    @Test
    fun `a password is long enough and never ambiguous`() {
        val p = Daily.password(24)
        assertEquals(24, p.length)
        assertTrue(p.none { it in "0O1lI" })
        assertTrue(Daily.password(4).length == 8)
    }

    @Test
    fun `encrypt then decrypt returns the same text, and a wrong password returns null`() {
        val blob = Daily.encrypt("مفتاح البيت 1234", "correct horse")
        assertEquals("مفتاح البيت 1234", Daily.decrypt(blob, "correct horse"))
        assertNull(Daily.decrypt(blob, "wrong horse"))
        assertNull(Daily.decrypt("not base64 at all", "x"))
    }

    @Test
    fun `the calculator follows the order of operations`() {
        assertEquals(14.0, Daily.calc("2+3*4")!!, 1e-9)
        assertEquals(20.0, Daily.calc("(2+3)*4")!!, 1e-9)
        assertEquals(1024.0, Daily.calc("2^10")!!, 1e-9)
        assertEquals(-9.0, Daily.calc("-(4+5)")!!, 1e-9)
        assertEquals(0.5, Daily.calc("1/2")!!, 1e-9)
        assertNull(Daily.calc("1/0"))
        assertNull(Daily.calc("2+"))
        assertNull(Daily.calc("abc"))
    }

    @Test
    fun `bytes read the way a person reads them`() {
        assertEquals("512 B", Daily.humanBytes(512))
        assertEquals("1.0 KB", Daily.humanBytes(1024))
        assertEquals("1.5 MB", Daily.humanBytes(1024L * 1024 + 524288))
    }
}

/** Item 38: the referral line, without touching the network. */
class WhoisReferTest {

    @Test
    fun `iana referral is picked up`() {
        val text = "domain:       EXAMPLE.COM\nrefer:        whois.verisign-grs.com\n\n"
        assertEquals("whois.verisign-grs.com", com.soultechnologies.soultermx.tools.Daily.parseRefer(text))
    }

    @Test
    fun `no referral means no second hop`() {
        assertNull(com.soultechnologies.soultermx.tools.Daily.parseRefer("person: someone\n"))
    }
}
