package com.soultechnologies.soultermx.tools

/**
 * THE command library: the real commands worth running on this phone, written down once.
 *
 * Three things are generated from this list and nothing else spells a command out:
 *  - [index] is the compact block the model reads, so it can map a request onto a known command
 *    instead of inventing one;
 *  - ui/CommandsScreen is the browsable library, grouped by tool and by task, with copy and run;
 *  - CommandManifestTest, which fails the build if an entry names a tool that does not exist, if
 *    its arguments are not the tool's arguments, if it carries no safety tag, or if its English
 *    trigger phrase does not route back to its own tool through the matcher.
 *
 * The safety tag is the only brake: read-only runs from a tap, anything else asks him first.
 */
enum class Safety(val en: String, val ar: String) {
    READ_ONLY("read-only", "قراءة بس"),
    CHANGES("changes something", "بيغيّر حاجة"),
    SENDS("sends traffic", "بيبعت ترافيك"),
}

data class CommandDef(
    val id: String,
    val tool: String,
    /** The task it belongs to, for the second grouping in the library. */
    val task: String,
    val nameEn: String,
    val nameAr: String,
    /** One line: what it does. */
    val whatEn: String,
    /** The exact argument set the tool takes, as JSON text. */
    val argsJson: String,
    val safety: Safety,
    /** One English phrase that has to route to [tool] through the matcher. */
    val trigger: String,
    /** Where this does not work on Android 10 without root. Empty means no known caveat. */
    val caveat: String = "",
    /** The shortest form that still says what runs, for the model's full command index. */
    val brief: String = "",
)

object CommandManifest {

