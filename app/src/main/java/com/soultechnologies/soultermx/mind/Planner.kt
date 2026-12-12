package com.soultechnologies.soultermx.mind

/**
 * Item 1: a planner that splits a request into steps, locally.
 *
 * This is deliberately not a prompt change. The pinned prompt and the tool catalogue the model sees
 * stay exactly as they are; the planner reads his sentence, splits it where the sentence itself
 * splits, and hands back a checklist he runs one line at a time through the same chat he already
 * uses. Nothing is sent anywhere by the planner itself.
 */
object Planner {

    data class Step(val index: Int, val text: String)

    private val splitters = listOf(
        Regex("\\s+ثم\\s+"), Regex("\\s+بعد كده\\s+"), Regex("\\s+بعدين\\s+"),
        Regex("\\s+وبعدها\\s+"), Regex("\\s+then\\s+", RegexOption.IGNORE_CASE),
        Regex("\\s*;\\s*"), Regex("\\s*\\n\\s*"),
    )

    /** Splits on the words the sentence itself uses to sequence things, and on numbering. */
    fun plan(request: String): List<Step> {
        var text = request.trim()
        if (text.isEmpty()) return emptyList()
        for (re in splitters) text = re.replace(text, "\n")
        val parts = text.split("\n")
            .map { it.trim().trimStart('-', '*', '•').trim() }
            .map { it.replace(Regex("^\\d+[.)]\\s*"), "") }
            .filter { it.isNotEmpty() }
        // A single clause is a single step: inventing steps would be worse than one honest line.
        return parts.mapIndexed { i, s -> Step(i + 1, s) }
    }

    fun isMulti(request: String): Boolean = plan(request).size > 1

    /** The line the card shows for a step, so he can send it as it is. */
    fun line(s: Step): String = "${s.index}. ${s.text}"
}
