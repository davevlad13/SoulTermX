package com.soultechnologies.soultermx.tools

import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Item 85: try a wordlist against a PMKID he already holds.
 *
 * This is offline work on a capture that is already his. It sends nothing, touches no network and
 * needs no radio: it is PBKDF2 and HMAC on this phone's CPU, which is slow, and the screen says how
 * slow rather than pretending otherwise. A handshake (kind 2) cannot be checked this way, and the
 * screen says that too.
 */
object Crack {

    data class Target(val pmkid: String, val ap: String, val sta: String, val ssid: String)

    /** WPA*01*PMKID*AP*STA*SSID(hex)*** from a .22000 file. Null when the line is not that shape. */
    fun parse22000(line: String): Target? {
        val parts = line.trim().split("*")
        if (parts.size < 6 || parts[0] != "WPA" || parts[1] != "01") return null
        val pmkid = parts[2].lowercase()
        val ap = parts[3].lowercase()
        val sta = parts[4].lowercase()
        val ssid = runCatching { String(parts[5].chunked(2).map { it.toInt(16).toByte() }.toByteArray()) }.getOrDefault("")
        if (pmkid.length != 32 || ap.length != 12 || sta.length != 12) return null
        return Target(pmkid, ap, sta, ssid)
    }

    /** PMKID = HMAC-SHA1(PMK, "PMKID" | AP | STA)[0..15], PMK = PBKDF2-SHA256(pass, ssid, 4096, 32). */
    fun pmkidOf(pass: String, ssid: String, ap: String, sta: String): String {
        val pmk = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pass.toCharArray(), ssid.toByteArray(), 4096, 256)).encoded
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(pmk, "HmacSHA1"))
        val data = "PMKID".toByteArray() + hexToBytes(ap) + hexToBytes(sta)
        return mac.doFinal(data).take(16).joinToString("") { "%02x".format(it) }
    }

    fun hexToBytes(h: String): ByteArray = ByteArray(h.length / 2) { i -> h.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    /**
     * Tries each password in order and stops at the first match. [onEach] gets the count so far so
     * the screen can show progress and can stop it.
     */
    fun tryWordlist(words: List<String>, t: Target, onEach: (Int) -> Boolean = { true }): String? {
        var i = 0
        for (w in words) {
            if (w.isBlank()) continue
            i++
            if (!onEach(i)) return null
            if (pmkidOf(w, t.ssid, t.ap, t.sta) == t.pmkid) return w
        }
        return null
    }
}
