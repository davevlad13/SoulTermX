package com.soultechnologies.soultermx.tools

import org.json.JSONObject

/**
 * What a command would do, so a model-picked command can be shown once before it runs.
 *
 * Nothing here blocks anything: a read-only command runs straight away, and anything else waits for
 * one tap. The rule comes from the command library's own tags, applied to commands that are not in
 * the library at all, which is the case that matters: the model can emit any string it likes.
 *
 * A program this does not recognise is [Verdict.UNKNOWN] and therefore asks. That is deliberate.
 * The list can only ever be a best guess, so the honest default for something unseen is the tap.
 */
enum class Verdict {
    READ_ONLY,
    CHANGES,
    SENDS,
    UNKNOWN,
}

object CommandSafety {

    /** Programs that only read: no file is written, nothing leaves the phone. */
    private val readOnly = setOf(
        "ls", "cat", "head", "tail", "wc", "grep", "egrep", "fgrep", "rg", "sed", "awk", "cut",
        "sort", "uniq", "tr", "column", "jq", "diff", "cmp", "md5sum", "sha1sum", "sha256sum",
        "shasum", "base64", "xxd", "strings", "readelf", "objdump", "file", "stat", "pwd",
        "which", "type", "help", "man", "df", "du", "free", "uname", "whoami", "id", "date",
        "uptime", "ps", "top", "htop", "echo", "printf", "env", "printenv", "locale", "tty",
        "tree", "lsblk", "lsof", "getprop", "dumpsys", "logcat", "netstat", "ss", "ifconfig",
        "ip", "iw", "iwlist", "nmcli", "ping", "ping6", "traceroute", "traceroute6", "mtr",
        "dig", "nslookup", "host", "whois", "nmap", "masscan", "arp-scan", "arping", "hping3",
        "fping", "tcpdump", "ncdu", "hcitool", "lsusb", "blkid", "getevent", "find", "pm", "settings",
    )

    /** Programs that write, delete, install, or otherwise change the phone. */
    private val changes = setOf(
        "rm", "rmdir", "mv", "cp", "mkdir", "touch", "chmod", "chown", "chgrp", "ln", "dd",
        "mkfs", "mount", "umount", "truncate", "tee", "apt", "apt-get", "dpkg", "pip", "pip3",
        "npm", "yarn", "tar", "unzip", "zip", "gzip", "gunzip", "xz", "7z", "apktool", "jadx",
        "d2j-dex2jar", "dex2jar", "kill", "pkill", "killall", "reboot", "shutdown", "svc", "su",
        "sudo", "am", "setprop", "wm", "input", "python", "python3", "perl",
        "ruby", "node", "sh", "bash", "dash", "zsh", "eval", "source", "exec", "crontab",
        "systemctl", "service", "iptables", "nft", "tc",
    )

    /** Programs whose whole point is to send something off the phone. */
    private val sends = setOf(
        "ssh", "scp", "sftp", "rsync", "nc", "ncat", "netcat", "socat", "telnet", "ftp",
        "mail", "sendmail", "msmtp", "git", "adb", "fastboot", "gh", "curl", "wget",
    )

    /** Flags that turn a read-only program into one that writes or deletes. */
    private val dangerousFlags = listOf("-delete", "-exec", "-execdir", "-ok", "-i", "-o", "-w")

    fun classify(command: String): Verdict {
        val text = command.trim()
        if (text.isEmpty()) return Verdict.READ_ONLY
        var worst = Verdict.READ_ONLY
        for (segment in segments(text)) {
            val verdict = segmentVerdict(segment)
            worst = worse(worst, verdict)
        }
        // A redirection writes a file whatever the program is.
        if (Regex("(?<![0-9])>{1,2}\\s*[^&]").containsMatchIn(text)) worst = worse(worst, Verdict.CHANGES)
        return worst
    }

    /** The verdict for one tool call, using the tool's own write flag when it has one. */
    fun forCall(tool: String, args: JSONObject): Verdict {
        if (tool == "shell_run" || tool == "debian_run") return classify(args.optString("command"))
        val spec = Tools.spec(tool) ?: return Verdict.UNKNOWN
        return if (spec.writes) Verdict.CHANGES else Verdict.READ_ONLY
    }

    /** The label shown above the command, so he knows which kind of thing he is approving. */
    fun label(verdict: Verdict): Pair<String, String> = when (verdict) {
        Verdict.CHANGES -> "هيغيّر حاجة على التليفون" to "changes something on the phone"
        Verdict.SENDS -> "هيبعت حاجة من التليفون" to "sends something off the phone"
        Verdict.UNKNOWN -> "مش متصنّف، محتاج موافقتك" to "not recognised, needs your ok"
        Verdict.READ_ONLY -> "قراءة بس" to "read only"
    }

    private fun worse(a: Verdict, b: Verdict): Verdict {
        val rank = mapOf(
            Verdict.READ_ONLY to 0,
            Verdict.UNKNOWN to 1,
            Verdict.CHANGES to 2,
            Verdict.SENDS to 3,
        )
        return if ((rank[b] ?: 0) > (rank[a] ?: 0)) b else a
    }

    /** Splits on every separator that starts a new command, including command substitution. */
    private fun segments(text: String): List<String> {
        val flat = text
            .replace("\n", " ; ")
            .replace(Regex("\\$\\("), " ; ")
            .replace("`", " ; ")
        return flat.split("&&", "||", ";", "|", "&").map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun segmentVerdict(segment: String): Verdict {
        val words = segment.split(Regex("\\s+")).filter { it.isNotEmpty() }
        var k = 0
        // Skip leading VAR=value assignments.
        while (k < words.size && Regex("^[A-Za-z_][A-Za-z0-9_]*=").containsMatchIn(words[k])) k++
        if (k >= words.size) return Verdict.READ_ONLY
        val program = words[k].trim('\'', '"').substringAfterLast('/').lowercase()
        val rest = words.drop(k + 1).joinToString(" ").lowercase()

        if (program in sends) {
            // adb and git only send when the verb says so; reading through them is still a read.
            if (program == "adb") {
                return if (rest.startsWith("devices") || rest.startsWith("shell") || rest.startsWith("logcat") ||
                    rest.startsWith("getprop") || rest.startsWith("version")
                ) Verdict.READ_ONLY else Verdict.SENDS
            }
            if (program == "git") {
                return when {
                    rest.startsWith("status") || rest.startsWith("log") || rest.startsWith("diff") ||
                        rest.startsWith("show") || rest.startsWith("remote") -> Verdict.READ_ONLY
                    rest.startsWith("push") || rest.startsWith("fetch") || rest.startsWith("clone") -> Verdict.SENDS
                    else -> Verdict.CHANGES
                }
            }
            return Verdict.SENDS
        }
        if (program in changes) return Verdict.CHANGES
        if (program in readOnly) {
            if (program == "sed" || program == "awk" || program == "find") {
                return if (dangerousFlags.any { rest.contains(it) }) Verdict.CHANGES else Verdict.READ_ONLY
            }
            if (program == "tcpdump" && rest.contains("-w")) return Verdict.CHANGES
            if (program == "ip" && (rest.contains(" add") || rest.contains(" del") ||
                rest.contains(" set") || rest.contains(" flush"))
            ) return Verdict.CHANGES
            if (program == "pm" && !rest.startsWith("list")) return Verdict.CHANGES
            if (program == "settings" && !rest.startsWith("get")) return Verdict.CHANGES
            return Verdict.READ_ONLY
        }
        return Verdict.UNKNOWN
    }
}
