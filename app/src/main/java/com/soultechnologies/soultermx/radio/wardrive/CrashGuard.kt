/*
 * SoulTerm / GunzWave - crash and checkpoint guard for the wardriving capture path.
 * Every risky step writes its name to app storage before it runs, and any uncaught
 * exception is recorded with its stack trace, so a crash that kills the process still
 * tells us where it died on the next launch.
 */
package com.soultechnologies.soultermx.radio.wardrive

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

internal object CrashGuard {
    private var cpFile: File? = null
    private var crashFile: File? = null
    private var installed = false

    fun install(ctx: Context) {
        if (installed) return
        installed = true
        cpFile = File(ctx.filesDir, "wardrive-last-checkpoint.txt")
        crashFile = File(ctx.filesDir, "wardrive-last-crash.txt")
        val prevCp = read(cpFile)
        val prevCrash = read(crashFile)
        if (prevCp != null || prevCrash != null) {
            BeastDiag.log("=== previous run ===\nlast checkpoint: ${prevCp ?: "(none)"}\n${prevCrash ?: "(no crash recorded)"}")
        }
        write(cpFile, "app started")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            val sw = StringWriter()
            runCatching { e.printStackTrace(PrintWriter(sw)) }
            val txt = "thread: ${t.name}\nlast checkpoint: ${read(cpFile) ?: "?"}\n$sw"
            write(crashFile, txt)
            BeastDiag.log("=== CRASH (uncaught) ===\n$txt")
            runCatching { prev?.uncaughtException(t, e) }
            Unit
        }
    }

    /** Name the step we are about to take. Cheap enough to call before every risky call. */
    fun checkpoint(name: String) {
        write(cpFile, name)
        BeastDiag.log("CP: $name")
    }

    /** Record a caught exception without letting it end the run. */
    fun record(where: String, e: Throwable) {
        val sw = StringWriter()
        runCatching { e.printStackTrace(PrintWriter(sw)) }
        BeastDiag.log("=== EXCEPTION at $where ===\n$sw")
    }

    fun clearCrash() = write(crashFile, "")

    private fun read(f: File?): String? = try {
        f?.takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }
    } catch (_: Throwable) { null }

    private fun write(f: File?, s: String) {
        try { f?.writeText(s) } catch (_: Throwable) { }
    }
}