    val all: List<CommandDef> = listOf(

        // ---- nmap, inside Debian ----
        CommandDef("deb-nmap-ping", "debian_run", "discovery", "Nmap ping sweep", "مسح الأجهزة بـnmap",
            "Find the hosts that answer on the local network.",
            """{"command":"nmap -sn 192.168.1.0/24"}""", Safety.SENDS,
            "run nmap ping sweep on the local network",
            "Discovery on a local subnet uses ARP, which needs root; unprivileged nmap falls back to a TCP ping and can miss quiet hosts.", brief = "nmap -sn <net>"),
        CommandDef("deb-nmap-ports", "debian_run", "discovery", "Nmap top 100 ports", "أشهر 100 بورت",
            "TCP connect scan of the 100 most common ports on one host.",
            """{"command":"nmap -sT --top-ports 100 192.168.1.1"}""", Safety.SENDS,
            "run nmap top ports against the router",
            "Uses -sT (connect scan), the scan type that works without root.", brief = "nmap -sT --top-ports 100 <host>"),
        CommandDef("deb-nmap-service", "debian_run", "discovery", "Nmap service versions", "إصدارات الخدمات",
            "Name and version of the services on the open ports.",
            """{"command":"nmap -sT -sV -p 1-1000 192.168.1.1"}""", Safety.SENDS,
            "run nmap service detection on the router", brief = "nmap -sT -sV -p1-1000 <host>"),
        CommandDef("deb-nmap-subnet", "debian_run", "discovery", "Nmap services on the subnet", "خدمات الشبكة كلها",
            "Service versions for the usual web ports across the whole subnet.",
            """{"command":"nmap -sT -sV -p 22,80,443,8080 192.168.1.0/24"}""", Safety.SENDS,
            "run nmap service detection on the whole subnet", brief = "nmap -sT -sV -p22,80,443,8080 <net>"),
        CommandDef("deb-nmap-script", "debian_run", "discovery", "Nmap safe scripts", "سكربتات nmap الآمنة",
            "Run the NSE scripts in the safe category against one host.",
            """{"command":"nmap -sT -Pn --script safe -p 22,80,443 192.168.1.1"}""", Safety.SENDS,
            "run nmap safe scripts on the router", brief = "nmap -sT -Pn --script safe -p22,80,443 <host>"),

        // ---- tcpdump, inside Debian ----
        CommandDef("deb-tcpdump-ifaces", "debian_run", "capture", "Capture interfaces", "واجهات الالتقاط",
            "List the interfaces tcpdump can open.",
            """{"command":"tcpdump -D"}""", Safety.READ_ONLY,
            "list the capture interfaces with tcpdump -D",
            "Listing works, but capturing on a non-root phone cannot open a raw socket: expect a permission error on any capture below.", brief = "tcpdump -D"),
        CommandDef("deb-tcpdump-arp", "debian_run", "capture", "Capture ARP", "التقاط ARP",
            "Watch ARP traffic to see who is talking to whom on the link.",
            """{"command":"tcpdump -i any -n arp"}""", Safety.SENDS,
            "capture arp traffic with tcpdump",
            "Needs raw socket access. On Android 10 without root this will most likely fail.", brief = "tcpdump -i any -n arp"),
        CommandDef("deb-tcpdump-dns", "debian_run", "capture", "Capture DNS", "التقاط DNS",
            "Watch DNS queries and answers.",
            """{"command":"tcpdump -i any -n port 53"}""", Safety.SENDS,
            "capture dns traffic with tcpdump",
            "Needs raw socket access. On Android 10 without root this will most likely fail.", brief = "tcpdump -i any -n port 53"),
        CommandDef("deb-tcpdump-tls", "debian_run", "capture", "Capture TLS", "التقاط TLS",
            "Watch the TLS handshake on port 443.",
            """{"command":"tcpdump -i any -n tcp port 443"}""", Safety.SENDS,
            "capture tls traffic with tcpdump",
            "Needs raw socket access. On Android 10 without root this will most likely fail.", brief = "tcpdump -i any -n tcp port 443"),
        CommandDef("deb-tcpdump-host", "debian_run", "capture", "Capture one host", "التقاط جهاز واحد",
            "All traffic to and from one address, no name resolution.",
            """{"command":"tcpdump -i any -n host 192.168.1.1"}""", Safety.SENDS,
            "capture traffic for one host with tcpdump",
            "Needs raw socket access. On Android 10 without root this will most likely fail.", brief = "tcpdump -i any -n host <host>"),

        // ---- name lookups and network tools, inside Debian ----
        CommandDef("deb-dig-a", "debian_run", "dns", "DNS A record", "سجل A",
            "Resolve a hostname to its addresses.",
            """{"command":"dig example.com A +short"}""", Safety.SENDS,
            "resolve a hostname with dig", brief = "dig <host> A +short"),
        CommandDef("deb-dig-mx", "debian_run", "dns", "DNS MX records", "سجلات MX",
            "Show the mail servers for a domain.",
            """{"command":"dig example.com MX +short"}""", Safety.SENDS,
            "resolve the mx records with dig", brief = "dig <domain> MX +short"),
        CommandDef("deb-dig-trace", "debian_run", "dns", "DNS trace", "تتبع DNS",
            "Follow the resolution from the root servers down.",
            """{"command":"dig +trace example.com"}""", Safety.SENDS,
            "trace the dns path with dig", brief = "dig +trace <domain>"),
        CommandDef("deb-curl-head", "debian_run", "http", "HTTP headers", "هيدرز الموقع",
            "Fetch only the response headers of a URL.",
            """{"command":"curl -sSI https://example.com"}""", Safety.SENDS,
            "fetch a url header with curl", brief = "curl -sSI <url>"),
        CommandDef("deb-curl-ip", "debian_run", "http", "Public IP", "الآي بي العام",
            "Ask an outside service what address the network is using.",
            """{"command":"curl -s https://ifconfig.me"}""", Safety.SENDS,
            "fetch the public ip with curl", brief = "curl -s https://ifconfig.me"),
        CommandDef("deb-openssl", "debian_run", "tls", "TLS certificate", "شهادة TLS",
            "Read the certificate a server presents, without a browser.",
            """{"command":"openssl s_client -connect example.com:443 -servername example.com </dev/null"}""", Safety.SENDS,
            "check a tls certificate with openssl s_client", brief = "openssl s_client -connect <host>:443"),
        CommandDef("deb-ssh-version", "debian_run", "tools", "SSH client version", "إصدار SSH",
            "Show which ssh client is installed inside Debian.",
            """{"command":"ssh -V"}""", Safety.READ_ONLY,
            "show the ssh client version", brief = "ssh -V"),
        CommandDef("deb-nc-port", "debian_run", "discovery", "Port reachability", "البورت مفتوح؟",
            "Check one port on one host from inside Debian.",
            """{"command":"nc -vz -w 3 192.168.1.1 80"}""", Safety.SENDS,
            "test a port with nc -vz", brief = "nc -vz -w3 <host> <port>"),
        CommandDef("deb-whois", "debian_run", "dns", "Whois", "بيانات الدومين",
            "Ask who a domain is registered to.",
            """{"command":"whois example.com"}""", Safety.SENDS,
            "look up who owns a domain with whois", brief = "whois <domain>"),
        CommandDef("deb-python", "debian_run", "tools", "Python one-liner", "سطر بايثون",
            "Run a quick python3 line inside Debian.",
            """{"command":"python3 -c \"import socket;print(socket.gethostname())\""}""", Safety.READ_ONLY,
            "run a python3 one liner", brief = "python3 -c '<code>'"),
        CommandDef("deb-apt-update", "debian_run", "tools", "Update package lists", "تحديث الحزم",
            "Refresh the Debian package lists before installing anything.",
            """{"command":"apt-get update"}""", Safety.CHANGES,
            "update the debian package lists with apt-get", brief = "apt-get update"),
        CommandDef("deb-iw-dev", "debian_run", "radio", "Wireless interfaces", "واجهات الواي فاي",
            "List the wireless interfaces and their state.",
            """{"command":"iw dev"}""", Safety.READ_ONLY,
            "list the wireless interfaces with iw dev",
            "The chroot usually cannot see the phy, and nl80211 needs root for most operations.", brief = "iw dev"),

        // ---- the Android shell, no root ----
        CommandDef("sh-getprop", "shell_run", "device", "Phone model", "موديل التليفون",
            "Read one system property.",
            """{"command":"getprop ro.product.model"}""", Safety.READ_ONLY,
            "read the build model with getprop", brief = "getprop ro.product.model"),
        CommandDef("sh-getprop-all", "shell_run", "device", "System properties", "خصائص النظام",
            "Dump the first properties the system reports.",
            """{"command":"getprop | head -60"}""", Safety.READ_ONLY,
            "dump the system properties with getprop", brief = "getprop | head -60"),
        CommandDef("sh-pm-list", "shell_run", "apps", "Installed packages", "الباكدجات المتثبتة",
            "Every package installed on the phone.",
            """{"command":"pm list packages"}""", Safety.READ_ONLY,
            "list the packages with pm list", brief = "pm list packages"),
        CommandDef("sh-pm-path", "shell_run", "apps", "APK path", "مسار الـAPK",
            "Where one package's APK lives.",
            """{"command":"pm path com.whatsapp"}""", Safety.READ_ONLY,
            "find the apk path with pm path", brief = "pm path <package>"),
        CommandDef("sh-dumpsys-battery", "shell_run", "device", "Battery state", "حالة البطارية",
            "Battery level, charging state and temperature.",
            """{"command":"dumpsys battery"}""", Safety.READ_ONLY,
            "check the battery with dumpsys", brief = "dumpsys battery"),
        CommandDef("sh-dumpsys-wifi", "shell_run", "radio", "Wi-Fi state", "حالة الواي فاي",
            "What the system's wifi service says it is doing.",
            """{"command":"dumpsys wifi | head -40"}""", Safety.READ_ONLY,
            "show the wifi state with dumpsys",
            "Android 10 filters parts of dumpsys for a third-party app.", brief = "dumpsys wifi | head -40"),
        CommandDef("sh-logcat", "shell_run", "device", "Recent log", "آخر اللوج",
            "The last lines of the system log.",
            """{"command":"logcat -d -t 200"}""", Safety.READ_ONLY,
            "read the last log lines with logcat",
            "Since Android 8 a third-party app only sees its own log lines.", brief = "logcat -d -t 200"),
        CommandDef("sh-ps", "shell_run", "device", "Processes", "العمليات",
            "The processes running as this app.",
            """{"command":"ps -A | head -40"}""", Safety.READ_ONLY,
            "show the running processes with ps -A",
            "Android hides other apps' processes, so this is mostly our own.", brief = "ps -A | head -40"),
        CommandDef("sh-netstat", "shell_run", "network", "Sockets", "الاتصالات المفتوحة",
            "The open sockets and their states.",
            """{"command":"netstat -an | head -40"}""", Safety.READ_ONLY,
            "show the sockets with netstat", brief = "netstat -an | head -40"),
        CommandDef("sh-ip-neigh", "shell_run", "network", "ARP neighbours", "جيران ARP",
            "The neighbour table the kernel keeps.",
            """{"command":"ip neigh"}""", Safety.READ_ONLY,
            "show the ip neigh table", brief = "ip neigh"),
        CommandDef("sh-ip-route", "shell_run", "network", "Routing table", "جدول الراوتنج",
            "The routes the phone uses.",
            """{"command":"ip route"}""", Safety.READ_ONLY,
            "show the ip route table", brief = "ip route"),
        CommandDef("sh-ip-addr", "shell_run", "network", "Interface addresses", "عناوين الواجهات",
            "Every interface with its address.",
            """{"command":"ip addr"}""", Safety.READ_ONLY,
            "show the ip addr list", brief = "ip addr"),
        CommandDef("sh-proc-arp", "shell_run", "network", "Kernel ARP table", "جدول ARP",
            "The raw ARP table from the kernel.",
            """{"command":"cat /proc/net/arp"}""", Safety.READ_ONLY,
            "read /proc/net/arp", brief = "cat /proc/net/arp"),
        CommandDef("sh-proc-tcp", "shell_run", "network", "Kernel TCP table", "جدول TCP",
            "The kernel's TCP sockets, including the ones this app cannot see otherwise.",
            """{"command":"cat /proc/net/tcp"}""", Safety.READ_ONLY,
            "read /proc/net/tcp", brief = "cat /proc/net/tcp"),
        CommandDef("sh-proc-wireless", "shell_run", "radio", "Kernel wireless table", "جدول الواي فاي",
            "The kernel's per-interface wireless counters.",
            """{"command":"cat /proc/net/wireless"}""", Safety.READ_ONLY,
            "read /proc/net/wireless",
            "Often empty on Android 10; the radio tools are the reliable source.", brief = "cat /proc/net/wireless"),
        CommandDef("sh-df", "shell_run", "device", "Free space", "المساحة الفاضية",
            "Space used and free on the phone's storage.",
            """{"command":"df -h /sdcard /data"}""", Safety.READ_ONLY,
            "check the free space with df -h", brief = "df -h /sdcard /data"),
        CommandDef("sh-settings-get", "shell_run", "device", "Read a setting", "قراءة إعداد",
            "Read one global setting, airplane mode here.",
            """{"command":"settings get global airplane_mode_on"}""", Safety.READ_ONLY,
            "read a global setting with settings get", brief = "settings get global <key>"),
        CommandDef("sh-wm-size", "shell_run", "device", "Screen size", "مقاس الشاشة",
            "The screen resolution the system reports.",
            """{"command":"wm size"}""", Safety.READ_ONLY,
            "read the screen size with wm size", brief = "wm size"),
        CommandDef("sh-am-start", "shell_run", "apps", "Open a link", "افتح لينك",
            "Open a URL with the default app, the way a tap would.",
            """{"command":"am start -a android.intent.action.VIEW -d https://example.com"}""", Safety.CHANGES,
            "open a link with am start", brief = "am start -a android.intent.action.VIEW -d <url>"),

        // ---- the radio tools ----
        CommandDef("rad-scan-15", "radio_scan", "scan", "Scan for 15s", "مسح 15 ثانية",
            "Scan the air for fifteen seconds and report what answered.",
            """{"seconds":15}""", Safety.SENDS, "scan the wifi around me", brief = "scan 15s"),
        CommandDef("rad-scan-30", "radio_scan", "scan", "Scan for 30s", "مسح 30 ثانية",
            "A longer scan, which catches the networks that only answer late.",
            """{"seconds":30}""", Safety.SENDS, "scan the wifi for 30 seconds", brief = "scan 30s"),
        CommandDef("rad-now", "radio_now", "scan", "What is visible", "اللي ظاهر دلوقتي",
            "Everything visible right now, without a new scan.",
            """{}""", Safety.READ_ONLY, "what do you see right now", brief = "visible now"),
        CommandDef("rad-devices", "radio_devices", "scan", "Devices around", "الأجهزة حواليك",
            "The client devices around, not just the access points.",
            """{"limit":20}""", Safety.READ_ONLY, "show me the devices around us", brief = "devices around"),
        CommandDef("rad-net-history", "radio_network_history", "history", "Network history", "تاريخ الشبكات",
            "Networks remembered from earlier sessions.",
            """{"limit":20}""", Safety.READ_ONLY, "give me the network history", brief = "network history"),
        CommandDef("rad-dev-history", "radio_device_history", "history", "Device history", "تاريخ الأجهزة",
            "Devices remembered from earlier sessions.",
            """{"limit":20}""", Safety.READ_ONLY, "give me the device history", brief = "device history"),
        CommandDef("rad-diff", "radio_diff", "history", "What changed", "إيه الجديد",
            "What appeared and what disappeared since a moment ago.",
            """{"minutes":20}""", Safety.READ_ONLY, "what is new in the last 20 minutes", brief = "what changed in 20m"),
        CommandDef("rad-watch", "radio_watch", "monitor", "Watch a network", "راقب شبكة",
            "Tell him every time this network shows up.",
            """{"ssid":"Vodafone"}""", Safety.CHANGES, "watch the network called Vodafone", brief = "watch <ssid>"),
        CommandDef("rad-explain", "radio_explain", "monitor", "Explain one network", "اشرح شبكة",
            "The full story of one network or device.",
            """{"target":"CafeNet"}""", Safety.READ_ONLY, "explain the network CafeNet", brief = "explain <ssid|mac>"),
        CommandDef("rad-export", "radio_export", "export", "Export to WiGLE", "تصدير WiGLE",
            "Write everything remembered as a WiGLE CSV on the phone.",
            """{}""", Safety.CHANGES, "export the networks to a wigle file", brief = "export wigle csv"),

        // ---- the phone, the files, the mind ----
        CommandDef("dev-info", "device_info", "device", "Device summary", "ملخص الجهاز",
            "Model, Android version, battery, free memory and free storage in one answer.",
            """{}""", Safety.READ_ONLY, "tell me the device info", brief = "device summary"),
        CommandDef("apps-query", "apps_list", "apps", "Search apps", "دوّر على تطبيق",
            "Which installed apps match a word.",
            """{"query":"whatsapp"}""", Safety.READ_ONLY, "is there an app called WhatsApp", brief = "apps matching <word>"),
        CommandDef("apps-all", "apps_list", "apps", "All apps", "كل التطبيقات",
            "The full list of installed apps.",
            """{}""", Safety.READ_ONLY, "list the installed apps", brief = "all apps"),
        CommandDef("files-sdcard", "files_list", "files", "List /sdcard", "ملفات /sdcard",
            "What is in the phone's shared storage.",
            """{"path":"/sdcard"}""", Safety.READ_ONLY, "list files in /sdcard", brief = "ls /sdcard"),
        CommandDef("file-read", "file_read", "files", "Read a file", "اقرا ملف",
            "The first lines of a text file.",
            """{"path":"/sdcard/notes.txt","lines":120}""", Safety.READ_ONLY,
            "read the file /sdcard/notes.txt", brief = "read <path> 120 lines"),
        CommandDef("skills-list", "skills_list", "mind", "Skills learned", "المهارات",
            "What the nightly pass has turned into a skill, and how often it worked.",
            """{}""", Safety.READ_ONLY, "show me the skills", brief = "list skills"),
        CommandDef("skill-save", "skill_save", "mind", "Save a skill", "احفظ مهارة",
            "Write a reusable call down so it can be repeated.",
            """{"name":"network check","tool":"radio_scan","args":{}}""", Safety.CHANGES,
            "save a skill called network check that runs radio_scan", brief = "save skill <name> <tool> {args}"),
        CommandDef("log-recent", "log_recent", "mind", "Action log", "سجل الأفعال",
            "Every tool the mind called, with arguments, result and time.",
            """{"limit":20}""", Safety.READ_ONLY, "show me the action log", brief = "last 20 actions"),
        CommandDef("repo-open", "repo_onboard", "repos", "Open a repository", "افتح ريبو",
            "Clone a repo inside Debian, read it, and run its entry point.",
            """{"url":"https://github.com/owner/repo"}""", Safety.CHANGES,
            "open the repo from a github link", brief = "clone <repo url>"),
        // ---- the off-phone runner ----
        // Two real commands, in the order the full index reads: the general shape first, then the
        // one everybody actually wants. The index line is "docker <command> | build the docker
        // image", which is what the trained prompt was measured with.
        CommandDef("runner-docker-run", "remote_run", "containers", "Run a container on the runner", "شغّل حاوية على الـrunner",
            "Run one command inside a Docker container on the off-phone runner.",
            """{"command":"docker run --rm ubuntu:24.04 uname -a"}""", Safety.CHANGES,
            "run a docker command on the runner",
            "Needs the off-phone runner, and dispatching to it is not available in this build yet.", brief = "docker <command>"),
        CommandDef("runner-docker-build", "remote_run", "containers", "Build a Docker image on the runner", "ابني صورة Docker على الـrunner",
            "Build a Docker image from a repo on the off-phone runner.",
            """{"command":"docker build -t app ."}""", Safety.CHANGES,
            "build the docker image on the runner",
            "Needs the off-phone runner, and dispatching to it is not available in this build yet.", brief = "build the docker image"),

        CommandDef("runner-job-result", "remote_result", "containers", "Collect a runner job's result", "هات نتيجة شغل الـrunner",
            "Read the result of a job that said it was still running.",
            """{"job_id":"3f9c1d7a"}""", Safety.READ_ONLY,
            "check the runner job again",
            "Needs the off-phone runner, and dispatching to it is not available in this build yet.", brief = "check job <id> again"),
    )

