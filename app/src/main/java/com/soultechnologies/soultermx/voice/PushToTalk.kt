package com.soultechnologies.soultermx.voice

import android.content.Context
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.soultechnologies.soultermx.Diag

/**
 * Hold the mic, talk, let go.
 *
 * One recogniser for the session instead of one per press: creating one costs about a second on
 * this phone, and the press itself is the wait. It is created on the main thread, which is where
 * the framework insists on, and every callback here arrives on that same thread.
 *
 * This is the platform's own recogniser, not a cloud one: it runs against the on-device Arabic
 * pack when one is installed, and [available] is false when no recogniser is installed at all, so
 * the mic can fall back to the old "speak, then confirm" dialog.
 */
object PushToTalk {

    private var rec: SpeechRecognizer? = null
    private var onText: ((String) -> Unit)? = null
    private var onFail: ((String) -> Unit)? = null
    private var listening = false

    fun available(ctx: Context): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(ctx) }.getOrDefault(false)

    fun start(ctx: Context, onText: (String) -> Unit, onFail: (String) -> Unit) {
        this.onText = onText
        this.onFail = onFail
        val r = rec ?: runCatching { SpeechRecognizer.createSpeechRecognizer(ctx.applicationContext) }.getOrNull()
        if (r == null) {
            Diag.log("Voice", "مفيش محرك كلام للضغط والتكلم")
            onFail("مش متاح")
            return
        }
        rec = r
        r.setRecognitionListener(listener)
        listening = true
        val intent = Voice.recognizerIntent().apply {
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        runCatching { r.startListening(intent) }.onFailure {
            listening = false
            Diag.error("Voice", "الميكروفون مش عايز يفتح", it)
            onFail("المايك مقفول")
        }
    }

    /** The finger came up: stop listening and wait for the transcript. */
    fun stop() {
        if (listening) runCatching { rec?.stopListening() }
    }

    /** The gesture was cancelled: throw the audio away and say nothing. */
    fun cancel() {
        listening = false
        runCatching { rec?.cancel() }
    }

    /** The screen is gone. The next press builds a fresh recogniser. */
    fun release() {
        listening = false
        runCatching { rec?.destroy() }
        rec = null
        onText = null
        onFail = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onError(error: Int) {
            listening = false
            val why = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "مسمعتش"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "المايك مقفول"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "محتاج نت"
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "مشغول"
                else -> "فشل"
            }
            Diag.log("Voice", "الضغط والتكلم رجع خطأ $error")
            onFail?.invoke(why)
        }

        override fun onResults(results: Bundle?) {
            listening = false
            val said = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (said.isNullOrBlank()) onFail?.invoke("مسمعتش") else onText?.invoke(said)
        }
    }
}
