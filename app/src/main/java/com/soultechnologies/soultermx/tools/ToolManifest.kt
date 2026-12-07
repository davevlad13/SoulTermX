package com.soultechnologies.soultermx.tools

import com.soultechnologies.soultermx.mind.Arabic

/**
 * THE tools manifest: one machine-readable list, and the only place a tool is described.
 *
 * Everything else is generated from it:
 *  - [ToolDef.catalogueLine] is the line the model reads (Prompt.system)
 *  - the tool names in the GBNF grammar (Prompt.grammar)
 *  - [Tools.all], the registry the executor, the control screen and the nightly pass use
 *  - the reference screen (ui/ToolsScreen) he can browse
 *  - ToolsManifestTest, which fails the build if the prompt and the grammar ever disagree
 *
 * A tool is added here once. Nothing else in the app spells out a tool name, an argument or an
 * example command.
 */
enum class ToolCategory(val ar: String) {
    RADIO("الراديو والشبكات"),
    DEBIAN("ديبيان ولينكس"),
    SYSTEM("الجهاز والتطبيقات"),
    FILES("الملفات"),
    SELF("العقل نفسه"),
    REPO("الريبوهات"),
}

/** One argument, with the meaning written once for both the model and the reference page. */
data class ToolParamDef(
    val name: String,
    /** "int", "string" or "object". The grammar allows exactly these. */
    val type: String,
    /** Arabic meaning, shown in the app and handed to the model next to the type. */
    val ar: String,
    val required: Boolean = false,
    /** What the app uses when he leaves it out, in Arabic, for the reference page. */
    val default: String = "",
)

data class ToolDef(
    val name: String,
    val category: ToolCategory,
    /** Short Arabic name for the app. */
    val titleAr: String,
    /** One Arabic line: what it does, for the reference page. */
    val doesAr: String,
    /** The same fact in English, because the base models are not Arabic-first. */
    val doesEn: String,
    val params: List<ToolParamDef> = emptyList(),
    /** What comes back, in Arabic, for the reference page. */
    val returnsAr: String,
    /** One realistic Egyptian-Arabic command that should pick this tool. */
    val exampleAr: String,
    /** The call that example turns into, as JSON text. */
    val exampleArgs: String = "{}",
    val writes: Boolean = false,
    /** Chosen by the Arabic matcher only: never offered to the model. */
    val matcherOnly: Boolean = false,
    /** What has to exist for it to work, in Arabic. Empty means it always works. */
    val needsAr: String = "",
) {
    /** The one line the model sees for this tool: name, what it does, its arguments, an example. */
    fun catalogueLine(): String {
        val sb = StringBuilder("{\"name\":\"").append(name)
            .append("\",\"desc\":\"").append(doesEn).append('"')
        if (params.isNotEmpty()) {
            sb.append(",\"args\":{")
            params.forEachIndexed { i, p ->
                if (i > 0) sb.append(',')
                sb.append('"').append(p.name).append("\":\"").append(p.type)
                    .append(if (p.required) " required: " else " optional: ")
                    .append(p.ar).append('"')
            }
            sb.append('}')
        }
        sb.append(",\"example\":\"").append(exampleAr).append("\"}")
        return sb.toString()
    }

    /** Everything a search box should match, normalised. */
    fun haystack(): String = Arabic.normalize(
        listOf(name, titleAr, doesAr, doesEn, exampleAr, returnsAr, category.ar)
            .plus(params.map { it.name + " " + it.ar })
            .joinToString(" ")
    )
}

object ToolManifest {

