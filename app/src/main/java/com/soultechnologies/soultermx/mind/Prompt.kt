package com.soultechnologies.soultermx.mind

import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.tools.CommandManifest
import com.soultechnologies.soultermx.tools.ToolManifest
import com.soultechnologies.soultermx.tools.Tools
import org.json.JSONArray

/**
 * The prompt and the grammar the small model actually sees. The tool catalogue is
 * generated from the registry, so a tool switched off on the control screen simply
 * stops existing as far as the model is concerned.
 *
 * The language here is [MindLang], always English. The interface is Arabic and has its own switch
 * point in [Lang]; nothing on this side may read that, because these prompt bytes are what the
 * fine-tunes train on and what the build checks by hash.
 */
object Prompt {

    /** The template the selected base wants. Every turn below is written through it. */
    private val tpl get() = Templates.of(Models.config().templateId)

    private fun systemTurn(body: String): String = tpl.turn("system", body)

    private fun userTurn(body: String): String = tpl.turn("user", body)

    private fun assistantOpen(head: String = ""): String = tpl.open("assistant", head)

    fun system(
        names: List<String> = Tools.enabledNames(),
        lang: Lang = MindLang.current,
        fullIndex: Boolean = true,
    ): String {
        // A plain JVM run has no phone to read his profile from: fall back to the shipped defaults
        // instead of throwing, so the exact prompt can be exported by this same code path.
        val p = runCatching { Control.active }.getOrNull()
        val en = lang == Lang.EN
        val sb = StringBuilder()
        sb.append(persona(lang)).append("\n\n")
        val rules = p?.rules?.filter { it.isNotBlank() } ?: emptyList()
        if (rules.isNotEmpty()) {
            sb.append(if (en) "Rules:\n" else "قواعد:\n")
            rules.forEach { sb.append("- ").append(it).append("\n") }
            sb.append("\n")
        }
        // Generated from ToolManifest, which is also what generates the grammar below.
        sb.append(if (en) "Available tools as JSON:\n" else "الأدوات المتاحة كـ JSON:\n")
        sb.append(catalogue(names, lang))
        // The command library, compressed: the phrases that map onto real commands on this phone.
        sb.append(if (en) "Commands that work on this phone:\n" else "أوامر شغالة على التليفون ده:\n")
        sb.append(if (fullIndex) CommandManifest.indexFull(names = names) else CommandManifest.index(names = names))
        sb.append(if (en) TAIL_EN else TAIL)
        return sb.toString()
    }

    /**
     * Who the mind is. His own edits always win; the two shipped personas follow the language
     * switch, so flipping to English does not leave an Arabic system prompt behind it.
     */
    private fun persona(lang: Lang): String {
        val stored = runCatching { Control.active.systemPrompt }.getOrNull()?.trim() ?: ""
        val dAr = Control.DEFAULT_PROMPT.trim()
        val dEn = Control.DEFAULT_PROMPT_EN.trim()
        val untouched = stored.isEmpty() || stored == dAr || stored == dEn
        return if (!untouched) stored else if (lang == Lang.EN) dEn else dAr
    }

    /**
     * The catalogue block on its own: one JSON object per tool, every argument spelled out with
     * its type and whether it is required, and one real Egyptian-Arabic example of what should
     * pick it. Pure, so a test can compare it with [grammar] and fail the build if they drift.
     */
    fun catalogue(names: List<String> = Tools.enabledNames(), lang: Lang = MindLang.current): String =
        ToolManifest.forModel(names).joinToString("") { it.catalogueLine(lang) + "\n" }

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

    /** The same rules in English: this is the prompt the model reads in English mode. */
    private val TAIL_EN = """
Rules:
- Pick exactly one tool from the list. Never invent a tool that is not there.
- Build the arguments from what Ahmed said. Numbers become numbers, names stay exactly as he said them.
- If the request needs no tool - ordinary talk, an opinion, a question about the app, explaining a concept, a complaint, or an unclear half request - answer {"tool":"none","args":{}}.
- Never assume a tool just because a word looks like a word in the request.
- Every tool line carries its own example: if what he said is close to the example, that is the tool.
- Debian and the Android shell are two different things: if he says Debian, or asks for a Linux tool like apt, python or nmap, that is debian_run. If he says shell or Android, or asks for an Android command like pm or getprop, that is shell_run.

Things that are not a tool:
"good morning" -> {"tool":"none","args":{}}
"what do you think of these networks?" -> {"tool":"none","args":{}}
"why does my wifi keep dropping?" -> {"tool":"none","args":{}}
"do you work without internet?" -> {"tool":"none","args":{}}
"""

