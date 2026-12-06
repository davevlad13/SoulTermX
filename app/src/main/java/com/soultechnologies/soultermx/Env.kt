/*
 * SoulTerm X - paths, launcher scripts and process environment shared by everything.
 * The radio, the Debian shell and the mind all read their locations from here.
 */
package com.soultechnologies.soultermx

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.system.Os
import java.io.File

object Env {
    lateinit var app: Application
    private val prefs get() = app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)

    val files: File get() = app.filesDir
    val nativeDir: String get() = app.applicationInfo.nativeLibraryDir
    val home: File get() = File(files, "home")
    val bin: File get() = File(files, "bin")
    val lib: File get() = File(files, "lib")
    val tmp: File get() = File(files, "tmp")
    val fake: File get() = File(files, "fakeproc")
    val root: File get() = File(files, "debian")
    val cache: File get() = File(files, "dl")
    val models: File get() = File(files, "models")
    val debianScript: File get() = File(bin, "debian")

    var noSeccomp: Boolean
        get() = prefs.getBoolean("no_seccomp", false)
        set(v) { prefs.edit().putBoolean("no_seccomp", v).apply(); writeScripts() }

    fun init(a: Application) {
        app = a
        listOf(home, bin, lib, tmp, fake, cache, models).forEach { it.mkdirs() }
        sonameLinks().forEach { (so, target) ->
            val link = File(lib, so)
            runCatching { link.delete() }
            runCatching { Os.symlink("$nativeDir/$target", link.path) }
        }
        writeFake()
        writeScripts()
    }

    /** soname the shipped ssh/proot binaries ask for -> file name inside nativeLibraryDir */
    private fun sonameLinks(): Map<String, String> = mapOf(
        "libtalloc.so.2" to "libtalloc.so",
        "libcrypto.so.3" to "libcrypto3.so",
        "libssl.so.3" to "libssl3.so",
        "libldns.so" to "libldnsx.so",
        "libgssapi_krb5.so.2" to "libgssapix.so",
        "libkrb5.so.3" to "libkrb5x.so",
        "libk5crypto.so.3" to "libk5cryptox.so",
        "libcom_err.so.3" to "libcomerrx.so",
        "libkrb5support.so.0" to "libkrb5supx.so",
        "libz.so.1" to "libzx.so",
    )

    private fun writeFake() {
        fun w(n: String, t: String) { File(fake, n).writeText(t) }
        w("loadavg", "0.12 0.07 0.02 2/165 765\n")
        w("stat", "cpu  1957 0 2877 93280 262 342 254 87 0 0\ncpu0 31 0 226 12027 82 10 4 9 0 0\nintr 0\nctxt 140223\nbtime 1700000000\nprocesses 772\nprocs_running 2\nprocs_blocked 0\n")
        w("uptime", "1234.00 4321.00\n")
        w("version", "Linux version 5.4.0-soultermx (proot) #1 SMP PREEMPT\n")
        w("vmstat", "nr_free_pages 12345\nnr_inactive_anon 1000\nnr_active_anon 1000\n")
    }

    // proot and the rootfs helpers must be readable by the proot process.
    @SuppressLint("SetWorldReadable")
    fun writeScripts() {
        val tpl = runCatching { app.assets.open("debian.sh").bufferedReader().use { it.readText() } }.getOrNull() ?: return
        val s = tpl.replace("@LIB@", lib.path).replace("@NATIVE@", nativeDir)
            .replace("@TMP@", tmp.path).replace("@ROOT@", root.path).replace("@FAKE@", fake.path)
            .replace("@NOSECCOMP@", if (noSeccomp) "export PROOT_NO_SECCOMP=1" else "")
        val shim = File(bin, "getprop-shim")
        runCatching { shim.writeText(app.assets.open("getprop.sh").bufferedReader().use { it.readText() }) }
        shim.setReadable(true, false)
        debianScript.writeText(s.replace("@SHIM@", shim.path))
        debianScript.setExecutable(true, false)
        debianScript.setReadable(true, false)
    }

    fun androidEnv(): Array<String> = arrayOf(
        "TERM=xterm-256color",
        "COLORTERM=truecolor",
        "HOME=${home.path}",
        "TMPDIR=${tmp.path}",
        "LANG=en_US.UTF-8",
        "PATH=${bin.path}:/system/bin:/system/xbin",
        "ANDROID_ROOT=/system",
        "ANDROID_DATA=/data",
        "EXTERNAL_STORAGE=/sdcard",
        "PS1=soultermx:\\w \\$ ",
    )

    fun shellQuote(s: String) = "'" + s.replace("'", "'\\''") + "'"
}
