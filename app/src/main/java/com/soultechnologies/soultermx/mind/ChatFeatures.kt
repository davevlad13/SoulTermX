package com.soultechnologies.soultermx.mind

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Env
import org.json.JSONArray
import org.json.JSONObject

/**
 * AI Personas for the Talker & Cloud Escalation layers.
 * Deliberately never alters [Prompt.routerPrefix] so the trained router prompt stays byte-identical.
 */
enum class AiPersona(
    val id: String,
    val titleAr: String,
    val hintAr: String,
    val instructionEn: String,
    val maxTokensMultiplier: Float,
) {
    BALANCED(
        id = "balanced",
        titleAr = "متوازن",
        hintAr = "إجابات مباشرة وواضحة بالمصري",
        instructionEn = "Answer clearly and concisely in Egyptian Arabic.",
        maxTokensMultiplier = 1.0f,
    ),
    LINUX_PRO(
        id = "linux_pro",
        titleAr = "مساعد لينكس",
        hintAr = "مختصر وبأوامر شل عملية",
        instructionEn = "Be ultra-concise like a senior Linux engineer. Give exact commands inside ```bash blocks and minimal explanation in Egyptian Arabic.",
        maxTokensMultiplier = 1.0f,
    ),
    NET_ANALYST(
        id = "net_analyst",
        titleAr = "محلل شبكات",
        hintAr = "يركز على الشبكة والبورتات والأمان",
        instructionEn = "Focus on networking, RF, DNS, ports, and security diagnostics in Egyptian Arabic.",
        maxTokensMultiplier = 1.2f,
    ),
    CODE_REVIEWER(
        id = "code_reviewer",
        titleAr = "مراجع أكواد",
        hintAr = "يشرح الأخطاء ويقترح تصليح",
        instructionEn = "Focus on debugging code, explaining root causes, and providing clean fixes in Egyptian Arabic.",
        maxTokensMultiplier = 1.3f,
    ),
    ECONOMY(
        id = "economy",
        titleAr = "اقتصادي سريع",
        hintAr = "سطر أو سطرين بس لتوفير الوقت",
        instructionEn = "Reply in 1 or 2 short sentences maximum in Egyptian Arabic.",
        maxTokensMultiplier = 0.55f,
    );

    companion object {
        private const val KEY = "ai_persona"
        var current by mutableStateOf(load())
            private set

        private fun load(): AiPersona = runCatching {
            val id = Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)
                .getString(KEY, BALANCED.id)
            values().firstOrNull { it.id == id } ?: BALANCED
        }.getOrDefault(BALANCED)

        fun select(p: AiPersona) {
            current = p
            runCatching {
                Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)
                    .edit().putString(KEY, p.id).apply()
            }
        }
    }
}

/**
 * Deterministic instant suggestions while typing in Chat so the user does not have to memorize
 * exact Arabic or slash commands.
 */
object CommandSuggest {

    data class Suggestion(val cmd: String, val label: String, val desc: String)

    private val catalog = listOf(
        Suggestion("امسح", "امسح", "مسح الواي فاي والراديو القريب"),
        Suggestion("اللي شايفه", "اللي شايفه", "عرض الشبكات الظاهرة دلوقتي"),
        Suggestion("الأجهزة", "الأجهزة", "حصر الموبايلات والأجهزة حواليك"),
        Suggestion("إيه الجديد", "إيه الجديد", "اللي ظهر في آخر ساعة"),
        Suggestion("تاريخ", "تاريخ", "سجل كل الشبكات اللي اتشافت"),
        Suggestion("السجل", "السجل", "عرض آخر الأدوات اللي اتنفذت"),
        Suggestion("البطارية", "البطارية", "حالة البطارية والشحن والحرارة"),
        Suggestion("نفذ ", "نفذ <أمر>", "تنفيذ أمر في شل أندرويد"),
        Suggestion("ديبيان ", "ديبيان <أمر>", "تنفيذ أمر جوه بيئة ديبيان"),
        Suggestion("اشرح ", "اشرح <شبكة>", "تفاصيل شبكة أو عنوان MAC"),
        Suggestion("راقب ", "راقب <شبكة>", "مراقبة شبكة وتنبيه لو ظهرت"),
        Suggestion("/plan ", "/plan <هدف>", "تشغيل مهمة خطوة بخطوة في المخطط"),
        Suggestion("مساعدة", "مساعدة", "عرض الأوامر اللي شغالة بدون موديل"),
    )

