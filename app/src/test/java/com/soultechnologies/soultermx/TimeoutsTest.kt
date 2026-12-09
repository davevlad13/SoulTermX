package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.tools.Timeouts
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The one rule behind the 60 second cutoff: package work gets ten minutes, everything else keeps
 * the minute. It is a pure function so this is a plain assertion, not a stopwatch.
 */
class TimeoutsTest {

    @Test
    fun packageCommandsGetTenMinutes() {
        assertEquals(Timeouts.PACKAGE_MS, Timeouts.capFor("apt update && apt install -y cowpatty"))
        assertEquals(Timeouts.PACKAGE_MS, Timeouts.capFor("apt-get install -y cowpatty"))
        assertEquals(Timeouts.PACKAGE_MS, Timeouts.capFor("  apt   install   -y   pipx  "))
        assertEquals(Timeouts.PACKAGE_MS, Timeouts.capFor("dpkg -i /tmp/soulpkgs/procps.deb"))
        assertEquals(Timeouts.PACKAGE_MS, Timeouts.capFor("/usr/bin/apt install -y jq"))
        assertEquals(Timeouts.PACKAGE_MS, Timeouts.capFor("sudo apt update"))
        assertEquals(Timeouts.PACKAGE_MS, Timeouts.capFor("DEBIAN_FRONTEND=noninteractive apt-get install -y jq"))
    }

    @Test
    fun everythingElseKeepsTheMinute() {
        assertEquals(Timeouts.NORMAL_MS, Timeouts.capFor("nmap -sT 192.168.1.0/24"))
        assertEquals(Timeouts.NORMAL_MS, Timeouts.capFor("python3 -c 'print(1)'"))
        assertEquals(Timeouts.NORMAL_MS, Timeouts.capFor("curl -sSI https://example.com"))
        assertEquals(Timeouts.NORMAL_MS, Timeouts.capFor(""))
        assertEquals(Timeouts.NORMAL_MS, Timeouts.capFor("cowpatty -h"))
        // A word that merely mentions apt later in the line is not a package operation.
        assertEquals(Timeouts.NORMAL_MS, Timeouts.capFor("echo apt install cowpatty"))
    }
}
