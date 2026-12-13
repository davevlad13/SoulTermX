package com.soultechnologies.soultermx.mind

import java.io.File

/**
 * Item 6: search his own logs and notes locally, and put the matching passages in front of him.
 *
 * A small BM25 over chunks of plain text: no model, no network, no embeddings. It reads files he
 * already has on the phone (the app's own logs folder, the SoulTermX folder on the card, and any
 * notes he dropped there), scores the chunks against his words, and returns the best few with their
 * source path so he can see where an answer came from.
 */
object Retrieval {

    data class Chunk(val source: String, val text: String, val score: Double)

    private const val CHUNK = 500
    private const val OVERLAP = 80
    private const val MAX_FILES = 400
    private const val MAX_BYTES = 2_000_000

    /** Splits a long text into overlapping chunks, on whitespace where possible. */
    fun chunk(text: String, size: Int = CHUNK, overlap: Int = OVERLAP): List<String> {
        if (text.isBlank()) return emptyList()
        if (text.length <= size) return listOf(text)
        val out = ArrayList<String>()
        var at = 0
        while (at < text.length) {
            val end = minOf(at + size, text.length)
            out.add(text.substring(at, end))
            if (end == text.length) break
            at = maxOf(end - overlap, at + 1)
        }
        return out
    }

    fun tokens(s: String): List<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{N}_]+")).filter { it.length > 1 }

    /** BM25 over the chunks. Simple, deterministic, and good enough for a few hundred passages. */
    fun search(chunks: List<Pair<String, String>>, query: String, limit: Int = 8): List<Chunk> {
        if (chunks.isEmpty() || query.isBlank()) return emptyList()
        val q = tokens(query).distinct()
        if (q.isEmpty()) return emptyList()
        val docs = chunks.map { (src, text) -> tokens(text) to (src to text) }
        val n = docs.size.toDouble()
        val avg = docs.sumOf { it.first.size }.toDouble() / n
        val k1 = 1.4
        val b = 0.75
        val df = HashMap<String, Int>()
        for ((toks, _) in docs) for (t in q) if (toks.contains(t)) df[t] = (df[t] ?: 0) + 1
        val scored = docs.map { (toks, pair) ->
            var score = 0.0
            for (t in q) {
                val f = toks.count { it == t }.toDouble()
                if (f == 0.0) continue
                val idf = Math.log(1 + (n - (df[t] ?: 0) + 0.5) / ((df[t] ?: 0) + 0.5))
                score += idf * (f * (k1 + 1)) / (f + k1 * (1 - b + b * toks.size / avg))
            }
            Chunk(pair.first, pair.second, score)
        }
        return scored.filter { it.score > 0 }.sortedByDescending { it.score }.take(limit)
    }

    /** Every readable text file under the given roots, capped so a big card cannot stall the phone. */
    fun files(roots: List<File>): List<File> {
        val out = ArrayList<File>()
        var bytes = 0L
        for (root in roots) {
            if (!root.exists()) continue
            root.walkTopDown()
                .onEnter { it == root || !it.name.startsWith(".") }
                .filter { it.isFile && it.length() < 512 * 1024 }
                .filter { it.extension.lowercase() in setOf("txt", "log", "md", "json", "csv") }
                .forEach {
                    if (out.size >= MAX_FILES || bytes >= MAX_BYTES) return@forEach
                    out.add(it); bytes += it.length()
                }
        }
        return out
    }

    fun index(roots: List<File>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (f in files(roots)) {
            val text = runCatching { f.readText() }.getOrNull() ?: continue
            for (c in chunk(text)) out.add(f.path to c)
        }
        return out
    }
}
