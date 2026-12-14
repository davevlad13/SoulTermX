package com.soultechnologies.soultermx.mind

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.control.narrates
import com.soultechnologies.soultermx.control.speaks
import com.soultechnologies.soultermx.corpus.Retrieval
import com.soultechnologies.soultermx.memory.MindDb
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.memory.Msg
import com.soultechnologies.soultermx.mind.Lang
import com.soultechnologies.soultermx.mind.Txt
import com.soultechnologies.soultermx.tools.CommandSafety
import com.soultechnologies.soultermx.tools.TapGate
import com.soultechnologies.soultermx.tools.ToolResult
import com.soultechnologies.soultermx.tools.Verdict
import com.soultechnologies.soultermx.tools.Tools
import com.soultechnologies.soultermx.voice.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The loop that makes it a mind rather than a chat: he says something, a tool runs on
 * the phone, the result comes back, and he gets an answer in Egyptian Arabic.
 */
object Mind {

    data class Line(
        val role: String,
        val text: String,
        val tool: String = "",
        val ts: Long = System.currentTimeMillis(),
        /** The latency line for this answer: prefill, generation, tokens per second. */
        val stats: String = "",
        /** Set when the answer came from somewhere other than the mind on this phone. */
        val via: String = "",
    )

    val lines = mutableStateListOf<Line>()
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var streamingText by mutableStateOf("")
        private set
    var lastTool by mutableStateOf("")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loaded = false
    private var currentWorkspaceId = "default"

    private const val HISTORY_TURNS = 6
    private const val HISTORY_KEEP = 200

    fun loadHistory() {
        if (loaded) return
        loaded = true
        runCatching { Workspaces.load() }
        currentWorkspaceId = Workspaces.activeId
        if (currentWorkspaceId == "default") {
            runCatching { MindDb.pruneMessages(HISTORY_KEEP) }
            val rows = MindDb.messages(HISTORY_KEEP)
            lines.clear()
            rows.forEach { lines.add(Line(it.role, it.text, ts = it.ts)) }
        } else {
            lines.clear()
            lines.addAll(Workspaces.loadChat(currentWorkspaceId))
        }
    }

    fun switchWorkspace(id: String) {
        if (currentWorkspaceId == id) return
        if (currentWorkspaceId != "default") {
            Workspaces.saveChat(currentWorkspaceId, lines.toList())
        }
        currentWorkspaceId = id
        lines.clear()
        if (id == "default") {
            val rows = MindDb.messages(HISTORY_KEEP)
            rows.forEach { lines.add(Line(it.role, it.text, ts = it.ts)) }
        } else {
            lines.addAll(Workspaces.loadChat(id))
        }
    }

    fun clearHistory() {
        if (currentWorkspaceId == "default") {
            MindDb.clearMessages()
        } else {
            Workspaces.saveChat(currentWorkspaceId, emptyList())
        }
        lines.clear()
    }

