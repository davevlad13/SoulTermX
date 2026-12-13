package com.soultechnologies.soultermx.runner

import com.soultechnologies.soultermx.mind.Txt
import com.soultechnologies.soultermx.tools.ToolResult
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.UUID

/** One HTTP exchange, small enough to fake in a test and real enough for GitHub. */
data class Reply(val code: Int, val body: String, val headers: Map<String, String> = emptyMap())

/** The one thing the runner needs from the network, behind a seam so tests never touch it. */
fun interface Transport {
    fun send(method: String, url: String, headers: Map<String, String>, body: String?): Reply
}

/**
 * The real transport. Only ever used off the UI thread: every tool call already runs there, because
 * the Debian and shell tools block for seconds at a time.
 */
object UrlTransport : Transport {
    override fun send(method: String, url: String, headers: Map<String, String>, body: String?): Reply {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            val seen = HashMap<String, String>()
            for ((k, v) in c.headerFields) if (k != null) seen[k.lowercase()] = v?.firstOrNull() ?: ""
            Reply(code, text, seen)
        } finally {
            c.disconnect()
        }
    }
}

/**
 * Docker work that cannot run on the phone.
 *
 * [run] dispatches one command to the workflow in SoulTermX-Runner and reads the result file it
 * publishes; [result] reads that file again for a job an earlier call left running. The contract is
 * docs/remote-exec-contract.md.
 *
 * Every failure path returns a sentence the mind can act on and a short summary for the action log.
 * Nothing here returns an empty result, and nothing waits forever: the caller gets a job id back
 * instead of a hang.
 */
object RemoteRunner {

    const val OWNER_REPO = "soul-technologies/SoulTermX-Runner"
    const val WORKFLOW = "remote-exec.yml"
    const val API = "https://api.github.com"
    const val CAP = 1500
    const val DEFAULT_IMAGE = "ubuntu:24.04"
    const val DEFAULT_TIMEOUT = 300

    /** How long a dispatch waits for its own answer before handing back the job id. */
    const val RUN_WINDOW_MS = 45_000L

    /** How long a later check waits before saying it is still running. */
    const val RESULT_WINDOW_MS = 15_000L

    const val POLL_MS = 4_000L

    /** Replaced in tests. */
    var transport: Transport = UrlTransport
    var token: () -> String = { RemoteToken.current() }
    var sleep: (Long) -> Unit = { Thread.sleep(it) }
    var now: () -> Long = { System.currentTimeMillis() }

    fun run(args: JSONObject): ToolResult {
        val command = args.optString("command", "").trim()
        if (command.isEmpty()) {
            return ToolResult(
                false,
                Txt.t("There is no command to send to the runner.", "مفيش أمر أبعته للـrunner."),
                summary = "no command",
            )
        }
        val tok = token().trim()
        if (tok.isEmpty()) return noToken()
        val image = args.optString("image", DEFAULT_IMAGE).ifBlank { DEFAULT_IMAGE }
        val timeout = args.optInt("timeout_seconds", DEFAULT_TIMEOUT).coerceIn(1, 1800)
        val job = UUID.randomUUID().toString()
        val body = JSONObject()
            .put("ref", "main")
            .put(
                "inputs",
                JSONObject()
                    .put("job_id", job)
                    .put("command", command)
                    .put("timeout_seconds", timeout.toString())
                    .put("image", image),
            )
            .toString()
        val reply = try {
            transport.send(
                "POST",
                "$API/repos/$OWNER_REPO/actions/workflows/$WORKFLOW/dispatches",
                headers(tok),
                body,
            )
        } catch (e: IOException) {
            return noNetwork()
        }
        when {
            reply.code == 204 -> Unit
            reply.code == 401 -> return refused()
            reply.code == 403 && reply.headers["x-ratelimit-remaining"] == "0" -> return limited()
            else -> return ToolResult(
                false,
                Txt.t(
                    "The runner refused the dispatch (HTTP ${reply.code}).",
                    "الـrunner رفض الطلب (كود ${reply.code}).",
                ),
                JSONObject().put("http", reply.code),
                "dispatch rejected ${reply.code}",
            )
        }
        return read(job, tok, RUN_WINDOW_MS)
    }

    fun result(args: JSONObject): ToolResult {
        val job = args.optString("job_id", "").trim()
        if (job.isEmpty()) {
            return ToolResult(
                false,
                Txt.t("There is no job id to check.", "مفيش رقم شغل أتأكد منه."),
                summary = "no job id",
            )
        }
        val tok = token().trim()
        if (tok.isEmpty()) return noToken()
        return read(job, tok, RESULT_WINDOW_MS)
    }

    /**
     * Read the result file until it appears or the window closes.
     *
     * A 404 is the normal answer while the container runs, so it is not an error. A 5xx is treated
     * the same way: the file may still be written. Everything else that is not a result is a
     * sentence for the mind.
     */
    private fun read(job: String, tok: String, windowMs: Long): ToolResult {
        val start = now()
        while (true) {
            val reply = try {
                transport.send(
                    "GET",
                    "$API/repos/$OWNER_REPO/contents/results/$job.json?ref=results",
                    headers(tok),
                    null,
                )
            } catch (e: IOException) {
                return noNetwork()
            }
            when {
                reply.code == 200 -> return parse(job, reply.body)
                reply.code == 404 -> Unit
                reply.code == 401 -> return refused()
                reply.code == 403 && reply.headers["x-ratelimit-remaining"] == "0" -> return limited()
                reply.code in 500..599 -> Unit
                else -> return ToolResult(
                    false,
                    Txt.t(
                        "GitHub answered HTTP ${reply.code} for the result of job $job.",
                        "GitHub رد بكود ${reply.code} على نتيجة الشغل $job.",
                    ),
                    JSONObject().put("job_id", job).put("http", reply.code),
                    "result http ${reply.code}",
                )
            }
            if (now() - start + POLL_MS > windowMs) return outOfTime(job, tok, start)
            sleep(POLL_MS)
        }
    }