    fun byTool(tool: String): List<CommandDef> = all.filter { it.tool == tool }

    /** Tool by tool, in manifest order, for the library screen. */
    fun groupedByTool(query: String = ""): List<Pair<String, List<CommandDef>>> {
        val hits = hits(query)
        val order = ToolManifest.all.map { it.name }
        return order.mapNotNull { t ->
            val rows = hits.filter { it.tool == t }
            if (rows.isEmpty()) null else t to rows
        }
    }

    /** Task by task, for the second way to look at the library. */
    fun groupedByTask(query: String = ""): List<Pair<String, List<CommandDef>>> =
        hits(query).groupBy { it.task }.toSortedMap().map { it.key to it.value }

    private fun hits(query: String): List<CommandDef> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return all
        return all.filter {
            listOf(it.id, it.tool, it.task, it.nameEn, it.nameAr, it.whatEn, it.argsJson, it.trigger, it.safety.en)
                .joinToString(" ").lowercase().contains(q)
        }
    }

    /**
     * The compact index the model reads: one line per tool, its most useful trigger phrases, so
     * it can map a request onto a known command instead of inventing one. Capped, because the
     * model's context is 2048 tokens and the tool catalogue already lives in it.
     */
    fun index(maxPerTool: Int = 3, maxChars: Int = 1300, names: List<String>? = null): String {
        val sb = StringBuilder()
        for (t in offered(names)) {
            val rows = byTool(t.name).take(maxPerTool)
            if (rows.isEmpty()) continue
            val line = "- " + t.name + ": " + rows.joinToString(" | ") { it.trigger } + "\n"
            if (sb.length + line.length > maxChars) break
            sb.append(line)
        }
        return sb.toString()
    }

    /**
     * The full command library for the model: every command in its shortest usable form, grouped
     * by tool. That is what he asked for at 2am: a syntax it can copy, not a phrase it has to
     * guess a syntax from. The short [index] stays as the fallback.
     */
    fun indexFull(maxChars: Int = 4000, names: List<String>? = null): String {
        val sb = StringBuilder()
        for (t in offered(names)) {
            val rows = byTool(t.name)
            if (rows.isEmpty()) continue
            val line = "- " + t.name + ": " + rows.joinToString(" | ") { it.brief.ifBlank { it.trigger } } + "\n"
            if (sb.length + line.length > maxChars) break
            sb.append(line)
        }
        return sb.toString()
    }

    /**
     * The tools an index may name: exactly the ones the catalogue offered. A matcher-only tool
     * like repo_onboard is never offered to the model, so it must never appear in its index
     * either: that would teach it a tool it cannot call.
     */
    private fun offered(names: List<String>?): List<ToolDef> =
        ToolManifest.all.filter { t -> !t.matcherOnly && (names == null || t.name in names) }

    fun countFor(tool: String): Int = all.count { it.tool == tool }
}
