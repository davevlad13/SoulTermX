package com.soultechnologies.soultermx.mind

import com.soultechnologies.soultermx.tools.ToolManifest
import com.soultechnologies.soultermx.tools.Tools
import org.json.JSONObject

/**
 * Two ways to understand him, in this order.
 *
 * First a small deterministic matcher: the commands he gives every day ("امسح",
 * "اللي شايفه", "نفذ ...") are recognised instantly with no model, so the app answers
 * in the time it takes to draw a line. Then, for everything else, the model reads the
 * sentence and picks a tool, with the grammar forcing a well-formed call.
 */
object Router {

    data class Call(val tool: String, val args: JSONObject)

    private fun call(tool: String, vararg pairs: Pair<String, Any>): Call {
        val o = JSONObject()
        pairs.forEach { (k, v) -> o.put(k, v) }
        return Call(tool, o)
    }

    // ---- what counts as a command and what counts as talk ----
    private val imperatives = listOf("امسح","نفذ","نفّذ","شغل","هات","وريني","اعرض","اقرا","اقرأ","افتح","احفظ","ضيف","راقب","صدّر","قارن","قولي","دور","خلي بالك","اعمل","فسر","جيب","بص")
    private val talkCues = listOf("ليه","لماذا","ازاي","ازاى","ايه رأيك","رأيك","هو ده","هل ","مش فاهم","نصيحة","بتشتغل","بتفهم","انت مين","ممكن تشرح","الفرق بين","يعني ايه","ايه معنى","ولا","اسرع","افضل","احسن","ولو","طب ولو","تنصحني","باي","ضعيف","بيسخن","بتسخن","سخن","بطيء","بطيئه","بيأثر","بيقطع","كل شويه","بيشوف","انصحك","انصحني","وحشه","سيئه","سيء","مش شغال","بيفصل","بيهنج","زفت","تعبان","اعمل ايه","اعمل إيه","واقع","واقف","فاصل","مقطوع","مش راضي","بيعلق","بتقطع","بتفصل","بتعلق","مش موجود","مش لاقي","مش متاح","بيسخن","بتسخن","ايه يعني","ينفع","تقيل","نصيح")

    /**
     * English, with no model: the cues come from ToolManifest, so a tool's English words live
     * next to the tool and the command library's trigger phrases are checked against the same
     * list. The longest matching cue wins, which keeps "scan the wifi" (radio_scan) apart from
     * "nmap" (debian_run) when a sentence contains both ideas.
     */
    fun enFast(raw: String): Call? {
        val t = raw.lowercase()
        var best: Pair<String, Int>? = null
        for (tool in ToolManifest.all) {
            for (cue in tool.enCues) {
                if (cue.isBlank() || !t.contains(cue.lowercase())) continue
                if (best == null || cue.length > best!!.second) best = tool.name to cue.length
            }
        }
        return best?.let { Call(it.first, JSONObject()) }
    }

    private fun startsWord(t: String, w: String) = Regex("(?:^|[\\s،.؟!])" + Regex.escape(w)).containsMatchIn(t)

    /** The cue has to be a whole word: "الاندرويد" starts with "الان" and is not the word "الان". */
    private fun wholeWord(t: String, w: String) =
        Regex("(?:^|[\\s،.؟!])" + Regex.escape(w) + "(?=$|[\\s،.؟!])").containsMatchIn(t)

    /**
     * A question, an opinion, a complaint or a request for advice about the radio is talk,
     * not a command. Firing a scan on "الواي فاي بيقطع ليه" would act on his phone for nothing,
     * which is worse than a wrong tool choice, so this runs before the model ever sees it.
     */
    fun noTool(text: String): Boolean {
        val t = Arabic.normalize(text)
        // "أعمل إيه؟" is a question, not the verb "اعمل"
        val question = t.contains("اعمل ايه") || t.contains("عمل ايه")
        val command = !question && imperatives.any { startsWord(t, Arabic.normalize(it)) }
        // short cues ("باي", "ولا") match at a word start only: "الموبايلات" is not a goodbye
        val talk = talkCues.any {
            val n = Arabic.normalize(it)
            if (n.length <= 3) startsWord(t, n) else t.contains(n)
        }
        return talk && !command
    }

