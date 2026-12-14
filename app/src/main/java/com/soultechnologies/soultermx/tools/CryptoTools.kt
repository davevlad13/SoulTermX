package com.soultechnologies.soultermx.tools

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin cryptographic & encoding toolbox for the Security Lab.
 * Covers Base64/Hex/URL transforms, JWT payload/expiry inspection, digests, HMAC-SHA256,
 * and X.509 PEM certificate parsing with zero external dependencies.
 */
object CryptoTools {

    data class JwtInfo(
        val headerJson: String,
        val payloadJson: String,
        val signature: String,
        val expired: Boolean?,
        val expText: String,
    )

    fun base64Encode(input: String): String =
        Base64.getEncoder().encodeToString(input.toByteArray(Charsets.UTF_8))

    fun base64Decode(input: String): String? = runCatching {
        val clean = input.trim().replace('-', '+').replace('_', '/')
        val padded = when (clean.length % 4) {
            2 -> "$clean=="
            3 -> "$clean="
            else -> clean
        }
        String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
    }.getOrNull()

    fun hexEncode(input: String): String =
        input.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }

    fun hexDecode(input: String): String? = runCatching {
        val clean = input.replace(Regex("\\s+|0x|:"), "")
        if (clean.length % 2 != 0) return null
        val bytes = ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        String(bytes, Charsets.UTF_8)
    }.getOrNull()

    fun urlEncode(input: String): String = URLEncoder.encode(input, "UTF-8")

    fun urlDecode(input: String): String? = runCatching {
        URLDecoder.decode(input, "UTF-8")
    }.getOrNull()

    fun digest(algorithm: String, input: String): String {
        val md = MessageDigest.getInstance(algorithm)
        return md.digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun hmacSha256(key: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun decodeJwt(token: String): JwtInfo? = runCatching {
        val parts = token.trim().split('.')
        if (parts.size < 2) return null
        val hRaw = base64Decode(parts[0]) ?: return null
        val pRaw = base64Decode(parts[1]) ?: return null
        val hPretty = runCatching { JSONObject(hRaw).toString(2) }.getOrDefault(hRaw)
        val pObj = runCatching { JSONObject(pRaw) }.getOrNull()
        val pPretty = pObj?.toString(2) ?: pRaw
        val expSec = pObj?.optLong("exp", -1L) ?: -1L
        val (expired, expText) = if (expSec > 0) {
            val expMs = expSec * 1000L
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(expMs))
            (System.currentTimeMillis() > expMs) to fmt
        } else {
            null to "غير محدد"
        }
        JwtInfo(
            headerJson = hPretty,
            payloadJson = pPretty,
            signature = parts.getOrElse(2) { "" },
            expired = expired,
            expText = expText,
        )
    }.getOrNull()

    fun inspectPemCert(pem: String): String {
        val clean = pem.trim()
        if (clean.isEmpty()) return "ألصق شهادة PEM أو Base64 الأول."
        return runCatching {
            val normalized = if (clean.contains("BEGIN CERTIFICATE")) clean
            else "-----BEGIN CERTIFICATE-----\n$clean\n-----END CERTIFICATE-----"
            val cf = CertificateFactory.getInstance("X.509")
            val cert = cf.generateCertificate(ByteArrayInputStream(normalized.toByteArray(Charsets.UTF_8))) as X509Certificate
            val fp = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                .joinToString(":") { "%02X".format(it) }
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            buildString {
                appendLine("الموضوع: ${cert.subjectX500Principal.name}")
                appendLine("المُصدر: ${cert.issuerX500Principal.name}")
                appendLine("الرقم التسلسلي: ${cert.serialNumber.toString(16)}")
                appendLine("صالحة من: ${fmt.format(cert.notBefore)} إلى ${fmt.format(cert.notAfter)}")
                appendLine("الخوارزمية: ${cert.sigAlgName}")
                append("SHA-256: $fp")
            }
        }.getOrElse { "شهادة غير صالحة: ${it.message ?: it.javaClass.simpleName}" }
    }
}
