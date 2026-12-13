/*
 * SoulTerm X - proprietary software.
 * Copyright (c) 2026 Soul Technologies / Ahmed Adel. All rights reserved.
 */
package com.soultechnologies.soultermx.tools

import com.soultechnologies.soultermx.Debian
import org.json.JSONObject

/**
 * Repo onboarding: the mind gets a repo link and walks the whole thing itself.
 *
 * It is a loop, not a fixed script: clone, read the README, work out what the thing is and
 * where it can run (Debian, Android shell, root, or Docker), say that decision and the tools
 * it needs in Arabic before running anything, then run the entry point on the surface it
 * picked. When something breaks it shows the real error and tries one fix.
 *
 * Docker is the one surface that is not on the phone: it needs the off-phone runner, and this
 * build cannot dispatch to it yet. The report says exactly that instead of pretending to run a
 * container here or promising to send the work somewhere it cannot reach.
 */
object RepoTools {

    private val urlRe = Regex("""https?://(?:www\.)?(?:github|gitlab)\.com/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+""")

    fun findUrl(text: String): String? =
        urlRe.find(text)?.value?.trimEnd('.', '،', ',', ')', '»', '\n', ' ')

    // Arabic is glued straight onto Latin words («الـAPK»), and Java counts an Arabic letter as
    // a word character, so \b never fires there. Guard on ASCII letters instead.
    fun isApkLink(text: String): Boolean =
        Regex("""(?i)\.apk(?![a-z])""").containsMatchIn(text) ||
            Regex("""(?i)(?<![a-z])apk(?![a-z])""").containsMatchIn(text)

    /** The plain truth about an APK, said before any tool is considered. */
    val apkLine: String =
        "الـAPK ملف تثبيت لأندرويد، مش برنامج بيتشغّل جوه ديبيان. " +
            "لو معاك لينك APK، حمّله على الموبايل وثبّته من مدير الملفات (لازم تسمح بالتثبيت من مصدر غير معروف)، " +
            "أو قولي اسم التطبيق وأنا أدور عليه في التطبيقات المثبتة."

    val apkLineEn: String =
        "An APK is an Android installer, not a program that runs inside Debian. " +
            "If you have an APK link, download it on the phone and install it from the file manager " +
            "(allow installs from unknown sources), or tell me the app name and I will look for it among the installed apps."

    fun onboard(url: String): ToolResult {
        val name = url.trimEnd('/').substringAfterLast('/').removeSuffix(".git")
        if (name.isBlank()) return ToolResult(false, "مش لاقي اسم الريبو في اللينك: $url")

        if (!Debian.isInstalled()) {
            return ToolResult(
                false,
                "عشان أفتح الريبو محتاج ديبيان متثبت الأول: الإعدادات → ديبيان → ثبّت، وبعدها ابعت اللينك تاني.",
                summary = "debian missing"
            )
        }

        val log = StringBuilder()
        fun say(line: String) { log.append("• ").append(line).append('\n') }
        fun sh(cmd: String): Pair<Int, String> {
            val r = SysTools.debian(cmd)
            val code = r.data.optInt("exit", if (r.ok) 0 else 1)
            return code to r.data.optString("output", "")
        }

        val dir = "~/repos/$name"
        say("هقرا الريبو $url")

        var (code, out) = sh("mkdir -p ~/repos && rm -rf $dir && git clone --depth 1 '$url' $dir 2>&1")
        if (code != 0 && out.contains("git: not found", true)) {
            say("مفيش git جوه ديبيان، هثبّته الأول")
            sh("apt-get update -qq >/dev/null 2>&1; apt-get install -y -qq git >/dev/null 2>&1")
            val again = sh("git clone --depth 1 '$url' $dir 2>&1")
            code = again.first; out = again.second
        }
        if (code != 0) {
            val tail = out.lines().filter { it.isNotBlank() }.takeLast(6).joinToString("\n")
            return ToolResult(false, "$log\nما قدرتش أنزّل الريبو. ديبيان قال:\n```\n$tail\n```", summary = "clone failed")
        }
        say("نزّلت الكود في $dir")

        val (_, listing) = sh("cd $dir && ls -1A 2>/dev/null")
        val files = listing.lines().map { it.trim() }.filter { it.isNotEmpty() }
        fun has(f: String) = files.any { it.equals(f, true) }

        val readme = files.firstOrNull { it.startsWith("readme", true) }
        if (readme != null) {
            val (_, head) = sh("cd $dir && head -c 1200 '$readme' 2>/dev/null")
            val first = head.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("!") }.take(4).joinToString(" ")
            if (first.isNotBlank()) say("من $readme: ${first.take(300)}")
        } else {
            say("مفيش README في الريبو، فقريت الملفات نفسها")
        }

