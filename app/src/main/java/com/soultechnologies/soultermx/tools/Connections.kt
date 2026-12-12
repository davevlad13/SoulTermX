package com.soultechnologies.soultermx.tools

import java.io.File

/**
 * Item 100, the half that needs nothing from him: which connections are open right now and which
 * app owns each one.
 *
 * Reading content needs a user CA and a proxy, and the card says so in one line instead of showing
 * an empty list. What is here is real: /proc/net/tcp and /proc/net/tcp6 as this app can read them,
 * plus the owning uid where the platform will tell us, and a package name for that uid.
 */
object Connections {

    data class Conn(val proto: String, val local: String, val remote: String, val uid: Int?, val state: String)

    private val states = mapOf(
        "01" to "مفتوح", "02" to "بيسمع", "06" to "انتظار", "08" to "مقفول",
    )

    /** "0100007F:1F90" to "127.0.0.1:8080". */
    fun decodeAddr(field: String): String {
        val parts = field.split(":")
        if (parts.size != 2) return field
        val hex = parts[0]
        val port = parts[1].toIntOrNull(16) ?: return field
        if (hex.length == 8) {
            val b = hex.chunked(2).map { it.toIntOrNull(16) ?: 0 }
            return "${b[3]}.${b[2]}.${b[1]}.${b[0]}:$port"
        }
        return "$hex:$port"
    }

    /** One line of /proc/net/tcp, or null when the line is the header or malformed. */
    fun parseLine(line: String, proto: String): Conn? {
        val f = line.trim().split(Regex("\\s+"))
        if (f.size < 4 || f[0] == "sl") return null
        val local = decodeAddr(f[1])
        val remote = decodeAddr(f[2])
        val st = states[f[3]] ?: f[3]
        val uid = f.getOrNull(7)?.toIntOrNull()
        return Conn(proto, local, remote, uid, st)
    }

    fun open(limit: Int = 40): List<Conn> = runCatching {
        val out = ArrayList<Conn>()
        for ((file, proto) in listOf("/proc/net/tcp" to "TCP", "/proc/net/tcp6" to "TCP6", "/proc/net/udp" to "UDP")) {
            val f = File(file)
            if (!f.canRead()) continue
            f.readLines().drop(1).forEach { line -> parseLine(line, proto)?.let { out.add(it) } }
        }
        out.filter { it.remote.isNotBlank() && !it.remote.startsWith("0.0.0.0") }
            .sortedBy { it.proto }
            .take(limit)
    }.getOrDefault(emptyList())

    fun uidOf(ctx: android.content.Context, uid: Int?): String {
        if (uid == null) return "?"
        return runCatching { ctx.packageManager.getNameForUid(uid) }.getOrNull() ?: "uid $uid"
    }
}
