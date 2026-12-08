package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.runner.RemoteRunner
import com.soultechnologies.soultermx.runner.Reply
import com.soultechnologies.soultermx.runner.Transport
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.Base64

/**
 * The off-phone runner, against a fake network.
 *
 * What matters here is not that a happy path works, it is that every way the network can let him
 * down comes back as a short sentence the mind can act on, with the job id when there is one. A
 * tool that returns nothing, or waits forever, is worse than one that fails.
 */
class RemoteRunnerTest {

    private class Fake(vararg script: Reply) : Transport {
        val calls = mutableListOf<Pair<String, String>>()
        val bodies = mutableListOf<String?>()
        private val queue = ArrayDeque(script.toList())
        private var last: Reply? = null
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): Reply {
            calls += method to url
            bodies += body
            assertTrue("the token must travel as a bearer header", headers["Authorization"] == "Bearer test-token")
            last = if (queue.isNotEmpty()) queue.removeFirst() else last
            return last ?: throw IOException("the fake ran out of replies")
        }
    }

    private var clock = 0L

    private class Down : Transport {
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): Reply =
            throw IOException("no route to host")
    }

    private fun resultFile(json: String): Reply {
        val b64 = Base64.getEncoder().encodeToString(json.toByteArray())
        return Reply(200, JSONObject().put("content", b64).put("encoding", "base64").toString())
    }

    @Before
    fun wire() {
        RemoteRunner.transport = Down()
        RemoteRunner.token = { "test-token" }
        // The fake network answers instantly, so the clock has to move with the sleeps or the poll
        // loop never reaches its deadline and spins until the heap runs out.
        clock = 0L
        RemoteRunner.sleep = { ms -> clock += ms }
        RemoteRunner.now = { clock }
    }

    @After
    fun unwire() {
        RemoteRunner.transport = com.soultechnologies.soultermx.runner.UrlTransport
        RemoteRunner.token = { com.soultechnologies.soultermx.runner.RemoteToken.current() }
        RemoteRunner.sleep = { Thread.sleep(it) }
        RemoteRunner.now = { System.currentTimeMillis() }
    }

    @Test
    fun `no token means nothing is sent`() {
        RemoteRunner.token = { "" }
        val r = RemoteRunner.run(JSONObject().put("command", "uname -a"))
        assertFalse(r.ok)
        assertEquals("no token", r.summary)
    }

    @Test
    fun `a refused token says so and stops`() {
        val fake = Fake(Reply(401, "{}"))
        RemoteRunner.transport = fake
        val r = RemoteRunner.run(JSONObject().put("command", "uname -a"))
        assertEquals("token refused", r.summary)
        assertEquals("one dispatch only", 1, fake.calls.size)
    }

    @Test
    fun `a rate limit is not retried into`() {
        val fake = Fake(Reply(403, "{}", mapOf("x-ratelimit-remaining" to "0")))
        RemoteRunner.transport = fake
        val r = RemoteRunner.run(JSONObject().put("command", "uname -a"))
        assertEquals("rate limited", r.summary)
        assertEquals(1, fake.calls.size)
    }

    @Test
    fun `no network is a sentence, not a crash`() {
        RemoteRunner.transport = Down()
        val r = RemoteRunner.run(JSONObject().put("command", "uname -a"))
        assertEquals("no network", r.summary)
    }

    @Test
    fun `a rejected dispatch carries the code`() {
        RemoteRunner.transport = Fake(Reply(422, "{}"))
        val r = RemoteRunner.run(JSONObject().put("command", "uname -a"))
        assertEquals("dispatch rejected 422", r.summary)
        assertEquals(422, r.data.optInt("http"))
    }

    @Test
    fun `a job that has not published yet comes back as its id`() {
        val fake = Fake(Reply(204, ""), Reply(404, "{}"))
        RemoteRunner.transport = fake
        val r = RemoteRunner.run(JSONObject().put("command", "uname -a"))
        assertFalse(r.ok)
        val job = r.data.optString("job_id")
        assertTrue("a job id must come back so the mind can ask again", job.length >= 8)
        assertTrue(r.summary.startsWith("still running"))
        assertEquals("the result is read by the same job id", true, fake.calls[1].second.endsWith("/results/$job.json?ref=results"))
        assertTrue("the dispatch body carries that id", fake.bodies[0]!!.contains(job))
    }

    @Test
    fun `a finished job returns its exit code and output`() {
        val done = """{"exit_code":0,"timed_out":false,"stdout":"Linux box 6.1","stderr":"","run_url":"https://github.com/x"}"""
        RemoteRunner.transport = Fake(Reply(204, ""), resultFile(done))
        val r = RemoteRunner.run(JSONObject().put("command", "uname -a"))
        assertTrue(r.ok)
        assertEquals(0, r.data.optInt("exit_code"))
        assertTrue(r.ar.contains("Linux box 6.1"))
    }

    @Test
    fun `a failing exit code is not a success`() {
        val done = """{"exit_code":2,"timed_out":false,"stdout":"","stderr":"no such file"}"""
        RemoteRunner.transport = Fake(Reply(204, ""), resultFile(done))
        val r = RemoteRunner.run(JSONObject().put("command", "cat nope"))
        assertFalse(r.ok)
        assertEquals(2, r.data.optInt("exit_code"))
        assertTrue(r.ar.contains("no such file"))
    }

    @Test
    fun `output is capped so one noisy build cannot swallow the context`() {
        val long = "x".repeat(RemoteRunner.CAP * 3)
        val done = JSONObject().put("exit_code", 0).put("stdout", long).put("stderr", "").toString()
        RemoteRunner.transport = Fake(Reply(204, ""), resultFile(done))
        val r = RemoteRunner.run(JSONObject().put("command", "make"))
        assertTrue("capped", r.ar.length < RemoteRunner.CAP + 200)
    }

    @Test
    fun `an unreadable result says so instead of guessing`() {
        RemoteRunner.transport = Fake(Reply(204, ""), Reply(200, JSONObject().put("content", "!!!not base64!!!").toString()))
        val r = RemoteRunner.run(JSONObject().put("command", "make"))
        assertEquals("malformed result", r.summary)
    }

    @Test
    fun `checking a job needs its id`() {
        val r = RemoteRunner.result(JSONObject())
        assertEquals("no job id", r.summary)
    }

    @Test
    fun `checking a finished job works without dispatching anything`() {
        val done = """{"exit_code":0,"timed_out":false,"stdout":"done","stderr":""}"""
        val fake = Fake(resultFile(done))
        RemoteRunner.transport = fake
        val r = RemoteRunner.result(JSONObject().put("job_id", "3f9c1d7a"))
        assertTrue(r.ok)
        assertEquals("no dispatch on a check", 1, fake.calls.size)
        assertEquals("GET", fake.calls[0].first)
    }

    @Test
    fun `a job still running after the window hands back its id, not a hang`() {
        var clock = 0L
        RemoteRunner.now = { clock }
        RemoteRunner.sleep = { clock += 30_000L }
        val fake = Fake(Reply(204, ""), Reply(404, "{}"), Reply(404, "{}"), Reply(404, "{}"), Reply(200, """{"workflow_runs":[]}"""))
        RemoteRunner.transport = fake
        val r = RemoteRunner.run(JSONObject().put("command", "docker build ."))
        assertTrue(r.summary.startsWith("still running"))
        assertTrue(r.data.optString("job_id").isNotEmpty())
    }

    @Test
    fun `a transient server error is waited out, not reported as a failure`() {
        val done = """{"exit_code":0,"timed_out":false,"stdout":"ok","stderr":""}"""
        var clock = 0L
        RemoteRunner.now = { clock }
        RemoteRunner.sleep = { clock += 1_000L }
        RemoteRunner.transport = Fake(Reply(204, ""), Reply(500, "{}"), resultFile(done))
        val r = RemoteRunner.run(JSONObject().put("command", "make"))
        assertTrue(r.ok)
    }

    @Test
    fun `a run that dies without publishing is a failure, not still running`() {
        var clock = 0L
        RemoteRunner.now = { clock }
        RemoteRunner.sleep = { clock += 30_000L }
        val runs = """{"workflow_runs":[{"status":"completed","conclusion":"failure","created_at":"1970-01-01T00:00:01Z","html_url":"https://github.com/x/runs/1"}]}"""
        RemoteRunner.transport = Fake(
            Reply(204, ""), Reply(404, "{}"), Reply(404, "{}"), Reply(404, "{}"), Reply(200, runs),
        )
        val r = RemoteRunner.run(JSONObject().put("command", "docker build ."))
        assertEquals("run failed without a result", r.summary)
        assertTrue(r.ar.contains("https://github.com/x/runs/1"))
    }
}
