package com.soultechnologies.soultermx.mind

import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.tools.Tools
import org.json.JSONArray

/**
 * The prompt and the grammar the small model actually sees. The tool catalogue is
 * generated from the registry, so a tool switched off on the control screen simply
 * stops existing as far as the model is concerned.
 */
object Prompt {

    /** The template the selected base wants. Every turn below is written through it. */
    private val tpl get() = Templates.of(Models.config().templateId)

    private fun systemTurn(body: String): String = tpl.turn("system", body)

    private fun userTurn(body: String): String = tpl.turn("user", body)

    private fun assistantOpen(head: String = ""): String = tpl.open("assistant", head)

    fun system(names: List<String> = Tools.enabledNames()): String {
        val p = Control.active
        val sb = StringBuilder()
        sb.append(p.systemPrompt.trim()).append("\n\n")
        val rules = p.rules.filter { it.isNotBlank() }
        if (rules.isNotEmpty()) {
            sb.append("قواعد:\n")
            rules.forEach { sb.append("- ").append(it).append("\n") }
            sb.append("\n")
        }
        // One JSON object per tool, every argument spelled out with its type and whether it is
        // required, so the model never has to guess a signature.
        sb.append("الأدوات المتاحة كـ JSON:\n")
        for (t in Tools.all) {
            if (t.matcherOnly || t.name !in names) continue
            sb.append("{\"name\":\"").append(t.name).append("\",\"desc\":\"").append(t.desc).append("\"")
            if (t.params.isNotEmpty()) {
                sb.append(",\"args\":{")
                t.params.forEachIndexed { i, pr ->
                    if (i > 0) sb.append(",")
                    sb.append("\"").append(pr.name).append("\":\"")
                        .append(pr.type).append(if (pr.required) " required: " else " optional: ")
                        .append(pr.desc).append("\"")
                }
                sb.append("}")
            }
            sb.append("}\n")
        }
        sb.append(TAIL)
        return sb.toString()
    }

    /** Rules and worked examples. No line here asks the model to talk: the grammar only allows a call. */
    private val TAIL = """
القواعد:
- اختار أداة واحدة بس من القائمة. ممنوع تخترع أداة مش موجودة.
- الوسائط تتبني من كلام أحمد نفسه. الأرقام تتحول لرقم، والأسماء زي ما قالها بالظبط.
- لو الطلب مش محتاج أداة — كلام عادي، رأي، سؤال عن التطبيق، شرح مفهوم، شكوى، أو طلب ناقص مش واضح — رد {"tool":"none","args":{}}.
- متفترضش أداة لمجرد إن فيها كلمة شبه كلمة في الطلب.

أمثلة:
«امسح الواي فاي حواليا» → {"tool":"radio_scan","args":{}}
«اعمل مسح 30 ثانية» → {"tool":"radio_scan","args":{"seconds":30}}
«اللي شايفه دلوقتي» → {"tool":"radio_now","args":{}}
«وريني الأجهزة اللي حوالينا» → {"tool":"radio_devices","args":{}}
«هات تاريخ الشبكات» → {"tool":"radio_network_history","args":{}}
«قارن مع اللي كان قبل 20 دقيقة» → {"tool":"radio_diff","args":{"minutes":20}}
«راقب شبكة اسمها Vodafone» → {"tool":"radio_watch","args":{"ssid":"Vodafone"}}
«اشرح لي شبكة CafeNet» → {"tool":"radio_explain","args":{"target":"CafeNet"}}
«صدّر الشبكات لملف WiGLE» → {"tool":"radio_export","args":{}}
«نفذ ls -la في الديبيان» → {"tool":"debian_run","args":{"command":"ls -la"}}
«شغل pwd في شل الأندرويد» → {"tool":"shell_run","args":{"command":"pwd"}}
«قولي معلومات الجهاز» → {"tool":"device_info","args":{}}
«فيه تطبيق اسمه واتساب؟» → {"tool":"apps_list","args":{"query":"WhatsApp"}}
«وريني ملفات /sdcard» → {"tool":"files_list","args":{"path":"/sdcard"}}
«اقرا /sdcard/notes.txt» → {"tool":"file_read","args":{"path":"/sdcard/notes.txt"}}
«وريني المهارات» → {"tool":"skills_list","args":{}}
«وريني سجل الأفعال» → {"tool":"log_recent","args":{}}
«صباح الخير» → {"tool":"none","args":{}}
«ايه رأيك في الشبكات دي؟» → {"tool":"none","args":{}}
«الواي فاي بيقطع عندي ليه؟» → {"tool":"none","args":{}}
«انت بتشتغل من غير نت؟» → {"tool":"none","args":{}}
"""

