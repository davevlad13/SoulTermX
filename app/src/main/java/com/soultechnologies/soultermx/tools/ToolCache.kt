package com.soultechnologies.soultermx.tools

import org.json.JSONObject

/**
 * Short-lived answers for the reads the mind asks for twice.
 *
 * The model often wants device_info, apps_list or radio_now more than once while it works out what
 * he asked, and on this phone each of those walks the system again for an answer that has not
 * changed in the last few seconds. Only the tools named in [ttlMs] are kept, only for the window
 * they declare, and a hit is logged as a hit, so the action log still says what actually happened.
 *
 * Nothing that runs a command, reads a file he may have just written, or answers from the live
 * radio is cached here. A stale answer to a question about right now is worse than a slow one.
 */
object ToolCache {

    /** How long an answer stays good, per tool. Zero means never cached. */
    fun ttlMs(tool: String): Long = when (tool) {
        // Two of the most expensive reads in the app: a full package list, and a device dump.
        "device_info" -> 15_000
        "apps_list" -> 15_000
        // The radio's current view changes as the card hears things; five seconds is one scan step.
        "radio_now" -> 5_000
        else -> 0
    }

    private class Entry(val at: Long, val result: ToolResult)

    private val entries = HashMap<String, Entry>()

    /** The key a call is stored under: the tool and the arguments it was called with. */
    fun key(tool: String, args: JSONObject): String = tool + "|" + args.toString()

    /** A fresh answer for this call, or null when there is none or it has aged out. */
    @Synchronized
    fun get(tool: String, key: String, now: Long = System.currentTimeMillis()): ToolResult? {
        if (ttlMs(tool) <= 0) return null
        val e = entries[key] ?: return null
        if (now - e.at <= ttlMs(tool)) return e.result
        entries.remove(key)
        return null
    }

    /** Keep one answer. A turn never needs more than a handful, so the map is emptied if it grows. */
    @Synchronized
    fun put(tool: String, key: String, result: ToolResult, now: Long = System.currentTimeMillis()) {
        if (ttlMs(tool) <= 0) return
        if (entries.size > 32) entries.clear()
        entries[key] = Entry(now, result)
    }

    /** Drop everything: the profile changed, or a tool that reads the phone was switched off. */
    @Synchronized
    fun clear() = entries.clear()
}
