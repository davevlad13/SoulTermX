package com.soultechnologies.soultermx.term

import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Debian
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.tools.SysTools
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * The one session he and the mind share.
 *
 * A real pty, opened from the app itself (see [Pty]) and handed to proot as fd 0/1/2, so it is a
 * terminal and not a pipe: line editing, Ctrl-C, and full-screen programs all work the way they do
 * in any other terminal. When no pty can be opened the session falls back to the piped shell and
 * says so on screen, rather than leaving him with a dead window.
 *
 * Both authors write into it. He types into the widget; the mind's shell_run and debian_run go
 * through the same channel under the same lock, so a mind command appears in the stream he is
 * looking at. One command at a time across both: the loser is told "the other side is busy"
 * instead of queueing behind him.
 *
 * Exit codes without a prompt to scrape: the shell prints a marker line with `$?` after every
 * command (PROMPT_COMMAND on a pty, an explicit marker line on the pipe), the reader takes the code
 * out of it and never lets the marker reach the screen.
 */
object Session {

    enum class Author(val ar: String) { ME("أنا"), MIND("العقل") }

    /** One command that finished, and who ran it. */
    data class Entry(
        val author: Author,
        val command: String,
        val exit: Int?,
        val cut: Boolean = false,
        val at: Long = System.currentTimeMillis(),
    )

    /** Framing: the line that carries the exit code, and how it is parsed back out. */
    object Frame {
        const val MARK = "__ST_DONE__"

        /**
         * For a pty: a prompt, and the marker printed after every command with its status.
         *
         * One line, ending in a screen clear, because the shell draws its default prompt before it
         * reads this: separate lines would leave two or three prompts stacked on the first screen.
         */
        fun bootPty(): String =
            "PS1='\\w \\\$ '; PROMPT_COMMAND='printf \"\\n${MARK}%d__\\n\" \"\$?\"'; " +
                "printf '\\033[H\\033[2J'\n"

        /** For a pipe: no prompt is ever printed, so the marker is a function we call ourselves. */
        fun bootPipe(): String = "PS1=\n__st_mark() { printf '\\n${MARK}%d__\\n' \"\$1\"; }\n"

        /** One command on the pipe, then the line that prints its exit code. */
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

        /**
         * How many characters at the end of [s] could be the start of a marker. That is the only
         * output the reader holds back, so typing in the terminal is not a few characters late.
         */
        fun heldBack(s: String): Int {
            val max = minOf(s.length, MARK.length)
            for (n in max downTo 1) {
                if (s.regionMatches(s.length - n, MARK, 0, n)) return n
            }
            return 0
        }
    }

    private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007|\u001B[@-_]")

    fun stripAnsi(s: String): String = s.replace(ansi, "")

    // ---------------------------------------------------------------- channel

    /** What a session talks to: a pty, or a pipe when no pty can be opened. */
    private interface Channel {
        val isPty: Boolean
        val alive: Boolean
        fun sendCommand(command: String)
        fun sendBytes(bytes: ByteArray)
        fun resize(rows: Int, cols: Int)
        fun signal(sig: Int)
        fun close()
    }

    private class PtyChannel(private val which: SysTools.Shell, private val handle: Pty.Handle) : Channel {
        private val pfd = ParcelFileDescriptor.adoptFd(handle.fd)
        private val out: OutputStream = FileOutputStream(pfd.fileDescriptor)
        val input: InputStream = FileInputStream(pfd.fileDescriptor)

        override val isPty = true
        override val alive: Boolean get() = true

        override fun sendCommand(command: String) = sendBytes((command.trimEnd() + "\n").toByteArray())

        override fun sendBytes(bytes: ByteArray) {
            runCatching { out.write(bytes); out.flush() }
        }

        override fun resize(rows: Int, cols: Int) = Pty.resize(handle.fd, rows, cols)

        override fun signal(sig: Int) = Pty.signalGroup(handle.pid, sig)

        override fun close() {
            runCatching { out.close() }
            runCatching { input.close() }
            runCatching { pfd.close() }
            Pty.kill(handle.pid)
        }
    }

    private class PipeChannel(private val which: SysTools.Shell) : Channel {
        private var proc: Process? = null
        private var out: OutputStream? = null
        var input: InputStream? = null

        override val isPty = false
        override val alive: Boolean get() = proc?.isAlive == true

        fun start(): Boolean {
            val cmd = when (which) {
                SysTools.Shell.DEBIAN -> listOf(Env.debianScript.path, "/bin/bash")
                SysTools.Shell.ANDROID -> listOf("/system/bin/sh")
            }
            return runCatching {
                val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
                proc = p
                input = p.inputStream
                out = p.outputStream
                out!!.write(Frame.bootPipe().toByteArray())
                out!!.flush()
                true
            }.getOrDefault(false)
        }

