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

    // ---- 35, 36, 38: the network, without raw sockets ----

    /** A TCP connect to one port. Milliseconds, or null when nothing answered. ICMP needs root. */
    fun tcpPing(host: String, port: Int = 443, timeoutMs: Int = 2500): Long? {
        val t0 = System.currentTimeMillis()
        return runCatching {
            java.net.Socket().use { s ->
                s.connect(java.net.InetSocketAddress(host, port), timeoutMs)
                System.currentTimeMillis() - t0
            }
        }.getOrNull()
    }

    /** What the phone's resolver says, which is the honest answer a phone can give. */
    fun dnsLookup(host: String): List<String> =
        runCatching { java.net.InetAddress.getAllByName(host).map { it.hostAddress ?: "?" }.distinct() }
            .getOrDefault(emptyList())

    /** A connect scan on a bounded pool. Open ports, in the order he gave them. */
    fun portScan(host: String, ports: List<Int>, timeoutMs: Int = 500, workers: Int = 24): List<Int> {
        val open = java.util.Collections.synchronizedList(ArrayList<Int>())
        val pool = java.util.concurrent.Executors.newFixedThreadPool(workers.coerceIn(1, 64))
        try {
            val futures = ports.map { p ->
                pool.submit {
                    if (tcpPing(host, p, timeoutMs) != null) open.add(p)
                }
            }
            futures.forEach { runCatching { it.get((timeoutMs + 500).toLong(), java.util.concurrent.TimeUnit.MILLISECONDS) } }
        } finally {
            pool.shutdownNow()
        }
        return open.sorted()
    }

    /** The IANA whois, following one referral. Bounded in bytes and time: this is a phone. */
    fun whois(query: String, timeoutMs: Int = 6000): String {
        val first = whoisAt("whois.iana.org", query, timeoutMs)
        val refer = parseRefer(first) ?: return first
        val second = whoisAt(refer, query, timeoutMs)
        return if (second.isBlank()) first else second
    }

    /** The server IANA tells us to ask next, if it does. Pure, so it is testable without a network. */
    fun parseRefer(text: String): String? =
        text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("refer:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.takeIf { it.isNotBlank() }

    private fun whoisAt(server: String, query: String, timeoutMs: Int): String = runCatching {
        java.net.Socket().use { s ->
            s.connect(java.net.InetSocketAddress(server, 43), timeoutMs)
            s.soTimeout = timeoutMs
            s.getOutputStream().write((query.trim() + "\r\n").toByteArray())
            s.getOutputStream().flush()
            val sb = StringBuilder()
            val buf = ByteArray(4096)
            s.getInputStream().use { input ->
                while (sb.length < 8192) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    sb.append(String(buf, 0, n))
                }
            }
            sb.toString()
        }
    }.getOrElse { "" }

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

    /**
     * The freshest location the phone already has, or null when it has none or the permission is
     * missing. Never invents a coordinate: a fence built on a guessed position is worse than none.
     */
    fun lastLocation(ctx: android.content.Context): Pair<Double, Double>? = runCatching {
        if (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null
        val lm = ctx.getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager ?: return null
        val gps = runCatching { lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER) }.getOrNull()
        val net = runCatching { lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER) }.getOrNull()
        val best = listOfNotNull(gps, net).maxByOrNull { it.time } ?: return null
        best.latitude to best.longitude
    }.getOrNull()
}
