package com.soultechnologies.soultermx.term

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Debian
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.tools.SysTools
import java.io.BufferedWriter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * The one session he and the mind share.
 *
 * One live shell per environment, kept alive between commands, piped: no pty, so no line editing
 * and no full-screen programs, but commands, cwd, variables and installed state all persist the way
 * he expects a terminal to behave.
 *
 * Both authors write into the same stream. He types in the terminal screen; the mind's shell_run
 * and debian_run come through here too, so a mind command lands in the transcript he is reading and
 * runs in the same shell. Only one command runs at a time, across both of them: the lock is the
 * whole concurrency model, and the loser is told "the other side is busy" instead of waiting.
 *
 * The end of a command is found by framing, not by a prompt: after every command the shell prints
 * a marker line with its exit code, and the reader cuts the output there. That is the price of
 * having no pty, and it is why an interactive program in here would eat the marker and look hung.
 */
object Session {

    enum class Author(val ar: String) { ME("أنا"), MIND("العقل"), NOTE("النظام") }

    data class Block(
        val id: Long,
        val author: Author,
        val shell: SysTools.Shell,
        val command: String,
        val output: String,
        val exit: Int?,
        val ms: Long,
        val cut: Boolean = false,
        val at: Long = System.currentTimeMillis(),
    )

    /** Framing: what goes down the pipe, and how the end of a command is recognised. */
    object Frame {
        const val MARK = "__ST_DONE__"

        /** Sent once when a shell starts: no prompt, and the function that prints the marker. */
        fun boot(): String = "PS1=\n__st_mark() { printf '\\n${MARK}%d__\\n' \"\$1\"; }\n"

        /** One command, then the line that prints its exit code. */
        fun frame(command: String): String = command.trimEnd() + "\n__st_mark \$?\n"

        /** The output before the marker, the exit code, and whatever came after the marker. */
        fun cut(raw: String): Triple<String, Int, String>? {
            val i = raw.indexOf(MARK)
            if (i < 0) return null
            val rest = raw.substring(i + MARK.length)
            val end = rest.indexOf("__")
            if (end <= 0) return null
            val code = rest.substring(0, end).trim().toIntOrNull() ?: return null
            // The marker is written as a line of its own, so what follows it starts with a
            // newline: drop it, or the next command's output opens with a blank line.
            return Triple(raw.substring(0, i).trim('\n'), code, rest.substring(end + 2).trimStart('\n'))
        }
    }

    private class Live(val which: SysTools.Shell, val proc: Process, val w: BufferedWriter) {
        val sb = StringBuilder()
        @Volatile var latch = CountDownLatch(1)
        @Volatile var code: Int? = null
        @Volatile var out: String = ""
        @Volatile var partial: String = ""
        /** True while a command he typed is running, so the screen can show the output live. */
        @Volatile var toScreen = false
        @Volatile var dead = false
    }

    val blocks = mutableStateListOf<Block>()

    var shell by mutableStateOf(SysTools.Shell.ANDROID)

    /** The command in flight, drawn at the end of the stream until it finishes. */
    var running by mutableStateOf<Block?>(null)

    /** Its output so far, for the screen. */
    var liveText by mutableStateOf("")

    /** The last thing the session itself has to say: a cut, or a shell that would not open. */
    var notice by mutableStateOf("")

    private val lock = Semaphore(1, true)
    private val lives = HashMap<SysTools.Shell, Live>()
    private var seq = 0L
    private var defaulted = false

    fun defaultOnce() {
        if (defaulted) return
        defaulted = true
        if (Debian.isInstalled()) shell = SysTools.Shell.DEBIAN
    }

    fun clear() {
        blocks.clear()
        notice = ""
    }

    private fun nextId(): Long = ++seq

    private fun start(which: SysTools.Shell): Live? {
        lives[which]?.let { if (it.proc.isAlive && !it.dead) return it else lives.remove(which) }
        val cmd = when (which) {
            SysTools.Shell.DEBIAN -> {
                if (!Debian.isInstalled()) return null
                // The apt settings are re-checked here so a Debian installed before the fix picks
                // them up without a reinstall, exactly as the one-shot path does.
                runCatching { Debian.ensureAptNet() }
                listOf(Env.debianScript.path, "/bin/bash")
            }
            SysTools.Shell.ANDROID -> listOf("/system/bin/sh")
        }
        return runCatching {
            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val w = p.outputStream.bufferedWriter(Charsets.UTF_8)
            val l = Live(which, p, w)
            w.write(Frame.boot())
            w.flush()
            lives[which] = l
            Thread { pump(l) }.also { it.isDaemon = true; it.start() }
            l
        }.getOrNull()
    }

    private fun pump(l: Live) {
        val r = runCatching { l.proc.inputStream.bufferedReader(Charsets.UTF_8) }.getOrNull()
        if (r == null) {
            l.dead = true
            l.latch.countDown()
            return
        }
        val buf = CharArray(2048)
        while (true) {
            val n = try {
                r.read(buf)
            } catch (t: Throwable) {
                -1
            }
            if (n <= 0) break
            val text: String
            synchronized(l.sb) {
                l.sb.append(buf, 0, n)
                text = l.sb.toString()
            }
            val m = Frame.cut(text)
            if (m != null) {
                synchronized(l.sb) {
                    l.sb.setLength(0)
                    l.sb.append(m.third)
                }
                l.out = m.first
                l.partial = ""
                l.code = m.second
                l.latch.countDown()
            } else {
                l.partial = text.takeLast(20_000)
                if (l.toScreen) liveText = l.partial
            }
        }
        l.dead = true
        l.latch.countDown()
    }

