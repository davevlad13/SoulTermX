package com.soultechnologies.soultermx.tools

import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The everyday tools that need nothing but the JVM: hashing, a password, an encrypted note, a
 * calculator and unit conversions.
 *
 * Kept out of the Android layer on purpose so every one of them is pinned by a JVM test. Screens
 * call these; nothing here talks to the network or to a device.
 */
object Daily {

    // ---- 51: hashing, passwords, encryption ----

    private val ALGS = mapOf(
        "md5" to "MD5",
        "sha1" to "SHA-1",
        "sha256" to "SHA-256",
        "sha512" to "SHA-512",
    )

    fun hashText(text: String, alg: String = "sha256"): String =
        hex(MessageDigest.getInstance(ALGS[alg.lowercase()] ?: "SHA-256").digest(text.toByteArray()))

    fun hashFile(f: File, alg: String = "sha256"): String {
        val md = MessageDigest.getInstance(ALGS[alg.lowercase()] ?: "SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return hex(md.digest())
    }

    private fun hex(b: ByteArray): String {
        val sb = StringBuilder(b.size * 2)
        for (x in b) sb.append(String.format("%02x", x))
        return sb.toString()
    }

    private const val ALPHABET = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789!@#%^&*-_=+"

    /** A password from SecureRandom, long enough to matter and without the characters that get lost. */
    fun password(len: Int = 20): String {
        val n = len.coerceIn(8, 128)
        val rnd = SecureRandom()
        val sb = StringBuilder(n)
        repeat(n) { sb.append(ALPHABET[rnd.nextInt(ALPHABET.length)]) }
        return sb.toString()
    }

    private const val ITER = 120_000

    /** AES-GCM with a PBKDF2 key. Output is base64 of salt | iv | ciphertext, so it is one line to keep. */
    fun encrypt(plain: String, pass: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val key = keyOf(pass, salt)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val ct = c.doFinal(plain.toByteArray())
        val all = ByteArray(salt.size + iv.size + ct.size)
        System.arraycopy(salt, 0, all, 0, salt.size)
        System.arraycopy(iv, 0, all, salt.size, iv.size)
        System.arraycopy(ct, 0, all, salt.size + iv.size, ct.size)
        return Base64.getEncoder().encodeToString(all)
    }

    /** Null means the blob is not ours or the password is wrong. GCM fails loudly, we return quietly. */
    fun decrypt(blob: String, pass: String): String? = runCatching {
        val all = Base64.getDecoder().decode(blob.trim())
        if (all.size <= 28) return null
        val salt = all.copyOfRange(0, 16)
        val iv = all.copyOfRange(16, 28)
        val ct = all.copyOfRange(28, all.size)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyOf(pass, salt), "AES"), GCMParameterSpec(128, iv))
        String(c.doFinal(ct))
    }.getOrNull()

    private fun keyOf(pass: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pass.toCharArray(), salt, ITER, 256)).encoded

    // ---- 53: units and a calculator ----

    fun humanBytes(n: Long): String {
        if (n < 1024) return "$n B"
        val units = listOf("KB", "MB", "GB", "TB")
        var v = n.toDouble() / 1024
        var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        return String.format("%.1f %s", v, units[i])
    }

    fun celsiusToFahrenheit(c: Double): Double = c * 9 / 5 + 32

    fun fahrenheitToCelsius(f: Double): Double = (f - 32) * 5 / 9

    fun mbpsToMbps(v: Double): Double = v

    /** A small arithmetic evaluator: + - * / % ^, parentheses, decimals. Null means he mistyped it. */
    fun calc(expr: String): Double? = runCatching {
        val p = Calc(expr.replace(" ", "").replace("×", "*").replace("÷", "/").replace("^", "^"))
        val v = p.expr()
        if (p.pos != p.s.length) null else if (v.isNaN() || v.isInfinite()) null else v
    }.getOrNull()

    private class Calc(val s: String) {
        var pos = 0
        fun peek(): Char? = if (pos < s.length) s[pos] else null
        fun expr(): Double {
            var v = term()
            while (true) {
                when (peek()) {
                    '+' -> { pos++; v += term() }
                    '-' -> { pos++; v -= term() }
                    else -> return v
                }
            }
        }
        fun term(): Double {
            var v = power()
            while (true) {
                when (peek()) {
                    '*' -> { pos++; v *= power() }
                    '/' -> { pos++; v /= power() }
                    '%' -> { pos++; v %= power() }
                    else -> return v
                }
            }
        }
        fun power(): Double {
            val base = unary()
            return if (peek() == '^') { pos++; Math.pow(base, power()) } else base
        }
        fun unary(): Double {
            if (peek() == '-') { pos++; return -unary() }
            if (peek() == '+') { pos++; return unary() }
            return atom()
        }
        fun atom(): Double {
            if (peek() == '(') {
                pos++
                val v = expr()
                if (peek() == ')') pos++
                return v
            }
            val start = pos
            while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
            require(pos > start) { "number expected" }
            return s.substring(start, pos).toDouble()
        }
    }
}
