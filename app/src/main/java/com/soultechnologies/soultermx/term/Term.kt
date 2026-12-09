package com.soultechnologies.soultermx.term

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Debian
import com.soultechnologies.soultermx.tools.SysTools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * What the terminal screen knows: the commands he typed, in order, each with the shell it ran in,
 * the exit code and how long it took.
 *
 * Step one is deliberately one command at a time with nothing carried between commands: the screen
 * holds no session, so `cd /tmp` and then `ls` are two separate fresh processes. The screen says
 * that out loud rather than leaving him to discover it. Keeping a live session is the next step.
 *
 * The screen is a drawing of [runs], nothing else, which is also what makes the picture in CI the
 * picture he sees.
 */
object Term {

    data class Run(
        val shell: SysTools.Shell,
        val command: String,
        val exit: Int,
        val output: String,
        val ms: Long,
        val at: Long = System.currentTimeMillis(),
    )

    val runs = mutableStateListOf<Run>()

    var shell by mutableStateOf(SysTools.Shell.ANDROID)

    var busy by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var defaulted = false

    /** Debian is where the real tools are, so that is the side he starts on once it is installed. */
    fun defaultOnce() {
        if (defaulted) return
        defaulted = true
        if (Debian.isInstalled()) shell = SysTools.Shell.DEBIAN
    }

    /**
     * Run one command he typed. No tap card in front of it: he wrote it himself, so it is already
     * his own permission. The card stays on everything the mind picks.
     */
    fun run(text: String) {
        val command = text.trim()
        if (command.isEmpty() || busy) return
        val which = shell
        busy = true
        scope.launch {
            val r = runCatching { SysTools.exec(which, command) }.getOrElse {
                SysTools.Exec(
                    which, command, SysTools.EXIT_NO_PROCESS,
                    "مقدرتش أشغّل الأمر: " + (it.message ?: it.javaClass.simpleName), 0
                )
            }
            runs.add(Run(r.shell, r.command, r.exit, r.output, r.ms))
            busy = false
        }
    }

    fun clear() = runs.clear()

    /** The exit chip in plain words: "exit -1" tells him nothing. */
    fun exitLabel(exit: Int): String = when (exit) {
        0 -> "exit 0"
        SysTools.EXIT_TIMEOUT -> "اتقطع بالوقت"
        SysTools.EXIT_NO_PROCESS -> "مشتغلش"
        SysTools.EXIT_EMPTY -> "أمر فاضي"
        SysTools.EXIT_NO_DEBIAN -> "ديبيان مش متثبت"
        else -> "exit $exit"
    }

    fun chipColor(exit: Int): Long = when (exit) {
        0 -> 0xFF38E1B0
        SysTools.EXIT_TIMEOUT -> 0xFFFFC46B
        else -> 0xFFFF6B7A
    }
}
