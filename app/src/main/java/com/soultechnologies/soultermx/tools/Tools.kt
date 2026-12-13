package com.soultechnologies.soultermx.tools

import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.mind.Txt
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
    /** The same tool name in English, for the running line and the reference page. */
    val titleEn: String = "",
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

    /**
     * The registry, generated from [ToolManifest]. Nothing here is hand-kept: add a tool to the
     * manifest and it appears in the prompt, the grammar, the control screen and this list.
     */
    val all: List<ToolSpec> = ToolManifest.all.map { t ->
        ToolSpec(
            name = t.name,
            titleAr = t.titleAr,
            desc = t.doesEn,
            params = t.params.map { Param(it.name, it.type, it.ar, it.required) },
            writes = t.writes,
            matcherOnly = t.matcherOnly,
            titleEn = t.titleEn,
        )
    }

    fun spec(name: String): ToolSpec? = all.firstOrNull { it.name == name }

    /**
     * The names the model may emit, for a given idea of which tools are switched on. Pure on
     * purpose: the rule that matcher-only tools never reach the prompt is what keeps the
     * measured grammar and prompt exactly what the acceptance battery was scored against.
     */
    fun modelNames(enabled: (String) -> Boolean): List<String> =
        ToolManifest.all.filter { enabled(it.name) && !it.matcherOnly }.map { it.name }

    /** Names the model is allowed to emit, after the control screen has had its say. */
    fun enabledNames(): List<String> = modelNames { Control.toolEnabled(it) }

    /**
     * Run one tool. Every call lands in the action log with its arguments and result,
     * whether it worked or not, so he can always see what the mind actually did.
     */
    fun execute(name: String, args: JSONObject, via: String = ""): ToolResult {
        val spec = spec(name)
        if (spec == null) {
            val r = ToolResult(false, Txt.t("There is no tool called \"$name\".", "مفيش أداة اسمها «$name»."), summary = "unknown tool")
            MindDb.addAction(name, args.toString(), false, r.summary)
            return r
        }
        if (!Control.toolEnabled(name)) {
            val r = ToolResult(
                false,
                Txt.t("The tool \"${spec.titleEn}\" is switched off in the current profile.", "أداة «${spec.titleAr}» مقفولة في البروفايل الحالي."),
                summary = "tool disabled by profile",
            )
            MindDb.addAction(name, args.toString(), false, r.summary)
            return r
        }
        // A repeated read inside the same turn is answered from the cache instead of walking the
        // system again. The hit is written to the action log like any other call, marked as one.
        val key = ToolCache.key(name, args)
        ToolCache.get(name, key)?.let { hit ->
            MindDb.addAction(name, args.toString(), hit.ok, "[cached] " + hit.summary.ifBlank { hit.ar.take(180) })
            return hit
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
                "calc" -> {
                    val v = Daily.calc(args.optString("expr", ""))
                    if (v == null) ToolResult(false, "التعبير مش مفهوم: " + args.optString("expr", ""), summary = "bad expression")
                    else ToolResult(true, "النتيجة: " + if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString())
                }
                "hash_text" -> {
                    val text = args.optString("text", "")
                    if (text.isBlank()) ToolResult(false, "مفيش نص", summary = "empty text")
                    else ToolResult(true, args.optString("alg", "sha256").lowercase() + ": " + Daily.hashText(text, args.optString("alg", "sha256")))
                }
                "net_probe" -> {
                    val host = args.optString("host", "").trim()
                    if (host.isBlank()) ToolResult(false, "اكتب اسم أو عنوان", summary = "no host")
                    else when (args.optString("mode", "dns").lowercase()) {
                        "tcp" -> {
                            val ms = Daily.tcpPing(host, args.optInt("port", 443))
                            if (ms == null) ToolResult(false, "مفيش رد من $host", summary = "no answer")
                            else ToolResult(true, "$host رد في $ms مللي")
                        }
                        "scan" -> {
                            val ports = listOf(21, 22, 23, 25, 53, 80, 110, 143, 443, 445, 3306, 3389, 8080, 8443)
                            val open = Daily.portScan(host, ports)
                            ToolResult(true, if (open.isEmpty()) "مفيش بورت مفتوح من ${ports.size} على $host" else "مفتوح على $host: " + open.joinToString(", "))
                        }
                        else -> {
                            val ips = Daily.dnsLookup(host)
                            if (ips.isEmpty()) ToolResult(false, "مفيش نتيجة DNS لـ$host", summary = "no dns")
                            else ToolResult(true, "$host: " + ips.joinToString(", "))
                        }
                    }
                }
                "whois_lookup" -> {
                    val q = args.optString("query", "").trim()
                    if (q.isBlank()) ToolResult(false, "اكتب دومين", summary = "no query")
                    else {
                        val text = Daily.whois(q)
                        if (text.isBlank()) ToolResult(false, "مفيش رد من whois", summary = "no whois reply")
                        else ToolResult(true, text.take(1500))
                    }
                }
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
                // Off-phone Docker work. Both ask for a tap like everything else, and neither
                // returns an empty result: a job that is still running comes back as its job id.
                "remote_run" -> com.soultechnologies.soultermx.runner.RemoteRunner.run(args)
                "remote_result" -> com.soultechnologies.soultermx.runner.RemoteRunner.result(args)
                else -> ToolResult(false, Txt.t("The tool \"$name\" is not wired.", "الأداة «$name» مش موصولة."), summary = "not wired")
            }
        } catch (t: Throwable) {
            com.soultechnologies.soultermx.Diag.error("Tool", "أداة $name وقعت", t)
            ToolResult(
                false,
                Txt.t(
                    "The tool \"${spec.titleEn}\" broke: ${t.message ?: t.javaClass.simpleName}",
                    "الأداة «${spec.titleAr}» وقعت: ${t.message ?: t.javaClass.simpleName}",
                ),
                summary = "exception",
            )
        }
        // Only an answer worth repeating is kept: a failure is the model's to fix, not something to
        // hand back to it five seconds later as if it were the state of the phone.
        if (result.ok) ToolCache.put(name, key, result)
        // via says who chose the call: the Arabic matcher or the model. A model call with no
        // matching intent shows up here, in the log he can read.
        val note = if (via.isBlank()) "" else "[$via] "
        MindDb.addAction(name, args.toString(), result.ok, note + result.summary.ifBlank { result.ar.take(180) })
        return result
    }
}
