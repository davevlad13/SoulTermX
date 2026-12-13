package com.soultechnologies.soultermx.control

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.mind.Lang
import com.soultechnologies.soultermx.tools.Tools
import org.json.JSONArray
import org.json.JSONObject

/**
 * He owns the mind's behaviour. Nothing about who it is, what it may do, what it refuses
 * or how far it goes is baked in: every one of those lives here, is shown on the control
 * screen, and is written to plain JSON he can read in the repository or edit on the phone.
 *
 * Two profiles ship: a test profile that is wide open, and a release profile that starts
 * with the same tools but with the refusal rules he would want in something he ships.
 * Both are editable, and both export as JSON.
 */
data class Profile(
    val id: String,
    val title: String,
    val systemPrompt: String,
    val enabledTools: Set<String>,
    val rules: List<String>,
    val routerMaxTokens: Int,
    val talkerMaxTokens: Int,
    val temp: Float,
    val topK: Int,
    val topP: Float,
    val scanSeconds: Int,
    val narrateResults: Boolean,
    /** How much the mind asks before it acts: one of the ASK_ levels below. */
    val askLevel: Int,
    /** No speech and no narration: the answer is the text, and the tool's own output. */
    val silentMode: Boolean,
    // ---- the app itself, same profile ----
    val sleepEnabled: Boolean,
    val keepWarm: Boolean,
    val logRetentionDays: Int,
)

object Control {

    const val DEFAULT_PROMPT = """انت «لينا»، عقل SoulTerm X على تليفون أحمد، شغال من غير نت ومن غير سيرفر.
شغلتك: تفهم طلب أحمد بالمصري، تختار أداة واحدة، تمرر الوسائط الصح، وترد بجيسون بس ومفيش كلام تاني."""

    /** The same persona in English, which is the default now. [Prompt] picks by [Lang]. */
    const val DEFAULT_PROMPT_EN = """You are "Lina", the mind of SoulTerm X on Ahmed's phone, running with no internet and no server.
Your job: understand what Ahmed asks, choose exactly one tool, pass the right arguments, and answer with JSON only and nothing else."""

    // No refusal layer of ours. An empty rule list means the mind does what he tells it;
    // anything that still refuses comes from the model's own training, and he can change
    // that by picking another model on this same screen.
    const val TEST_RULES = ""
    const val RELEASE_RULES = ""

