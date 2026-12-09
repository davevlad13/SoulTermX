package com.soultechnologies.soultermx.corpus

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Search across the command lines of every tool in the library, not just their names.
 *
 * The library list only knows a tool's name and description, so "kerberos" could not find
 * `impacket` even though eight of its commands print that word. This reads the entries and returns
 * the lines that match, which is what he is actually looking for when he searches a library of
 * commands.
 *
 * Entries are read as raw text first and parsed only when the text matches, so a query costs 342
 * small asset reads and a handful of parses, not 342 JSON parses.
 */
object CmdSearch {

    data class Hit(val i: Int, val id: String, val title: String, val lines: List<String>)

    const val MAX_LINES = 5
    const val MAX_TOOLS = 30

    /** The lines of one entry that carry the needle: examples, subcommand lines, and options. */
    fun lines(entry: JSONObject, needle: String, max: Int = MAX_LINES): List<String> {
        val q = needle.trim().lowercase()
        if (q.isEmpty() || max <= 0) return emptyList()
        val out = LinkedHashSet<String>()

        val examples = entry.optJSONArray("e")
        if (examples != null) {
            for (k in 0 until examples.length()) {
                val cmd = examples.optJSONObject(k)?.optString("c").orEmpty().trim()
                if (cmd.isNotEmpty() && cmd.lowercase().contains(q)) out.add(cmd)
                if (out.size >= max) return out.toList()
            }
        }

        val modes = entry.optJSONArray("m")
        if (modes != null) {
            for (k in 0 until modes.length()) {
                val rec = modes.optJSONObject(k) ?: continue
                val base = rec.optString("b").trim()
                if (base.isNotEmpty() && base.lowercase().contains(q)) out.add(base)
                if (out.size >= max) return out.toList()
                val opts = rec.optJSONArray("o") ?: continue
                for (j in 0 until opts.length()) {
                    val pair = opts.optJSONArray(j) ?: continue
                    val desc = pair.optString(1)
                    val flag = Corpus.runnableFlag(pair.optString(0), desc)
                    if (flag.isEmpty()) continue
                    if (flag.lowercase().contains(q) || desc.lowercase().contains(q)) {
                        // A flag on its own is not runnable; the subcommand plus the flag is.
                        out.add(if (base.isEmpty()) flag else "$base $flag")
                    }
                    if (out.size >= max) return out.toList()
                }
            }
        }
        return out.toList()
    }

    /** Every tool with at least one matching line, in library order, capped. */
    suspend fun run(ctx: Context, query: String, maxTools: Int = MAX_TOOLS): List<Hit> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        if (q.length < 2) return@withContext emptyList()
        val out = ArrayList<Hit>()
        for (row in Corpus.rows(ctx)) {
            val text = runCatching {
                ctx.assets.open("corpus/d/${row.i}.json").use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull() ?: continue
            if (!text.lowercase().contains(q)) continue
            val entry = runCatching { JSONObject(text) }.getOrNull() ?: continue
            val lines = lines(entry, q)
            if (lines.isEmpty()) continue
            out.add(Hit(row.i, row.id, row.title, lines))
            if (out.size >= maxTools) break
        }
        out
    }
}
