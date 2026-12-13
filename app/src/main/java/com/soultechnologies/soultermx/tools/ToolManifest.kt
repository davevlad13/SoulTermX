package com.soultechnologies.soultermx.tools

import com.soultechnologies.soultermx.mind.Arabic
import com.soultechnologies.soultermx.mind.Lang
import com.soultechnologies.soultermx.mind.MindLang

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
enum class ToolCategory(val en: String, val ar: String) {
    RADIO("Radio and networks", "الراديو والشبكات"),
    DEBIAN("Debian and Linux", "ديبيان ولينكس"),
    SYSTEM("Device and apps", "الجهاز والتطبيقات"),
    FILES("Files", "الملفات"),
    SELF("The mind itself", "العقل نفسه"),
    REPO("Repositories", "الريبوهات"),
}

/** One argument, with the meaning written once for both the model and the reference page. */
data class ToolParamDef(
    val name: String,
    /** "int", "string" or "object". The grammar allows exactly these. */
    val type: String,
    /** Arabic meaning, shown in the app and handed to the model next to the type. */
    val ar: String,
    val required: Boolean = false,
    /** What the app uses when he leaves it out, for the reference page. */
    val default: String = "",
    /** The same meaning in English: what the model reads when the mind runs in English. */
    val en: String = "",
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
    /** Short English name for the reference page and for the "running" line. */
    val titleEn: String = "",
    /** What comes back, in English, for the reference page. */
    val returnsEn: String = "",
    /** The same realistic command in English: what the model reads in English mode. */
    val exampleEn: String = "",
    /** What has to exist for it to work, in English. */
    val needsEn: String = "",
    /**
     * English phrases that should pick this tool with no model at all. They live here, next to
     * the tool, so the English matcher and the command library's trigger phrases have one home.
     */
    val enCues: List<String> = emptyList(),
) {
    /** The one line the model sees for this tool: name, what it does, its arguments, an example. */
    fun catalogueLine(lang: Lang = MindLang.current): String {
        val ar = lang == Lang.AR
        val sb = StringBuilder("{\"name\":\"").append(name)
            .append("\",\"desc\":\"").append(if (ar) doesAr else doesEn).append('"')
        if (params.isNotEmpty()) {
            sb.append(",\"args\":{")
            params.forEachIndexed { i, p ->
                if (i > 0) sb.append(',')
                sb.append('"').append(p.name).append("\":\"").append(p.type)
                    .append(if (p.required) " required: " else " optional: ")
                    .append(if (ar) p.ar else p.en).append('"')
            }
            sb.append('}')
        }
        sb.append(",\"example\":\"").append(if (ar) exampleAr else exampleEn).append("\"}")
        return sb.toString()
    }

    /** Everything a search box should match, normalised. */
    fun haystack(): String = Arabic.normalize(
        listOf(name, titleAr, titleEn, doesAr, doesEn, exampleAr, exampleEn, returnsAr, returnsEn, category.ar, category.en)
            .plus(params.map { it.name + " " + it.ar + " " + it.en })
            .joinToString(" ")
    )
}

object ToolManifest {

