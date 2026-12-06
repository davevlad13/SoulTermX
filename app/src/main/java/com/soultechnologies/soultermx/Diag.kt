/*
 * SoulTerm X - the phone's own record of what happened.
 * Every failure the user sees, every radio action, every assistant reply and every crash
 * lands here as one line, so "it didn't work" becomes the actual reason.
 */
package com.soultechnologies.soultermx

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Diag {

    private const val NAME = "diag.log"
    private const val MAX_BYTES = 60_000L
    private const val KEEP_LINES = 300

    @Volatile private var installed = false
    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)

    private fun file(): File = File(Env.files, NAME)

    fun version(): String = runCatching {
        Env.app.packageManager.getPackageInfo(Env.app.packageName, 0).versionName
    }.getOrNull() ?: "?"

    fun install() {
        if (installed) return
        installed = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(Thread.UncaughtExceptionHandler { t, e ->
            runCatching { crash(t, e) }
            if (previous != null) previous.uncaughtException(t, e)
            else android.os.Process.killProcess(android.os.Process.myPid())
        })
        log("بدء", "التطبيق فتح — إصدار ${version()} · أندرويد ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}")
    }

    fun log(tag: String, text: String) {
        runCatching { append(tag, text) }
    }

    fun error(tag: String, arabic: String, t: Throwable? = null) {
        log(tag, arabic + if (t != null) " · " + (t.message ?: t.javaClass.simpleName) else "")
    }

    @Synchronized
    private fun append(tag: String, text: String) {
        val f = file()
        if (f.length() > MAX_BYTES) {
            val keep = f.readLines().takeLast(KEEP_LINES)
            f.writeText(keep.joinToString("\n") + "\n")
        }
        f.appendText("${stamp.format(Date())} [$tag] $text\n")
    }

    private fun crash(t: Thread, e: Throwable) {
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        append("CRASH", "خيط ${t.name}: ${sw.toString().take(2000)}")
    }

    fun read(maxLines: Int = 400): String = runCatching {
        file().readLines().takeLast(maxLines).joinToString("\n")
    }.getOrDefault("")

    fun clear() { runCatching { file().writeText("") } }
}