    /**
     * The last few exchanges, written for the talker only.
     *
     * The router is deliberately not given this: it was scored on one utterance and keeps the
     * prompt it was trained on, byte for byte. The talker is the prose writer, and prose without
     * the previous line repeats itself, so the previous turns go in front of his sentence in the
     * same slot the command library already uses. Pure, so a test can pin the shape.
     */
    internal fun talkHistory(rows: List<Pair<String, String>>, en: Boolean, turns: Int = HISTORY_TURNS): String {
        val kept = rows.takeLast(turns).filter { it.second.isNotBlank() }
        if (kept.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append(if (en) "Earlier in this conversation:\n" else "آخر الكلام في المحادثة دي:\n")
        for ((role, text) in kept) {
            val line = text.trim().replace('\n', ' ').take(300)
            val who = if (role == "user") (if (en) "Ahmed" else "أحمد") else (if (en) "You" else "انت")
            sb.append("- ").append(who).append(": ").append(line).append("\n")
        }
        return sb.append("\n").toString()
    }

    /** The block for the turn being answered: every line before the one he just sent. */
    private fun talkHistoryForTurn(): String {
        val before = lines.toList().dropLast(1).map { it.role to it.text }
        return talkHistory(before, MindLang.current == Lang.EN)
    }

    fun ask(text: String, speak: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty() || busy) return
        append("user", clean)
        busy = true
        status = ""
        streamingText = ""
        Engine.beginTurn()
        scope.launch {
            try {
                turnVia = ""
                val answer = think(clean)
                val stats = Engine.turnStats().line()
                val via = turnVia
                streamReply(answer)
                withContext(Dispatchers.Main) {
                    streamingText = ""
                    append("assistant", answer, stats = stats, via = via)
                    if (speaks(speak, Control.active.silentMode)) Voice.speak(answer)
                }
            } catch (t: Throwable) {
                Diag.error("Mind", "الدورة وقعت", t)
                withContext(Dispatchers.Main) {
                    streamingText = ""
                    append(
                        "assistant",
                        Txt.t("Something broke while I ran it: ", "حصلت مشكلة وأنا بنفذ: ") +
                            (t.message ?: t.javaClass.simpleName)
                    )
                }
            } finally {
                withContext(Dispatchers.Main) { busy = false; status = ""; streamingText = "" }
            }
        }
    }

    suspend fun executeMissionStep(stepText: String): String {
        val clean = stepText.trim()
        if (clean.isEmpty()) return "خطوة فاضية."
        withContext(Dispatchers.Main) {
            append("user", "▶ خطوة: $clean")
            busy = true
            status = "بنفّذ خطوة من الخطة…"
        }
        return try {
            turnVia = ""
            val answer = think(clean)
            val stats = Engine.turnStats().line()
            val via = turnVia
            withContext(Dispatchers.Main) {
                append("assistant", answer, stats = stats, via = via)
            }
            answer
        } finally {
            withContext(Dispatchers.Main) { busy = false; status = "" }
        }
    }

    private suspend fun streamReply(full: String) {
        if (full.length <= 40) return
        val words = full.split(' ')
        if (words.size <= 4) return
        val step = (words.size / 14).coerceAtLeast(2)
        val sb = StringBuilder()
        for (i in words.indices) {
            if (i > 0) sb.append(' ')
            sb.append(words[i])
            if (i % step == 0 || i == words.lastIndex) {
                val snap = sb.toString()
                withContext(Dispatchers.Main) { streamingText = snap }
                kotlinx.coroutines.delay(14)
            }
        }
    }

    /** A command waiting for one tap: what the model picked, what kind of thing it is, and safety explanation. */
    data class Pending(
        val tool: String,
        val command: String,
        val verdict: Verdict,
        val impact: String = "",
        val dryRunCmd: String? = null,
    )

    var pending by mutableStateOf<Pending?>(null)
        private set

    private var gate: CompletableDeferred<Boolean>? = null

    /**
     * A question about to leave the phone. Separate from [Pending], which is a command: this one is
     * a disclosure, so the card shows the exact text that would be sent and nothing is sent unless
     * he taps.
     */
    data class PendingSend(val text: String, val model: String)

    var pendingSend by mutableStateOf<PendingSend?>(null)
        private set

    private var sendGate: CompletableDeferred<Boolean>? = null

    fun approveSend(send: Boolean) {
        sendGate?.complete(send)
        sendGate = null
        pendingSend = null
    }

    /** The label under an answer that came from the bigger model, empty for a local one. */
    private var turnVia: String = ""

    /** He tapped. Run it, or drop it and say so in the log. */
    fun approve(run: Boolean) {
        gate?.complete(run)
        gate = null
        pending = null
    }