        override fun sendCommand(command: String) {
            runCatching { out?.write(Frame.frame(command).toByteArray()); out?.flush() }
        }

        override fun sendBytes(bytes: ByteArray) {
            runCatching { out?.write(bytes); out?.flush() }
        }

        override fun resize(rows: Int, cols: Int) = Unit

        override fun signal(sig: Int) {
            if (sig == Pty.SIGKILL) runCatching { proc?.destroyForcibly() }
        }

        override fun close() {
            runCatching { out?.close() }
            runCatching { proc?.destroyForcibly() }
        }
    }

    // ---------------------------------------------------------------- state

    data class TermTab(
        val id: String,
        val title: String,
        var shell: SysTools.Shell,
        val buffer: StringBuilder = StringBuilder(),
    )

    val tabs = mutableStateListOf(TermTab("main", "الرئيسية", SysTools.Shell.ANDROID))
    var activeTabId by mutableStateOf("main")
        private set

    val history = mutableStateListOf<Entry>()

    var shell by mutableStateOf(SysTools.Shell.ANDROID)

    /** "pty" or "pipe", shown on screen so he knows which terminal he got. */
    var mode by mutableStateOf("")

    var running by mutableStateOf(false)

    var lastExit by mutableStateOf<Int?>(null)

    var notice by mutableStateOf("")

    /** The screen hooks this up to push output into the widget. Called off the main thread. */
    @Volatile
    var sink: ((String) -> Unit)? = null

    private val lock = Semaphore(1, true)
    private val channels = ConcurrentHashMap<String, Channel>()
    private var defaulted = false

    @Volatile private var pending: Author = Author.ME
    @Volatile private var pendingCommand = ""
    @Volatile private var marker = CountDownLatch(1)
    @Volatile private var code: Int? = null
    /** True while a command the mind sent is waiting for its own marker. */
    @Volatile private var awaiting = false
    private val capture = StringBuilder()
    private val tail = StringBuilder()

    private fun channelKey(tabId: String, which: SysTools.Shell) = "$tabId:${which.name}"

    fun defaultOnce() {
        if (defaulted) return
        defaulted = true
        if (Debian.isInstalled()) {
            shell = SysTools.Shell.DEBIAN
            tabs.firstOrNull { it.id == "main" }?.shell = SysTools.Shell.DEBIAN
        }
    }

    fun newTab(preferredShell: SysTools.Shell = shell): TermTab {
        val id = "tab_${System.currentTimeMillis()}"
        val tab = TermTab(id, "جلسة ${tabs.size + 1}", preferredShell)
        tabs.add(tab)
        switchTab(id)
        return tab
    }

    fun switchTab(id: String) {
        if (activeTabId == id) return
        val target = tabs.firstOrNull { it.id == id } ?: return
        val old = tabs.firstOrNull { it.id == activeTabId }
        synchronized(tail) {
            if (old != null) {
                old.shell = shell
                old.buffer.setLength(0)
                old.buffer.append(tail)
            }
            tail.setLength(0)
            tail.append(target.buffer)
        }
        activeTabId = id
        shell = target.shell
        TermSurface.clearAndWrite(synchronized(tail) { tail.toString() })
    }

    fun closeTab(id: String) {
        if (id == "main" || tabs.size <= 1) return
        val keys = channels.keys.filter { it.startsWith("$id:") }
        keys.forEach { channels.remove(it)?.close() }
        val wasActive = activeTabId == id
        tabs.removeAll { it.id == id }
        if (wasActive) {
            val next = tabs.first()
            activeTabId = next.id
            shell = next.shell
            synchronized(tail) {
                tail.setLength(0)
                tail.append(next.buffer)
            }
            TermSurface.clearAndWrite(synchronized(tail) { tail.toString() })
        }
    }

    fun clear() {
        history.clear()
        notice = ""
        synchronized(tail) { tail.setLength(0) }
        tabs.firstOrNull { it.id == activeTabId }?.buffer?.setLength(0)
        lastExit = null
        sink?.invoke("\u001B[2J\u001B[H")
    }

    // ---------------------------------------------------------------- start / read

    private fun envFor(which: SysTools.Shell): Array<String> = arrayOf(
        "PATH=/system/bin:/system/xbin",
        "HOME=${Env.home.path}",
        "TMPDIR=${Env.tmp.path}",
        "TERM=xterm-256color",
        "LANG=en_US.UTF-8",
    ) + com.soultechnologies.soultermx.radio.Target.env()

