/*
 * SoulTerm X - Debian environment (proot-distro rootfs bundled in the APK).
 * Ported from SoulTerm; the rootfs is unpacked once and then used by the mind's
 * debian_run tool as a real shell with bash, apt, python and the usual tools.
 */
package com.soultechnologies.soultermx

import android.content.res.AssetManager
import android.system.Os
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream

sealed interface DState {
    data object Missing : DState
    data class Working(val phase: String, val progress: Float, val detail: String = "") : DState
    data object Ready : DState
    data class Failed(val msg: String) : DState
}

object Debian {
    const val ASSET = "rootfs/debian.bin"
    private const val TOP = "debian-trixie-aarch64"

    var state by mutableStateOf<DState>(DState.Missing)
        private set
    var lastMessage by mutableStateOf("")
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isInstalled(): Boolean = File(Env.root, "usr/bin/bash").exists() || File(Env.root, "bin/bash").exists()

    fun refresh() {
        if (state is DState.Working) return
        state = if (isInstalled()) DState.Ready else DState.Missing
    }

    private val marker get() = File(Env.root, "root/.soultermx-procps")

    fun ensureExtras() {
        if (marker.exists() || !isInstalled()) return
        scope.launch {
            runCatching {
                val dir = File(Env.root, "tmp/soulpkgs").apply { mkdirs() }
                val names = Env.app.assets.list("rootfs/extra") ?: return@launch
                val debs = names.map { n ->
                    val f = File(dir, n.removeSuffix(".bin") + ".deb")
                    Env.app.assets.open("rootfs/extra/$n").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                    "/tmp/soulpkgs/" + f.name
                }
                val p = ProcessBuilder(listOf(Env.debianScript.path, "/usr/bin/dpkg", "-i") + debs)
                    .redirectErrorStream(true).also { it.environment()["TERM"] = "dumb" }.start()
                val out = p.inputStream.bufferedReader().readText()
                val code = p.waitFor()
                File(Env.files, "extras.log").writeText("exit=$code\n$out")
                if (code == 0) marker.writeText("ok") else Diag.log("Debian", "حزم procps فشلت (exit $code)")
                rm(dir)
            }
        }
    }

    fun neededBytes(): Long = runCatching {
        Env.app.assets.openFd(ASSET).use { it.length * 4L }
    }.getOrElse { 1_500L * 1024 * 1024 }

    fun freeBytes(): Long = runCatching {
        android.os.StatFs(Env.files.path).availableBytes
    }.getOrDefault(0L)

    fun install() {
        if (state is DState.Working) return
        // Debian is already on disk: what was wrong was the label, not the install. Re-extracting
        // over a working tree is what turned a stale state into a lost rootfs.
        if (isInstalled()) {
            refresh()
            lastMessage = "ديبيان متثبت بالفعل."
            return
        }
        MindService.start(Env.app, "بثبّت ديبيان…")
        state = DState.Working("تحضير", 0f)
        scope.launch {
            try {
                val free = freeBytes()
                val need = neededBytes()
                if (free > 0 && free < need) {
                    error("المساحة مش كفاية: محتاج ~${need / 1048576} ميجا فاضية، والمتاح ${free / 1048576} ميجا.")
                }
                Diag.log("Debian", "بدأ التثبيت · فاضي ${free / 1048576} MB")
                val tmpRoot = File(Env.files, "debian.tmp")
                rm(tmpRoot)
                tmpRoot.mkdirs()
                extract(tmpRoot)
                // Only remove what is there once the new tree is complete and has a shell in it.
                if (!File(tmpRoot, "usr/bin/bash").exists() && !File(tmpRoot, "bin/bash").exists()) {
                    error("الفك خلص من غير شل — النسخة القديمة زي ما هي")
                }
                rm(Env.root)
                if (!tmpRoot.renameTo(Env.root)) error("تعذر نقل المجلد بعد الفك")
                postSetup()
                state = DState.Ready
                lastMessage = "ديبيان جاهز — جرّب: apt update"
                Diag.log("Debian", "التثبيت خلص")
            } catch (t: Throwable) {
                Diag.error("Debian", "التثبيت فشل", t)
                state = DState.Failed(t.message ?: t.javaClass.simpleName)
            }
        }
    }

    fun remove() {
        if (state is DState.Working) return
        state = DState.Working("حذف", 0f)
        scope.launch {
            rm(Env.root)
            rm(File(Env.files, "debian.tmp"))
            state = DState.Missing
            lastMessage = "اتشال."
        }
    }

    private fun rm(f: File) {
        if (!f.exists() && runCatching { Os.lstat(f.path) }.isFailure) return
        runCatching { ProcessBuilder("rm", "-rf", f.path).redirectErrorStream(true).start().also { it.inputStream.readBytes() }.waitFor() }
    }

