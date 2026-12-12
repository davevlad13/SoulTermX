package com.soultechnologies.soultermx.tools

import java.security.MessageDigest

/**
 * Item 102: a wordlist against a hash, on the CPU, for the formats a phone can do quickly.
 *
 * This is the same shape as the PMKID crack: he pastes what he holds and the words to try, it stops
 * at the first match, and nothing leaves the phone. NTLM is here because it is a single MD4 of the
 * UTF-16 password and phones do it fast; bcrypt and scrypt are deliberately absent because a phone
 * CPU would take days and pretending otherwise would waste his time.
 */
object HashCrack {

    enum class Algo(val label: String, val hexLength: Int) {
        MD5("MD5", 32),
        SHA1("SHA-1", 40),
        SHA256("SHA-256", 64),
        SHA512("SHA-512", 128),
        NTLM("NTLM", 32),
    }

    /** Which algorithm a hex string is, by its length. MD5 and NTLM share a length, so MD5 wins. */
    fun guess(hex: String): Algo? {
        val h = hex.trim()
        if (h.isEmpty() || h.any { it !in "0123456789abcdefABCDEF" }) return null
        return Algo.values().firstOrNull { it.hexLength == h.length && it != Algo.NTLM }
    }

    fun hash(algo: Algo, word: String): String = when (algo) {
        Algo.NTLM -> md4(word.toByteArray(Charsets.UTF_16LE))
        Algo.MD5 -> digest("MD5", word.toByteArray())
        Algo.SHA1 -> digest("SHA-1", word.toByteArray())
        Algo.SHA256 -> digest("SHA-256", word.toByteArray())
        Algo.SHA512 -> digest("SHA-512", word.toByteArray())
    }

    private fun digest(name: String, bytes: ByteArray): String =
        MessageDigest.getInstance(name).digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * Tries each word and returns the first match, or null. [onProgress] is called every 500 words
     * so the screen can show movement, and [keepGoing] lets the stop button end it.
     */
    fun tryWordlist(
        words: List<String>,
        target: String,
        algo: Algo,
        onProgress: (Int) -> Unit = {},
        keepGoing: () -> Boolean = { true },
    ): String? {
        val want = target.trim().lowercase()
        var tried = 0
        for (w in words) {
            if (!keepGoing()) return null
            tried++
            if (hash(algo, w).equals(want, ignoreCase = true)) {
                onProgress(tried)
                return w
            }
            if (tried % 500 == 0) onProgress(tried)
        }
        onProgress(tried)
        return null
    }

    /** MD4, needed for NTLM and not provided by the platform. */
    fun md4(input: ByteArray): String {
        val len = input.size
        val bitLen = len.toLong() * 8
        val padLen = ((56 - (len + 1) % 64) + 64) % 64
        val msg = ByteArray(len + 1 + padLen + 8)
        System.arraycopy(input, 0, msg, 0, len)
        msg[len] = 0x80.toByte()
        for (i in 0 until 8) msg[msg.size - 8 + i] = ((bitLen ushr (8 * i)) and 0xff).toByte()

        var a = 0x67452301
        var b = 0xefcdab89.toInt()
        var c = 0x98badcfe.toInt()
        var d = 0x10325476

        fun f(x: Int, y: Int, z: Int) = (x and y) or (x.inv() and z)
        fun g(x: Int, y: Int, z: Int) = (x and y) or (x and z) or (y and z)
        fun h(x: Int, y: Int, z: Int) = x xor y xor z
        fun rol(v: Int, n: Int) = (v shl n) or (v ushr (32 - n))

        var off = 0
        while (off < msg.size) {
            val x = IntArray(16) { i ->
                (msg[off + i * 4].toInt() and 0xff) or ((msg[off + i * 4 + 1].toInt() and 0xff) shl 8) or
                    ((msg[off + i * 4 + 2].toInt() and 0xff) shl 16) or ((msg[off + i * 4 + 3].toInt() and 0xff) shl 24)
            }
            val aa = a; val bb = b; val cc = c; val dd = d
            val s1 = intArrayOf(3, 7, 11, 19)
            for (i in 0 until 16) {
                val k = i
                val s = s1[i % 4]
                val v = rol(a + f(b, c, d) + x[k], s)
                a = d; d = c; c = b; b = v
            }
            val s2 = intArrayOf(3, 5, 9, 13)
            val order2 = intArrayOf(0, 4, 8, 12, 1, 5, 9, 13, 2, 6, 10, 14, 3, 7, 11, 15)
            for (i in 0 until 16) {
                val v = rol(a + g(b, c, d) + x[order2[i]] + 0x5a827999, s2[i % 4])
                a = d; d = c; c = b; b = v
            }
            val s3 = intArrayOf(3, 9, 11, 15)
            val order3 = intArrayOf(0, 8, 4, 12, 2, 10, 6, 14, 1, 9, 5, 13, 3, 11, 7, 15)
            for (i in 0 until 16) {
                val v = rol(a + h(b, c, d) + x[order3[i]] + 0x6ed9eba1, s3[i % 4])
                a = d; d = c; c = b; b = v
            }
            a += aa; b += bb; c += cc; d += dd
            off += 64
        }
        val out = ByteArray(16)
        val words = intArrayOf(a, b, c, d)
        for (i in 0 until 4) for (j in 0 until 4) out[i * 4 + j] = ((words[i] ushr (8 * j)) and 0xff).toByte()
        return out.joinToString("") { "%02x".format(it) }
    }
}