    private fun ensure(which: SysTools.Shell, tabId: String = activeTabId): Channel? {
        val key = channelKey(tabId, which)
        channels[key]?.let { if (it.alive) return it else { it.close(); channels.remove(key) } }
        if (which == SysTools.Shell.DEBIAN && !Debian.isInstalled()) {
            notice = "ديبيان مش متثبت على الجهاز ده، فمفيش شل يفتح. ثبّته من تبويب التطبيق."
            return null
        }
        if (which == SysTools.Shell.DEBIAN) runCatching { Debian.ensureAptNet() }

        val pty = Pty.start(
            path = if (which == SysTools.Shell.DEBIAN) Env.debianScript.path else "/system/bin/sh",
            argv = if (which == SysTools.Shell.DEBIAN) arrayOf("/bin/bash") else arrayOf("/system/bin/sh"),
            env = envFor(which),
            cwd = if (which == SysTools.Shell.DEBIAN) "" else Env.home.path,
            rows = rows,
            cols = cols,
        )
        val channel: Channel
        if (pty != null) {
            channel = PtyChannel(which, pty)
            mode = "pty"
            val p = channel as PtyChannel
            Thread { pump(p.input, tabId) }.also { it.isDaemon = true }.start()
            p.sendBytes(Frame.bootPty().toByteArray())
        } else {
            val pipe = PipeChannel(which)
            if (!pipe.start()) return null
            channel = pipe
            mode = "pipe"
            notice = "الشل ده مش عارف يفتح pty على الجهاز، فشغال بأنبوبة: الأوامر بتمشي، بس مفيش nano ولا vim ولا Ctrl-C."
            val p = pipe
            Thread { pump(p.input!!, tabId) }.also { it.isDaemon = true }.start()
        }
        channels[key] = channel
        return channel
    }

    /**
     * Start the shell for a side without running anything on it, so its prompt is on screen before
     * he types. The first thing a terminal shows is a prompt, not a command, and the screen used to
     * open empty because nothing asked for one.
     */
    fun start(which: SysTools.Shell = shell) {
        if (!lock.tryAcquire()) return
        try {
            ensure(which, activeTabId)
        } finally {
            lock.release()
        }
    }

    var rows = 40
    var cols = 100

    private fun emit(text: String, tabId: String = activeTabId) {
        if (text.isEmpty()) return
        if (tabId == activeTabId) {
            synchronized(tail) {
                tail.append(text)
                if (tail.length > 40_000) tail.delete(0, tail.length - 40_000)
            }
            persist(text)
            sink?.invoke(text)
        } else {
            val tab = tabs.firstOrNull { it.id == tabId } ?: return
            synchronized(tail) {
                tab.buffer.append(text)
                if (tab.buffer.length > 40_000) tab.buffer.delete(0, tab.buffer.length - 40_000)
            }
        }
    }

    /** What was on the widget, raw, for repainting one that had to be rebuilt. */
    fun scrollback(): String = synchronized(tail) { tail.toString() }

    /** The last screen kept on disk, for the case where the process itself was killed. */
    fun savedScrollback(): String = runCatching {
        val f = scrollFile
        if (!f.exists()) "" else f.readText().takeLast(200_000)
    }.getOrDefault("")

    private val scrollFile: File get() = File(Env.files, "term/scrollback.txt")
    private val persistBuf = StringBuilder()

    private fun persist(text: String) {
        val out: String
        synchronized(persistBuf) {
            persistBuf.append(text)
            if (persistBuf.length < 8_000) return
            out = persistBuf.toString()
            persistBuf.setLength(0)
        }
        runCatching {
            val f = scrollFile
            f.parentFile?.mkdirs()
            if (f.length() > 600_000) f.writeText("")
            f.appendText(out)
        }
    }

    /** Read the channel, hold back only a possible partial marker, and take exit codes out. */
    private fun pump(input: InputStream, tabId: String = activeTabId) {
        val reader = runCatching { input.bufferedReader(Charsets.UTF_8) }.getOrNull() ?: return
        val buf = CharArray(2048)
        var hold = ""
        while (true) {
            val n = try {
                reader.read(buf)
            } catch (t: Throwable) {
                -1
            }
            if (n <= 0) break
            var text = hold + String(buf, 0, n)
            while (true) {
                val cut = Frame.cut(text)
                if (cut != null) {
                    emit(cut.first, tabId)
                    code = cut.second
                    onMarker(cut.second)
                    text = cut.third
                    continue
                }
                val keep = Frame.heldBack(text)
                emit(text.substring(0, text.length - keep), tabId)
                hold = text.substring(text.length - keep)
                break
            }
        }
        running = false
        marker.countDown()
    }

    private fun onMarker(c: Int) {
        val owned = synchronized(capture) { pendingCommand.isNotBlank() }
        if (!owned && !awaiting) return
        lastExit = c
        if (owned) {
            synchronized(capture) {
                history.add(Entry(pending, pendingCommand, c))
                if (history.size > 60) history.removeAt(0)
                pendingCommand = ""
            }
        }
        if (awaiting) marker.countDown()
    }

