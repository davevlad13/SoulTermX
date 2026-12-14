package com.soultechnologies.soultermx.mind

import com.soultechnologies.soultermx.radio.wardrive.Wardrive

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.MindService
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The warm brain: one model loaded, one context, one lock. Loading is slow on a
 * Snapdragon 660 (a cold start reads ~400MB), so the handle is kept alive in a
 * foreground service and only dropped when memory is needed elsewhere.
 */
object Engine {

    var state by mutableStateOf("")        // what the user sees on the status chip
        private set
    var ready by mutableStateOf(false)
        private set
    var tokensPerSec by mutableStateOf(0.0)
        private set
    var loadedFile by mutableStateOf("")
        private set
    var lastLatencyMs by mutableStateOf(0L)
        private set

    /**
     * What the last call actually paid for, straight from the native side: prompt prefill, answer
     * generation, and how many prompt tokens came from the KV cache instead of being decoded.
     */
    data class Stats(
        val prefillMs: Long = 0,
        val genMs: Long = 0,
        val genTokens: Int = 0,
        val reused: Int = 0,
        val decoded: Int = 0,
    ) {
        val tokensPerSec: Double get() = if (genMs <= 0) 0.0 else genTokens * 1000.0 / genMs

        /** The one line the answer card shows. English, like the answers. */
        fun line(): String {
            if (genTokens <= 0 && prefillMs <= 0) return ""
            val sb = StringBuilder()
            // The one request that pays for the prefix is a cold start, not a per-command tax.
            if (reused == 0 && prefillMs > 500) sb.append("cold start · ")
            sb.append("prefill ").append(prefillMs).append(" ms")
            sb.append(" · gen ").append(String.format(java.util.Locale.US, "%.1f", genMs / 1000.0)).append(" s")
            if (genTokens > 0) {
                sb.append(" · ").append(String.format(java.util.Locale.US, "%.1f", tokensPerSec)).append(" tok/s")
                sb.append(" · ").append(genTokens).append(" tok")
            }
            if (reused > 0) sb.append(" · cached ").append(reused)
            // Whether the card was capturing while the model ran. The same question asked with the
            // radio stopped and with it running is the measurement that says whether the slowness
            // is the prompt or the contention, and this line is where it is recorded.
            runCatching { if (Wardrive.running) sb.append(" · radio on") }
            return sb.toString()
        }

        companion object {
            /** The native line: "reused=704 decoded=12 prefix=704 talk=own prefill_ms=820 gen_ms=1400 gen_tokens=42" */
            fun parse(raw: String): Stats? {
                if (raw.isBlank()) return null
                val map = HashMap<String, String>()
                for (part in raw.trim().split(" ")) {
                    val i = part.indexOf('=')
                    if (i > 0) map[part.substring(0, i)] = part.substring(i + 1)
                }
                fun num(k: String): Double = map[k]?.toDoubleOrNull() ?: 0.0
                val st = Stats(
                    prefillMs = num("prefill_ms").toLong(),
                    genMs = num("gen_ms").toLong(),
                    genTokens = num("gen_tokens").toInt(),
                    reused = num("reused").toInt(),
                    decoded = num("decoded").toInt(),
                )
                return if (st.prefillMs == 0L && st.genMs == 0L && st.genTokens == 0) null else st
            }
        }
    }

    var lastStats by mutableStateOf<Stats?>(null)
        private set

    private var turnPrefill = 0L
    private var turnGen = 0L
    private var turnTokens = 0
    private var turnReused = 0
    private var turnDecoded = 0

    /** One request: the router call and the answer call both count towards it. */
    fun beginTurn() {
        turnPrefill = 0; turnGen = 0; turnTokens = 0; turnReused = 0; turnDecoded = 0
    }

    fun turnStats(): Stats =
        Stats(turnPrefill, turnGen, turnTokens, turnReused, turnDecoded)

    private fun record() {
        if (!ready || handle == 0L) return
        val raw = runCatching { LlamaCpp.nativeStats(handle) }.getOrDefault("")
        val stats = Stats.parse(raw) ?: return
        lastStats = stats
        turnPrefill += stats.prefillMs
        turnGen += stats.genMs
        turnTokens += stats.genTokens
        turnReused = maxOf(turnReused, stats.reused)
        turnDecoded += stats.decoded
    }

    private var handle = 0L
    private var ctx = 2048
    private val lock = ReentrantLock()

    /**
     * Where the decoded tool catalogue is kept between sessions. Reading it back is what stops
     * the first command after a cold start from paying for the whole catalogue again.
     */
    private var prefixState = ""