    /** "احفظ مهارة اسمها كذا تنفذ أداة كذا" must save a skill, never run the inner call. */
    fun skillSave(text: String): Call? {
        val t = Arabic.normalize(text)
        if (!((t.contains("احفظ") || t.contains("خزن") || t.contains("ضيف") || t.contains("أضف") || t.contains("اضف")) && t.contains("مهار"))) return null
        var name = Regex("«([^»]+)»").find(text)?.groupValues?.get(1) ?: ""
        if (name.isBlank()) name = Regex("\"([^\"]+)\"").find(text)?.groupValues?.get(1) ?: ""
        if (name.isBlank() && text.contains("اسمها")) {
            var tail = text.substringAfter("اسمها")
            for (stop in listOf("تنفذ", "بتشغل", "تشغل", "تشتغل", "اللي")) {
                if (tail.contains(stop)) tail = tail.substringBefore(stop)
            }
            name = tail.trim()
        }
        val tool = Tools.all.map { it.name }.firstOrNull { t.contains(it) } ?: ""
        return call("skill_save", "name" to name, "tool" to tool)
    }

    // ---- pulling arguments out of an Arabic sentence ----
    private val fillers = listOf("الشبكه","شبكة اسمها","شبكه اسمها","اسم شبكة","اسم الشبكة","اسمها","الشبكة","شبكه","شبكة","الجهاز","جهاز","لي","من","على","عن","في")

    private fun cleanName(tail: String): String {
        var t = tail.trim().trim('«', '»', '"', '\'').trim()
        var changed = true
        while (changed) {
            changed = false
            for (w in fillers) {
                if (t.startsWith("$w ") || t == w) {
                    t = t.substring(w.length).trim().trim('«', '»', '"', '\'').trim()
                    changed = true
                }
            }
        }
        return t
    }

    private fun asciiCommand(raw: String): String {
        val runs = Regex("[A-Za-z0-9_./:=\"'\\-|>&$ ]+").findAll(raw)
            .map { it.value.trim() }.filter { it.isNotEmpty() }.toList()
        return runs.maxByOrNull { it.length }?.trim()?.trimStart(':')?.trim() ?: ""
    }

    private fun pathOf(raw: String): String {
        val i = raw.indexOf('/')
        if (i < 0) return ""
        val tokens = raw.substring(i).split(" ")
        val out = ArrayList<String>()
        for (tok in tokens) {
            if (out.isNotEmpty() && tok.isNotEmpty() && tok.all { it in '\u0600'..'\u06ff' }) break
            out.add(tok)
        }
        return out.joinToString(" ").trim().trim('،', '.', '؟')
    }

    private val wordNumbers = mapOf("واحد" to 1, "اتنين" to 2, "تلاته" to 3, "تلات" to 3, "ثلاثه" to 3,
        "اربعه" to 4, "اربع" to 4, "خمسه" to 5, "خمس" to 5, "سته" to 6, "ست" to 6, "سبعه" to 7, "سبع" to 7,
        "تمانيه" to 8, "تمان" to 8, "تسعه" to 9, "تسع" to 9, "عشره" to 10, "عشر" to 10, "عشرين" to 20,
        "تلاتين" to 30, "ثلاثين" to 30, "اربعين" to 40, "خمسين" to 50, "ستين" to 60, "ميه" to 100, "مئه" to 100)

    private fun numOf(t: String): Int? {
        Regex("\\d+").find(t)?.let { return it.value.toIntOrNull() }
        for ((w, v) in wordNumbers) if (t.contains(w)) return v
        return null
    }

    private fun minutesOf(t: String): Int? {
        val half = t.contains("ونص") || t.contains("نص")
        Regex("(\\d+)\\s*(?:دقيق|دقايق|دقيقه)").find(t)?.let { return it.groupValues[1].toIntOrNull() }
        Regex("(\\d+)\\s*(?:ساع|ساعات)").find(t)?.let { return (it.groupValues[1].toIntOrNull() ?: 0) * 60 + if (half) 30 else 0 }
        if (t.contains("ساعتين")) return 120 + if (half) 30 else 0
        if (t.contains("ربع ساعه")) return 15
        if (t.contains("نص") && t.contains("ساع")) return 30
        if (t.contains("دقيق") || t.contains("دقايق")) numOf(t)?.let { return it }
        return null
    }

