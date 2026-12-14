package com.soultechnologies.soultermx.mind

/** Thin JNI surface over llama.cpp. One model, two contexts (router and talker), CPU only. */
object LlamaCpp {

    private var loaded = false

    fun available(): Boolean = runCatching {
        if (!loaded) {
            System.loadLibrary("soulmind")
            loaded = true
        }
        true
    }.getOrDefault(false)

    external fun nativeVersion(): String
    external fun nativeLoadModel(path: String, threads: Int, nCtx: Int): Long
    external fun nativeFreeModel(handle: Long)
    external fun nativeTokenCount(handle: Long, text: String): Int
    external fun nativeGenerate(
        handle: Long,
        prompt: String,
        grammar: String,
        maxTokens: Int,
        temp: Float,
        topK: Int,
        topP: Float,
        seed: Int,
    ): String

    /**
     * Same generation, but the constant prefix of the prompt (the tool catalogue) is decoded
     * once and reused from the KV cache, so a command only pays for its own words.
     * statePath keeps that decoded prefix on disk between sessions; "" disables it.
     */
    external fun nativeGenerateCached(
        handle: Long,
        prefix: String,
        rest: String,
        grammar: String,
        maxTokens: Int,
        temp: Float,
        topK: Int,
        topP: Float,
        seed: Int,
        statePath: String,
    ): String

    /** Warm the cached catalogue from the copy on disk, right after the model loads. */
    external fun nativeRestorePrefix(handle: Long, prefix: String, statePath: String): Boolean

    /** "reused=704 decoded=12 prefix=704 talk=own" — what the last call actually paid for. */
    external fun nativeStats(handle: Long): String

    fun version(): String = if (available()) runCatching { nativeVersion() }.getOrDefault("?") else "?"
}