    /**
     * Bring the model up the first time a turn actually needs it.
     *
     * The app used to read the weights off disk the moment it opened, whether he asked anything or
     * not: a slow start, and a warm model sitting in the RAM of a 2 GB phone for nothing. With the
     * profile's "keep the model loaded" switch off, nothing is read until a question needs the
     * model, and this is where that happens. The background service is started by Engine.load
     * itself, so nothing else about the load changes.
     */
    private suspend fun ensureModel(): Boolean {
        if (Engine.ready) return true
        status = Txt.t("Loading the mind for the first time…", "بحمّل العقل أول مرة…")
        return withContext(Dispatchers.IO) {
            runCatching {
                val spec = Models.spec(Models.selected)
                val file = Models.ensure(spec) ?: return@runCatching false
                Engine.load(file, spec?.ctx ?: 2048)
            }.getOrDefault(false)
        }
    }

    private suspend fun think(text: String): String {
        // 0) an APK installs on the phone; it does not run inside Debian. Say that plainly
        // instead of trying to execute one.
        if (com.soultechnologies.soultermx.tools.RepoTools.isApkLink(text)) {
            return Txt.t(
                com.soultechnologies.soultermx.tools.RepoTools.apkLineEn,
                com.soultechnologies.soultermx.tools.RepoTools.apkLine
            )
        }

        // 1) the everyday commands, with no model at all
        val fast = Router.fast(text)
        if (fast != null) {
            status = runningLabel(fast.tool)
            return runCall(fast, text)
        }

        // 1b) the library rides in the user turn: the tools whose real commands fit his sentence,
        // as a short block of examples. The system prompt is not touched, so the prefix cache and
        // the fine-tunes see exactly what they saw before. Nothing is added when nothing matches.
        val guided = runCatching { Retrieval.augment(Env.app, text) }.getOrNull() ?: text

        // 1c) the shared terminal, in the same slot: what he typed there and what came back, and
        // the mind's own commands too. Appending to the user turn is what keeps the frozen system
        // prompt byte-identical, exactly like the library block above.
        val injected = runCatching { Session.inject(guided) }.getOrElse { guided }

        // 1d) what he is inside on the radio screen, in the same slot: one line appended to the
        // user turn, so the frozen system prompt stays byte-identical.
        val turn = runCatching {
            com.soultechnologies.soultermx.radio.Target.inject(injected)
        }.getOrElse { injected }

        // 2) talk about the radio is not a command to it: answer in words, never fire a tool
        val persona = AiPersona.current
        val personaNote = if (persona == AiPersona.BALANCED) "" else "\n[Style: ${persona.instructionEn}]"
        val talkCap = (Budget.talkerCap(text, Control.active.talkerMaxTokens) * persona.maxTokensMultiplier)
            .toInt().coerceIn(64, 700)

        if (Router.noTool(text)) {
            if (!ensureModel()) {
                return if (Escalate.ready()) escalateOr(text, noModelAnswer()) else noModelAnswer()
            }
            status = Txt.t("Answering…", "برد عليك…")
            val words = withContext(Dispatchers.Default) {
                Engine.generate(
                    Prompt.talker(talkHistoryForTurn() + turn + personaNote, null, null),
                    "",
                    talkCap,
                    Control.active.temp,
                    Control.active.topK,
                    Control.active.topP
                )
            }
            val cleaned = Prompt.stripMarkers(words)
            return if (cleaned.length < 2) {
                escalateOr(
                    text,
                    Txt.t("I did not catch that. Say it again another way.", "مفهمتش الطلب ده. قولي تاني بصيغة تانية.")
                )
            } else cleaned
        }

        // 3) the model reads the sentence and picks a tool
        if (!ensureModel()) {
            return if (Escalate.ready()) escalateOr(text, noModelAnswer()) else noModelAnswer()
        }
        status = Txt.t("Reading the request…", "العقل بيقرا الطلب…")
        val raw = withContext(Dispatchers.Default) {
            // Greedy, and deliberately not the profile's temperature: soulmind.cpp takes the pure
            // greedy sampler whenever temp <= 0.01 and never looks at top_k or top_p, and the chain
            // carries no repeat penalty, which is exactly how the model was trained and scored
            // (temperature 0, top_k 1, repeat_penalty 1.0, seed irrelevant once greedy).
            Engine.generateSplit(
                Prompt.routerPrefix(),
                Prompt.routerRest(turn),
                Prompt.grammar(),
                Control.active.routerMaxTokens,
                0.0f,
                1,
                1.0f
            )
        }
        val call = Router.fromModel(raw)
        if (call != null && Tools.spec(call.tool) != null) {
            status = runningLabel(call.tool)
            return runCall(call, turn, "موديل")
        }
        if (call != null && Tools.spec(call.tool) == null) {
            Diag.log("Mind", "الموديل طلب أداة مش موجودة: ${call.tool}")
        }

        // 4) nothing to run: let it answer in words
        status = Txt.t("Thinking…", "بيفكر…")
        val free = withContext(Dispatchers.Default) {
            Engine.generate(
                Prompt.talker(talkHistoryForTurn() + turn + personaNote, null, null),
                "",
                talkCap,
                Control.active.temp,
                Control.active.topK,
                Control.active.topP
            )
        }
        val cleaned = Prompt.stripMarkers(free)
        return if (cleaned.length < 2) {
            escalateOr(
                text,
                Txt.t(
                    "I did not catch that. Say it again, or type \"help\" to see what I can do.",
                    "مفهمتش الطلب ده. قولي تاني بصيغة تانية، أو اكتب «مساعدة» أشوفك اللي بعرفه."
                )
            )
        } else cleaned
    }

