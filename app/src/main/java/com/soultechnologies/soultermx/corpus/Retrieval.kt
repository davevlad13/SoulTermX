package com.soultechnologies.soultermx.corpus

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Finds the library tools that fit what he said, so the model can see their real example commands.
 *
 * The hits go into the USER turn, never into the system prompt: the prefix stays byte-identical, so
 * the prefix cache survives and the two fine-tunes still see exactly the prompt they trained on.
 * Nothing is added when nothing matches, and no tool is added to the catalogue.
 */
object Retrieval {

    data class Idx(val i: Int, val id: String, val programs: List<String>, val keywords: String)

    @Volatile
    private var cached: List<Idx>? = null

    fun index(ctx: Context): List<Idx> {
        cached?.let { return it }
        val text = ctx.assets.open("corpus/search.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val list = parse(JSONArray(text))
        cached = list
        return list
    }

    fun parse(arr: JSONArray): List<Idx> {
        val out = ArrayList<Idx>(arr.length())
        for (k in 0 until arr.length()) {
            val o = arr.getJSONObject(k)
            val programs = ArrayList<String>()
            val p = o.optJSONArray("p")
            if (p != null) for (j in 0 until p.length()) programs.add(p.optString(j))
            out.add(Idx(o.optInt("i"), o.optString("id"), programs, o.optString("k")))
        }
        return out
    }

    /** The block to append to his sentence, or null when nothing in the library fits. */
    fun augment(ctx: Context, text: String, maxTools: Int = 3, maxExamples: Int = 2): String? {
        val hits = score(index(ctx), text, maxTools)
        if (hits.isEmpty()) return null
        return block(hits, text, entry = { i -> Corpus.entry(ctx, i) })?.let { it.take(700) }
    }

    private val stop = setOf(
        "the", "and", "for", "you", "your", "with", "that", "this", "from", "have", "want", "need",
        "can", "could", "would", "please", "run", "make", "give", "show", "tell", "how", "what",
        "why", "when", "where", "which", "does", "did", "get", "got", "let", "now", "use", "using",
        "one", "two", "any", "all", "some", "out", "into", "about", "then", "than", "there", "here",
        "في", "من", "على", "عن", "إلى", "الى", "ده", "دي", "دا", "أن", "ان", "إن", "اللي", "التي",
        "الذي", "مع", "أو", "او", "لو", "كان", "كانت", "عايز", "عاوز", "محتاج", "اعمل", "أعمل",
        "قولي", "قول", "وريني", "إيه", "ايه", "ازاي", "إزاي", "ليه", "امتى", "فين", "كل", "بعد",
        "قبل", "بس", "يعني", "هو", "هي", "أنا", "انا", "عندي", "عند",
    )

    /** Phrases that name an action rather than a program, mapped to the tools that do that job. */
    private val cues: List<Pair<String, List<String>>> = listOf(
        "ping sweep" to listOf("nmap", "arp-scan", "fping"),
        "network scan" to listOf("nmap", "arp-scan"),
        "scan my network" to listOf("nmap"),
        "scan the network" to listOf("nmap"),
        "who is on my" to listOf("nmap", "arp-scan"),
        "devices on my network" to listOf("nmap", "arp-scan"),
        "port scan" to listOf("nmap"),
        "open ports" to listOf("nmap"),
        "dns lookup" to listOf("bind9-dnsutils"),
        "resolve a name" to listOf("bind9-dnsutils"),
        "disk space" to listOf("ncdu"),
        "free space" to listOf("ncdu"),
        "running processes" to listOf("htop", "iotop"),
        "kill a process" to listOf("htop"),
        "decompile" to listOf("apktool", "jadx"),
        "take apart an apk" to listOf("apktool", "jadx"),
        "hash a file" to listOf("openssl"),
        "download a file" to listOf("curl", "wget"),
        "extract an archive" to listOf("unzip", "p7zip-full", "xz-utils"),
        "network traffic" to listOf("tcpdump"),
        "my ip" to listOf("iproute2", "net-tools"),
        "network interfaces" to listOf("iproute2", "net-tools"),
        "search my files" to listOf("fd-find", "ripgrep"),
        "ssh into" to listOf("openssh-client"),
        "امسح الشبكة" to listOf("nmap", "arp-scan"),
        "البورتات المفتوحة" to listOf("nmap"),
        "المساحة الفاضية" to listOf("ncdu"),
        "نزل ملف" to listOf("curl", "wget"),

        // ---- red and blue team work, the words he actually uses for it ----
        "red team" to listOf("nmap", "metasploit", "impacket"),
        "blue team" to listOf("suricata", "zeek", "osquery"),
        "detect intrusion" to listOf("suricata", "snort", "zeek"),
        "detect an intrusion" to listOf("suricata", "snort", "zeek"),
        "intrusion detection" to listOf("suricata", "snort", "zeek"),
        "detection rule" to listOf("sigma-cli", "suricata", "yara"),
        "log analysis" to listOf("goaccess", "auditd"),
        "packet capture" to listOf("tcpdump", "tshark"),
        "pcap file" to listOf("tshark", "tcpdump", "zeek"),
        "pcap" to listOf("tshark", "tcpdump", "zeek"),
        "packet analysis" to listOf("tshark", "tcpdump", "zeek"),
        "memory dump" to listOf("volatility3"),
        "disk image" to listOf("sleuthkit", "bulk_extractor", "dc3dd"),
        "hardening" to listOf("lynis", "oscap", "aide"),
        "privilege escalation" to listOf("linpeas", "pspy"),
        "kerberoast" to listOf("impacket", "bloodhound-python"),
        "active directory" to listOf("netexec", "bloodhound-python", "enum4linux-ng", "kerbrute"),
        "domain controller" to listOf("netexec", "enum4linux-ng", "certipy-ad"),
        "smb shares" to listOf("smbmap", "netexec"),
        "tls config" to listOf("testssl.sh", "sslyze", "sslscan"),
        "ssh config" to listOf("ssh-audit"),
        "email osint" to listOf("holehe", "theharvester"),
        "username search" to listOf("sherlock"),
        "monitor mode" to listOf("aircrack-ng", "hcxdumptool", "wifite"),
        "wireless attack" to listOf("aircrack-ng", "wifite", "bettercap"),
        "vulnerability scan" to listOf("nuclei", "trivy", "grype", "cve-bin-tool"),
        "static analysis" to listOf("semgrep", "bandit"),
        "malware sample" to listOf("capa", "floss", "yara"),
        "incident response" to listOf("osquery", "volatility3", "plaso"),
        "secrets in git" to listOf("gitleaks", "trufflehog"),
        "leaked api key" to listOf("gitleaks", "trufflehog"),
        "pivot" to listOf("chisel", "ligolo-ng"),
        "الفريق الأزرق" to listOf("suricata", "osquery"),
        "كشف التسلل" to listOf("suricata", "snort"),
        "تحليل الذاكرة" to listOf("volatility3"),
        "تصعيد الصلاحيات" to listOf("linpeas", "pspy"),
        "الدومين" to listOf("netexec", "enum4linux-ng"),
        "أسرار مسربة" to listOf("gitleaks", "trufflehog"),
    )

    private fun words(text: String): List<String> =
        Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}+._-]*").findAll(text.lowercase()).map { it.value }
            .filter { it.length > 1 && it !in stop }.toList()

    /** Exact name hits first, then an action phrase, then how much of his wording the tool covers. */
    fun score(index: List<Idx>, text: String, maxTools: Int = 3): List<Idx> {
        val tokens = words(text)
        if (tokens.isEmpty()) return emptyList()
        val tokenSet = tokens.toSet()
        val lower = text.lowercase()
        val cueHits = HashMap<String, Int>()
        for ((phrase, ids) in cues) {
            if (!lower.contains(phrase)) continue
            for (id in ids) cueHits[id] = (cueHits[id] ?: 0) + 60
        }
        val scored = ArrayList<Pair<Idx, Int>>()
        for (row in index) {
            var score = 0
            if (row.id in tokenSet) score += 100
            if (row.programs.any { it in tokenSet }) score += 90
            score += cueHits[row.id] ?: 0
            if (score < 60) {
                val kw = row.keywords.split(" ").toHashSet()
                val overlap = tokens.count { it.length >= 3 && it in kw }
                score += 8 * overlap
            }
            if (score >= 24) scored.add(row to score)
        }
        return scored.sortedByDescending { it.second }.take(maxTools).map { it.first }
    }

    /**
     * The examples that fit his sentence, labelled with the tool they belong to. Real commands out
     * of the corpus, nothing written for this: an example whose command shares a word with his
     * sentence wins, otherwise the first ones are as good as any.
     */
    fun block(hits: List<Idx>, text: String, maxExamples: Int = 2, entry: (Int) -> JSONObject?): String? {
        val tokens = words(text)
        val sb = StringBuilder("Library:\n")
        var any = false
        for (hit in hits) {
            val e = entry(hit.i) ?: continue
            val examples = e.optJSONArray("e") ?: continue
            val picked = ArrayList<String>()
            for (k in 0 until examples.length()) {
                val cmd = examples.optJSONObject(k)?.optString("c").orEmpty().trim()
                if (cmd.isBlank()) continue
                val fits = tokens.any { t -> t.length >= 3 && cmd.lowercase().contains(t) }
                if (fits) picked.add(0, cmd) else picked.add(cmd)
            }
            for (cmd in picked.take(maxExamples)) {
                sb.append(hit.id).append(": ").append(cmd).append('\n')
                any = true
            }
        }
        return if (any) sb.toString().trimEnd() else null
    }
}