    /**
     * Out of patience, and there are two different truths here.
     *
     * Either the job is still running, which is normal for a Docker build, or the workflow itself
     * ended without publishing anything, which is a real failure and must not be reported as
     * "still running" forever. The runs list tells them apart, and it is asked once, at the end.
     */
    private fun outOfTime(job: String, tok: String, since: Long): ToolResult {
        val reply = try {
            transport.send(
                "GET",
                "$API/repos/$OWNER_REPO/actions/workflows/$WORKFLOW/runs?event=workflow_dispatch&per_page=5",
                headers(tok),
                null,
            )
        } catch (e: IOException) {
            return stillRunning(job)
        }
        if (reply.code != 200) return stillRunning(job)
        val runs = runCatching { JSONObject(reply.body).optJSONArray("workflow_runs") }.getOrNull()
            ?: return stillRunning(job)
        var newest: JSONObject? = null
        for (i in 0 until runs.length()) {
            val run = runs.optJSONObject(i) ?: continue
            val created = runCatching {
                java.time.Instant.parse(run.optString("created_at")).toEpochMilli()
            }.getOrNull() ?: continue
            if (created >= since) {
                newest = run
                break
            }
        }
        val run = newest ?: return stillRunning(job)
        if (run.optString("status") != "completed") return stillRunning(job)
        if (run.optString("conclusion") == "success") return stillRunning(job)
        val url = run.optString("html_url", "")
        return ToolResult(
            false,
            Txt.t(
                "The run behind job $job ended without publishing a result (${run.optString("conclusion")}). $url",
                "الشغل $job خلص على الـrunner من غير ما ينشر نتيجة (${run.optString("conclusion")}). $url",
            ),
            JSONObject().put("job_id", job).put("run_url", url),
            "run failed without a result",
        )
    }

    private fun parse(job: String, body: String): ToolResult {
        val envelope = runCatching { JSONObject(body) }.getOrNull() ?: return malformed(job)
        val encoded = envelope.optString("content", "").replace("\n", "").trim()
        if (encoded.isEmpty()) return malformed(job)
        val text = runCatching {
            String(Base64.getDecoder().decode(encoded), Charsets.UTF_8)
        }.getOrNull() ?: return malformed(job)
        val res = runCatching { JSONObject(text) }.getOrNull() ?: return malformed(job)

        val exit = res.optInt("exit_code", -1)
        val timedOut = res.optBoolean("timed_out", false)
        val out = res.optString("stdout", "").trim()
        val err = res.optString("stderr", "").trim()
        val head = Txt.t("exit code $exit", "كود الخروج $exit") +
            if (timedOut) Txt.t(", timed out", "، وقّف بالمدة") else ""
        val bodyText = StringBuilder(head)
        if (out.isNotEmpty()) bodyText.append("\n").append(cap(out))
        if (err.isNotEmpty()) bodyText.append("\n").append(cap(err))
        val data = JSONObject().put("job_id", job).put("exit_code", exit).put("timed_out", timedOut)
        res.optString("run_url", "").let { if (it.isNotEmpty()) data.put("run_url", it) }
        res.optString("error", "").let { if (it.isNotEmpty()) data.put("error", it) }
        return ToolResult(exit == 0 && !timedOut, bodyText.toString(), data, "exit $exit")
    }

    /** One noisy build must not swallow the context the mind is working in. */
    private fun cap(text: String): String =
        if (text.length <= CAP) text else text.take(CAP) + Txt.t(" …(cut)", " …(اتقطع)")

    private fun headers(tok: String) = mapOf(
        "Authorization" to "Bearer $tok",
        "Accept" to "application/vnd.github+json",
        "X-GitHub-Api-Version" to "2022-11-28",
        "Content-Type" to "application/json",
    )

    private fun noToken() = ToolResult(
        false,
        Txt.t(
            "No GitHub token is set, so nothing can be sent to the runner.",
            "مفيش توكن GitHub متظبط، فمش هقدر أبعت حاجة للـrunner.",
        ),
        summary = "no token",
    )

    private fun refused() = ToolResult(
        false,
        Txt.t(
            "GitHub refused the token. Nothing else will be sent.",
            "GitHub رفض التوكن. مش هبعت حاجة تانية.",
        ),
        summary = "token refused",
    )

    private fun limited() = ToolResult(
        false,
        Txt.t(
            "GitHub is rate limiting us right now. Try again in a few minutes.",
            "GitHub واقفلي الطلبات مؤقتاً. جرّب تاني بعد شوية.",
        ),
        summary = "rate limited",
    )

    private fun noNetwork() = ToolResult(
        false,
        Txt.t(
            "No connection, so the runner was not reached.",
            "مفيش نت، فمقدرتش أوصل للـrunner.",
        ),
        summary = "no network",
    )

    private fun malformed(job: String) = ToolResult(
        false,
        Txt.t(
            "The result for job $job came back unreadable.",
            "نتيجة الشغل $job رجعت بايظة، مش عارف أقراها.",
        ),
        JSONObject().put("job_id", job),
        "malformed result",
    )

    private fun stillRunning(job: String) = ToolResult(
        false,
        Txt.t(
            "Job $job is still running on the runner. Ask again with that id instead of starting over.",
            "الشغل $job لسه بيجري على الـrunner. اسأل عليه تاني بالرقم ده بدل ما تبدأ من الأول.",
        ),
        JSONObject().put("job_id", job).put("state", "running"),
        "still running $job",
    )
}