    /**
     * Write one command and wait for its marker. The lock must be held by the caller.
     * A null answer means the shell would not open at all.
     */
    private fun runLocked(
        which: SysTools.Shell,
        command: String,
        author: Author,
        timeoutMs: Long,
    ): Block? {
        val l = start(which) ?: return null
        val latch = CountDownLatch(1)
        l.latch = latch
        l.code = null
        l.out = ""
        l.partial = ""
        l.toScreen = author == Author.ME
        val started = System.currentTimeMillis()
        val wrote = runCatching {
            l.w.write(Frame.frame(command))
            l.w.flush()
        }.isSuccess
        if (!wrote) {
            kill(which)
            return Block(nextId(), author, which, command, "الجلسة اتقفلت.", SysTools.EXIT_NO_PROCESS, 0, cut = true)
        }
        val finished = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        val ms = System.currentTimeMillis() - started
        l.toScreen = false
        if (!finished || l.code == null) {
            // Out of time, or the shell died under the command: either way nothing else may run in
            // it, so it is killed and the next command opens a fresh one.
            val partial = l.partial
            kill(which)
            return Block(nextId(), author, which, command, partial, null, ms, cut = true)
        }
        return Block(nextId(), author, which, command, l.out, l.code, ms)
    }

    /** A command he typed on the terminal screen. No card: he wrote it, so it is already his yes. */
    fun runMine(text: String) {
        val command = text.trim()
        if (command.isEmpty() || running != null) return
        val which = shell
        val placeholder = Block(nextId(), Author.ME, which, command, "", null, 0)
        running = placeholder
        liveText = ""
        notice = ""
        Thread {
            if (!lock.tryAcquire()) {
                running = null
                notice = "في أمر شغال بالفعل. استنى يخلص أو اقفله."
                return@Thread
            }
            try {
                val b = runLocked(which, command, Author.ME, SysTools.capFor(which, command))
                blocks.add(
                    b ?: Block(placeholder.id, Author.ME, which, command, "الجلسة مش عرفت تفتح.", SysTools.EXIT_NO_PROCESS, 0)
                )
            } finally {
                running = null
                liveText = ""
                lock.release()
            }
        }.also { it.isDaemon = true }.start()
    }

    /** What the mind's shell_run and debian_run get back. */
    sealed interface MindRun {
        data class Done(val exec: SysTools.Exec) : MindRun
        data object Busy : MindRun
        data object Unavailable : MindRun
    }

    /**
     * A command the mind picked, in the same session and under the same lock. Busy is an answer, not
     * a wait: if he is running something, the mind is told so instead of queueing behind him.
     */
    fun runFromMind(which: SysTools.Shell, command: String): MindRun {
        if (command.isBlank()) return MindRun.Done(SysTools.Exec(which, command, SysTools.EXIT_EMPTY, "", 0))
        if (!lock.tryAcquire()) return MindRun.Busy
        return try {
            val b = runLocked(which, command, Author.MIND, SysTools.capFor(which, command))
            if (b == null) {
                MindRun.Unavailable
            } else {
                blocks.add(b)
                MindRun.Done(SysTools.Exec(which, command, b.exit ?: SysTools.EXIT_TIMEOUT, b.output, b.ms))
            }
        } finally {
            lock.release()
        }
    }

    /**
     * The stop. Killing the shell is the only way to stop a command with no pty: there is no
     * interrupt to send, and a signal to the child alone would leave whatever it started running.
     * proot is started with --kill-on-exit, so the whole tree goes, and the next command opens a
     * fresh shell.
     */
    fun stop() {
        val which = running?.shell ?: shell
        kill(which)
        notice = "قتلت الأمر اللي كان شغال. الجلسة اتقفلت وأول أمر جديد هيفتحها من جديد (الـcwd بيرجع /root)."
    }

    private fun kill(which: SysTools.Shell) {
        val l = lives.remove(which) ?: return
        runCatching { l.w.close() }
        runCatching { l.proc.destroyForcibly() }
    }

    /** Close the shells without touching the transcript. */
    fun close() {
        lives.keys.toList().forEach { kill(it) }
    }

    /**
     * The last few commands, for the user turn the mind reads. Appended the same way the library
     * retrieval is, so the frozen system prompt stays byte-identical and nothing needs a retrain.
     */
    fun transcript(maxChars: Int = 900): String? {
        val last = blocks.filter { it.author != Author.NOTE }.takeLast(6)
        if (last.isEmpty()) return null
        val sb = StringBuilder()
        sb.append("الطرفية المشتركة بينك وبينه (هو بيكتب فيها كمان، وده آخر اللي حصل فيها):\n")
        for (b in last) {
            val who = if (b.author == Author.MIND) "أنا" else "هو"
            sb.append("• [$who · ${b.shell.ar} · ")
            sb.append(if (b.cut) "اتقطع" else exitLabel(b.exit ?: 0))
            sb.append("] ").append(b.command.take(160)).append('\n')
            val tail = b.output.trim().lines().takeLast(3).joinToString(" ⏎ ")
            if (tail.isNotBlank()) sb.append("   ").append(tail.take(240)).append('\n')
        }
        val text = sb.toString()
        return if (text.length <= maxChars) text else text.takeLast(maxChars)
    }

    /** His sentence with the session appended, or his sentence untouched when nothing has run. */
    fun inject(text: String, maxChars: Int = 900): String {
        val t = transcript(maxChars) ?: return text
        return text + "\n\n" + t
    }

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