    private suspend fun askToRun(tool: String, command: String, verdict: Verdict): Boolean {
        val exp = if (command.isNotBlank()) ShellExplainer.explain(command) else null
        val d = CompletableDeferred<Boolean>()
        gate = d
        pending = Pending(
            tool = tool,
            command = command,
            verdict = verdict,
            impact = exp?.impactPreview ?: "",
            dryRunCmd = exp?.dryRunCommand,
        )
        status = Txt.t("Waiting for your ok…", "مستني موافقتك…")
        val answer = TapGate.await(d)
        gate = null
        pending = null
        status = ""
        return answer
    }

    private suspend fun runCall(
        call: Router.Call,
        original: String,
        via: String = "مطابقة",
        retry: Boolean = true,
    ): String {
        // Every command gets one tap first, reads included: his rule, "كل حاجه بعد اذني". Not a
        // refusal, nothing is blocked, and he can always say yes. The verdict only titles the card.
        // forCall answers UNKNOWN, never "safe", when it cannot classify, so this cannot fail open.
        val verdict = CommandSafety.forCall(call.tool, call.args)
        if (CommandSafety.mustAsk(Control.active.askLevel, verdict) && !askToRun(call.tool, call.args.optString("command"), verdict)) {
            MindDb.addAction(call.tool, call.args.toString(), false, "cancelled before running")
            return Txt.t("Cancelled, nothing ran.", "لغيت، محصلش تنفيذ.")
        }
        val result: ToolResult = Tools.execute(call.tool, call.args, via)
        lastTool = call.tool
        // Learn as we go: the same call repeated is what the night pass turns into a skill.
        runCatching { MindDb.bumpSkill(call.tool, call.args.toString(), result.ok) }
        if (!result.ok) {
            // One corrective attempt: the model gets its own call back with the failure in the user
            // turn, and one more chance to name something that can do the job. Never retried twice.
            if (retry && retryWorth(result)) return retryCall(call, original, result)
            return result.ar
        }
        // Silent mode joins the two quiet paths that already existed: no speech above, and no
        // narration here. The tool's own words are the answer, which is one generation cheaper.
        if (!narrates(Control.active.narrateResults, Control.active.silentMode, Engine.ready)) return result.ar

        // The model narrates what the tool found, in his language, with the real numbers.
        return runCatching {
            val said = Engine.generate(
                Prompt.talker(original, call.tool, result.ar),
                "",
                Budget.talkerCap(original, Control.active.talkerMaxTokens),
                Control.active.temp,
                Control.active.topK,
                Control.active.topP
            )
            val cleaned = Prompt.stripMarkers(said)
            // A tiny model sometimes answers with nothing useful: keep the tool's own words then.
            if (cleaned.length < 12) result.ar else cleaned
        }.getOrDefault(result.ar)
    }

