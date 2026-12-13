package com.soultechnologies.soultermx.tools

/**
 * Items 105 and 106: a named campaign and a pentest profile, which in this app are the same thing.
 *
 * A campaign is a name, an optional target, and the steps he wants to run against it. Steps are
 * commands or screen actions he wrote; nothing here is model-callable, and every step still asks
 * before it runs, with the exact text shown. That is deliberate: a campaign is a checklist, not an
 * autopilot.
 */
object Campaign {

    data class Step(val title: String, val command: String, val debian: Boolean)

    data class Profile(val id: Int, val name: String, val target: String, val steps: List<Step>)

    fun encode(list: List<Profile>): String = list.joinToString("\n\n") { p ->
        buildString {
            append("P|").append(p.id).append('|').append(p.name).append('|').append(p.target).append('\n')
            p.steps.forEach { s ->
                append("S|").append(s.title).append('|').append(if (s.debian) 1 else 0).append('|')
                append(s.command.replace("\n", " ")).append('\n')
            }
        }
    }.trim()

    fun decode(text: String): List<Profile> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<Profile>()
        var current: Profile? = null
        for (line in text.split("\n")) {
            if (line.startsWith("P|")) {
                current?.let { out.add(it) }
                val p = line.split("|", limit = 4)
                if (p.size < 4) { current = null; continue }
                current = Profile(p[1].toIntOrNull() ?: 0, p[2], p[3], emptyList())
            } else if (line.startsWith("S|") && current != null) {
                val p = line.split("|", limit = 4)
                if (p.size == 4) current = current.copy(steps = current.steps + Step(p[1], p[3], p[2] == "1"))
            }
        }
        current?.let { out.add(it) }
        return out
    }

    /** The step line the confirm shows, verbatim, with what kind of shell it will run in. */
    fun describe(s: Step): String = (if (s.debian) "ديبيان: " else "أندرويد: ") + s.command
}
