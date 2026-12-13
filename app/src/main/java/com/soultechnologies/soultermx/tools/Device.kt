package com.soultechnologies.soultermx.tools

import java.io.File

/**
 * Items 40 and 42: what the phone is doing right now, and what is taking up its storage.
 *
 * Everything here reads /proc and the file system as this app, so it is honest about its limits:
 * the CPU figure is the whole phone (that is what /proc/stat holds), and the per-app figures of
 * other apps are not readable on Android 10 without root.
 */
object Device {

    data class Mem(val totalKb: Long, val freeKb: Long) {
        val usedKb: Long get() = totalKb - freeKb
        fun usedPercent(): Int = if (totalKb <= 0) 0 else ((usedKb * 100) / totalKb).toInt()
    }

    fun mem(): Mem? = runCatching {
        val text = File("/proc/meminfo").readText()
        fun kb(key: String): Long? = Regex("(?m)^$key:\\s+(\\d+)\\s+kB").find(text)?.groupValues?.get(1)?.toLongOrNull()
        val total = kb("MemTotal") ?: return null
        val free = kb("MemFree") ?: return null
        Mem(total, free)
    }.getOrNull()

    /** (idle, total) jiffies from the first line of /proc/stat. */
    fun cpuTicks(): Pair<Long, Long>? = runCatching {
        val line = File("/proc/stat").readLines().firstOrNull { it.startsWith("cpu ") } ?: return null
        val v = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (v.size < 4) return null
        val idle = v[3] + (v.getOrNull(4) ?: 0L)
        idle to v.sum()
    }.getOrNull()

    /** Share of CPU busy between two samples; null when the ticks did not move. */
    fun cpuPercent(before: Pair<Long, Long>?, after: Pair<Long, Long>?): Int? {
        if (before == null || after == null) return null
        val dTotal = after.second - before.second
        val dIdle = after.first - before.first
        if (dTotal <= 0) return null
        return (((dTotal - dIdle) * 100) / dTotal).toInt().coerceIn(0, 100)
    }

    fun loadAverage(): String? = runCatching {
        File("/proc/loadavg").readText().trim().split(" ").take(3).joinToString(" / ")
    }.getOrNull()

    data class Big(val path: String, val bytes: Long)

    /** The largest files under [root], biggest first. Symlinks are skipped, not followed. */
    fun bigFiles(root: File, minBytes: Long = 20L * 1024 * 1024, limit: Int = 12): List<Big> = runCatching {
        root.walkTopDown()
            .onEnter { !it.name.startsWith(".") || it == root }
            .filter { it.isFile && !it.name.startsWith(".") }
            .map { Big(it.path, it.length()) }
            .filter { it.bytes >= minBytes }
            .sortedByDescending { it.bytes }
            .take(limit)
            .toList()
    }.getOrDefault(emptyList())

    fun human(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> String.format("%.0f MB", bytes / (1024.0 * 1024))
        bytes >= 1024 -> String.format("%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