    val all: List<ToolDef> = listOf(

        // ---- the radio ----
        ToolDef(
            name = "radio_scan",
            category = ToolCategory.RADIO,
            titleAr = "مسح الراديو",
            doesAr = "يمسح الجو حوالين التليفون ويرجّع الشبكات والأجهزة اللي شافها. بيستخدم كارت الـUSB لو موصول، وإلا راديو التليفون.",
            doesEn = "Scan the air and return the access points and devices seen. Uses the USB adapter when one is plugged in, otherwise the phone's own radio.",
            params = listOf(
                ToolParamDef("seconds", "int", "كام ثانية يسمع، من 5 لـ 60", false, "من الإعدادات"),
            ),
            returnsAr = "عدد الشبكات والأجهزة، وأقوى 8 شبكات بإشارتها وقناتها، والبيانات الكاملة في data.",
            exampleAr = "امسح الواي فاي حواليا",
            exampleArgs = "{\"seconds\":15}",
            needsAr = "شغال من غير كارت؛ الكارت بيوسّع المدى بس.",
        ),
        ToolDef(
            name = "radio_now",
            category = ToolCategory.RADIO,
            titleAr = "اللي شايفه دلوقتي",
            doesAr = "يرجّع الشبكات والأجهزة الظاهرة دلوقتي من غير مسح جديد، الأحدث الأول.",
            doesEn = "Return the access points and devices visible right now, freshest first, without starting a new scan.",
            returnsAr = "قائمة قصيرة باللي ظاهر دلوقتي مع الإشارة.",
            exampleAr = "اللي شايفه دلوقتي",
        ),
        ToolDef(
            name = "radio_devices",
            category = ToolCategory.RADIO,
            titleAr = "الأجهزة حواليك",
            doesAr = "يرجّع الأجهزة اللي حواليه: موبايلات، ساعات، إيربودز، تراكرز. بالكارت بيشوف كمان الأجهزة اللي مش متصلة بأي شبكة.",
            doesEn = "Return the client devices around: phones, watches, earbuds, trackers. With the USB adapter these include devices that never joined a network.",
            params = listOf(
                ToolParamDef("limit", "int", "كام جهاز ترجع", false, "20"),
            ),
            returnsAr = "قائمة أجهزة بعنوان MAC والشركة المصنعة وآخر إشارة.",
            exampleAr = "وريني الأجهزة اللي حوالينا",
            exampleArgs = "{\"limit\":20}",
        ),
        ToolDef(
            name = "radio_network_history",
            category = ToolCategory.RADIO,
            titleAr = "تاريخ الشبكات",
            doesAr = "يرجّع الشبكات المتسجلة من المسحات القديمة: أول مرة، آخر مرة، وعدد المرات.",
            doesEn = "Return access points remembered from earlier sessions with first seen, last seen and how often they were seen.",
            params = listOf(
                ToolParamDef("limit", "int", "كام صف ترجع", false, "20"),
            ),
            returnsAr = "جدول شبكات مسجلة مرتّب بآخر ظهور.",
            exampleAr = "هات تاريخ الشبكات",
            exampleArgs = "{\"limit\":20}",
        ),
        ToolDef(
            name = "radio_device_history",
            category = ToolCategory.RADIO,
            titleAr = "تاريخ الأجهزة",
            doesAr = "يرجّع الأجهزة المتسجلة من المسحات القديمة بنفس تفاصيل الشبكات.",
            doesEn = "Return devices remembered from earlier sessions with first seen, last seen and how often.",
            params = listOf(
                ToolParamDef("limit", "int", "كام صف ترجع", false, "20"),
            ),
            returnsAr = "جدول أجهزة مسجلة.",
            exampleAr = "هات تاريخ الأجهزة",
            exampleArgs = "{\"limit\":20}",
        ),
        ToolDef(
            name = "radio_diff",
            category = ToolCategory.RADIO,
            titleAr = "إيه الجديد",
            doesAr = "يقارن دلوقتي بلحظة قبل كده: إيه اللي ظهر جديد وإيه اللي اختفى.",
            doesEn = "Compare now with a moment in the past: what appeared for the first time and what disappeared.",
            params = listOf(
                ToolParamDef("minutes", "int", "ترجع كام دقيقة لورا", false, "60"),
            ),
            returnsAr = "الشبكات الجديدة واللي اختفت، والعددين.",
            exampleAr = "قارن مع اللي كان قبل 20 دقيقة",
            exampleArgs = "{\"minutes\":20}",
        ),
        ToolDef(
            name = "radio_watch",
            category = ToolCategory.RADIO,
            titleAr = "راقب شبكة",
            doesAr = "يضيف اسم شبكة لقائمة المراقبة، والتطبيق ينبّهه كل مرة تظهر.",
            doesEn = "Add a network name to the watch list so the app tells him every time it shows up.",
            params = listOf(
                ToolParamDef("ssid", "string", "اسم الشبكة بالظبط زي ما هو مكتوب", true),
            ),
            returnsAr = "تأكيد إنها بقت مراقبة، ولو ظاهرة دلوقتي إشارتها.",
            exampleAr = "راقب شبكة اسمها Vodafone",
            exampleArgs = "{\"ssid\":\"Vodafone\"}",
            writes = true,
        ),
        ToolDef(
            name = "radio_explain",
            category = ToolCategory.RADIO,
            titleAr = "اشرح شبكة أو جهاز",
            doesAr = "يشرح شبكة أو جهاز: الاسم، الشركة، أول وآخر ظهور، تاريخ الإشارة، وهل فيه حاجة مريبة.",
            doesEn = "Explain one network or device: name, vendor, first seen, last seen, signal history, whether it looks cloned or suspicious.",
            params = listOf(
                ToolParamDef("target", "string", "اسم الشبكة أو عنوان MAC", true),
            ),
            returnsAr = "تقرير قصير عن الشبكة أو الجهاز.",
            exampleAr = "اشرح لي شبكة CafeNet",
            exampleArgs = "{\"target\":\"CafeNet\"}",
        ),
        ToolDef(
            name = "radio_export",
            category = ToolCategory.RADIO,
            titleAr = "تصدير WiGLE",
            doesAr = "يكتب الشبكات المتسجلة في ملف CSV متوافق مع WiGLE على التليفون ويرجّع مساره.",
            doesEn = "Write the remembered access points to a WiGLE-compatible CSV on the phone and return its path.",
            returnsAr = "مسار الملف وعدد الشبكات اللي فيه.",
            exampleAr = "صدّر الشبكات لملف WiGLE",
            writes = true,
        ),

        // ---- the two shells, which is where the model used to get confused ----
        ToolDef(
            name = "debian_run",
            category = ToolCategory.DEBIAN,
            titleAr = "شل ديبيان",
            doesAr = "ينفّذ أمر جوه ديبيان الكاملة اللي جوه التطبيق: bash وapt وpython وnmap وكل أدوات لينكس، ويرجّع المخرجات.",
            doesEn = "Run a command inside the full Debian Linux environment that lives on the phone: bash, apt, python3, nmap and the rest. Use this one when he says Debian or names a Linux tool.",
            params = listOf(
                ToolParamDef("command", "string", "الأمر اللي يتنفذ جوه ديبيان", true),
            ),
            returnsAr = "كود الخروج والمخرجات (أول 4000 حرف).",
            exampleAr = "نفذ ls -la في الديبيان",
            exampleArgs = "{\"command\":\"ls -la\"}",
            writes = true,
            needsAr = "ديبيان متثبتة من الإعدادات ← ديبيان ← ثبّت.",
        ),
        ToolDef(
            name = "shell_run",
            category = ToolCategory.SYSTEM,
            titleAr = "شل أندرويد",
            doesAr = "ينفّذ أمر في شل أندرويد نفسه (/system/bin/sh) على التليفون: أوامر أندرويد زي ls وcat وpm وgetprop. مش ديبيان، فمفيش bash ولا apt ولا python.",
            doesEn = "Run a command in Android's own shell (/system/bin/sh) on the phone: ls, cat, pm, getprop and other Android commands. Not Debian: no bash, no apt, no python3.",
            params = listOf(
                ToolParamDef("command", "string", "الأمر اللي يتنفذ", true),
            ),
            returnsAr = "كود الخروج والمخرجات (أول 4000 حرف).",
            exampleAr = "شغل pwd في شل الأندرويد",
            exampleArgs = "{\"command\":\"pwd\"}",
            writes = true,
        ),

        // ---- the phone itself ----
        ToolDef(
            name = "device_info",
            category = ToolCategory.SYSTEM,
            titleAr = "معلومات الجهاز",
            doesAr = "يرجّع موديل التليفون، نسخة أندرويد، البطارية، الرام الفاضية، والتخزين الفاضي.",
            doesEn = "Return the phone model, Android version, battery percentage, free memory and free storage.",
            returnsAr = "سطور قصيرة بالبطارية والرام والتخزين، وحالة العقل.",
            exampleAr = "قولي معلومات الجهاز",
        ),
        ToolDef(
            name = "apps_list",
            category = ToolCategory.SYSTEM,
            titleAr = "التطبيقات",
            doesAr = "يسرد التطبيقات المتثبتة، ولو فيه كلمة بحث يفلتر بيها.",
            doesEn = "List installed apps, optionally filtered by a text query.",
            params = listOf(
                ToolParamDef("query", "string", "كلمة بحث في اسم التطبيق أو الباكدج", false, "كل التطبيقات"),
            ),
            returnsAr = "لائحة بأسماء التطبيقات والباكدج، وعددها.",
            exampleAr = "فيه تطبيق اسمه واتساب؟",
            exampleArgs = "{\"query\":\"واتساب\"}",
        ),
        ToolDef(
            name = "files_list",
            category = ToolCategory.FILES,
            titleAr = "قائمة ملفات",
            doesAr = "يعرض محتويات مجلد على التليفون بأحجامها.",
            doesEn = "List a directory on the phone with the size of each entry.",
            params = listOf(
                ToolParamDef("path", "string", "المسار اللي يتعرض", false, "/sdcard"),
            ),
            returnsAr = "اسم كل عنصر وحجمه، وعدد العناصر.",
            exampleAr = "وريني ملفات /sdcard",
            exampleArgs = "{\"path\":\"/sdcard\"}",
        ),
        ToolDef(
            name = "file_read",
            category = ToolCategory.FILES,
            titleAr = "قراءة ملف",
            doesAr = "يقرا أول سطور ملف نصي ويعرضها.",
            doesEn = "Read the first lines of a text file and return them.",
            params = listOf(
                ToolParamDef("path", "string", "مسار الملف", true),
                ToolParamDef("lines", "int", "كام سطر يقرا، من 1 لـ 400", false, "80"),
            ),
            returnsAr = "أول السطور في بلوك كود، وحجم الملف.",
            exampleAr = "اقرا /sdcard/notes.txt",
            exampleArgs = "{\"path\":\"/sdcard/notes.txt\"}",
        ),

        // ---- the mind itself ----
        ToolDef(
            name = "skills_list",
            category = ToolCategory.SELF,
            titleAr = "المهارات",
            doesAr = "يعرض المهارات اللي اتعلمها في تلخيص الليل، وكل واحدة نجحت كام مرة وفشلت كام.",
            doesEn = "List the skills learned during the nightly pass, with how often each worked and failed.",
            returnsAr = "لائحة مهارات مع الأداة اللي بتستخدمها وعدد النجاح والفشل.",
            exampleAr = "وريني المهارات",
        ),
        ToolDef(
            name = "skill_save",
            category = ToolCategory.SELF,
            titleAr = "احفظ مهارة",
            doesAr = "يحفظ مهارة قابلة لإعادة الاستخدام: اسم، والأداة اللي تتنادى، والوسائط.",
            doesEn = "Save a reusable skill: a name, the tool to call and the arguments to call it with.",
            params = listOf(
                ToolParamDef("name", "string", "اسم عربي قصير للمهارة", true),
                ToolParamDef("tool", "string", "اسم الأداة اللي تتنادى", true),
                ToolParamDef("args", "object", "وسائط الأداة كـ JSON", false, "{}"),
            ),
            returnsAr = "تأكيد بالاسم والأداة والوسائط اللي اتحفظت.",
            exampleAr = "احفظ مهارة اسمها فحص الشبكة تنفذ radio_scan",
            exampleArgs = "{\"name\":\"فحص الشبكة\",\"tool\":\"radio_scan\",\"args\":{}}",
            writes = true,
        ),
        ToolDef(
            name = "log_recent",
            category = ToolCategory.SELF,
            titleAr = "سجل الأفعال",
            doesAr = "يرجّع سجل الأفعال: كل أداة نادها العقل بوسائطها ونتيجتها ووقتها.",
            doesEn = "Return the action log: every tool the mind called, with its arguments, result and time.",
            params = listOf(
                ToolParamDef("limit", "int", "كام صف ترجع، من 1 لـ 100", false, "15"),
            ),
            returnsAr = "سطور بالوقت واسم الأداة والوسائط والنتيجة.",
            exampleAr = "وريني سجل الأفعال",
            exampleArgs = "{\"limit\":15}",
        ),

        // ---- repositories: the matcher starts it, the model never sees it ----
        ToolDef(
            name = "repo_onboard",
            category = ToolCategory.REPO,
            titleAr = "افتح ريبو",
            doesAr = "ياخد لينك ريبو، ينسخه جوه ديبيان، يقرا README، يقرر يشغله فين، ويشغّل نقطة البداية ويوريه الخطأ الحقيقي.",
            doesEn = "Take a repository link, clone it inside Debian, read the README, work out what it is and where it can run, then run its entry point and show the real error if it breaks.",
            params = listOf(
                ToolParamDef("url", "string", "لينك الريبو على GitHub أو GitLab", true),
            ),
            returnsAr = "خطوات اللي عملها، والقرار، ومخرجات نقطة التشغيل أو الخطأ الحقيقي.",
            exampleAr = "افتح https://github.com/owner/repo",
            exampleArgs = "{\"url\":\"https://github.com/owner/repo\"}",
            writes = true,
            matcherOnly = true,
            needsAr = "ديبيان متثبتة، ونت.",
        ),
    )

    fun byName(name: String): ToolDef? = all.firstOrNull { it.name == name }

    /** The tools the model is offered: everything that is not matcher-only, minus what is off. */
    fun forModel(enabledNames: List<String>): List<ToolDef> =
        all.filter { !it.matcherOnly && it.name in enabledNames }

    /** Category by category, in manifest order, for the reference screen. */
    fun grouped(query: String = ""): List<Pair<ToolCategory, List<ToolDef>>> {
        val q = Arabic.normalize(query).trim()
        val hits = if (q.isEmpty()) all else all.filter { it.haystack().contains(q) }
        return ToolCategory.entries.mapNotNull { c ->
            val rows = hits.filter { it.category == c }
            if (rows.isEmpty()) null else c to rows
        }
    }

    /** How many arguments the whole manifest declares. */
    fun paramCount(): Int = all.sumOf { it.params.size }
}
