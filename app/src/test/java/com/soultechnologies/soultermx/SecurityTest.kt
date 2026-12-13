package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.tools.Security
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Items 103 and 104, pinned on the JVM. */
class SecurityTest {

    @Test
    fun `hash shapes are named, and ambiguity is kept`() {
        assertEquals(listOf("MD5", "NTLM", "LM"), Security.identifyHash("900150983cd24fb0d6963f7d28e17f72"))
        assertEquals(listOf("SHA-1", "MySQL 4.1+ (SHA1)"), Security.identifyHash("a9993e364706816aba3e25717850c26c9cd0d89d"))
        assertTrue(Security.identifyHash("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad").contains("SHA-256"))
        assertEquals(listOf("bcrypt"), Security.identifyHash("\$2y\$10\$abcdefghijklmnopqrstuv"))
        assertEquals(listOf("sha512crypt (Linux)"), Security.identifyHash("\$6\$rounds=5000\$abc\$def"))
    }

    @Test
    fun `text that is not a hash gets no answer rather than a guess`() {
        assertTrue(Security.identifyHash("hello world").isEmpty())
        assertTrue(Security.identifyHash("").isEmpty())
    }

    @Test
    fun `the report carries the target, the time and every section`() {
        val r = Security.report("192.168.1.1", listOf("الشبكات" to listOf("Cafe -50"), "البورتات" to emptyList()), 0L)
        assertTrue(r.contains("192.168.1.1"))
        assertTrue(r.contains("Cafe -50"))
        assertTrue(r.contains("## البورتات"))
        assertTrue(r.contains("مفيش"))
    }
}
