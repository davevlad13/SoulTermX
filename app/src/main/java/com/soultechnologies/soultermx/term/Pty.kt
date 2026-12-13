package com.soultechnologies.soultermx.term

/**
 * The pty the terminal runs on, opened from the app's own process.
 *
 * This is the call Termux makes from its own JNI: open /dev/ptmx, grantpt, unlockpt, ptsname, then
 * the child takes the slave as its controlling terminal. No root, no daemon. The pty is created
 * here, outside proot, and proot is handed the slave as fd 0/1/2, so the pty never depends on
 * proot's syscall translation.
 *
 * [start] answers null when no pty can be created at all. The session keeps a piped fallback for
 * that case rather than leaving him with a dead screen.
 */
object Pty {

    private var loaded = false

    fun available(): Boolean = runCatching {
        if (!loaded) {
            System.loadLibrary("termpty")
            loaded = true
        }
        true
    }.getOrDefault(false)

    private external fun open(
        path: String,
        argv: Array<String>,
        env: Array<String>,
        cwd: String,
        rows: Int,
        cols: Int,
    ): IntArray?

    external fun resize(fd: Int, rows: Int, cols: Int)

    external fun signalGroup(pid: Int, sig: Int)

    data class Handle(val fd: Int, val pid: Int)

    fun start(
        path: String,
        argv: Array<String>,
        env: Array<String>,
        cwd: String,
        rows: Int = 40,
        cols: Int = 100,
    ): Handle? {
        if (!available()) return null
        val a = runCatching { open(path, argv, env, cwd, rows, cols) }.getOrNull() ?: return null
        if (a.size < 2 || a[0] < 0) return null
        return Handle(a[0], a[1])
    }

    const val SIGINT = 2
    const val SIGTERM = 15
    const val SIGKILL = 9

    fun interrupt(pid: Int) {
        if (pid > 0) runCatching { signalGroup(pid, SIGINT) }
    }

    fun terminate(pid: Int) {
        if (pid > 0) runCatching { signalGroup(pid, SIGTERM) }
    }

    fun kill(pid: Int) {
        if (pid > 0) runCatching { signalGroup(pid, SIGKILL) }
    }
}