    fun match(input: String): List<Suggestion> {
        val q = input.trim()
        if (q.isEmpty()) return emptyList()
        if (q == "/") return catalog
        val norm = Arabic.normalize(q.removePrefix("/"))
        return catalog.filter {
            val nCmd = Arabic.normalize(it.cmd)
            val nDesc = Arabic.normalize(it.desc)
            (nCmd.startsWith(norm) || nCmd.contains(norm) || nDesc.contains(norm)) &&
                norm != nCmd.trim()
        }.take(6)
    }
}

/**
 * Interactive Explain & Sandbox Mode:
 * - Parses Linux / networking commands and explains every flag in Egyptian Arabic.
 * - Estimates impact & generates a safe Dry-Run command when available.
 * - Summarizes long terminal outputs into 3 clear lines.
 */
object ShellExplainer {

    data class Explanation(
        val command: String,
        val riskLabel: String,
        val riskLevel: Int, // 0 = safe, 1 = modifies state, 2 = dangerous
        val summary: String,
        val flags: List<Pair<String, String>>,
        val impactPreview: String,
        val dryRunCommand: String?,
    )

    private val toolDocs = mapOf(
        "nmap" to "فحص المنافذ والخدمات على الشبكة",
        "rm" to "حذف ملفات أو مجلدات من القرص",
        "mv" to "نقل أو إعادة تسمية ملفات",
        "cp" to "نسخ ملفات أو مجلدات",
        "chmod" to "تغيير صلاحيات القراءة والكتابة والتنفيذ",
        "chown" to "تغيير مالك الملفات",
        "apt" to "مدير حزم ديبيان لتثبيت وتحديث البرامج",
        "apt-get" to "مدير حزم ديبيان للعمليات النصية",
        "dpkg" to "تثبيت أو فحص حزم .deb محلياً",
        "curl" to "إرسال أو استقبال طلبات HTTP/HTTPS",
        "wget" to "تنزيل ملفات من الإنترنت",
        "ip" to "عرض أو تعديل واجهات الشبكة والراوتنج",
        "ss" to "عرض الاتصالات والمنافذ المفتوحة على الجهاز",
        "netstat" to "عرض اتصالات الشبكة النشطة",
        "ping" to "اختبار الوصول لجهاز عبر الشبكة",
        "tcpdump" to "التقاط وتحليل حزم الشبكة",
        "iptables" to "تعديل قواعد جدار الحماية (Firewall)",
        "ssh" to "اتصال آمن مشفر بسيرفر بعيد",
        "scp" to "نقل ملفات مشفر عبر SSH",
        "tar" to "ضغط أو فك ضغط الأرشيفات",
        "find" to "البحث عن ملفات داخل المجلدات",
        "grep" to "البحث عن نص داخل الملفات أو المخرجات",
        "ps" to "عرض العمليات الشغالة حالياً",
        "kill" to "إيقاف عملية شغالة بالـ PID",
        "dd" to "نسخ خام على مستوى البلوكات (خطر على الأقراص)",
    )