    private fun secondsOf(t: String): Int? {
        Regex("(\\d+)\\s*(?:ثاني|ثواني|sec)").find(t)?.let { return it.groupValues[1].toIntOrNull() }
        val half = t.contains("ونص") || t.contains("ونصف")
        if (t.contains("ربع ساعه") || t.contains("ربع ساعة")) return 900
        if (t.contains("نص ساعه") || t.contains("نص ساعة")) return 1800
        if (t.contains("نص دقيقه") || t.contains("نص دقيقة") || t.contains("نصف دقيقه")) return 30
        if (t.contains("ساعتين")) return 7200 + if (half) 1800 else 0
        if (t.contains("ساعه") || t.contains("ساعة")) {
            val n = numOf(t)
            return (if (n != null) n * 3600 else 3600) + if (half) 1800 else 0
        }
        if (t.contains("دقيقتين")) return 120 + if (half) 30 else 0
        if (t.contains("دقايق") || t.contains("دقائق")) {
            val n = numOf(t)
            if (n != null) return n * 60 + if (half) 30 else 0
        }
        if (t.contains("دقيقه") || t.contains("دقيقة")) {
            val n = numOf(t)
            return (if (n != null) n * 60 else 60) + if (half) 30 else 0
        }
        if (t.contains("ثاني") || t.contains("ثواني")) return numOf(t)
        return null
    }

