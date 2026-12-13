package com.soultechnologies.soultermx.tools

import org.json.JSONObject

/**
 * Items 77 and 78: his own one-press commands, and the same thing defined as JSON.
 *
 * An alias is a name and a command line. Nothing here is model-callable: the manifest that the
 * pinned prompt carries stays exactly as it is, and a script only runs when he presses it and
 * confirms the command as it is written.
 */
object Scripts {

    data class Script(val id: Int, val name: String, val command: String, val debian: Boolean)

    fun encode(list: List<Script>): String = list.joinToString("\n") { s ->
        "${s.id}|${s.name}|${if (s.debian) 1 else 0}|${s.command.replace("\n", " ")}"
    }

    fun decode(text: String): List<Script> = text.split("\n").mapNotNull { line ->
        val p = line.split("|", limit = 4)
        if (p.size < 4 || p[1].isBlank() || p[3].isBlank()) null
        else Script(p[0].toIntOrNull() ?: return@mapNotNull null, p[1], p[3], p[2] == "1")
    }

    /**
     * Reads one JSON tool: {"name": "...", "command": "...", "shell": "debian"|"android"}.
     * Returns null with a reason when the object is not usable, so the card can say why.
     */
    fun fromJson(text: String): Pair<Script?, String> = runCatching {
        val o = JSONObject(text)
        val name = o.optString("name").trim()
        val command = o.optString("command").trim()
        if (name.isBlank()) return null to "محتاج name"
        if (command.isBlank()) return null to "محتاج command"
        val shell = o.optString("shell", "debian").lowercase()
        if (shell != "debian" && shell != "android") return null to "shell لازم تكون debian أو android"
        Script((System.currentTimeMillis() and 0x7fffffff).toInt(), name, command, shell == "debian") to ""
    }.getOrElse { null to "JSON مش مفهوم" }
}