    /**
     * Qwen3 opens every answer with a think block. We open and close it ourselves, so the
     * model has nothing to think in and goes straight to the tool call the grammar allows.
     */
    private fun assistantHead(): String =
        if (Models.config().noThink) "\n\n\n\n" else ""

    /** The system prompt, decoded once and reused from the KV snapshot for every command. */
    fun routerPrefix(): String = systemTurn(system()) + tpl.open("user")

    /** Everything that changes per command. */
    fun routerRest(user: String): String =
        user + tpl.turnEnd + "\n" + assistantOpen(assistantHead())

    fun chat(system: String, user: String, assistantPrefix: String = ""): String =
        systemTurn(system) + userTurn(user) + assistantOpen(assistantPrefix)

    fun router(user: String): String = routerPrefix() + routerRest(user)

    fun talker(user: String, toolName: String?, toolResult: String?): String {
        val extra = StringBuilder()
        extra.append("انت بترد على أحمد بالمصري، جمل قصيرة، من غير مقدمات.\n")
        if (toolName != null && toolResult != null) {
            extra.append("نفّذت الأداة ").append(toolName).append(" والنتيجة:\n").append(toolResult.take(1500)).append("\n")
            extra.append("اشرح النتيجة دي في سطرين أو تلاتة، بالأرقام اللي فيها بالظبط.\n")
        }
        return chat(extra.toString(), user)
    }

    /** GBNF: the router may only emit a JSON tool call with a known tool name. */
    fun grammar(names: List<String> = Tools.enabledNames()): String {
        // GBNF literals are syntax, not output: the quotes around the name have to be spelled
        // out, or the model emits a bare word and the call is not JSON at all.
        val quoted = "\"\\\"\""
        val toolRule = if (names.isEmpty()) "$quoted none $quoted" else
            (names + "none").joinToString(" | ") { "$quoted $it $quoted" }
        return """
            root ::= ws "{" ws "\"tool\"" ws ":" ws tool ws "," ws "\"args\"" ws ":" ws obj ws "}" ws
            tool ::= $toolRule
            obj ::= "{" ws (pair (ws "," ws pair)*)? ws "}"
            pair ::= str ws ":" ws val
            val ::= str | num | bool
            bool ::= "true" | "false"
            str ::= "\"" chars "\""
            chars ::= [^"\\]*
            num ::= "-"? [0-9]+ ("." [0-9]+)?
            ws ::= [ \t\n]*
        """.trimIndent()
    }

    /** Pull the JSON object out of whatever the model produced, however chatty it got. */
    fun extractJson(raw: String): String? {
        val start = raw.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inStr = false
        var esc = false
        for (i in start until raw.length) {
            val c = raw[i]
            when {
                esc -> esc = false
                c == '\\' && inStr -> esc = true
                c == '"' -> inStr = !inStr
                !inStr && c == '{' -> depth++
                !inStr && c == '}' -> {
                    depth--
                    if (depth == 0) return raw.substring(start, i + 1)
                }
            }
        }
        return null
    }

    fun stripMarkers(s: String): String {
        var out = s.replace(Regex("<\\|[a-z_]+\\|>"), "")
        if (tpl.roleClose.isNotBlank()) out = out.replace(tpl.roleClose, " ")
        return out.replace(tpl.roleOpen, "").trim()
    }
}
