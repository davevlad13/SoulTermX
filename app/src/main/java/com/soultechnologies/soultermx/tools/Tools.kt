package com.soultechnologies.soultermx.tools

import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.memory.MindDb
import org.json.JSONObject

data class Param(val name: String, val type: String, val desc: String, val required: Boolean = false)

data class ToolSpec(
    val name: String,
    val titleAr: String,
    val desc: String,
    val params: List<Param> = emptyList(),
    val writes: Boolean = false,
    /** Chosen by the Arabic matcher only: never offered to the model, so the measured
     *  grammar and prompt stay exactly what the acceptance battery was scored against. */
    val matcherOnly: Boolean = false,
)

data class ToolResult(
    val ok: Boolean,
    val ar: String,
    val data: JSONObject = JSONObject(),
    val summary: String = "",
)

/**
 * The catalogue. Everything the mind can actually do on this phone is a tool in here,
 * the model picks one, and the app runs it. The list is also what the control screen
 * shows him, so he can switch any of them off.
 */
object Tools {

    val all: List<ToolSpec> = listOf(
        ToolSpec(
            "radio_scan", "مسح الراديو",
            "Scan the air and return access points and devices seen. Uses the USB adapter when one is plugged in, otherwise the phone's own radio.",
            listOf(Param("seconds", "int", "كام ثانية يسمع، من 5 لـ 60", false))
        ),
        ToolSpec(
            "radio_now", "اللي شايفه دلوقتي",
            "Return the access points and devices visible right now, freshest first."
        ),
        ToolSpec(
            "radio_devices", "الأجهزة حواليك",
            "Return the client devices around: phones, watches, earbuds, trackers. With the USB adapter these include devices that never joined any network.",
            listOf(Param("limit", "int", "كام جهاز ترجع", false))
        ),
        ToolSpec(
            "radio_network_history", "تاريخ الشبكات",
            "Return access points remembered from earlier sessions with first seen, last seen and how often they were seen.",
            listOf(Param("limit", "int", "كام صف ترجع", false))
        ),
        ToolSpec(
            "radio_device_history", "تاريخ الأجهزة",
            "Return devices remembered from earlier sessions with first seen, last seen and how often.",
            listOf(Param("limit", "int", "كام صف ترجع", false))
        ),
        ToolSpec(
            "radio_diff", "إيه الجديد",
            "Compare now with a moment in the past: what appeared for the first time and what disappeared.",
            listOf(Param("minutes", "int", "ترجع كام دقيقة لورا، الافتراضي 60", false))
        ),
        ToolSpec(
            "radio_watch", "راقب شبكة",
            "Add a network name to the watch list so the app tells him every time it shows up.",
            listOf(Param("ssid", "string", "اسم الشبكة", true)),
            writes = true
        ),
        ToolSpec(
            "radio_explain", "اشرح شبكة أو جهاز",
            "Explain one network or device: name, vendor, first seen, last seen, signal history, whether it looks cloned or suspicious.",
            listOf(Param("target", "string", "اسم الشبكة أو عنوان MAC", true))
        ),
        ToolSpec(
            "radio_export", "تصدير WiGLE",
            "Write the remembered access points to a WiGLE-compatible CSV on the phone and return its path."
        ),
        ToolSpec(
            "repo_onboard", "افتح ريبو",
            "Take a repository link, clone it inside Debian, read the README, work out what it is and where it can run, say that decision and the tools it needs, then run its entry point and show the real error if it breaks.",
            listOf(Param("url", "string", "لينك الريبو على GitHub أو GitLab", true)),
            matcherOnly = true
        ),
        ToolSpec(
            "shell_run", "شل أندرويد",
            "Run a shell command in the app's own Linux environment on the phone and return its output.",
            listOf(Param("command", "string", "الأمر اللي يتنفذ", true)),
            writes = true
        ),
        ToolSpec(
            "debian_run", "شل ديبيان",
            "Run a command inside the Debian environment (bash, apt, python, nmap and the rest) and return its output.",
            listOf(Param("command", "string", "الأمر اللي يتنفذ جوه ديبيان", true)),
            writes = true
        ),
        ToolSpec(
            "device_info", "معلومات الجهاز",
            "Return the phone model, Android version, battery, free memory and free storage."
        ),
        ToolSpec(
            "apps_list", "التطبيقات",
            "List installed apps, optionally filtered by a text query.",
            listOf(Param("query", "string", "كلمة بحث", false))
        ),
        ToolSpec(
            "files_list", "قائمة ملفات",
            "List a directory on the phone.",
            listOf(Param("path", "string", "المسار، الافتراضي /sdcard", false))
        ),
        ToolSpec(
            "file_read", "قراءة ملف",
            "Read the first lines of a text file.",
            listOf(Param("path", "string", "مسار الملف", true), Param("lines", "int", "كام سطر، الافتراضي 80", false))
        ),
        ToolSpec(
            "skills_list", "المهارات",
            "List the skills learned during the nightly pass, with how often each worked and failed."
        ),
        ToolSpec(
            "skill_save", "احفظ مهارة",
            "Save a reusable skill: a name, the tool to call and the arguments to call it with.",
            listOf(Param("name", "string", "اسم عربي قصير للمهارة", true), Param("tool", "string", "اسم الأداة اللي تتنادى", true), Param("args", "object", "وسائط الأداة كـ JSON", false)),
            writes = true
        ),
        ToolSpec(
            "log_recent", "سجل الأفعال",
            "Return the action log: every tool the mind called, with arguments, result and time.",
            listOf(Param("limit", "int", "كام صف ترجع", false))
        ),
    )

