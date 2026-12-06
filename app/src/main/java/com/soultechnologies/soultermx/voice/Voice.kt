package com.soultechnologies.soultermx.voice

import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.Env
import java.util.Locale

/**
 * He talks instead of typing. Speech recognition goes through the phone's own
 * recogniser in Egyptian Arabic (offline when the language pack is installed), and
 * answers come back through the system voice. Both are free and on the device.
 */
object Voice {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pending: String? = null

    fun init() {
        if (tts != null) return
        tts = TextToSpeech(Env.app) { code ->
            ttsReady = code == TextToSpeech.SUCCESS
            if (ttsReady) {
                val arabic = Locale("ar", "EG")
                val r = runCatching { tts?.setLanguage(arabic) }.getOrNull()
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    runCatching { tts?.setLanguage(Locale("ar")) }
                }
                runCatching { tts?.setSpeechRate(1.02f) }
                pending?.let { p -> pending = null; speak(p) }
            } else {
                Diag.log("Voice", "محرك الكلام مش متاح على الجهاز")
            }
        }
    }

    fun speak(text: String) {
        val clean = text.replace(Regex("[*_`#>]"), " ").replace(Regex("\\s+"), " ").trim()
        if (clean.isBlank()) return
        if (tts == null) init()
        if (!ttsReady) { pending = clean; return }
        runCatching {
            tts?.speak(clean.take(900), TextToSpeech.QUEUE_FLUSH, null, "soultermx")
        }.onFailure { Diag.error("Voice", "النطق فشل", it) }
    }

    fun stop() { runCatching { tts?.stop() } }

    fun shutdown() {
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    /** The intent the activity launches for push-to-talk. */
    fun recognizerIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
        putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_PROMPT, "اتكلم…")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
    }

    fun available(ctx: Context = Env.app): Boolean =
        ctx.packageManager.queryIntentActivities(recognizerIntent(), 0).isNotEmpty()
}
