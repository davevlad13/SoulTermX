package com.soultechnologies.soultermx.tools

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The automation batch, the parts that need no server and no root: a backup he can keep, a webhook
 * he points somewhere himself, and simple local rules.
 *
 * Nothing here runs in the background on its own. Rules are checked when the app is open or when a
 * scan finishes, and the screen says so, because Android 10 will not keep a timer alive for us and
 * pretending otherwise would be the lie.
 */
object Automation {

    // ---- 115: backup and restore ----

    /** Zips the files it is given into one archive, keeping their paths relative to the root. */
    fun backup(files: List<File>, root: File, out: File): Boolean = runCatching {
        out.parentFile?.mkdirs()
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            for (f in files) {
                if (!f.isFile) continue
                val name = f.absolutePath.removePrefix(root.absolutePath).trimStart('/')
                zip.putNextEntry(ZipEntry(name))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        true
    }.getOrDefault(false)

    /** Unpacks an archive into the root, refusing any entry that would escape it. */
    fun restore(zipFile: File, root: File): Int = runCatching {
        var n = 0
        ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val target = File(root, e.name)
                if (!target.canonicalPath.startsWith(root.canonicalPath)) { zip.closeEntry(); continue }
                target.parentFile?.mkdirs()
                target.outputStream().use { zip.copyTo(it) }
                zip.closeEntry()
                n++
            }
        }
        n
    }.getOrDefault(0)

    // ---- 111: webhook ----

    /** A POST with a JSON body, and the status and first bytes of the answer. Null when it failed. */
    fun postJson(url: String, body: String, timeoutMs: Int = 8000): Pair<Int, String>? = runCatching {
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection)
        conn.requestMethod = "POST"
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.outputStream.use { it.write(body.toByteArray()) }
        val code = conn.responseCode
        val text = runCatching {
            (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        }.getOrDefault("")
        conn.disconnect()
        code to text.take(400)
    }.getOrNull()

    // ---- 107 and 109: local rules ----

    data class Rule(
        val id: Int,
        val text: String,
        val afterHour: Int = -1,
        val onlyOnCharge: Boolean = false,
    )

    /** The rules whose conditions hold right now. Pure, so the rule logic is pinned by a test. */
    fun due(rules: List<Rule>, hour: Int, charging: Boolean, already: Set<Int> = emptySet()): List<Rule> =
        rules.filter { r ->
            r.id !in already &&
                (r.afterHour < 0 || hour >= r.afterHour) &&
                (!r.onlyOnCharge || charging)
        }
}
