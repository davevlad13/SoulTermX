package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HashCrackTest {

    @Test
    fun md4MatchesTheKnownVectors() {
        assertEquals("31d6cfe0d16ae931b73c59d7e0c089c0", HashCrack.md4(ByteArray(0)))
        assertEquals("a448017aaf21d8525fc10ae87aa6729d", HashCrack.md4("abc".toByteArray()))
    }

    @Test
    fun ntlmOfPasswordIsTheKnownValue() {
        assertEquals("8846f7eaee8fb117ad06bdd830b7586c", HashCrack.hash(HashCrack.Algo.NTLM, "password"))
    }

    @Test
    fun thePlatformHashesAreRight() {
        assertEquals("5f4dcc3b5aa765d61d8327deb882cf99", HashCrack.hash(HashCrack.Algo.MD5, "password"))
        assertEquals("5baa61e4c9b93f3f0682250b6cf8331b7ee68fd8", HashCrack.hash(HashCrack.Algo.SHA1, "password"))
    }

    @Test
    fun theAlgorithmIsGuessedByLength() {
        assertEquals(HashCrack.Algo.MD5, HashCrack.guess("5f4dcc3b5aa765d61d8327deb882cf99"))
        assertEquals(HashCrack.Algo.SHA1, HashCrack.guess("5baa61e4c9b93f3f0682250b6cf8331b7ee68fd8"))
        assertEquals(HashCrack.Algo.SHA256, HashCrack.guess("5e884898da28047151d0e56f8dc6292773603d0d6aabbdd62a11ef721d1542d8"))
        assertNull(HashCrack.guess("nothex"))
        assertNull(HashCrack.guess("abc"))
    }

    @Test
    fun theWordlistStopsAtTheMatchAndHonoursStop() {
        val words = listOf("a", "b", "password", "d")
        assertEquals("password", HashCrack.tryWordlist(words, HashCrack.hash(HashCrack.Algo.MD5, "password"), HashCrack.Algo.MD5))
        assertNull(HashCrack.tryWordlist(words, HashCrack.hash(HashCrack.Algo.MD5, "zzz"), HashCrack.Algo.MD5))
        var calls = 0
        val stopped = HashCrack.tryWordlist(words, HashCrack.hash(HashCrack.Algo.MD5, "password"), HashCrack.Algo.MD5, { calls++ }, { false })
        assertNull(stopped)
        assertTrue(calls == 0)
    }
}