    private val flagDocs = mapOf(
        "-r" to "بشكل متكرر داخل كل المجلدات الفرعية (Recursive)",
        "-R" to "بشكل متكرر داخل كل المجلدات الفرعية (Recursive)",
        "-f" to "إجباري بدون سؤال للتأكيد (Force)",
        "-rf" to "حذف متكرر وإجباري لكل المحتويات بدون تأكيد!",
        "-y" to "موافقة تلقائية على كل الأسئلة (Yes)",
        "-v" to "عرض تفاصيل أكتر أثناء التنفيذ (Verbose)",
        "-vv" to "تفاصيل دقيقة جداً أثناء التنفيذ",
        "-a" to "عرض الكل بما في ذلك الملفات المخفية أو كل الواجهات",
        "-l" to "عرض بصيغة قائمة تفصيلية (Long format)",
        "-la" to "قائمة تفصيلية تشمل الملفات المخفية",
        "-n" to "عرض الأرقام والـ IP بدون ترجمة DNS",
        "-p" to "تحديد رقم المنفذ (Port) أو الحفاظ على الصلاحيات",
        "-sT" to "فحص TCP Connect كامل (لا يحتاج صلاحيات Root)",
        "-sS" to "فحص SYN Stealth (يحتاج Root)",
        "-sV" to "اكتشاف إصدارات الخدمات على المنافذ المفتوحة",
        "-sU" to "فحص منافذ UDP",
        "-O" to "محاولة معرفة نوع نظام التشغيل",
        "-A" to "فحص شامل (النظام + الإصدارات + السكريبتات)",
        "-tulnp" to "عرض منافذ TCP وUDP المستمعة بأرقامها واسم العملية",
        "-i" to "تحديد واجهة الشبكة أو تجاهل حالة الحروف",
        "-X" to "تحديد نوع طلب HTTP (مثل GET أو POST)",
        "-H" to "إضافة Header لطلب HTTP",
        "-d" to "إرسال بيانات في جسم الطلب (Body)",
        "-k" to "تجاهل التحقق من شهادة SSL/TLS",
        "-L" to "تتبع التحويلات (Redirects) تلقائياً",
        "-x" to "فك الضغط (Extract)",
        "-c" to "إنشاء أرشيف جديد أو تحديد عدد مرات التنفيذ",
        "-z" to "ضغط/فك ضغط بصيغة gzip",
        "-9" to "إرسال إشارة KILL الإجبارية فوراً",
    )

    fun explain(rawCommand: String): Explanation {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) {
            return Explanation("", "غير محدد", 0, "مفيش أمر للشرح.", emptyList(), "مفيش تأثير.", null)
        }
        val tokens = cmd.split(Regex("\\s+")).filter { it.isNotBlank() }
        val bin = tokens.firstOrNull()?.substringAfterLast('/')?.lowercase() ?: ""
        val baseDesc = toolDocs[bin] ?: "أداة أو أمر سطر أوامر ($bin)"

        val flags = ArrayList<Pair<String, String>>()
        for (tok in tokens.drop(1)) {
            if (tok.startsWith("-")) {
                val desc = flagDocs[tok] ?: when {
                    tok.startsWith("--") -> "خيار مطوّل: ${tok.removePrefix("--")}"
                    else -> "خيار / معامل للأداة ($tok)"
                }
                flags.add(tok to desc)
            }
        }

        val lower = cmd.lowercase()
        val riskLevel = when {
            bin in setOf("dd", "mkfs", "fdisk", "shutdown", "reboot") -> 2
            bin == "rm" && (lower.contains("-rf") || lower.contains("-r") || lower.contains("/*")) -> 2
            lower.contains("iptables -f") || lower.contains(":(){") -> 2
            bin in setOf("rm", "mv", "chmod", "chown", "kill", "iptables", "dpkg") -> 1
            bin in setOf("apt", "apt-get") && tokens.any { it in setOf("install", "remove", "purge", "upgrade", "dist-upgrade") } -> 1
            lower.contains(">") || lower.contains(">>") -> 1
            else -> 0
        }

        val riskLabel = when (riskLevel) {
            2 -> "خطر عالي — ممكن يمسح بيانات أو يوقف النظام"
            1 -> "تعديل — بيغير ملفات أو حزم أو إعدادات"
            else -> "آمن نسبياً — قراءة أو فحص بدون تعديل"
        }

        val impact = buildString {
            when (riskLevel) {
                2 -> append("تحذير: الأمر ده بياخد إجراء حاسم وغير قابل للتراجع على الملفات أو القرص.")
                1 -> append("هينفذ تعديل على الملفات أو الحزم أو حالة الشبكة.")
                else -> append("هيقرأ معلومات أو يفحص بدون ما يعدل ملفات النظام.")
            }
            val targets = tokens.drop(1).filter { !it.startsWith("-") && (it.contains("/") || it.contains(".")) }
            if (targets.isNotEmpty()) {
                append("\nالهدف المذكور: ").append(targets.take(3).joinToString("، "))
            }
        }