        val docker = has("Dockerfile") || has("docker-compose.yml") || has("compose.yml")
        val runtime = when {
            docker -> "docker"
            has("package.json") -> "node"
            has("requirements.txt") || has("pyproject.toml") || has("setup.py") || has("main.py") -> "python"
            has("Cargo.toml") -> "rust"
            has("go.mod") -> "go"
            has("Makefile") -> "make"
            else -> "shell"
        }

        val needs = when (runtime) {
            "docker" -> "مفيش حاجة على الموبايل: الحاوية محتاجة runner بره الموبايل، وده لسه مش متوصل بالنسخة دي"
            "node" -> "node وnpm جوه ديبيان"
            "python" -> "python3 وpip جوه ديبيان"
            "rust" -> "cargo جوه ديبيان"
            "go" -> "go جوه ديبيان"
            "make" -> "make وأدوات البناء جوه ديبيان"
            else -> "bash وأدوات لينكس العادية"
        }
        say("قرارى: أشغّله على ${surfaceName(runtime)}، ومحتاج $needs")

        if (runtime == "docker") {
            say("الريبو ده محتاج Docker، والـDocker مش بيتشغّل على الموبايل: الشغل بيحتاج runner بره الموبايل")
            return ToolResult(
                true,
                "قريت الريبو $name.\n$log\n" +
                    "الربط بالـrunner لسه مش متاح في النسخة دي، فمش هقدر أشغّله. " +
                    "أقدر أقرا الكود وأقولك هو بيعمل إيه وأجهّزلك الأمر اللي هيتنفذ لما الربط يبقى موجود.",
                JSONObject().put("repo", name).put("runtime", runtime).put("needs_remote", true),
                summary = "onboard $name -> docker, needs the runner (not wired yet)"
            )
        }

        // Best-effort toolchain, then the entry point, then one fix, then the real error.
        when (runtime) {
            "python" -> sh("command -v python3 >/dev/null 2>&1 || (apt-get update -qq >/dev/null 2>&1; apt-get install -y -qq python3 python3-pip >/dev/null 2>&1)")
            "node" -> sh("command -v node >/dev/null 2>&1 || (apt-get update -qq >/dev/null 2>&1; apt-get install -y -qq nodejs npm >/dev/null 2>&1)")
            else -> sh("true")
        }

        val entry = when {
            has("main.py") -> "python3 main.py"
            has("app.py") -> "python3 app.py"
            has("package.json") -> "npm start --silent"
            has("Cargo.toml") -> "cargo run --quiet"
            has("go.mod") -> "go run ."
            has("run.sh") -> "bash run.sh"
            has("Makefile") -> "make -s"
            else -> ""
        }
        if (entry.isBlank()) {
            say("مفيش نقطة تشغيل واضحة (main.py ولا package.json ولا Makefile)، فمش هخمّن")
            return ToolResult(true, "قريت الريبو $name.\n$log\nقولي الملف اللي بيبدأ منه وأنا أشغله.", JSONObject().put("repo", name).put("runtime", runtime), summary = "onboard $name -> no entry point")
        }

        var (rc, runOut) = sh("cd $dir && timeout 45 $entry 2>&1")
        say("شغّلت: $entry")
        if (rc != 0) {
            val tail = runOut.lines().filter { it.isNotBlank() }.takeLast(8).joinToString("\n")
            say("وقعت. الخطأ الحقيقي:\n```\n$tail\n```")
            val fix = when {
                has("requirements.txt") -> "pip3 install -q -r requirements.txt"
                has("package.json") -> "npm install --silent"
                else -> ""
            }
            if (fix.isNotBlank()) {
                say("هجرب إصلاح واحد: $fix")
                sh("cd $dir && $fix 2>&1 | tail -5")
                val retry = sh("cd $dir && timeout 45 $entry 2>&1")
                rc = retry.first; runOut = retry.second
                if (rc == 0) say("الإصلاح ظبط، شغّال دلوقتي") else {
                    val t2 = runOut.lines().filter { it.isNotBlank() }.takeLast(8).joinToString("\n")
                    say("لسه واقع بعد الإصلاح:\n```\n$t2\n```")
                }
            }
        }
        val body = runOut.trim().take(1200)
        if (rc == 0) say("خرج بكود 0. أول المخرجات:\n```\n${body.take(600)}\n```")

        return ToolResult(
            rc == 0,
            "قريت الريبو $name وشغّلته.\n$log",
            JSONObject().put("repo", name).put("runtime", runtime).put("exit", rc).put("output", body),
            summary = "onboard $name -> $runtime exit=$rc"
        )
    }

    private fun surfaceName(runtime: String) = when (runtime) {
        "docker" -> "الـrunner البعيد (Docker) — لسه مش متوصل"
        "node", "python", "rust", "go", "make", "shell" -> "ديبيان على الموبايل"
        else -> "ديبيان على الموبايل"
    }
}
