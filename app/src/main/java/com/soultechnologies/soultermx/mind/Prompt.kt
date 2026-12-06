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

    private const val IM_START = "<|im_start|>"
    private const val IM_END = "<|im_end|>"

    fun system(): String {
        val p = Control.active
        val sb = StringBuilder()
        sb.append(p.systemPrompt.trim()).append("\n\n")
        val rules = p.rules.filter { it.isNotBlank() }
        if (rules.isNotEmpty()) {
            sb.append("قواعد:\n")
            rules.forEach { sb.append("- ").append(it).append("\n") }
            sb.append("\n")
        }
        sb.append("الأدوات المتاحة (اختار واحدة بس):\n")
        for (t in Tools.all) {
            if (!Control.toolEnabled(t.name)) continue
            sb.append("- ").append(t.name).append(": ").append(t.desc)
            if (t.params.isNotEmpty()) {
                sb.append(" args: {")
                sb.append(t.params.joinToString(", ") { "${it.name}:${it.type}${if (it.required) "!" else ""}" })
                sb.append("}")
            }
            sb.append("\n")
        }
        sb.append(
            "\nلو الطلب محتاج أداة، رد بجيسون بس بالشكل ده ومفيش أي كلام تاني:\n" +
                "{\"tool\":\"اسم_الأداة\",\"args\":{\"اسم_الوسيط\":\"القيمة\"}}\n" +
                "لو مفيش أداة مناسبة، رد بـ{\"tool\":\"none\",\"args\":{}}.\n" +
                "أمثلة:\n" +
                "«امسح الواي فاي حواليا» → {\"tool\":\"radio_scan\",\"args\":{\"seconds\":\"15\"}}\n" +
                "«اللي شايفه دلوقتي» → {\"tool\":\"radio_now\",\"args\":{}}\n" +
                "«راقب شبكة اسمعا Vodafone» → {\"tool\":\"radio_watch\",\"args\":{\"ssid\":\"Vodafone\"}}\n" +
                "«نفذ ls في الديبيان» → {\"tool\":\"debian_run\",\"args\":{\"command\":\"ls -la\"}}\n" +
                "«ايه رأيك في الشبكات دي» → {\"tool\":\"none\",\"args\":{}}\n"
        )
        return sb.toString()
    }

    /**
     * Qwen3 opens every answer with a think block. We open and close it ourselves, so the
     * model has nothing to think in and goes straight to the tool call the grammar allows.
     */
    private fun assistantHead(): String =
        if (Models.spec(Models.selected)?.noThink == true) "\n\n\n\n" else ""

    /** The system prompt, decoded once and reused from a KV snapshot for every command. */
    fun routerPrefix(): String =
        IM_START + "system\n" + system() + IM_END + "\n" + IM_START + "user\n"

    /** Everything that changes per command. */
    fun routerRest(user: String): String =
        user + IM_END + "\n" + IM_START + "assistant\n" + assistantHead()

    fun chat(system: String, user: String, assistantPrefix: String = ""): String {
        val sb = StringBuilder()
        sb.append(IM_START).append("system\n").append(system).append(IM_END).append("\n")
        sb.append(IM_START).append("user\n").append(user).append(IM_END).append("\n")
        sb.append(IM_START).append("assistant\n").append(assistantPrefix)
        return sb.toString()
    }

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
    fun grammar(): String {
        val names = Tools.enabledNames()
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

    fun stripMarkers(s: String): String = s
        .replace(IM_END, "")
        .replace(IM_START, "")
        .replace(Regex("<\\|[a-z_]+\\|>"), "")
        .trim()
}
