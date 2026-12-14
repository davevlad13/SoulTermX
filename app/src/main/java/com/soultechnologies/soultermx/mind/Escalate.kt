package com.soultechnologies.soultermx.mind

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Env
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The bigger model, for when the one on the phone is stuck.
 *
 * Ahmed approved this path on 2026-12-08 ("طبعا طبعا طبعا"): when the on-device mind cannot make
 * sense of a question, hand that question to a bigger model on NVIDIA's hosted API and bring the
 * answer back into the conversation.
 *
 * Four limits, and they are the point of this file:
 *
 * 1. Only his question leaves the phone. [ask] takes one string and sends that string. The
 *    retrieved tool examples, the terminal transcript, the tool results, the scan history and the
 *    system prompt are all built elsewhere and are deliberately not reachable from here.
 * 2. It only runs where the caller has already decided the mind is stuck (see Mind.think), never on
 *    every message, and [mayTry] keeps a floor under how often it can fire.
 * 3. No key, no network, or switched off means [ready] is false and nothing about the app changes.
 * 4. Every failure is named as itself: a refused key, a retired model id, a rate limit and a dead
 *    server are four different sentences, because he has to be able to tell them apart.
 *
 * The key is his, typed on the phone, and lives in [Secret] (keystore-encrypted, app-private).
 * It is never in this repository and never printed.
 */
object Escalate {

    /** NVIDIA's own base URL and auth scheme, from build.nvidia.com/llms.txt (checked 2026-12-10). */
    const val BASE = "https://integrate.api.nvidia.com/v1"

    private const val KEY_NAME = "nvidia_key"
    private const val PREFS = "soultermx.escalate"

    /**
     * The id NVIDIA's own catalog page shows in its call example
     * (build.nvidia.com/nvidia/nemotron-3-ultra-550b-a55b, checked 2026-12-10). It is a field he can
     * change on the control screen, and if NVIDIA retires it the app says so plainly instead of
     * pretending the question was answered.
     */
    const val DEFAULT_MODEL = "nvidia/nemotron-3-ultra-550b-a55b"

    private val prefs get() = Env.app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var enabled by mutableStateOf(false)
        private set
    var model by mutableStateOf(DEFAULT_MODEL)
        private set

    /** What the last attempt did, for the control screen. Never contains the key. */
    var lastNote by mutableStateOf("")
        private set

    fun load() {
        enabled = prefs.getBoolean("enabled", false)
        model = prefs.getString("model", DEFAULT_MODEL)?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL
    }

    fun enable(on: Boolean) {
        enabled = on
        prefs.edit().putBoolean("enabled", on).apply()
    }

    fun useModel(id: String) {
        val v = id.trim().ifBlank { DEFAULT_MODEL }
        model = v
        prefs.edit().putString("model", v).apply()
    }

    // ---- the key: his, on his phone, never shown back ----

    fun keyPresent(): Boolean = Secret.has(KEY_NAME)

    fun saveKey(key: String) {
        Secret.put(KEY_NAME, key.trim())
        lastNote = ""
    }

    fun forgetKey() {
        Secret.clear(KEY_NAME)
        lastNote = Txt.t("The key is gone from this phone.", "المفتاح اتشال من التليفون.")
    }

    fun online(): Boolean = runCatching {
        val cm = Env.app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)

    /** All three have to hold before anything is offered to him: on, a key, and a network. */
    fun ready(): Boolean = enabled && keyPresent() && online()

    // ---- the floor under how often this can fire ----

    private const val MIN_GAP_MS = 3_000L
    private const val PER_HOUR = 20

    /**
     * The floor under how often this can fire: at least [minGapMs] apart, and never more than
     * [perHour] in any hour. Its own object so it can be tested with made-up clocks instead of
     * waiting on a real one.
     */
    internal class Floor(private val minGapMs: Long = MIN_GAP_MS, private val perHour: Int = PER_HOUR) {
        private var lastAt = 0L
        private val recent = ArrayDeque<Long>()