    /**
     * One corrective attempt after a tool failed.
     *
     * The failure goes back into the user turn, in the same slot the command library already uses,
     * so the frozen system prompt, the prefix cache and the grammar stay exactly what the model was
     * scored on. The corrected call gets its own tap like every other call, and a retry is never
     * retried: if this one fails too he sees both failures instead of a loop on a phone that takes
     * seconds per token.
     */
    private suspend fun retryCall(call: Router.Call, original: String, failed: ToolResult): String {
        if (!Engine.ready) return failed.ar
        status = Txt.t("That did not work, trying another way…", "دي مشتغلتش، بجرب طريقة تانية…")
        val note = "\n\n(The tool " + call.tool + " was run and failed: " +
            failed.ar.take(400).replace('\n', ' ') +
            ". Choose a corrected call for the same request, or {\"tool\":\"none\",\"args\":{}} if no tool can do it.)"
        val raw = withContext(Dispatchers.Default) {
            Engine.generateSplit(
                Prompt.routerPrefix(),
                Prompt.routerRest(original + note),
                Prompt.grammar(),
                Control.active.routerMaxTokens,
                0.0f,
                1,
                1.0f
            )
        }
        val second = Router.fromModel(raw) ?: return failed.ar
        if (Tools.spec(second.tool) == null) return failed.ar
        // The same call again is the same failure: only a different one is worth his tap.
        if (second.tool == call.tool && second.args.toString() == call.args.toString()) return failed.ar
        val verdict = CommandSafety.forCall(second.tool, second.args)
        if (CommandSafety.mustAsk(Control.active.askLevel, verdict) &&
            !askToRun(second.tool, second.args.optString("command"), verdict)
        ) {
            MindDb.addAction(second.tool, second.args.toString(), false, "cancelled before running (retry)")
            return failed.ar
        }
        val fixed = Tools.execute(second.tool, second.args, "إصلاح")
        lastTool = second.tool
        runCatching { MindDb.bumpSkill(second.tool, second.args.toString(), fixed.ok) }
        return if (fixed.ok) fixed.ar else failed.ar + "\n\n" + fixed.ar
    }

    /**
     * A failure the model can fix by choosing differently, as opposed to a wiring problem it cannot:
     * an unknown, unwired or switched-off tool fails the same way the second time, and asking again
     * only costs a generation. Pure, so the rule is pinned by a test.
     */
    internal fun retryWorth(result: ToolResult): Boolean =
        result.summary != "unknown tool" &&
            result.summary != "not wired" &&
            result.summary != "tool disabled by profile"

    /**
     * The bigger model, offered only where the mind has already failed on its own terms.
     *
     * Both call sites are the two places this app used to answer "I did not catch that": the model
     * produced no parseable call and then no words, or the talk branch produced nothing. Nothing
     * here decides that the mind is stuck; the caller has already established it from what the
     * model actually returned. And only [text] - his own sentence - is ever sent.
     */
    private suspend fun escalateOr(text: String, fallback: String): String {
        if (!Escalate.ready()) return fallback
        if (!Escalate.mayTry()) return fallback
        if (!askToSend(text)) return fallback
        status = Txt.t("Asking the bigger model…", "بيسأل الموديل الكبير…")
        return when (val r = Escalate.ask(text, personaPrompt = AiPersona.current.instructionEn)) {
            is Escalate.Outcome.Ok -> {
                turnVia = Txt.t("Bigger model · ", "الموديل الكبير · ") + r.model
                r.text
            }
            // A failed escalation is its own answer, and the local one still follows it: he should
            // see that the bigger model was tried and why it did not answer.
            is Escalate.Outcome.Failed ->
                Txt.t("The bigger model did not answer: ", "الموديل الكبير مردّش: ") + r.why + "\n\n" + fallback
        }
    }