    fun fast(text: String): Call? {
        val t = Arabic.normalize(text)
        if (t.isBlank()) return null
        val raw = text.trim()

        // A repo link is the mind's cue to walk the repo itself: clone, read, decide, run.
        com.soultechnologies.soultermx.tools.RepoTools.findUrl(text)?.let { url ->
            return call("repo_onboard", "url" to url)
        }

        // The quick tools, in Arabic. Matcher-only: they never reach the model's catalogue.
        if (t.contains("whois") || t.contains("صاحب الدومين") || t.contains("تسجيل الدومين")) {
            val q = Regex("([a-z0-9][a-z0-9.-]+\\.[a-z]{2,})").find(raw)?.value
            if (q != null) return call("whois_lookup", "query" to q)
        }
        if (startsWord(t, "احسب") || t.contains("كام يساوي")) {
            val expr = raw.substringAfter("احسب", raw).trim().ifBlank { raw }
            if (expr.any { it.isDigit() }) return call("calc", "expr" to expr)
        }
        if (t.contains("بصمه") || t.contains("بصمة") || t.contains("هاش")) {
            val alg = when {
                t.contains("sha256") || t.contains("شا٢٥٦") -> "sha256"
                t.contains("sha1") -> "sha1"
                t.contains("md5") -> "md5"
                else -> "sha256"
            }
            val text = raw.substringAfter("للنص", "").substringAfter("لـ", "").trim().ifBlank { raw }
            return call("hash_text", "text" to text, "alg" to alg)
        }
        // Narrow on purpose: only when he asks for dns or a ping by name, never on the bare word
        // "port" or "scan", which belong to the nmap commands in the library.
        val wantsProbe = startsWord(t, "dns") || t.contains("بينج") || startsWord(t, "ping") || t.contains("اعمل dns")
        if (wantsProbe) {
            val host = Regex("([a-z0-9][a-z0-9.-]+\\.[a-z]{2,}|\\d{1,3}(\\.\\d{1,3}){3})").find(raw)?.value
            if (host != null) {
                val mode = if (t.contains("بينج") || startsWord(t, "ping") || t.contains("tcp")) "tcp" else "dns"
                return call("net_probe", "host" to host, "mode" to mode)
            }
        }

        // An explicit shell line wins over everything: "$ ls -la"
        if (raw.startsWith("$")) return call("shell_run", "command" to raw.drop(1).trim())

        // English goes to the English cues and never walks the Arabic chain, which is tuned for
        // Arabic wording and has a few Latin words in it (scan, debian, csv) that would otherwise
        // catch an English sentence on the way past.
        if (raw.none { it in '\u0600'..'\u06FF' }) return enFast(raw)

        // Saving a skill is a command about a command: it must never run the inner call.
        skillSave(text)?.let { return it }

        // Asking about a job he already started is remote_result, never a fresh dispatch: "اتأكد من
        // شغل الـdocker اللي بدأته" is a question about a running job, not a new build.
        // t is normalized (أ becomes ا, ة becomes ه), so the cues have to be normalized too or the
        // comparison silently never matches.
        val asksAboutAResult = listOf("اتأكد", "النتيجة", "بدأته", "لسه شغال")
            .any { t.contains(Arabic.normalize(it)) }
        if (asksAboutAResult && (t.contains("docker") || t.contains("دوكر") || t.contains("runner") || t.contains("رانر"))) {
            return call("remote_result")
        }

        // He named the off-phone runner or Docker: that is the target even when the sentence opens
        // with the same verb as a phone shell command. Without this, "شغّل docker build على
        // الـrunner" fell through to shell_run and tried to build the image on the phone.
        if (t.contains("runner") || t.contains("رانر") || t.contains("docker") || t.contains("دوكر")) {
            val cmd = asciiCommand(raw)
            return call("remote_run", "command" to cmd.ifBlank { "uname -a" })
        }

        when {
            t.contains("csv") || t.contains("wigle") || t.contains("صدّر") || t.contains("تصدير") ->
                return call("radio_export")
            t.contains("ديبيان") || t.contains("debian") -> {
                val cmd = asciiCommand(raw)
                return call("debian_run", "command" to cmd.ifBlank { "ls -la" })
            }
            t.startsWith("نفذ") || t.startsWith("نفّذ") -> {
                val cmd = asciiCommand(raw)
                return call("shell_run", "command" to cmd.ifBlank { "id" })
            }
            t.startsWith("راقب") -> {
                val ssid = cleanName(raw.substringAfter("راقب", ""))
                return if (ssid.isBlank()) null else call("radio_watch", "ssid" to ssid)
            }
            t.contains("خلي بالك من") -> {
                val ssid = cleanName(raw.substringAfter("من", ""))
                return if (ssid.isBlank()) null else call("radio_watch", "ssid" to ssid)
            }
            t.startsWith("اشرح") -> {
                val target = cleanName(raw.substringAfter("اشرح", ""))
                return if (target.isBlank()) null else call("radio_explain", "target" to target)
            }
            t.contains("فسر") -> {
                val target = cleanName(raw.substringAfter("فسر", ""))
                return if (target.isBlank()) null else call("radio_explain", "target" to target)
            }
            t.contains("اقرا") || t.contains("اقرأ") || t.contains("افتح") -> {
                val path = pathOf(raw)
                if (path.isBlank()) return null
                val lines = Regex("(\\d+)\\s*(?:سطر|سطور)").find(t)?.groupValues?.get(1)?.toIntOrNull()
                return if (lines == null) call("file_read", "path" to path) else call("file_read", "path" to path, "lines" to lines)
            }
            t.contains("ملفات") || t.contains("فولدر") -> {
                val path = pathOf(raw).ifBlank { "/sdcard" }
                return call("files_list", "path" to path)
            }
            t.contains("امسح") || t.contains("سكان") || t.contains("scan") || t.contains("مسح") ->
                return call("radio_scan", "seconds" to (secondsOf(t) ?: 15))
            t.contains("ايه الجديد") || t.contains("في جديد") || t.contains("جديد من") || t.contains("الفرق") || t.contains("ظهر جديد") || t.contains("قارن") || t.contains("اتغير") ->
                return call("radio_diff", "minutes" to (minutesOf(t) ?: 60))
            (t.contains("في الجو") || t.contains("في الهوا") || t.contains("دلوقتي")) &&
                !(t.contains("تاريخ") || t.contains("قبل كده") || t.contains("اتسجلت") ||
                  t.contains("جهاز") || t.contains("اجهز") || t.contains("موبايل")) -> return call("radio_now")
            (t.contains("تاريخ") && (t.contains("جهاز") || t.contains("اجهز"))) || t.contains("اجهزه اتشافت") ->
                return call("radio_device_history", "limit" to (numOf(t) ?: 20))
            ((t.contains("قبل كده") || t.contains("قديمه") || t.contains("شوفتها") || t.contains("اتسجلت") || t.contains("مسجل")) && (t.contains("جهاز") || t.contains("اجهز"))) ->
                return call("radio_device_history", "limit" to (numOf(t) ?: 20))
            t.contains("تاريخ") || t.contains("قبل كده") || t.contains("اتسجلت") || t.contains("مسجل") || t.contains("قديمه") ->
                return call("radio_network_history", "limit" to (numOf(t) ?: 20))
            (t.contains("هات") || t.contains("جيب")) && t.contains("شبك") ->
                return call("radio_network_history", "limit" to (numOf(t) ?: 20))
            (t.contains("هات") || t.contains("جيب")) && (t.contains("جهاز") || t.contains("اجهز")) && !t.contains("برامج") && !t.contains("تطبيق") ->
                return call("radio_device_history", "limit" to (numOf(t) ?: 20))
            t.contains("الاجهزه") || t.contains("اجهزه") || t.contains("الموبايلات") || t.contains("موبايلات") || t.contains("مين حواليا") ->
                return call("radio_devices", "limit" to (numOf(t) ?: 20))
            t.contains("في الجو") || t.contains("في الهوا") -> return call("radio_now")
            // The short time words match at a word start only: "الاندرويد" is not "الان", and
            // reading "شل الأندرويد" as "what do you see right now" is exactly the kind of
            // misroute the tools manifest test exists to catch.
            t.contains("اللي شايفه") || t.contains("شايف") || t.contains("حواليا دلوقتي") || t.contains("دلوقتي حواليا") ||
                t.contains("المتاحه") || wholeWord(t, "حالا") || wholeWord(t, "حاليا") ||
                wholeWord(t, "الآن") || wholeWord(t, "الان") ||
                t.contains("موجوده") || t.contains("حواليك") || t.contains("المتوفره") ->
                return call("radio_now")
            // "شغل ..." is a shell command, but only after the radio words had their say:
            // "اعمل مسح للشبكات" is a scan, not a shell line.
            t.startsWith("شغل") || t.startsWith("اعمل") -> {
                val cmd = asciiCommand(raw)
                return call("shell_run", "command" to cmd.ifBlank { "id" })
            }
            t.contains("تطبيق") || t.contains("برامج") -> {
                var q = ""
                for (w in listOf("تطبيقات", "تطبيق", "برامج")) {
                    if (raw.contains(w)) {
                        q = raw.substringAfter(w).trim()
                        for (stop in listOf("في", "على", "؟", "?")) if (q.contains(stop)) q = q.substringBefore(stop)
                        for (pre in listOf("اسمه ", "اسمها ", "اسم ")) if (q.startsWith(pre)) q = q.removePrefix(pre)
                        if (q.startsWith("اللي ")) q = q.removePrefix("اللي ")
                        q = q.replace(Regex("\\s+(?:متثبت|متثبته|متثبتة|موجود|موجوده)$"), "")
                        break
                    }
                }
                return call("apps_list", "query" to q.trim())
            }
            t.contains("البطاريه") || t.contains("الرام") || t.contains("المساحه") || t.contains("معلومات الجهاز") || t.contains("معلومات عن") ->
                return call("device_info")
            t.contains("المهارات") || t.contains("اتعلمت ايه") ->
                return call("skills_list")
            t.contains("السجل") || t.contains("سجل الافعال") || t.contains("عملت ايه") ->
                return call("log_recent", "limit" to (numOf(t) ?: 15))
            else -> return enFast(raw)
        }
    }

    /** Turn the model's text into a call, or null when it decided no tool fits. */
    fun fromModel(raw: String): Call? {
        val json = Prompt.extractJson(raw) ?: return null
        return runCatching {
            val o = JSONObject(json)
            val tool = o.optString("tool", "none")
            if (tool.isBlank() || tool == "none") return null
            val args = o.optJSONObject("args") ?: JSONObject()
            Call(tool, args)
        }.getOrNull()
    }
}
