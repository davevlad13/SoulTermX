package com.soultechnologies.soultermx.mind

import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.tools.ToolManifest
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
        // Generated from ToolManifest, which is also what generates the grammar below.
        sb.append("الأدوات المتاحة كـ JSON:\n")
        sb.append(catalogue(names))
        sb.append(TAIL)
        return sb.toString()
    }

    /**
     * The catalogue block on its own: one JSON object per tool, every argument spelled out with
     * its type and whether it is required, and one real Egyptian-Arabic example of what should
     * pick it. Pure, so a test can compare it with [grammar] and fail the build if they drift.
     */
    fun catalogue(names: List<String> = Tools.enabledNames()): String =
        ToolManifest.forModel(names).joinToString("") { it.catalogueLine() + "\n" }

    /**
     * Rules the model reads after the catalogue. The per-tool examples are not here any more:
     * each tool line carries its own, so an example can never point at a tool that moved.
     */
    private val TAIL = """
القواعد:
- اختار أداة واحدة بس من القائمة. ممنوع تخترع أداة مش موجودة.
- الوسائط تتبني من كلام أحمد نفسه. الأرقام تتحول لرقم، والأسماء زي ما قالها بالظبط.
- لو الطلب مش محتاج أداة — كلام عادي، رأي، سؤال عن التطبيق، شرح مفهوم، شكوى، أو طلب ناقص مش واضح — رد {"tool":"none","args":{}}.
- متفترضش أداة لمجرد إن فيها كلمة شبه كلمة في الطلب.
- كل أداة ليها مثال في السطر بتاعها: لو كلامه قريب من المثال، دي هي الأداة.
- ديبيان حاجة وشل أندرويد حاجة تانية: لو قال «ديبيان» أو طلب أداة لينكس زي apt أو python أو nmap، دي debian_run. لو قال «شل» أو «أندرويد» أو أمر أندرويد زي pm أو getprop، دي shell_run.

أمثلة على الكلام اللي مش أداة:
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
        // Same manifest as the catalogue above, so the grammar can never allow a tool the prompt
        // does not describe, or describe one the grammar forbids.
        // GBNF literals are syntax, not output: the quotes around the name have to be spelled
        // out, or the model emits a bare word and the call is not JSON at all.
        val quoted = "\"\\\"\""
        val visible = ToolManifest.forModel(names).map { it.name }
        val toolRule = if (visible.isEmpty()) "$quoted none $quoted" else
            (visible + "none").joinToString(" | ") { "$quoted $it $quoted" }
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