    private fun prefixStatePath(): String {
        if (prefixState.isEmpty()) {
            val dir = File(com.soultechnologies.soultermx.Env.files, "mind")
            runCatching { dir.mkdirs() }
            prefixState = File(dir, "router-prefix.bin").absolutePath
        }
        return prefixState
    }

    fun threads(): Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

    fun load(file: File, nCtx: Int = 4096): Boolean = lock.withLock {
        if (ready && loadedFile == file.path) return true
        unloadLocked()
        state = "بحمّل الموديل… (${file.length() / 1048576} ميجا)"
        MindService.start(com.soultechnologies.soultermx.Env.app, "بحمّل العقل…")
        val t0 = System.currentTimeMillis()
        val h = if (LlamaCpp.available()) {
            runCatching {
                LlamaCpp.nativeLoadModel(file.path, threads(), nCtx)
            }.onFailure { Diag.error("Engine", "تحميل الموديل فشل", it) }.getOrDefault(0L)
        } else {
            0L
        }
        if (h == 0L) {
            state = "الموديل مرفض يتحمّل. جرّب موديل أصغر من الإعدادات."
            ready = false
            return false
        }
        handle = h
        ctx = nCtx
        loadedFile = file.path
        ready = true
        val secs = (System.currentTimeMillis() - t0) / 1000
        // The tool catalogue is the same every session: take it back from disk if it is there.
        val warm = runCatching {
            LlamaCpp.nativeRestorePrefix(h, Prompt.routerPrefix(), prefixStatePath())
        }.getOrDefault(false)
        Diag.log(
            "Engine",
            if (warm) "موديل ${file.name} اتحمّل في ${secs}ث، وكتالوج الأدوات رجع من الكاش"
            else "موديل ${file.name} اتحمّل في ${secs}ث، وكتالوج الأدوات هيتقرا مرة واحدة"
        )
        state = "العقل جاهز · ${file.name.substringBefore("-q")} · ${threads()} خيوط · ${secs}ث"
        MindService.start(com.soultechnologies.soultermx.Env.app, "العقل جاهز")
        true
    }

    fun unload() = lock.withLock { unloadLocked() }

    private fun unloadLocked() {
        if (handle != 0L) {
            runCatching { LlamaCpp.nativeFreeModel(handle) }
            handle = 0L
        }
        ready = false
        loadedFile = ""
        state = ""
    }

    /** Blocking generation. Callers are on a background dispatcher. */
    fun generate(
        prompt: String,
        grammar: String = "",
        maxTokens: Int = 96,
        temp: Float = 0.0f,
        topK: Int = 40,
        topP: Float = 0.9f,
    ): String = lock.withLock {
        if (!ready || handle == 0L) return ""
        val t0 = System.currentTimeMillis()
        val out = runCatching {
            LlamaCpp.nativeGenerate(handle, prompt, grammar, maxTokens, temp, topK, topP, (System.nanoTime() and 0x7fffffff).toInt())
        }.onFailure { Diag.error("Engine", "التوليد فشل", it) }.getOrDefault("")
        val ms = System.currentTimeMillis() - t0
        lastLatencyMs = ms
        val approx = (out.length / 3).coerceAtLeast(1)
        if (ms > 200) tokensPerSec = (approx * 1000.0 / ms.toDouble())
        record()
        out
    }

    /**
     * Generation with a cached prompt prefix: the catalogue is decoded once per session and
     * every command after it pays only for its own sentence. The talker has its own context,
     * so answering a question no longer throws that cache away.
     */
    fun generateSplit(
        prefix: String,
        rest: String,
        grammar: String = "",
        maxTokens: Int = 96,
        temp: Float = 0.0f,
        topK: Int = 40,
        topP: Float = 0.9f,
    ): String = lock.withLock {
        if (!ready || handle == 0L) return ""
        val t0 = System.currentTimeMillis()
        val out = runCatching {
            LlamaCpp.nativeGenerateCached(
                handle, prefix, rest, grammar, maxTokens, temp, topK, topP,
                (System.nanoTime() and 0x7fffffff).toInt(), prefixStatePath()
            )
        }.onFailure { Diag.error("Engine", "التوليد فشل", it) }.getOrDefault("")
        runCatching { Diag.log("Engine", "برومبت " + LlamaCpp.nativeStats(handle)) }
        val ms = System.currentTimeMillis() - t0
        lastLatencyMs = ms
        val approx = (out.length / 3).coerceAtLeast(1)
        if (ms > 200) tokensPerSec = (approx * 1000.0 / ms.toDouble())
        record()
        out
    }

    fun tokens(text: String): Int = if (ready && handle != 0L) runCatching { LlamaCpp.nativeTokenCount(handle, text) }.getOrDefault(0) else 0
}