        val dryRun = when {
            bin == "rm" -> "ls -la " + tokens.drop(1).filter { !it.startsWith("-") }.joinToString(" ").ifBlank { "." }
            bin in setOf("apt", "apt-get") && tokens.any { it in setOf("install", "remove", "upgrade") } ->
                "$cmd --dry-run"
            bin == "rsync" && !tokens.contains("-n") && !tokens.contains("--dry-run") -> "$cmd --dry-run"
            bin == "mv" || bin == "cp" -> "ls -lh " + tokens.drop(1).filter { !it.startsWith("-") }.joinToString(" ").ifBlank { "." }
            else -> null
        }

        return Explanation(
            command = cmd,
            riskLabel = riskLabel,
            riskLevel = riskLevel,
            summary = "$bin: $baseDesc",
            flags = flags,
            impactPreview = impact,
            dryRunCommand = dryRun,
        )
    }

    /** Compresses long terminal / tool outputs into 3 crisp Egyptian Arabic lines. */
    fun summarizeOutput(output: String): String {
        val lines = output.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return "المخرج فاضي — مفيش أي سطور مطبوعة."
        val errorLines = lines.filter {
            val l = it.lowercase()
            l.contains("error") || l.contains("failed") || l.contains("denied") ||
                l.contains("not found") || l.contains("exception") || l.contains("fatal")
        }
        val firstLine = lines.first().take(120)
        val lastLine = lines.last().take(120)
        return buildString {
            append("• الإجمالي: ${lines.size} سطر")
            if (errorLines.isNotEmpty()) {
                append(" · ظهر ${errorLines.size} سطر خطأ")
            }
            append("\n• أبرز سطر: ").append((errorLines.firstOrNull() ?: firstLine).take(120))
            if (lines.size > 1 && lastLine != firstLine) {
                append("\n• النهاية: ").append(lastLine)
            }
        }
    }
}

/**
 * Timestamped voice notes linked to the active workspace and optional radio/location context.
 */
object VoiceNotes {

    data class Note(
        val id: String,
        val text: String,
        val workspaceId: String,
        val ts: Long,
        val context: String = "",
    )

    private const val PREFS = "soultermx.voicenotes"
    private val prefs get() = Env.app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val items = mutableStateListOf<Note>()
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            val raw = prefs.getString("notes", null) ?: return
            val arr = JSONArray(raw)
            items.clear()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                items.add(
                    Note(
                        id = o.optString("id", ""),
                        text = o.optString("text", ""),
                        workspaceId = o.optString("ws", "default"),
                        ts = o.optLong("ts", 0L),
                        context = o.optString("ctx", ""),
                    )
                )
            }
        }
    }

    fun add(text: String, context: String = "") {
        load()
        val clean = text.trim()
        if (clean.isEmpty()) return
        items.add(0, Note("vn_" + System.currentTimeMillis(), clean, Workspaces.activeId, System.currentTimeMillis(), context))
        if (items.size > 100) items.removeRange(100, items.size)
        save()
    }

    fun remove(id: String) {
        load()
        if (items.removeAll { it.id == id }) save()
    }

    private fun save() {
        runCatching {
            val arr = JSONArray()
            items.forEach { n ->
                arr.put(
                    JSONObject()
                        .put("id", n.id)
                        .put("text", n.text)
                        .put("ws", n.workspaceId)
                        .put("ts", n.ts)
                        .put("ctx", n.context)
                )
            }
            prefs.edit().putString("notes", arr.toString()).apply()
        }
    }

    fun exportJson(): JSONArray {
        load()
        val arr = JSONArray()
        items.forEach { n ->
            arr.put(
                JSONObject()
                    .put("id", n.id)
                    .put("text", n.text)
                    .put("ws", n.workspaceId)
                    .put("ts", n.ts)
                    .put("ctx", n.context)
            )
        }
        return arr
    }

    fun importJson(arr: JSONArray): Boolean = runCatching {
        load()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            val text = o.optString("text", "")
            if (id.isBlank() || text.isBlank()) continue
            if (items.none { it.id == id }) {
                items.add(
                    Note(
                        id = id,
                        text = text,
                        workspaceId = o.optString("ws", "default"),
                        ts = o.optLong("ts", System.currentTimeMillis()),
                        context = o.optString("ctx", ""),
                    )
                )
            }
        }
        save()
        true
    }.getOrDefault(false)
}