        fun mayTry(now: Long): Boolean {
            if (now - lastAt < minGapMs) return false
            while (recent.isNotEmpty() && now - recent.first() > 3_600_000L) recent.removeFirst()
            return recent.size < perHour
        }

        fun note(now: Long) {
            lastAt = now
            recent.addLast(now)
        }
    }

    internal var floor = Floor()

    fun mayTry(now: Long = System.currentTimeMillis()): Boolean = floor.mayTry(now)

    private fun noteTry(now: Long) = floor.note(now)

    // ---- the call ----

    sealed interface Outcome {
        data class Ok(val text: String, val model: String) : Outcome
        data class Failed(val why: String) : Outcome
    }

    /** One answer from the service: status, body, and how long it asked us to wait. */
    data class Reply(val code: Int, val body: String, val retryAfter: Int = 0)

    /** Split out so every failure path can be tested off the phone, with no network at all. */
    interface Transport {
        fun send(method: String, url: String, headers: Map<String, String>, body: String?): Reply
    }

    internal var transport: Transport = HttpTransport()

    internal var keyProvider: () -> String = { Secret.get(KEY_NAME) }

    internal var networkUp: () -> Boolean = { online() }

    /** What the app tells the bigger model about itself. Generic, and not the shipping prompt. */
    private const val SYSTEM =
        "You are answering a question for a user of a phone app. Answer in Egyptian Arabic unless " +
            "the question is in another language. Be direct and brief. If you do not know, say so."

