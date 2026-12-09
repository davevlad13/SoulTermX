package com.soultechnologies.soultermx.tools

/**
 * How long a Debian command gets before it is killed.
 *
 * A minute is right for almost everything: a scan, a curl, a python one-liner. It is wrong for the
 * package tools. A first `apt update` on this image pulls about 9.6 MB of index for main alone plus
 * trixie-updates and trixie-security, then unpacks roughly 60 MB of text on a Snapdragon 660, and
 * that cannot finish inside a minute, so the process was killed mid-update and the `&&` chain never
 * reached the install. That is the whole cowpatty story.
 *
 * So the package tools get ten minutes and everything else keeps the old minute. This is a plain
 * function with no Android in it so the rule is tested rather than assumed.
 */
object Timeouts {

    /** The cap for everything that is not a package operation. */
    const val NORMAL_MS = 60_000L

    /** The cap for apt and dpkg, which can legitimately run for minutes on a first run. */
    const val PACKAGE_MS = 600_000L

    private val packageTools = setOf("apt", "apt-get", "aptitude", "dpkg", "dpkg-deb", "apt-cache")

    /**
     * The cap for one command line. Leading environment assignments and `sudo` are skipped, so
     * `DEBIAN_FRONTEND=noninteractive apt-get install -y x` is recognised as a package operation.
     */
    fun capFor(command: String): Long {
        val tokens = command.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        for (t in tokens.take(4)) {
            if (t == "sudo" || t == "env" || t == "nohup" || t == "time") continue
            if (t.contains('=') && !t.startsWith("-")) continue
            val name = t.substringAfterLast('/').lowercase()
            return if (name in packageTools) PACKAGE_MS else NORMAL_MS
        }
        return NORMAL_MS
    }
}
