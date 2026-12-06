package com.soultechnologies.soultermx.mind

/** Thin JNI surface over llama.cpp. One model, one context, CPU only. */
object LlamaCpp {

    init { System.loadLibrary("soulmind") }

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

    fun version(): String = runCatching { nativeVersion() }.getOrDefault("?")
}