    private class Counting(i: InputStream) : FilterInputStream(i) {
        var count = 0L
        override fun read(): Int = super.read().also { if (it >= 0) count++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }
    }

    private fun extract(dest: File) {
        val total = runCatching { Env.app.assets.openFd(ASSET).use { it.length }.toFloat() }.getOrDefault(1f)
        val counting = Counting(Env.app.assets.open(ASSET, AssetManager.ACCESS_STREAMING).buffered(256 * 1024))
        val decoded: InputStream = XZCompressorInputStream(counting)
        val hardlinks = ArrayList<Pair<File, String>>()
        var files = 0
        var lastUi = 0L
        val rootCanon = dest.absoluteFile.normalize().path
        TarArchiveInputStream(decoded).use { tar ->
            var e: TarArchiveEntry? = tar.nextTarEntry
            while (e != null) {
                val entry: TarArchiveEntry = e
                var rel = entry.name.trimStart('.', '/')
                if (rel == TOP) rel = "" else if (rel.startsWith("$TOP/")) rel = rel.removePrefix("$TOP/")
                if (rel.isNotEmpty()) {
                    val target = File(dest, rel)
                    if (!target.absoluteFile.normalize().path.startsWith(rootCanon)) { e = tar.nextTarEntry; continue }
                    val mode = entry.mode and 0xFFF
                    when {
                        entry.isDirectory -> {
                            target.mkdirs()
                            runCatching { Os.chmod(target.path, mode or 0x1C0) }
                        }
                        entry.isSymbolicLink -> {
                            target.parentFile?.mkdirs()
                            runCatching { Os.remove(target.path) }
                            runCatching { Os.symlink(entry.linkName, target.path) }
                        }
                        entry.isLink -> hardlinks.add(target to entry.linkName.removePrefix("$TOP/"))
                        entry.isFile -> {
                            target.parentFile?.mkdirs()
                            runCatching { Os.remove(target.path) }
                            target.outputStream().use { tar.copyTo(it, 64 * 1024) }
                            runCatching { Os.chmod(target.path, mode or 0x180) }
                        }
                        else -> Unit
                    }
                    files++
                    val now = System.currentTimeMillis()
                    if (now - lastUi > 300) {
                        lastUi = now
                        state = DState.Working("فك الضغط", counting.count / total, "$files ملف")
                    }
                }
                e = tar.nextTarEntry
            }
        }
        state = DState.Working("ربط الملفات", 0.99f)
        for ((t, src) in hardlinks) {
            runCatching {
                val s = File(dest, src)
                t.parentFile?.mkdirs()
                s.copyTo(t, overwrite = true)
                Os.chmod(t.path, Os.stat(s.path).st_mode and 0xFFF)
            }
        }
    }

    private fun postSetup() {
        state = DState.Working("إعداد", 1f)
        File(Env.root, "tmp").apply { mkdirs(); runCatching { Os.chmod(path, 0x1FF) } }
        File(Env.root, "root").mkdirs()
        File(Env.root, "etc/resolv.conf").apply { runCatching { Os.remove(path) }; writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n") }
        File(Env.root, "etc/hosts").apply { runCatching { Os.remove(path) }; writeText("127.0.0.1 localhost\n::1 localhost\n") }
        File(Env.root, "etc/hostname").apply { runCatching { Os.remove(path) }; writeText("soultermx\n") }
        ensureAptNet()
        ensureExtras()
    }

    /**
     * The apt settings that have to hold for every call, written once and re-checked before each
     * run, so the Debian already on his phone picks them up without being reinstalled.
     *
     * ForceIPv4: deb.debian.org answers with four AAAA addresses as well as four A records, and
     * glibc hands the v6 ones to apt first. With no usable v6 route every connection stalls until
     * the timeout, which is a silent cut with no error line. Forcing IPv4 makes apt use the four A
     * addresses. If the A records ever stop resolving, apt then fails at once with "Temporary
     * failure resolving" instead of hanging, so the failure is legible either way.
     *
     * The short timeouts and the single retry keep a bad network from turning into a ten minute
     * wait with nothing printed.
     */
    fun ensureAptNet() {
        val f = File(Env.root, "etc/apt/apt.conf.d/99soultermx")
        val want = buildString {
            append("APT::Sandbox::User \"root\";\n")
            append("Acquire::ForceIPv4 \"true\";\n")
            append("Acquire::http::Timeout \"30\";\n")
            append("Acquire::https::Timeout \"30\";\n")
            append("Acquire::Retries \"1\";\n")
        }
        runCatching {
            val dir = f.parentFile ?: return
            if (!dir.exists()) return
            if (f.exists() && f.readText() == want) return
            f.writeText(want)
        }
    }
}
