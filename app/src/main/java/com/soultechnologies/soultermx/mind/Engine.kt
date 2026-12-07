package com.soultechnologies.soultermx.mind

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

    fun load(file: File, nCtx: Int = 2048): Boolean = lock.withLock {
        if (ready && loadedFile == file.path) return true
        unloadLocked()
        state = "بحمّل الموديل… (${file.length() / 1048576} ميجا)"
        MindService.start(com.soultechnologies.soultermx.Env.app, "بحمّل العقل…")
        val t0 = System.currentTimeMillis()
        val h = runCatching {
            LlamaCpp.nativeLoadModel(file.path, threads(), nCtx)
        }.onFailure { Diag.error("Engine", "تحميل الموديل فشل", it) }.getOrDefault(0L)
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
        out
    }

    fun tokens(text: String): Int = if (ready && handle != 0L) runCatching { LlamaCpp.nativeTokenCount(handle, text) }.getOrDefault(0) else 0
}
