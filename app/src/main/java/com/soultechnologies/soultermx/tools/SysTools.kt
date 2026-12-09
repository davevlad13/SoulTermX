package com.soultechnologies.soultermx.tools

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import com.soultechnologies.soultermx.Debian
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.mind.Arabic
import org.json.JSONObject
import java.io.File

/** The phone itself as tools: shells, system facts, apps and files. */
object SysTools {

    /** Run a command and collect everything it printed, with a hard time limit. */
    fun run(cmd: List<String>, timeoutMs: Long = 30_000, extraEnv: Array<String>? = null): Pair<Int, String> {
        var process: Process? = null
        return try {
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            val env = pb.environment()
            env.putAll(mapOf("TERM" to "dumb", "HOME" to Env.home.path, "TMPDIR" to Env.tmp.path))
            extraEnv?.forEach { kv ->
                val i = kv.indexOf('=')
                if (i > 0) env[kv.substring(0, i)] = kv.substring(i + 1)
            }
            process = pb.start()
            val out = StringBuilder()
            val reader = Thread {
                runCatching {
                    process!!.inputStream.bufferedReader().use { r ->
                        val buf = CharArray(4096)
                        while (true) {
                            val n = r.read(buf)
                            if (n <= 0) break
                            synchronized(out) { out.append(buf, 0, n) }
                            if (out.length > 200_000) break
                        }
                    }
                }
            }.also { it.start() }
            val done = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!done) {
                runCatching { process.destroy() }
                runCatching { process.destroyForcibly() }
                reader.join(1500)
                return -1 to (synchronized(out) { out.toString() } + "\n[الأمر عدّى ${timeoutMs / 1000} ثانية واتقطع]")
            }
            reader.join(3000)
            process.exitValue() to synchronized(out) { out.toString() }
        } catch (t: Throwable) {
            runCatching { process?.destroy() }
            -2 to ("مقدرتش أشغّل الأمر: " + (t.message ?: t.javaClass.simpleName))
        }
    }

    fun shell(command: String): ToolResult {
        if (command.isBlank()) return ToolResult(false, "محتاج الأمر اللي أنفذه.", summary = "empty command")
        val (code, out) = run(listOf("/system/bin/sh", "-c", command))
        val body = out.trim().ifBlank { "(مفيش أي مخرجات)" }
        val sb = StringBuilder()
        sb.append(if (code == 0) "نفّذت الأمر في شل أندرويد.\n" else "الأمر رجّع كود $code.\n")
        sb.append("```\n").append(body.take(4000)).append("\n```")
        return ToolResult(code == 0, sb.toString(), JSONObject().put("exit", code).put("output", body.take(8000)), "shell exit=$code")
    }

    fun debian(command: String): ToolResult {
        if (command.isBlank()) return ToolResult(false, "محتاج الأمر اللي أنفذه جوه ديبيان.", summary = "empty command")
        if (!Debian.isInstalled()) {
            return ToolResult(
                false,
                "ديبيان لسه مش متثبت على الجهاز. افتح الإعدادات → ديبيان → ثبّت، وبعدها الأمر هينفذ عادي.",
                summary = "debian missing"
            )
        }
        // apt must not try the v6 addresses it cannot reach, and the settings are re-checked here
        // so a Debian installed before this fix picks them up without a reinstall.
        runCatching { Debian.ensureAptNet() }
        // apt and dpkg get ten minutes, everything else keeps the minute: a first apt update
        // cannot finish in 60s on this phone, and the kill is what stopped the install.
        val (code, out) = run(listOf(Env.debianScript.path, "/bin/bash", "-lc", command), timeoutMs = Timeouts.capFor(command))
        val body = out.trim().ifBlank { "(مفيش أي مخرجات)" }
        val sb = StringBuilder()
        sb.append(if (code == 0) "نفّذت الأمر جوه ديبيان.\n" else "ديبيان رجّع كود $code.\n")
        sb.append("```\n").append(body.take(4000)).append("\n```")
        return ToolResult(code == 0, sb.toString(), JSONObject().put("exit", code).put("output", body.take(8000)), "debian exit=$code")
    }

    fun deviceInfo(): ToolResult {
        val am = Env.app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = stat.availableBytes / 1073741824.0
        val bm = Env.app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = runCatching {
            val i = Env.app.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
        }.getOrDefault(false)
        val ramGb = mi.totalMem / 1073741824.0
        val freeRam = mi.availMem / 1048576L
        val sb = StringBuilder()
        sb.append("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · أندرويد ${android.os.Build.VERSION.RELEASE}\n")
        sb.append("• البطارية: $battery%${if (charging) " (بتتشحن)" else ""}\n")
        sb.append("• الرام: ${String.format(java.util.Locale.US, "%.1f", ramGb)} جيجا، فاضي $freeRam ميجا\n")
        sb.append("• التخزين الفاضي: ${String.format(java.util.Locale.US, "%.1f", freeGb)} جيجا\n")
        sb.append("• ${if (com.soultechnologies.soultermx.mind.Engine.ready) "العقل شغال" else "العقل مش محمّل"}")
        return ToolResult(
            true, sb.toString(),
            JSONObject().put("model", android.os.Build.MODEL).put("android", android.os.Build.VERSION.RELEASE)
                .put("battery", battery).put("free_ram_mb", freeRam).put("free_gb", freeGb),
            "info battery=$battery freeRam=${freeRam}MB"
        )
    }

    fun apps(query: String): ToolResult {
        val pm = Env.app.packageManager
        val all = runCatching { pm.getInstalledPackages(0) }.getOrDefault(emptyList())
        val q = Arabic.normalize(query)
        val rows = all.mapNotNull { p ->
            val label = runCatching { pm.getApplicationLabel(p.applicationInfo).toString() }.getOrNull() ?: p.packageName
            if (q.isNotBlank() && !Arabic.normalize(label).contains(q) && !p.packageName.contains(q)) null
            else label to p.packageName
        }.sortedBy { it.first }
        if (rows.isEmpty()) return ToolResult(false, "مفيش تطبيقات مطابقة لـ«$query».", summary = "no apps")
        val sb = StringBuilder("عندك ${rows.size} تطبيق${if (q.isNotBlank()) " مطابق لـ«$query»" else ""}:\n")
        rows.take(40).forEach { sb.append("• ${it.first} — ${it.second}\n") }
        if (rows.size > 40) sb.append("…و${rows.size - 40} كمان.")
        return ToolResult(true, sb.toString(), JSONObject().put("count", rows.size), "apps=${rows.size}")
    }

    fun files(path: String): ToolResult {
        val dir = File(if (path.isBlank()) "/sdcard" else path)
        if (!dir.exists()) return ToolResult(false, "المسار مش موجود: ${dir.path}", summary = "no path")
        if (!dir.isDirectory) return readFile(dir.path, 80)
        val items = runCatching { dir.listFiles()?.sortedBy { it.name.lowercase() } }.getOrNull() ?: emptyList()
        val sb = StringBuilder("${dir.path} — ${items.size} عنصر:\n")
        items.take(60).forEach { f ->
            val size = if (f.isDirectory) "مجلد" else human(f.length())
            sb.append("• ${f.name} · $size\n")
        }
        if (items.size > 60) sb.append("…و${items.size - 60} كمان.")
        return ToolResult(true, sb.toString(), JSONObject().put("count", items.size), "files=${items.size}")
    }

    fun readFile(path: String, lines: Int): ToolResult {
        val f = File(path)
        if (!f.exists()) return ToolResult(false, "الملف مش موجود: $path", summary = "no file")
        if (f.isDirectory) return files(path)
        if (f.length() > 4 * 1024 * 1024) return ToolResult(false, "الملف كبير (${human(f.length())}) — افتحه بأداة تانية.", summary = "too big")
        val text = runCatching { f.bufferedReader().use { r -> r.readLines().take(lines.coerceIn(1, 400)).joinToString("\n") } }
            .getOrElse { "مقدرتش أقرأه: ${it.message}" }
        return ToolResult(
            true,
            "أول ${lines.coerceIn(1, 400)} سطر من ${f.name}:\n```\n${text.take(6000)}\n```",
            JSONObject().put("path", path).put("bytes", f.length()),
            "read ${f.name}"
        )
    }

    private fun human(b: Long): String = when {
        b >= 1073741824 -> String.format(java.util.Locale.US, "%.1f جيجا", b / 1073741824.0)
        b >= 1048576 -> "${b / 1048576} ميجا"
        b >= 1024 -> "${b / 1024} كيلو"
        else -> "$b بايت"
    }
}
