package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.Escalate
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The bigger model, against a fake service.
 *
 * What is being pinned here is not that a happy path works. It is that the app can tell him the
 * difference between a key that was refused, a model id that no longer exists, a rate limit and a
 * dead server, and that nothing at all happens when there is no key or no network. A failure that
 * comes back as one vague sentence is a failure he cannot act on.
 */
class EscalateTest {

    private class Fake(vararg script: Escalate.Reply) : Escalate.Transport {
        val sent = mutableListOf<Pair<String, String?>>()
        val urls = mutableListOf<String>()
        val headers = mutableListOf<Map<String, String>>()
        private val queue = ArrayDeque(script.toList())
        private var last: Escalate.Reply? = null

        override fun send(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): Escalate.Reply {
            sent.add(method to body)
            urls.add(url)
            this.headers.add(headers)
            if (queue.isNotEmpty()) last = queue.removeFirst()
            return last ?: Escalate.Reply(0, "no scripted reply")
        }
    }

    private fun ok(text: String): String {
        val o = JSONObject()
        val choice = JSONObject()
        val msg = JSONObject().put("role", "assistant").put("content", text)
        choice.put("message", msg)
        o.put("choices", JSONArray().put(choice))
        return o.toString()
    }

    @Before
    fun setUp() {
        Escalate.transport = Fake(Escalate.Reply(200, ok("تمام")))
        Escalate.keyProvider = { "nvapi-test" }
        Escalate.networkUp = { true }
        // A fresh floor with no gap, so these tests are about the sentences and not about timing.
        Escalate.floor = Escalate.Floor(minGapMs = 0, perHour = 1000)
    }

    @After
    fun tearDown() {
        Escalate.transport = Fake(Escalate.Reply(200, ok("تمام")))
        Escalate.keyProvider = { "" }
        Escalate.networkUp = { false }
        Escalate.floor = Escalate.Floor()
    }

    @Test
    fun `a good answer comes back with its text and the model that gave it`() = runBlocking {
        Escalate.transport = Fake(Escalate.Reply(200, ok("الجواب من الموديل الكبير")))
        val r = Escalate.ask("إيه الفرق بين الواي فاي 2.4 و5؟")
        assertTrue(r is Escalate.Outcome.Ok)
        r as Escalate.Outcome.Ok
        assertEquals("الجواب من الموديل الكبير", r.text)
        assertEquals(Escalate.model, r.model)
    }

    @Test
    fun `only the question is sent, and the request carries nothing else`() = runBlocking {
        val fake = Fake(Escalate.Reply(200, ok("تمام")))
        Escalate.transport = fake
        Escalate.ask("سؤال واحد بس")
        assertEquals(1, fake.sent.size)
        val (method, body) = fake.sent.first()
        assertEquals("POST", method)
        val json = JSONObject(body!!)
        val messages = json.getJSONArray("messages")
        // One system line that says nothing about him, and his question. No history, no tools,
        // no terminal transcript, no scan results.
        assertEquals(2, messages.length())
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertEquals("سؤال واحد بس", messages.getJSONObject(1).getString("content"))
        assertFalse(body.contains("soultermx"))
        assertTrue(fake.headers.first()["Authorization"] == "Bearer nvapi-test")
    }

    @Test
    fun `no key means nothing is sent`() = runBlocking {
        Escalate.keyProvider = { "" }
        val fake = Fake(Escalate.Reply(200, ok("تمام")))
        Escalate.transport = fake
        val r = Escalate.ask("سؤال")
        assertTrue(r is Escalate.Outcome.Failed)
        assertEquals("مفيش مفتاح محفوظ.", (r as Escalate.Outcome.Failed).why)
        assertEquals(0, fake.sent.size)
    }

    @Test
    fun `no network means nothing is sent`() = runBlocking {
        Escalate.networkUp = { false }
        val fake = Fake(Escalate.Reply(200, ok("تمام")))
        Escalate.transport = fake
        val r = Escalate.ask("سؤال")
        assertEquals("مفيش نت دلوقتي.", (r as Escalate.Outcome.Failed).why)
        assertEquals(0, fake.sent.size)
    }

    @Test
    fun `a refused key says so and names the status`() = runBlocking {
        Escalate.transport = Fake(Escalate.Reply(401, "{\"error\":\"unauthorized\"}"))
        val r = Escalate.ask("سؤال") as Escalate.Outcome.Failed
        assertTrue(r.why.contains("401"))
    }

    @Test
    fun `a retired model id is named, not swallowed`() = runBlocking {
        Escalate.transport = Fake(Escalate.Reply(404, "{\"error\":\"not found\"}"))
        val r = Escalate.ask("سؤال") as Escalate.Outcome.Failed
        assertTrue(r.why.contains(Escalate.model))
        assertTrue(r.why.contains("404"))
    }

    @Test
    fun `a rate limit without a usable wait is reported as a rate limit`() = runBlocking {
        Escalate.transport = Fake(Escalate.Reply(429, "{}", retryAfter = 0))
        val r = Escalate.ask("سؤال") as Escalate.Outcome.Failed
        assertTrue(r.why.contains("429"))
    }

    @Test
    fun `a server error is reported with its status`() = runBlocking {
        Escalate.transport = Fake(Escalate.Reply(503, "{}"))
        val r = Escalate.ask("سؤال") as Escalate.Outcome.Failed
        assertTrue(r.why.contains("503"))
    }

    @Test
    fun `a request that never reached the service says that`() = runBlocking {
        Escalate.transport = Fake(Escalate.Reply(0, "timeout"))
        val r = Escalate.ask("سؤال") as Escalate.Outcome.Failed
        assertEquals("مش عارف أوصل لنفيديا.", r.why)
    }

    @Test
    fun `an empty answer is a failure, not a blank line in the conversation`() = runBlocking {
        Escalate.transport = Fake(Escalate.Reply(200, ok("   ")))
        val r = Escalate.ask("سؤال")
        assertTrue(r is Escalate.Outcome.Failed)
    }

    @Test
    fun `the answer parser takes the text out of an OpenAI reply`() {
        assertEquals("مرحبا", Escalate.parseAnswer(ok("  مرحبا  ")))
        assertEquals("نص", Escalate.parseAnswer(ok("<|im_end|>نص<|im_end|>")))
        assertEquals("بعد التفكير", Escalate.parseAnswer(ok("\u003cthink\u003eسأفكر…\u003c/think\u003eبعد التفكير")))
        assertEquals("", Escalate.parseAnswer(ok("\u003cthink\u003eسأفكر…   ")))
        assertEquals("", Escalate.parseAnswer("not json at all"))
        assertEquals("", Escalate.parseAnswer("{}"))
    }

    @Test
    fun `the floor keeps two calls apart and stops at twenty an hour`() {
        val f = Escalate.Floor(minGapMs = 3_000, perHour = 20)
        val t0 = 1_000_000_000_000L
        assertTrue(f.mayTry(t0))
        f.note(t0)
        assertFalse("the same second must not fire twice", f.mayTry(t0 + 1_000))
        var allowed = 0
        for (i in 1..25) {
            val now = t0 + i * 4_000L
            if (f.mayTry(now)) {
                allowed++
                f.note(now)
            }
        }
        // nineteen more fit under the twenty-an-hour cap, and the rest are refused
        assertEquals(19, allowed)
        // an hour later the window has moved on and it may fire again
        assertTrue(f.mayTry(t0 + 3_700_000L))
    }
}