    fun spec(name: String): ToolSpec? = all.firstOrNull { it.name == name }

    /**
     * The names the model may emit, for a given idea of which tools are switched on. Pure on
     * purpose: the rule that matcher-only tools never reach the prompt is what keeps the
     * measured grammar and prompt exactly what the acceptance battery was scored against.
     */
    fun modelNames(enabled: (String) -> Boolean): List<String> =
        all.filter { enabled(it.name) && !it.matcherOnly }.map { it.name }

    /** Names the model is allowed to emit, after the control screen has had its say. */
    fun enabledNames(): List<String> = modelNames { Control.toolEnabled(it) }

    /**
     * Run one tool. Every call lands in the action log with its arguments and result,
     * whether it worked or not, so he can always see what the mind actually did.
     */
    fun execute(name: String, args: JSONObject, via: String = ""): ToolResult {
        val spec = spec(name)
        if (spec == null) {
            val r = ToolResult(false, "مفيش أداة اسمها «$name».", summary = "unknown tool")
            MindDb.addAction(name, args.toString(), false, r.summary)
            return r
        }
        if (!Control.toolEnabled(name)) {
            val r = ToolResult(false, "أداة «${spec.titleAr}» مقفولة في البروفايل الحالي.", summary = "tool disabled by profile")
            MindDb.addAction(name, args.toString(), false, r.summary)
            return r
        }
        val result = try {
            when (name) {
                "radio_scan" -> RadioTools.scan(args.optInt("seconds", Control.active.scanSeconds))
                "radio_now" -> RadioTools.now()
                "radio_devices" -> RadioTools.devices(args.optInt("limit", 20))
                "radio_network_history" -> RadioTools.netHistory(args.optInt("limit", 20))
                "radio_device_history" -> RadioTools.deviceHistory(args.optInt("limit", 20))
                "radio_diff" -> RadioTools.diff(args.optInt("minutes", 60))
                "radio_watch" -> RadioTools.watch(args.optString("ssid", ""))
                "radio_explain" -> RadioTools.explain(args.optString("target", ""))
                "radio_export" -> RadioTools.export()
                "repo_onboard" -> RepoTools.onboard(args.optString("url", ""))
                "shell_run" -> SysTools.shell(args.optString("command", ""))
                "debian_run" -> SysTools.debian(args.optString("command", ""))
                "device_info" -> SysTools.deviceInfo()
                "apps_list" -> SysTools.apps(args.optString("query", ""))
                "files_list" -> SysTools.files(args.optString("path", "/sdcard"))
                "file_read" -> SysTools.readFile(args.optString("path", ""), args.optInt("lines", 80))
                "skills_list" -> SelfTools.skills()
                "skill_save" -> {
                    // The grammar allows args to be a nested object or a string; take both.
                    val raw = args.opt("args")
                    val asText = when (raw) {
                        is JSONObject -> raw.toString()
                        is String -> raw
                        else -> "{}"
                    }
                    SelfTools.saveSkill(args.optString("name", ""), args.optString("tool", ""), asText)
                }
                "log_recent" -> SelfTools.log(args.optInt("limit", 15))
                else -> ToolResult(false, "الأداة «$name» مش موصولة.", summary = "not wired")
            }
        } catch (t: Throwable) {
            com.soultechnologies.soultermx.Diag.error("Tool", "أداة $name وقعت", t)
            ToolResult(false, "الأداة «${spec.titleAr}» وقعت: ${t.message ?: t.javaClass.simpleName}", summary = "exception")
        }
        // via says who chose the call: the Arabic matcher or the model. A model call with no
        // matching intent shows up here, in the log he can read.
        val note = if (via.isBlank()) "" else "[$via] "
        MindDb.addAction(name, args.toString(), result.ok, note + result.summary.ifBlank { result.ar.take(180) })
        return result
    }
}