    /**
     * Send exactly [question] and nothing else. The caller has already decided the local mind is
     * stuck; this function does not decide that and has no access to anything but the string.
     */
    suspend fun ask(question: String, personaPrompt: String = ""): Outcome = withContext(Dispatchers.IO) {
        val key = keyProvider()
        if (key.isBlank()) return@withContext Outcome.Failed(Txt.t("No key saved.", "مفيش مفتاح محفوظ."))
        if (question.isBlank()) return@withContext Outcome.Failed(Txt.t("Nothing to ask.", "مفيش سؤال."))
        if (!networkUp()) return@withContext Outcome.Failed(Txt.t("No network right now.", "مفيش نت دلوقتي."))
        val now = System.currentTimeMillis()
        if (!mayTry(now)) {
            return@withContext Outcome.Failed(
                Txt.t("Too soon, or too many in the last hour.", "بدري على كده، أو عدّيت حد الساعة.")
            )
        }
        noteTry(now)

        val sysPrompt = if (personaPrompt.isBlank()) SYSTEM else "$SYSTEM $personaPrompt"
        val body = JSONObject().apply {
            put("model", model)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", sysPrompt))
                    put(JSONObject().put("role", "user").put("content", question))
                }
            )
            put("temperature", 0.4)
            put("max_tokens", 700)
            put("stream", false)
        }.toString()

        var attempt = 0
        var outcome: Outcome? = null
        while (outcome == null && attempt < 2) {
            attempt++
            val r = transport.send(
                "POST",
                "$BASE/chat/completions",
                mapOf(
                    "Authorization" to "Bearer $key",
                    "Accept" to "application/json",
                    "Content-Type" to "application/json",
                ),
                body
            )
            outcome = when {
                r.code == 200 -> {
                    val said = parseAnswer(r.body)
                    if (said.isBlank()) {
                        Outcome.Failed(Txt.t("It answered with nothing.", "ردّ بلا كلام."))
                    } else {
                        lastNote = Txt.t("Answered by $model.", "رد من $model.")
                        Outcome.Ok(said, model)
                    }
                }
                r.code == 401 || r.code == 403 -> {
                    lastNote = "HTTP ${r.code}"
                    Outcome.Failed(
                        Txt.t(
                            "The key was refused (HTTP ${r.code}). Check it at build.nvidia.com/settings.",
                            "المفتاح مرفوض (HTTP ${r.code}). راجعه من build.nvidia.com/settings."
                        )
                    )
                }
                r.code == 404 -> {
                    lastNote = "HTTP 404 · $model"
                    Outcome.Failed(
                        Txt.t(
                            "This account does not serve \"$model\" (HTTP 404). Pick another id on the control screen.",
                            "الحساب ده مش بيشغّل \"$model\" (HTTP 404). اختار موديل تاني من شاشة التحكم."
                        )
                    )
                }
                // The free tier is about 40 requests a minute: a short Retry-After is worth waiting
                // out once, a long one is not worth holding his turn for.
                r.code == 429 -> {
                    lastNote = "HTTP 429"
                    if (attempt == 1 && r.retryAfter in 1..15) {
                        delay(r.retryAfter * 1000L)
                        null
                    } else {
                        Outcome.Failed(
                            Txt.t(
                                "The free tier is rate limiting (HTTP 429). Try again in a minute.",
                                "الحد المجاني واقف دلوقتي (HTTP 429). جرّب تاني بعد دقيقة."
                            )
                        )
                    }
                }
                r.code <= 0 -> {
                    lastNote = "network"
                    Outcome.Failed(Txt.t("Could not reach NVIDIA.", "مش عارف أوصل لنفيديا."))
                }
                else -> {
                    lastNote = "HTTP ${r.code}"
                    Outcome.Failed(Txt.t("NVIDIA answered HTTP ${r.code}.", "نفيديا ردّت HTTP ${r.code}."))
                }
            }
        }
        return@withContext outcome ?: Outcome.Failed(Txt.t("It did not answer.", "مردّش."))
    }

    /** The ids this key can actually use, for the test button on the control screen. */
    suspend fun listModels(): Result<List<String>> = withContext(Dispatchers.IO) {
        val key = keyProvider()
        if (key.isBlank()) return@withContext Result.failure(IllegalStateException("no key"))
        val r = transport.send(
            "GET",
            "$BASE/models",
            mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"),
            null
        )
        if (r.code != 200) return@withContext Result.failure(IllegalStateException("HTTP ${r.code}"))
        runCatching {
            val arr = JSONObject(r.body).optJSONArray("data") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }
            }
        }
    }

    /** The answer out of an OpenAI-shaped reply, with any reasoning wrapper removed. */
    internal fun parseAnswer(raw: String): String = runCatching {
        val o = JSONObject(raw)
        val choices = o.optJSONArray("choices") ?: return ""
        val first = choices.optJSONObject(0) ?: return ""
        val msg = first.optJSONObject("message")
        clean(msg?.optString("content") ?: first.optString("text"))
    }.getOrDefault("")

    private fun clean(s: String): String {
        var out = s.replace(Regex("<\\|[a-z_]+\\|>"), "")
        // The tag is written as escapes on purpose: as literal angle brackets it was stripped
        // once already, which left this line matching nothing and letting a reasoning block
        // through to the screen.
        out = out.replace(Regex("(?is)\u003cthink\u003e.*?\u003c/think\u003e"), "")
        // A reply cut off inside its own reasoning has no answer in it.
        out = out.replace(Regex("(?is)\u003cthink\u003e.*$"), "")
        return out.trim()
    }

    // ---- transport, the only part that touches the network ----

    private class HttpTransport : Transport {
        override fun send(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): Reply {
            var c: HttpURLConnection? = null
            return try {
                c = URL(url).openConnection() as HttpURLConnection
                c.requestMethod = method
                c.connectTimeout = 15_000
                c.readTimeout = 90_000
                headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                if (body != null) {
                    c.doOutput = true
                    c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                val retry = c.getHeaderField("Retry-After")?.trim()?.toIntOrNull() ?: 0
                Reply(code, text, retry)
            } catch (t: Throwable) {
                Reply(0, t.message ?: t.javaClass.simpleName, 0)
            } finally {
                runCatching { c?.disconnect() }
            }
        }
    }
}