    val all: List<ToolDef> = listOf(

        // ---- the radio ----
        ToolDef(
            name = "radio_scan",
            category = ToolCategory.RADIO,
            enCues = listOf("scan the wifi", "wifi scan", "scan the air", "sweep the air", "scan for networks"),
            titleAr = "مسح الراديو",
            titleEn = "Scan the radio",
            doesAr = "يمسح الجو حوالين التليفون ويرجّع الشبكات والأجهزة اللي شافها. بيستخدم كارت الـUSB لو موصول، وإلا راديو التليفون.",
            doesEn = "Scan the air and return the access points and devices seen. Uses the USB adapter when one is plugged in, otherwise the phone's own radio.",
            params = listOf(
                ToolParamDef("seconds", "int", "كام ثانية يسمع، من 5 لـ 60", false, "settings", en = "how many seconds to listen, 5 to 60"),
            ),
            returnsAr = "عدد الشبكات والأجهزة، وأقوى 8 شبكات بإشارتها وقناتها، والبيانات الكاملة في data.",
            returnsEn = "how many networks and devices, the strongest 8 networks with signal and channel, and the full data in data.",
            exampleAr = "امسح الواي فاي حواليا",
            exampleEn = "scan the wifi around me",
            exampleArgs = "{\"seconds\":15}",
            needsAr = "شغال من غير كارت؛ الكارت بيوسّع المدى بس.",
            needsEn = "works without the adapter; the adapter only widens the range.",
        ),
        ToolDef(
            name = "radio_now",
            category = ToolCategory.RADIO,
            enCues = listOf("what do you see", "visible now", "see right now", "showing right now"),
            titleAr = "اللي شايفه دلوقتي",
            titleEn = "What I see right now",
            doesAr = "يرجّع الشبكات والأجهزة الظاهرة دلوقتي من غير مسح جديد، الأحدث الأول.",
            doesEn = "Return the access points and devices visible right now, freshest first, without starting a new scan.",
            returnsAr = "قائمة قصيرة باللي ظاهر دلوقتي مع الإشارة.",
            returnsEn = "a short list of what is visible now, with signal.",
            exampleAr = "اللي شايفه دلوقتي",
            exampleEn = "what do you see right now",
        ),
        ToolDef(
            name = "radio_devices",
            category = ToolCategory.RADIO,
            enCues = listOf("devices around", "phones around", "nearby devices", "devices nearby", "who is around"),
            titleAr = "الأجهزة حواليك",
            titleEn = "Devices around you",
            doesAr = "يرجّع الأجهزة اللي حواليه: موبايلات، ساعات، إيربودز، تراكرز. بالكارت بيشوف كمان الأجهزة اللي مش متصلة بأي شبكة.",
            doesEn = "Return the client devices around: phones, watches, earbuds, trackers. With the USB adapter these include devices that never joined a network.",
            params = listOf(
                ToolParamDef("limit", "int", "كام جهاز ترجع", false, "20", en = "how many devices to return"),
            ),
            returnsAr = "قائمة أجهزة بعنوان MAC والشركة المصنعة وآخر إشارة.",
            returnsEn = "devices with MAC address, vendor and last signal.",
            exampleAr = "وريني الأجهزة اللي حوالينا",
            exampleEn = "show me the devices around us",
            exampleArgs = "{\"limit\":20}",
        ),
        ToolDef(
            name = "radio_network_history",
            category = ToolCategory.RADIO,
            enCues = listOf("network history", "history of the networks", "networks seen before"),
            titleAr = "تاريخ الشبكات",
            titleEn = "Network history",
            doesAr = "يرجّع الشبكات المتسجلة من المسحات القديمة: أول مرة، آخر مرة، وعدد المرات.",
            doesEn = "Return access points remembered from earlier sessions with first seen, last seen and how often they were seen.",
            params = listOf(
                ToolParamDef("limit", "int", "كام صف ترجع", false, "20", en = "how many rows to return"),
            ),
            returnsAr = "جدول شبكات مسجلة مرتّب بآخر ظهور.",
            returnsEn = "remembered networks, most recently seen first.",
            exampleAr = "هات تاريخ الشبكات",
            exampleEn = "give me the network history",
            exampleArgs = "{\"limit\":20}",
        ),
        ToolDef(
            name = "radio_device_history",
            category = ToolCategory.RADIO,
            enCues = listOf("device history", "history of the devices", "devices seen before"),
            titleAr = "تاريخ الأجهزة",
            titleEn = "Device history",
            doesAr = "يرجّع الأجهزة المتسجلة من المسحات القديمة بنفس تفاصيل الشبكات.",
            doesEn = "Return devices remembered from earlier sessions with first seen, last seen and how often.",
            params = listOf(
                ToolParamDef("limit", "int", "كام صف ترجع", false, "20", en = "how many rows to return"),
            ),
            returnsAr = "جدول أجهزة مسجلة.",
            returnsEn = "remembered devices, most recently seen first.",
            exampleAr = "هات تاريخ الأجهزة",
            exampleEn = "give me the device history",
            exampleArgs = "{\"limit\":20}",
        ),
        ToolDef(
            name = "radio_diff",
            category = ToolCategory.RADIO,
            enCues = listOf("what is new", "what changed", "compare with", "since an hour ago"),
            titleAr = "إيه الجديد",
            titleEn = "What is new",
            doesAr = "يقارن دلوقتي بلحظة قبل كده: إيه اللي ظهر جديد وإيه اللي اختفى.",
            doesEn = "Compare now with a moment in the past: what appeared for the first time and what disappeared.",
            params = listOf(
                ToolParamDef("minutes", "int", "ترجع كام دقيقة لورا", false, "60", en = "how far back to compare, in minutes"),
            ),
            returnsAr = "الشبكات الجديدة واللي اختفت، والعددين.",
            returnsEn = "the networks that appeared, the ones that disappeared, and both counts.",
            exampleAr = "قارن مع اللي كان قبل 20 دقيقة",
            exampleEn = "compare with 20 minutes ago",
            exampleArgs = "{\"minutes\":20}",
        ),
        ToolDef(
            name = "radio_watch",
            category = ToolCategory.RADIO,
            enCues = listOf("watch the network", "watch network", "alert me when", "keep an eye on the network"),
            titleAr = "راقب شبكة",
            titleEn = "Watch a network",
            doesAr = "يضيف اسم شبكة لقائمة المراقبة، والتطبيق ينبّهه كل مرة تظهر.",
            doesEn = "Add a network name to the watch list so the app tells him every time it shows up.",
            params = listOf(
                ToolParamDef("ssid", "string", "اسم الشبكة بالظبط زي ما هو مكتوب", true, en = "the network name exactly as written"),
            ),
            returnsAr = "تأكيد إنها بقت مراقبة، ولو ظاهرة دلوقتي إشارتها.",
            returnsEn = "confirmation that it is watched, and its signal if it is visible now.",
            exampleAr = "راقب شبكة اسمها Vodafone",
            exampleEn = "watch the network called Vodafone",
            exampleArgs = "{\"ssid\":\"Vodafone\"}",
            writes = true,
        ),
        ToolDef(
            name = "radio_explain",
            category = ToolCategory.RADIO,
            enCues = listOf("explain the network", "explain network", "tell me about the network", "explain the device"),
            titleAr = "اشرح شبكة أو جهاز",
            titleEn = "Explain a network or device",
            doesAr = "يشرح شبكة أو جهاز: الاسم، الشركة، أول وآخر ظهور، تاريخ الإشارة، وهل فيه حاجة مريبة.",
            doesEn = "Explain one network or device: name, vendor, first seen, last seen, signal history, whether it looks cloned or suspicious.",
            params = listOf(
                ToolParamDef("target", "string", "اسم الشبكة أو عنوان MAC", true, en = "the network name or the MAC address"),
            ),
            returnsAr = "تقرير قصير عن الشبكة أو الجهاز.",
            returnsEn = "a short report on that network or device.",
            exampleAr = "اشرح لي شبكة CafeNet",
            exampleEn = "explain the network CafeNet",
            exampleArgs = "{\"target\":\"CafeNet\"}",
        ),
        ToolDef(
            name = "radio_export",
            category = ToolCategory.RADIO,
            enCues = listOf("export the networks", "export to wigle", "wigle file", "export to csv"),
            titleAr = "تصدير WiGLE",
            titleEn = "Export WiGLE",
            doesAr = "يكتب الشبكات المتسجلة في ملف CSV متوافق مع WiGLE على التليفون ويرجّع مساره.",
            doesEn = "Write the remembered access points to a WiGLE-compatible CSV on the phone and return its path.",
            returnsAr = "مسار الملف وعدد الشبكات اللي فيه.",
            returnsEn = "the file path and how many networks it holds.",
            exampleAr = "صدّر الشبكات لملف WiGLE",
            exampleEn = "export the networks to a WiGLE file",
            writes = true,
        ),

        // ---- the two shells, which is where the model used to get confused ----
        ToolDef(
            name = "debian_run",
            category = ToolCategory.DEBIAN,
            enCues = listOf("in debian", "debian", "inside linux", "apt-get", "python3", "nmap", "tcpdump", "openssl s_client", "dig", "curl", "ssh ", "netcat", "nc -", "arpscan", "whois", "iw dev"),
            titleAr = "شل ديبيان",
            titleEn = "Debian shell",
            doesAr = "ينفّذ أمر جوه ديبيان الكاملة اللي جوه التطبيق: bash وapt وpython وnmap وكل أدوات لينكس، ويرجّع المخرجات.",
            doesEn = "Run a command inside the full Debian Linux environment that lives on the phone: bash, apt, python3, nmap and the rest. Use this one when he says Debian or names a Linux tool.",
            params = listOf(
                ToolParamDef("command", "string", "الأمر اللي يتنفذ جوه ديبيان", true, en = "the command to run inside Debian"),
            ),
            returnsAr = "كود الخروج والمخرجات (أول 4000 حرف).",
            returnsEn = "the exit code and the output, first 4000 characters.",
            exampleAr = "نفذ ls -la في الديبيان",
            exampleEn = "run ls -la in Debian",
            exampleArgs = "{\"command\":\"ls -la\"}",
            writes = true,
            needsAr = "ديبيان متثبتة من الإعدادات ← ديبيان ← ثبّت.",
            needsEn = "Debian installed from Settings -> Debian -> Install.",
        ),
        ToolDef(
            name = "shell_run",
            category = ToolCategory.SYSTEM,
            enCues = listOf("android shell", "in the shell", "phone shell", "getprop", "pm list", "pm path", "dumpsys", "logcat", "/proc/net", "toybox", "ip neigh", "ip route", "netstat", "settings get", "wm size", "df -h", "am start", "ps -A", "ip addr"),
            titleAr = "شل أندرويد",
            titleEn = "Android shell",
            doesAr = "ينفّذ أمر في شل أندرويد نفسه (/system/bin/sh) على التليفون: أوامر أندرويد زي ls وcat وpm وgetprop. مش ديبيان، فمفيش bash ولا apt ولا python.",
            doesEn = "Run a command in Android's own shell (/system/bin/sh) on the phone: ls, cat, pm, getprop and other Android commands. Not Debian: no bash, no apt, no python3.",
            params = listOf(
                ToolParamDef("command", "string", "الأمر اللي يتنفذ", true, en = "the command to run"),
            ),
            returnsAr = "كود الخروج والمخرجات (أول 4000 حرف).",
            returnsEn = "the exit code and the output, first 4000 characters.",
            exampleAr = "شغل pwd في شل الأندرويد",
            exampleEn = "run pwd in the Android shell",
            exampleArgs = "{\"command\":\"pwd\"}",
            writes = true,
        ),

        // ---- the phone itself ----
        ToolDef(
            name = "device_info",
            category = ToolCategory.SYSTEM,
            enCues = listOf("device info", "battery", "free memory", "free storage", "phone model", "how much space"),
            titleAr = "معلومات الجهاز",
            titleEn = "Device info",
            doesAr = "يرجّع موديل التليفون، نسخة أندرويد، البطارية، الرام الفاضية، والتخزين الفاضي.",
            doesEn = "Return the phone model, Android version, battery percentage, free memory and free storage.",
            returnsAr = "سطور قصيرة بالبطارية والرام والتخزين، وحالة العقل.",
            returnsEn = "short lines for battery, memory and storage, plus the mind's state.",
            exampleAr = "قولي معلومات الجهاز",
            exampleEn = "tell me the device info",
        ),
        ToolDef(
            name = "apps_list",
            category = ToolCategory.SYSTEM,
            enCues = listOf("installed apps", "list apps", "is there an app", "which apps", "app called"),
            titleAr = "التطبيقات",
            titleEn = "Apps",
            doesAr = "يسرد التطبيقات المتثبتة، ولو فيه كلمة بحث يفلتر بيها.",
            doesEn = "List installed apps, optionally filtered by a text query.",
            params = listOf(
                ToolParamDef("query", "string", "كلمة بحث في اسم التطبيق أو الباكدج", false, "all", en = "text to filter app names or packages by"),
            ),
            returnsAr = "لائحة بأسماء التطبيقات والباكدج، وعددها.",
            returnsEn = "app names and packages, and how many there are.",
            exampleAr = "فيه تطبيق اسمه واتساب؟",
            exampleEn = "is there an app called WhatsApp?",
            exampleArgs = "{\"query\":\"واتساب\"}",
        ),
        ToolDef(
            name = "files_list",
            category = ToolCategory.FILES,
            enCues = listOf("list files", "files in", "what is in the folder", "list the folder"),
            titleAr = "قائمة ملفات",
            titleEn = "List files",
            doesAr = "يعرض محتويات مجلد على التليفون بأحجامها.",
            doesEn = "List a directory on the phone with the size of each entry.",
            params = listOf(
                ToolParamDef("path", "string", "المسار اللي يتعرض", false, "/sdcard", en = "the directory to list"),
            ),
            returnsAr = "اسم كل عنصر وحجمه، وعدد العناصر.",
            returnsEn = "each entry with its size, and how many entries.",
            exampleAr = "وريني ملفات /sdcard",
            exampleEn = "show me the files in /sdcard",
            exampleArgs = "{\"path\":\"/sdcard\"}",
        ),
        ToolDef(
            name = "file_read",
            category = ToolCategory.FILES,
            enCues = listOf("read the file", "read file", "show me the file", "cat the file", "open the file"),
            titleAr = "قراءة ملف",
            titleEn = "Read a file",
            doesAr = "يقرا أول سطور ملف نصي ويعرضها.",
            doesEn = "Read the first lines of a text file and return them.",
            params = listOf(
                ToolParamDef("path", "string", "مسار الملف", true, en = "the file path"),
                ToolParamDef("lines", "int", "كام سطر يقرا، من 1 لـ 400", false, "80", en = "how many lines to read, 1 to 400"),
            ),
            returnsAr = "أول السطور في بلوك كود، وحجم الملف.",
            returnsEn = "the first lines in a code block, and the file size.",
            exampleAr = "اقرا /sdcard/notes.txt",
            exampleEn = "read /sdcard/notes.txt",
            exampleArgs = "{\"path\":\"/sdcard/notes.txt\"}",
        ),

        // ---- the mind itself ----
        ToolDef(
            name = "skills_list",
            category = ToolCategory.SELF,
            enCues = listOf("the skills", "what did you learn", "learned skills"),
            titleAr = "المهارات",
            titleEn = "Skills",
            doesAr = "يعرض المهارات اللي اتعلمها في تلخيص الليل، وكل واحدة نجحت كام مرة وفشلت كام.",
            doesEn = "List the skills learned during the nightly pass, with how often each worked and failed.",
            returnsAr = "لائحة مهارات مع الأداة اللي بتستخدمها وعدد النجاح والفشل.",
            returnsEn = "skills with the tool each one uses and how often it worked and failed.",
            exampleAr = "وريني المهارات",
            exampleEn = "show me the skills",
        ),
        ToolDef(
            name = "skill_save",
            category = ToolCategory.SELF,
            enCues = listOf("save a skill", "save this as a skill", "remember this as a skill"),
            titleAr = "احفظ مهارة",
            titleEn = "Save a skill",
            doesAr = "يحفظ مهارة قابلة لإعادة الاستخدام: اسم، والأداة اللي تتنادى، والوسائط.",
            doesEn = "Save a reusable skill: a name, the tool to call and the arguments to call it with.",
            params = listOf(
                ToolParamDef("name", "string", "اسم عربي قصير للمهارة", true, en = "a short name for the skill"),
                ToolParamDef("tool", "string", "اسم الأداة اللي تتنادى", true, en = "the tool to call"),
                ToolParamDef("args", "object", "وسائط الأداة كـ JSON", false, "{}", en = "the tool arguments as JSON"),
            ),
            returnsAr = "تأكيد بالاسم والأداة والوسائط اللي اتحفظت.",
            returnsEn = "confirmation with the saved name, tool and arguments.",
            exampleAr = "احفظ مهارة اسمها فحص الشبكة تنفذ radio_scan",
            exampleEn = "save a skill called network check that runs radio_scan",
            exampleArgs = "{\"name\":\"فحص الشبكة\",\"tool\":\"radio_scan\",\"args\":{}}",
            writes = true,
        ),
        ToolDef(
            name = "log_recent",
            category = ToolCategory.SELF,
            enCues = listOf("action log", "what did you run", "what have you done", "recent actions"),
            titleAr = "سجل الأفعال",
            titleEn = "Action log",
            doesAr = "يرجّع سجل الأفعال: كل أداة نادها العقل بوسائطها ونتيجتها ووقتها.",
            doesEn = "Return the action log: every tool the mind called, with its arguments, result and time.",
            params = listOf(
                ToolParamDef("limit", "int", "كام صف ترجع، من 1 لـ 100", false, "15", en = "how many rows to return, 1 to 100"),
            ),
            returnsAr = "سطور بالوقت واسم الأداة والوسائط والنتيجة.",
            returnsEn = "lines with time, tool name, arguments and result.",
            exampleAr = "وريني سجل الأفعال",
            exampleEn = "show me the action log",
            exampleArgs = "{\"limit\":15}",
        ),

        // ---- the quick tools: the matcher starts them, the model never sees them ----
        ToolDef(
            name = "calc",
            category = ToolCategory.SYSTEM,
            titleAr = "احسب",
            titleEn = "Calculate",
            doesAr = "يحسب تعبير حسابي بسيط: جمع وطرح وضرب وقسمة وأس وأقواس.",
            doesEn = "Work out a simple arithmetic expression: add, subtract, multiply, divide, power, brackets.",
            params = listOf(ToolParamDef("expr", "string", "التعبير الحسابي", true, en = "the arithmetic expression")),
            returnsAr = "النتيجة، أو إن التعبير مش مفهوم.",
            returnsEn = "the result, or that the expression was not understood.",
            exampleAr = "احسب 12*7+3",
            exampleEn = "calculate 12*7+3",
            exampleArgs = "{\"expr\":\"12*7+3\"}",
            matcherOnly = true,
            enCues = listOf("calculate", "calc ", "how much is"),
        ),
        ToolDef(
            name = "hash_text",
            category = ToolCategory.SYSTEM,
            titleAr = "بصمة نص",
            titleEn = "Hash a text",
            doesAr = "يطلع بصمة نص: MD5 أو SHA-1 أو SHA-256.",
            doesEn = "Print the hash of a text: MD5, SHA-1 or SHA-256.",
            params = listOf(
                ToolParamDef("text", "string", "النص", true, en = "the text"),
                ToolParamDef("alg", "string", "md5 أو sha1 أو sha256", false, en = "md5, sha1 or sha256"),
            ),
            returnsAr = "البصمة بالهيكس.",
            returnsEn = "the hash in hex.",
            exampleAr = "هات بصمة sha256 للنص abc",
            exampleEn = "hash abc with sha256",
            exampleArgs = "{\"text\":\"abc\",\"alg\":\"sha256\"}",
            matcherOnly = true,
            enCues = listOf("sha256", "sha-256", "md5", "sha1", "hash of"),
        ),
        ToolDef(
            name = "net_probe",
            category = ToolCategory.RADIO,
            titleAr = "اختبر الشبكة",
            titleEn = "Probe a host",
            doesAr = "يجاوب على اسم دومين، أو يختبر بورت بـTCP، أو يمسح بورتات معروفة على جهاز انت كتبته. مش ICMP.",
            doesEn = "Resolve a name, test one port over TCP, or scan common ports on a host you name. Not ICMP.",
            params = listOf(
                ToolParamDef("host", "string", "الاسم أو العنوان", true, en = "the host name or address"),
                ToolParamDef("mode", "string", "dns أو tcp أو scan", false, en = "dns, tcp or scan"),
            ),
            returnsAr = "العناوين، أو زمن الرد، أو البورتات المفتوحة.",
            returnsEn = "the addresses, the round trip, or the open ports.",
            exampleAr = "اعمل dns على example.com",
            exampleEn = "dns lookup example.com",
            exampleArgs = "{\"host\":\"example.com\",\"mode\":\"dns\"}",
            matcherOnly = true,
            needsAr = "نت.",
            needsEn = "internet.",
            enCues = listOf("dns lookup", "tcp ping", "ping the host"),
        ),
        ToolDef(
            name = "whois_lookup",
            category = ToolCategory.RADIO,
            titleAr = "whois",
            titleEn = "Whois",
            doesAr = "يسأل whois عن دومين أو عنوان ويرجع التسجيل.",
            doesEn = "Ask whois about a domain or address and return the record.",
            params = listOf(ToolParamDef("query", "string", "الدومين أو العنوان", true, en = "the domain or address")),
            returnsAr = "نص التسجيل، أو إن مفيش رد.",
            returnsEn = "the record text, or that nothing answered.",
            exampleAr = "مين صاحب example.com؟ whois",
            exampleEn = "whois example.com",
            exampleArgs = "{\"query\":\"example.com\"}",
            matcherOnly = true,
            needsAr = "نت.",
            needsEn = "internet.",
            enCues = listOf("whois"),
        ),

        // ---- repositories: the matcher starts it, the model never sees it ----
        ToolDef(
            name = "repo_onboard",
            category = ToolCategory.REPO,
            enCues = listOf("open the repo", "clone the repo", "github.com/", "gitlab.com/"),
            titleAr = "افتح ريبو",
            titleEn = "Open a repo",
            doesAr = "ياخد لينك ريبو، ينسخه جوه ديبيان، يقرا README، يقرر يشغله فين، ويشغّل نقطة البداية ويوريه الخطأ الحقيقي.",
            doesEn = "Take a repository link, clone it inside Debian, read the README, work out what it is and where it can run, then run its entry point and show the real error if it breaks.",
            params = listOf(
                ToolParamDef("url", "string", "لينك الريبو على GitHub أو GitLab", true, en = "the repository link on GitHub or GitLab"),
            ),
            returnsAr = "خطوات اللي عملها، والقرار، ومخرجات نقطة التشغيل أو الخطأ الحقيقي.",
            returnsEn = "the steps it took, the decision, and the entry point's output or the real error.",
            exampleAr = "افتح https://github.com/owner/repo",
            exampleEn = "open https://github.com/owner/repo",
            exampleArgs = "{\"url\":\"https://github.com/owner/repo\"}",
            writes = true,
            matcherOnly = true,
            needsAr = "ديبيان متثبتة، ونت.",
            needsEn = "Debian installed, and internet.",
        ),

        // ---- the off-phone runner: the one surface that cannot run on the phone ----
        // The manifest entry only: no executor case is added here, so nothing can run it yet. The
        // dispatcher lands with it, and the model has to be trained on the grown prompt first.
        ToolDef(
            name = "remote_run",
            category = ToolCategory.REPO,
            enCues = listOf("docker", "container", "on the runner", "off the phone"),
            titleAr = "شغّل على الـrunner",
            titleEn = "Run on the runner",
            doesAr = "يبعت أمر واحد للـrunner بره الموبايل، ينفذه جوه حاوية Docker، ويرجّع المخرجات وكود الخروج.",
            doesEn = "Run one command inside a Docker container on the off-phone runner and return its output.",
            params = listOf(
                ToolParamDef("command", "string", "الأمر اللي هيتنفذ جوه الحاوية", true, en = "the command to run inside the container"),
                ToolParamDef("image", "string", "صورة Docker، الافتراضي ubuntu:24.04", false, default = "ubuntu:24.04", en = "Docker image, default ubuntu:24.04"),
                ToolParamDef("timeout_seconds", "int", "أقصى وقت بالثواني، الافتراضي 300", false, default = "300", en = "max seconds, default 300"),
            ),
            returnsAr = "مخرجات الأمر وكود الخروج، أو سبب الفشل.",
            returnsEn = "the command's output and exit code, or why it failed.",
            exampleAr = "شغّل docker build على الـrunner",
            exampleEn = "build the docker image on the runner",
            exampleArgs = "{\"command\":\"docker build -t app .\"}",
            writes = true,
            needsAr = "نت، وتوكن GitHub.",
            needsEn = "internet and the GitHub token.",
        ),

        // The other half of a job that outlived its turn. It exists so the mind can come back to a
        // job it started, and for nothing else: the words say so, because a model that treats this
        // as a general "get a result" tool would stop starting work and start asking for it.
        ToolDef(
            name = "remote_result",
            category = ToolCategory.REPO,
            enCues = listOf("check the docker job", "is the docker job done", "the runner job again"),
            titleAr = "نتيجة شغل الـrunner",
            titleEn = "Result of a runner job",
            doesAr = "يجيب نتيجة شغل على الـrunner لسه ما خلصش. للأمر اللي remote_run رجّع إنه لسه شغال بس؛ لو عايز تبدأ شغل جديد، دي remote_run.",
            doesEn = "Collect the result of a runner job that was still running. Use it only for a job id an earlier remote_run returned; to start work, call remote_run.",
            params = listOf(
                ToolParamDef("job_id", "string", "رقم الشغل اللي remote_run رجّعه", true, en = "the job id remote_run returned"),
            ),
            returnsAr = "مخرجات الأمر وكود الخروج، أو إنه لسه شغال، أو سبب الفشل.",
            returnsEn = "the command's output and exit code, or that it is still running, or why it failed.",
            exampleAr = "اتأكد من شغل الـdocker اللي بدأته",
            exampleEn = "check the docker job again",
            exampleArgs = "{\"job_id\":\"3f9c1d7a\"}",
            writes = false,
            needsAr = "نت، وتوكن GitHub.",
            needsEn = "internet and the GitHub token.",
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