    /**
     * The bytes between the assistant role and the call, and nothing else.
     *
     * A base with no think block at all (Qwen2.5) gets one newline and then the brace, which is
     * exactly what the training harness wrote: `<|im_start|>assistant\n{`. A base that does think
     * (Qwen3) gets a closed think block prefilled so it has nothing to think in and goes straight
     * to the call the grammar allows. The exact bytes are pinned by ModelConfigTest.
     */
    fun assistantPrefix(
        templateId: String = Models.config().templateId,
        noThink: Boolean = Models.config().noThink,
    ): String = Templates.of(templateId).open("assistant", headBytes(noThink))

    /**
     * What a base's head adds after the role's own newline. Pure: no phone and no config, so the
     * exact strings can be pinned by a unit test.
     */
    fun headBytes(noThink: Boolean): String = if (noThink) "" else "\n\n\n\n"

    /** The system prompt, decoded once and reused from the KV snapshot for every command. */
    fun routerPrefix(lang: Lang = MindLang.current, fullIndex: Boolean = true): String =
        systemTurn(system(lang = lang, fullIndex = fullIndex)) + tpl.open("user")

    /** Everything that changes per command. */
    fun routerRest(user: String): String =
        user + tpl.turnEnd + "\n" + assistantPrefix()

    fun chat(system: String, user: String, assistantPrefix: String = ""): String =
        systemTurn(system) + userTurn(user) + assistantOpen(assistantPrefix)

    fun router(user: String): String = routerPrefix() + routerRest(user)

    fun talker(user: String, toolName: String?, toolResult: String?, lang: Lang = MindLang.current): String {
        val extra = StringBuilder()
        if (lang == Lang.EN) {
            extra.append("You are answering Ahmed in English, short sentences, no preamble.\n")
            if (toolName != null && toolResult != null) {
                extra.append("You ran the tool ").append(toolName).append(" and the result was:\n")
                    .append(toolResult.take(1500)).append("\n")
                extra.append("Explain that result in two or three sentences, with the exact numbers in it.\n")
            }
        } else {
            extra.append("انت بترد على أحمد بالمصري، جمل قصيرة، من غير مقدمات.\n")
            if (toolName != null && toolResult != null) {
                extra.append("نفّذت الأداة ").append(toolName).append(" والنتيجة:\n").append(toolResult.take(1500)).append("\n")
                extra.append("اشرح النتيجة دي في سطرين أو تلاتة، بالأرقام اللي فيها بالظبط.\n")
            }
        }
        return chat(extra.toString(), user)
    }

    /**
     * The last grammar built, keyed by the exact tool list it was built from.
     *
     * The router asks for the grammar on every command, and the string work over 19 tools is paid
     * again for the same answer every time. The key is the list itself, so a tool switched on or
     * off in the profile rebuilds it and nothing else does; the two fields are written under one
     * lock because the mind builds prompts off the main thread.
     */
    private var grammarKey: List<String> = emptyList()
    private var grammarValue: String = ""

    /** GBNF: the router may only emit a JSON tool call with a known tool name. */
    @Synchronized
    fun grammar(names: List<String> = Tools.enabledNames()): String {
        if (grammarValue.isNotEmpty() && names == grammarKey) return grammarValue
        val built = grammarFor(names)
        grammarKey = names.toList()
        grammarValue = built
        return built
    }

    /** The same grammar, always built from scratch: pure, so a test can hold the cache to it. */
    internal fun grammarFor(names: List<String>): String {
        // Same manifest as the catalogue above, so the grammar can never allow a tool the prompt
        // does not describe, or describe one the grammar forbids.
        // GBNF literals are syntax, not output: the quotes around the name have to be spelled
        // out, or the model emits a bare word and the call is not JSON at all.
        val quoted = "\"\\\"\""
        val offered = ToolManifest.forModel(names)
        val visible = offered.map { it.name }
        val toolRule = if (visible.isEmpty()) "$quoted none $quoted" else
            (visible + "none").joinToString(" | ") { "$quoted $it $quoted" }
        // skill_save takes a nested object as its args. If the grammar cannot express one, the
        // shipped app refuses the correct call and the model is failed by us, not by itself.
        val needsObject = offered.any { t -> t.params.any { it.type == "object" } }
        val valRule = if (needsObject) "val ::= str | num | bool | obj" else "val ::= str | num | bool"
        return """
            root ::= ws "{" ws "\"tool\"" ws ":" ws tool ws "," ws "\"args\"" ws ":" ws obj ws "}" ws
            tool ::= $toolRule
            obj ::= "{" ws (pair (ws "," ws pair)*)? ws "}"
            pair ::= str ws ":" ws val
            $valRule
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