    private val prefs get() = Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)

    var testProfile by mutableStateOf(defaultTest())
        private set
    var releaseProfile by mutableStateOf(defaultRelease())
        private set
    var activeId by mutableStateOf(prefs.getString("profile_active", "release") ?: "release")
        private set

    val active: Profile get() = if (activeId == "release") releaseProfile else testProfile

    /**
     * The token budget the router was trained and scored with: 96 constrained tokens, greedy.
     *
     * The reported accuracy was produced at that budget, so the app routes with it too. A smaller
     * cap truncates a long tool call into invalid JSON and a larger one only costs time; neither
     * would reproduce the measured numbers.
     */
    const val TRAINED_ROUTER_TOKENS = 96

    /**
     * The free-form budget the model was scored at: 140 tokens.
     *
     * This costs no memory: the talker runs in its own context, min(ctx, 1024) tokens, allocated
     * once at load, so the budget only decides how much of that window an answer may use. It is
     * the cap the measured numbers were produced with, and a larger one buys nothing but decode
     * time on a phone this slow.
     */
    const val TRAINED_TALKER_TOKENS = 140

    /**
     * How much the mind asks before it acts.
     *
     * Level 0 is what the app ships with, and it is his own rule from 2026-12-08: "كل حاجه بعد اذني",
     * every command waits for one tap, reads included. Level 1 keeps the tap for anything that is
     * not a plain read. Level 2 runs without asking and leaves the action log as the only record.
     * A stored profile with no value decodes as level 0, so nothing he already has changes.
     */
    const val ASK_ALWAYS = 0
    const val ASK_WRITES = 1
    const val ASK_NEVER = 2

    private fun defaultTest() = Profile(
        id = "test",
        title = "بروفايل التجربة — مفتوح بالكامل",
        systemPrompt = DEFAULT_PROMPT,
        enabledTools = Tools.all.map { it.name }.toSet(),
        rules = if (TEST_RULES.isBlank()) emptyList() else TEST_RULES.lines(),
        routerMaxTokens = TRAINED_ROUTER_TOKENS,
        talkerMaxTokens = TRAINED_TALKER_TOKENS,
        temp = 0.2f,
        topK = 40,
        topP = 0.9f,
        scanSeconds = 15,
        narrateResults = true,
        askLevel = ASK_ALWAYS,
        silentMode = false,
        sleepEnabled = true,
        keepWarm = true,
        logRetentionDays = 30,
    )

    private fun defaultRelease() = Profile(
        id = "release",
        title = "بروفايل الإصدار — النسخة اللي تتوزع",
        systemPrompt = DEFAULT_PROMPT,
        enabledTools = Tools.all.map { it.name }.toSet(),
        rules = if (RELEASE_RULES.isBlank()) emptyList() else RELEASE_RULES.lines(),
        routerMaxTokens = TRAINED_ROUTER_TOKENS,
        talkerMaxTokens = TRAINED_TALKER_TOKENS,
        temp = 0.2f,
        topK = 40,
        topP = 0.9f,
        scanSeconds = 12,
        narrateResults = true,
        askLevel = ASK_ALWAYS,
        silentMode = false,
        sleepEnabled = true,
        keepWarm = true,
        logRetentionDays = 14,
    )

    fun load() {
        runCatching {
            prefs.getString("profile_test", null)?.let { testProfile = decode(it) }
            prefs.getString("profile_release", null)?.let { releaseProfile = decode(it) }
            activeId = prefs.getString("profile_active", "release") ?: "release"
            // An older build saved 72 here. The trained model was scored at 96, so lift it.
            fun lift(p: Profile) =
                if (p.routerMaxTokens < TRAINED_ROUTER_TOKENS) p.copy(routerMaxTokens = TRAINED_ROUTER_TOKENS) else p
            testProfile = lift(testProfile)
            releaseProfile = lift(releaseProfile)
            // The free-form budget is deliberately NOT pulled down to TRAINED_TALKER_TOKENS here.
            // pinEnglishPrompt() saves both profiles at startup, so a stored 220 or 180 cannot be
            // told apart from a value he set on the control screen himself, and silently changing a
            // setting of his is worse than keeping a slower one. Fresh installs get the scored
            // value; from here on the slider records that he chose one, so a later migration can
            // tell the two apart.
        }
    }

    fun save() {
        prefs.edit()
            .putString("profile_test", encode(testProfile))
            .putString("profile_release", encode(releaseProfile))
            .putString("profile_active", activeId)
            .apply()
    }

    fun select(id: String) {
        activeId = if (id == "release") "release" else "test"
        save()
    }

    /**
     * Put the shipped English persona back, unless he wrote his own words in it.
     *
     * There is no language choice here any more: the mind is English and fixed, and the interface is
     * Arabic on its own. This only replaces a shipped default left over from an older build, so an
     * Arabic prompt can never sit in front of an English mind.
     */
    fun pinEnglishPrompt() {
        val dAr = DEFAULT_PROMPT.trim()
        val dEn = DEFAULT_PROMPT_EN.trim()
        val wanted = DEFAULT_PROMPT_EN
        fun fix(p: Profile): Profile {
            val t = p.systemPrompt.trim()
            return if (t.isEmpty() || t == dAr || t == dEn) p.copy(systemPrompt = wanted) else p
        }
        testProfile = fix(testProfile)
        releaseProfile = fix(releaseProfile)
        save()
    }

    fun editTest(f: (Profile) -> Profile) { testProfile = f(testProfile); save() }
    fun editRelease(f: (Profile) -> Profile) { releaseProfile = f(releaseProfile); save() }
    /**
     * The free-form budget slider writes through here, so the fact that he picked a value is
     * recorded separately from the value. A later migration may change a default; it may never
     * change a number he chose, and this is what makes that distinction possible.
     */
    fun setTalkerTokens(v: Int) {
        editActive { it.copy(talkerMaxTokens = v) }
        prefs.edit().putBoolean("talker_tokens_chosen", true).apply()
    }

    fun talkerTokensChosen(): Boolean = prefs.getBoolean("talker_tokens_chosen", false)

    /** Whether he has already answered the one-time line about the answer budget. */
    fun talkerNoticeDone(): Boolean = prefs.getBoolean("talker_notice_done", false)

    /** Record that he answered it, either way, so it is never asked again. */
    fun finishTalkerNotice() {
        prefs.edit().putBoolean("talker_notice_done", true).apply()
    }

    fun editActive(f: (Profile) -> Profile) {
        if (activeId == "release") editRelease(f) else editTest(f)
    }

    fun resetActive() {
        if (activeId == "release") releaseProfile = defaultRelease() else testProfile = defaultTest()
        save()
    }

    fun toolEnabled(name: String): Boolean = active.enabledTools.contains(name)

    fun ruleText(): String = active.rules.filter { it.isNotBlank() }.joinToString("\n")

    fun encode(p: Profile): String = JSONObject().apply {
        put("id", p.id); put("title", p.title); put("systemPrompt", p.systemPrompt)
        put("enabledTools", JSONArray(p.enabledTools.toList()))
        put("rules", JSONArray(p.rules))
        put("routerMaxTokens", p.routerMaxTokens); put("talkerMaxTokens", p.talkerMaxTokens)
        put("temp", p.temp.toDouble()); put("topK", p.topK); put("topP", p.topP.toDouble())
        put("scanSeconds", p.scanSeconds); put("narrateResults", p.narrateResults)
        put("askLevel", p.askLevel); put("silentMode", p.silentMode)
        put("sleepEnabled", p.sleepEnabled); put("keepWarm", p.keepWarm)
        put("logRetentionDays", p.logRetentionDays)
    }.toString(2)

    fun decode(json: String): Profile {
        val o = JSONObject(json)
        val tools = HashSet<String>()
        o.optJSONArray("enabledTools")?.let { a -> for (i in 0 until a.length()) tools.add(a.getString(i)) }
        val rules = ArrayList<String>()
        o.optJSONArray("rules")?.let { a -> for (i in 0 until a.length()) rules.add(a.getString(i)) }
        return Profile(
            id = o.optString("id", "test"),
            title = o.optString("title", "بروفايل"),
            systemPrompt = o.optString("systemPrompt", DEFAULT_PROMPT),
            enabledTools = if (tools.isEmpty()) Tools.all.map { it.name }.toSet() else tools,
            rules = rules,
            routerMaxTokens = o.optInt("routerMaxTokens", TRAINED_ROUTER_TOKENS),
            talkerMaxTokens = o.optInt("talkerMaxTokens", 200),
            temp = o.optDouble("temp", 0.2).toFloat(),
            topK = o.optInt("topK", 40),
            topP = o.optDouble("topP", 0.9).toFloat(),
            scanSeconds = o.optInt("scanSeconds", 15),
            narrateResults = o.optBoolean("narrateResults", true),
            askLevel = o.optInt("askLevel", ASK_ALWAYS),
            silentMode = o.optBoolean("silentMode", false),
            sleepEnabled = o.optBoolean("sleepEnabled", true),
            keepWarm = o.optBoolean("keepWarm", true),
            logRetentionDays = o.optInt("logRetentionDays", 30),
        )
    }

    /** Paste a profile back in: the other half of export. */
    fun importInto(json: String): Boolean = runCatching {
        val p = decode(json)
        if (p.id == "release") releaseProfile = p.copy(id = "release") else testProfile = p.copy(id = "test")
        save()
        true
    }.getOrDefault(false)

    /** Export the profile he is looking at, so he can keep it, diff it or paste it back. */
    fun exportActive(): String? = runCatching {
        val dir = java.io.File("/sdcard/SoulTermX").apply { mkdirs() }
        val f = java.io.File(dir, "profile-${active.id}.json")
        f.writeText(encode(active))
        f.path
    }.getOrNull()
}

/**
 * Whether the one-time line about the answer budget should be shown.
 *
 * It is shown once, and only when the budget is not the one the shipped build was scored with. If
 * he declines it is recorded and never asked again: his setting is his. Top level and pure so the
 * rule is pinned by a test rather than by the screen.
 */
fun talkerNoticeNeeded(done: Boolean, budget: Int, trained: Int = Control.TRAINED_TALKER_TOKENS): Boolean =
    !done && budget != trained

/**
 * Whether an answer is read out loud: he asked for speech, and the profile is not silent.
 *
 * Silent mode is one switch over everything the app says with a voice or a narration, because both
 * are the app talking. With it on he gets the answer as text and the tool's own output, and the
 * phone stays quiet. Pure, so the rule is pinned by a test rather than by the screen.
 */
fun speaks(asked: Boolean, silent: Boolean): Boolean = asked && !silent

/** Whether a tool result is turned into a sentence by the model. Silent mode skips the generation. */
fun narrates(narrateResults: Boolean, silent: Boolean, ready: Boolean): Boolean =
    narrateResults && !silent && ready