    private suspend fun askToSend(text: String): Boolean {
        val d = CompletableDeferred<Boolean>()
        sendGate = d
        pendingSend = PendingSend(text, Escalate.model)
        status = Txt.t("Waiting for your ok…", "مستني موافقتك…")
        val answer = TapGate.await(d)
        sendGate = null
        pendingSend = null
        status = ""
        return answer
    }

    private fun runningLabel(tool: String): String {
        val spec = Tools.spec(tool)
        val title = if (Lang.current == Lang.EN) spec?.titleEn?.ifBlank { tool } ?: tool else spec?.titleAr ?: tool
        return Txt.t("Running $title…", "بنفذ $title…")
    }

    private fun noModelAnswer(): String {
        val names = Tools.enabledNames()
        val sb = StringBuilder()
        if (Lang.current == Lang.EN) {
            sb.append("The model is not loaded yet, so the mind answers with tools only.\n")
            sb.append("These are the quick commands. They are still the Arabic phrases for now:\n")
            sb.append("• «امسح» - scan the radio\n")
            sb.append("• «اللي شايفه دلوقتي» - the networks visible now\n")
            sb.append("• «الأجهزة» - the phones around you\n")
            sb.append("• «تاريخ» - everything seen before\n")
            sb.append("• «إيه الجديد» - what appeared in the last hour\n")
            sb.append("• «راقب <network name>»\n")
            sb.append("• «اشرح <network name or MAC>»\n")
            sb.append("• «نفذ <command>» - Android shell · «ديبيان <command>» - Debian shell\n")
            sb.append("• «السجل» - every tool that ran\n\n")
            sb.append("Load the model from Settings and English works too, in your own words.")
            if (names.isEmpty()) sb.append("\n(every tool is switched off in the current profile.)")
            return sb.toString()
        }
        sb.append("الموديل لسه مش محمّل، فالعقل بيرد بالأدوات بس.\n")
        sb.append("دي حاجات شغالة دلوقتي من غير موديل:\n")
        sb.append("• «امسح» — مسح الراديو\n")
        sb.append("• «اللي شايفه دلوقتي» — الشبكات الحالية\n")
        sb.append("• «الأجهزة» — الموبايلات حواليك\n")
        sb.append("• «تاريخ» — كل اللي اتشاف قبل كده\n")
        sb.append("• «إيه الجديد» — اللي ظهر في آخر ساعة\n")
        sb.append("• «راقب <اسم شبكة>»\n")
        sb.append("• «اشرح <اسم شبكة أو ماك>»\n")
        sb.append("• «نفذ <أمر>» — شل أندرويد · «ديبيان <أمر>» — شل ديبيان\n")
        sb.append("• «السجل» — كل أداة اتنفذت\n\n")
        sb.append("حمّل الموديل من الإعدادات وهيبقى الكلام الحر شغال كمان.")
        if (names.isEmpty()) sb.append("\n(كل الأدوات مقفولة في البروفايل الحالي.)")
        return sb.toString()
    }

    fun runDirect(tool: String, args: JSONObject = JSONObject()): ToolResult = Tools.execute(tool, args)

    private fun append(role: String, text: String, stats: String = "", via: String = "") {
        lines.add(Line(role, text, stats = stats, via = via))
        if (currentWorkspaceId == "default") {
            MindDb.addMessage(role, text)
        } else {
            Workspaces.saveChat(currentWorkspaceId, lines.toList())
        }
    }

    fun restore(rows: List<Msg>) {
        lines.clear()
        rows.forEach { lines.add(Line(it.role, it.text, ts = it.ts)) }
    }

    fun help(): String = noModelAnswer()
}
