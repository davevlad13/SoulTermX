package com.soultechnologies.soultermx.tools

import com.soultechnologies.soultermx.Env
import java.io.File

/**
 * Pure Kotlin inspection & helpers for the proot Debian environment (packages, disk usage, apt cache).
 */
object DebianTools {

    data class DebianPkg(
        val name: String,
        val version: String,
        val installedKb: Long,
        val description: String,
    )

    fun parseDpkgStatus(text: String): List<DebianPkg> {
        if (text.isBlank()) return emptyList()
        val blocks = text.split(Regex("\\n\\s*\\n"))
        val out = ArrayList<DebianPkg>()
        for (block in blocks) {
            var pkg = ""
            var status = ""
            var version = ""
            var sizeKb = 0L
            var desc = ""
            for (line in block.lines()) {
                when {
                    line.startsWith("Package:") -> pkg = line.substringAfter(':').trim()
                    line.startsWith("Status:") -> status = line.substringAfter(':').trim()
                    line.startsWith("Version:") -> version = line.substringAfter(':').trim()
                    line.startsWith("Installed-Size:") -> sizeKb = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                    line.startsWith("Description:") -> desc = line.substringAfter(':').trim()
                }
            }
            if (pkg.isNotBlank() && status.contains("installed")) {
                out.add(DebianPkg(pkg, version, sizeKb, desc))
            }
        }
        return out.sortedByDescending { it.installedKb }
    }

    fun installedPackages(): List<DebianPkg> = runCatching {
        val f = File(Env.root, "var/lib/dpkg/status")
        if (!f.isFile) return emptyList()
        parseDpkgStatus(f.readText())
    }.getOrDefault(emptyList())

    fun rootfsStats(): Pair<Long, Int> = runCatching {
        if (!Env.root.exists()) return 0L to 0
        var total = 0L
        var files = 0
        Env.root.walkTopDown().maxDepth(4).forEach { f ->
            if (f.isFile) {
                total += f.length()
                files++
            }
        }
        total to files
    }.getOrDefault(0L to 0)

    fun aptCacheBytes(): Long = runCatching {
        val dir = File(Env.root, "var/cache/apt/archives")
        if (!dir.isDirectory) return 0L
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".deb") }?.sumOf { it.length() } ?: 0L
    }.getOrDefault(0L)

    fun cleanAptCache(): Long = runCatching {
        val dir = File(Env.root, "var/cache/apt/archives")
        if (!dir.isDirectory) return 0L
        var freed = 0L
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".deb") }?.forEach {
            val len = it.length()
            if (it.delete()) freed += len
        }
        freed
    }.getOrDefault(0L)

    fun runningProcesses(): List<String> = runCatching {
        val out = ArrayList<String>()
        val proc = File("/proc")
        proc.listFiles()?.forEach { p ->
            if (!p.isDirectory || !p.name.all { it.isDigit() }) return@forEach
            val cmd = runCatching { File(p, "cmdline").readText().replace('\u0000', ' ').trim() }.getOrNull()
            if (!cmd.isNullOrBlank() && (cmd.contains("proot") || cmd.contains("debian") || cmd.contains("sshd") || cmd.contains("python"))) {
                out.add("${p.name}: ${cmd.take(70)}")
            }
        }
        out.take(20)
    }.getOrDefault(emptyList())

    fun humanBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        bytes < 1024L * 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
        else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