    // ---------------------------------------------------------------- the two authors

    /** Keystrokes from the widget: straight into the pty, exactly as typed. */
    fun onInput(bytes: ByteArray) {
        val ch = channels[channelKey(activeTabId, shell)] ?: ensure(shell, activeTabId) ?: return
        ch.sendBytes(bytes)
        synchronized(capture) {
            typed.append(String(bytes, Charsets.UTF_8))
            val i = typed.indexOf('\r')
            if (i >= 0) {
                val line = typed.substring(0, i).trim()
                typed.setLength(0)
                if (line.isNotEmpty()) {
                    pending = Author.ME
                    pendingCommand = line
                }
            }
            if (typed.length > 4000) typed.setLength(0)
        }
    }

    private val typed = StringBuilder()

    fun resize(rows: Int, cols: Int) {
        this.rows = rows
        this.cols = cols
        channels[channelKey(activeTabId, shell)]?.resize(rows, cols)
    }

    /** A command he ran from a button rather than the keyboard. */
    fun runMine(command: String) {
        if (command.isBlank()) return
        val ch = ensure(shell, activeTabId) ?: return
        pending = Author.ME
        pendingCommand = command
        ch.sendCommand(command)
    }

    sealed interface MindRun {
        data class Done(val exec: SysTools.Exec) : MindRun
        data object Busy : MindRun
        data object Unavailable : MindRun
    }

    /**
     * A command the mind picked: same session, same lock, and its echo lands in the stream he is
     * reading. Busy is an answer, not a wait.
     */
    fun runFromMind(which: SysTools.Shell, command: String): MindRun {
        if (command.isBlank()) return MindRun.Done(SysTools.Exec(which, command, SysTools.EXIT_EMPTY, "", 0))
        if (!lock.tryAcquire()) return MindRun.Busy
        try {
            val ch = ensure(which) ?: return MindRun.Unavailable
            val latch = CountDownLatch(1)
            marker = latch
            code = null
            awaiting = true
            synchronized(capture) { pending = Author.MIND; pendingCommand = command; capture.setLength(0) }
            val started = System.currentTimeMillis()
            ch.sendCommand(command)
            running = true
            val ok = latch.await(SysTools.capFor(which, command), TimeUnit.MILLISECONDS)
            awaiting = false
            running = false
            val ms = System.currentTimeMillis() - started
            val out = synchronized(tail) { stripAnsi(tail.toString()) }
            if (!ok || code == null) {
                ch.signal(Pty.SIGINT)
                return MindRun.Done(SysTools.Exec(which, command, SysTools.EXIT_TIMEOUT, out, ms))
            }
            return MindRun.Done(SysTools.Exec(which, command, code ?: 0, out, ms))
        } finally {
            awaiting = false
            lock.release()
        }
    }

    /**
     * The stop. Ctrl-C first, the way a terminal does it, then SIGTERM, then SIGKILL, because a
     * command that ignores the interrupt must still not own the session.
     */
    fun stop() {
        val ch = channels[channelKey(activeTabId, runningShell())] ?: return
        notice = "بعتّ Ctrl-C. لو الأمر لسه شغال بعد ثانية، هياخد SIGTERM وبعده SIGKILL."
        Thread {
            ch.signal(Pty.SIGINT)
            Thread.sleep(1200)
            if (running) ch.signal(Pty.SIGTERM)
            Thread.sleep(1200)
            if (running) {
                ch.signal(Pty.SIGKILL)
                notice = "الأمر اتقتل. الشل هيتفتح من جديد مع أول أمر."
            }
        }.also { it.isDaemon = true }.start()
    }

    private fun runningShell(): SysTools.Shell = shell

    fun close() {
        channels.keys.toList().forEach { channels.remove(it)?.close() }
    }

    // ---------------------------------------------------------------- what the mind reads

    /** The last few commands, for the user turn the mind reads. */
    fun transcript(maxChars: Int = 900): String? {
        val last = history.takeLast(6)
        val screen = synchronized(tail) { stripAnsi(tail.toString()) }
            .lines().filter { it.isNotBlank() }.takeLast(12).joinToString("\n")
        if (last.isEmpty() && screen.isBlank()) return null
        val sb = StringBuilder()
        sb.append("الطرفية المشتركة بينك وبينه (هو بيكتب فيها كمان):\n")
        for (e in last) {
            val who = if (e.author == Author.MIND) "أنا" else "هو"
            sb.append("• [$who · ")
            sb.append(if (e.cut) "اتقطع" else exitLabel(e.exit ?: 0))
            sb.append("] ").append(e.command.take(160)).append('\n')
        }
        if (screen.isNotBlank()) {
            sb.append("آخر اللي على الشاشة:\n").append(screen.take(400)).append('\n')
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
