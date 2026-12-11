package com.soultechnologies.soultermx.tools

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Two things that need no radio and no root: naming a hash, and writing up what was found.
 *
 * The identifier is a guess from shape, and it says so: a 32-character hex string is MD5 or NTLM
 * and nothing here can tell which. The report is plain markdown he can paste anywhere.
 */
object Security {

    /** What a hash string could be, by length and shape. More than one answer is normal. */
    fun identifyHash(raw: String): List<String> {
        val h = raw.trim()
        if (h.isEmpty()) return emptyList()
        if (h.startsWith("$2a$") || h.startsWith("$2b$") || h.startsWith("$2y$")) return listOf("bcrypt")
        if (h.startsWith("\$argon2")) return listOf("Argon2")
        if (h.startsWith("$6$")) return listOf("sha512crypt (Linux)")
        if (h.startsWith("$5$")) return listOf("sha256crypt (Linux)")
        if (h.startsWith("$1$")) return listOf("md5crypt (Linux)")
        if (h.startsWith("\$pbkdf2")) return listOf("PBKDF2")
        if (!h.all { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' || it == '.' }) return emptyList()
        return when {
            h.matches(Regex("^[0-9a-fA-F]{16}$")) -> listOf("CRC-64 / MySQL 3.x (16 hex)")
            h.matches(Regex("^[0-9a-fA-F]{32}$")) -> listOf("MD5", "NTLM", "LM")
            h.matches(Regex("^[0-9a-fA-F]{40}$")) -> listOf("SHA-1", "MySQL 4.1+ (SHA1)")
            h.matches(Regex("^[0-9a-fA-F]{56}$")) -> listOf("SHA-224")
            h.matches(Regex("^[0-9a-fA-F]{64}$")) -> listOf("SHA-256", "SHA3-256", "BLAKE2s")
            h.matches(Regex("^[0-9a-fA-F]{96}$")) -> listOf("SHA-384")
            h.matches(Regex("^[0-9a-fA-F]{128}$")) -> listOf("SHA-512", "Whirlpool")
            h.matches(Regex("^[A-Za-z0-9+/]{22}==$")) -> listOf("base64 (16 bytes, looks like a hash of something)")
            else -> emptyList()
        }
    }

    /** A markdown report with the time it was written and one section per heading. */
    fun report(target: String, sections: List<Pair<String, List<String>>>, now: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(now))
        val sb = StringBuilder()
        sb.append("# تقرير فحص\n\n")
        sb.append("- الهدف: ").append(target.ifBlank { "غير محدد" }).append('\n')
        sb.append("- الوقت: ").append(stamp).append('\n')
        sb.append("- الجهاز: أندرويد، من غير روت، كل اللي اتجمع من الراديو والمسح المتصل\n\n")
        if (sections.isEmpty()) sb.append("مفيش نتائج متسجلة.\n")
        for ((title, lines) in sections) {
            sb.append("## ").append(title).append('\n')
            if (lines.isEmpty()) sb.append("- مفيش\n") else lines.forEach { sb.append("- ").append(it).append('\n') }
            sb.append('\n')
        }
        sb.append("---\n")
        sb.append("اتكتب من SoulTerm X. كل سطر هنا جه من قراءة أو مسح اتعمل من الجهاز نفسه.\n")
        return sb.toString()
    }
}
