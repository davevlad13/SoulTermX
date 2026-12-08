package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.tools.CommandSafety
import com.soultechnologies.soultermx.tools.TapGate
import com.soultechnologies.soultermx.tools.Verdict
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tap before a command runs. Every command the mind picks waits for one tap, reads included:
 * Ahmed's rule, "انا عايز كل حاجه بعد اذني". The verdict no longer decides whether he is asked, only
 * what the card says, so these tests pin two things: that nothing gets through without a tap, and
 * that the label on the card still describes the command correctly.
 */
class CommandSafetyTest {

    private fun v(cmd: String) = CommandSafety.classify(cmd)

    @Test
    fun lookingAroundIsReadOnly() {
        assertEquals(Verdict.READ_ONLY, v("ls -la /sdcard"))
        assertEquals(Verdict.READ_ONLY, v("cat /proc/cpuinfo"))
        assertEquals(Verdict.READ_ONLY, v("grep -rn wifi /sdcard/logs"))
        assertEquals(Verdict.READ_ONLY, v("nmap -sT -Pn -n --unprivileged 192.168.1.0/24"))
        assertEquals(Verdict.READ_ONLY, v("arp-scan --interface=wlan0 --localnet"))
        assertEquals(Verdict.READ_ONLY, v("ping -c 2 192.168.1.1"))
        assertEquals(Verdict.READ_ONLY, v("ping -c 2 router"))
        assertEquals(Verdict.READ_ONLY, v("ip neigh"))
        assertEquals(Verdict.READ_ONLY, v("arp -a"))
        assertEquals(Verdict.READ_ONLY, v("df -h"))
        assertEquals(Verdict.READ_ONLY, v("pm list packages"))
        assertEquals(Verdict.READ_ONLY, v("settings get global airplane_mode_on"))
        assertEquals(Verdict.READ_ONLY, v("adb devices"))
        assertEquals(Verdict.READ_ONLY, v("git status"))
        assertEquals(Verdict.READ_ONLY, v("find /sdcard -name *.jpg"))
        assertEquals(Verdict.READ_ONLY, v("tcpdump -i any -c 5"))
        assertEquals(Verdict.READ_ONLY, v("ls | grep apk"))
        assertEquals(Verdict.READ_ONLY, v("cat /sdcard/a.txt | wc -l"))
    }

    @Test
    fun writingAndDeletingWaits() {
        assertEquals(Verdict.CHANGES, v("rm -rf /sdcard/tmp"))
        assertEquals(Verdict.CHANGES, v("mv /sdcard/a /sdcard/b"))
        assertEquals(Verdict.CHANGES, v("cp -r /sdcard/a /sdcard/b"))
        assertEquals(Verdict.CHANGES, v("echo hi > /sdcard/a.txt"))
        assertEquals(Verdict.CHANGES, v("echo hi >> /sdcard/a.txt"))
        assertEquals(Verdict.CHANGES, v("sed -i s/a/b/ /sdcard/f"))
        assertEquals(Verdict.CHANGES, v("find /sdcard -name *.tmp -delete"))
        assertEquals(Verdict.CHANGES, v("tcpdump -w /sdcard/x.pcap"))
        assertEquals(Verdict.CHANGES, v("apt install nmap"))
        assertEquals(Verdict.CHANGES, v("python3 /sdcard/x.py"))
        assertEquals(Verdict.CHANGES, v("pm install /sdcard/x.apk"))
        assertEquals(Verdict.CHANGES, v("settings put global x 1"))
        assertEquals(Verdict.CHANGES, v("git commit -m x"))
        assertEquals(Verdict.CHANGES, v("nmap 192.168.1.1 && rm /sdcard/x"))
        assertEquals(Verdict.CHANGES, v("\$(rm -rf /sdcard/x)"))
    }

    @Test
    fun sendingOffThePhoneWaits() {
        assertEquals(Verdict.SENDS, v("curl https://example.com"))
        assertEquals(Verdict.SENDS, v("curl -X POST -d @/sdcard/f https://example.com"))
        assertEquals(Verdict.SENDS, v("wget https://example.com/a.zip"))
        assertEquals(Verdict.SENDS, v("ssh ahmed@192.168.1.5"))
        assertEquals(Verdict.SENDS, v("nc 192.168.1.5 4444"))
        assertEquals(Verdict.SENDS, v("adb push /sdcard/a /sdcard/b"))
        assertEquals(Verdict.SENDS, v("git push origin main"))
        assertEquals(Verdict.SENDS, v("scp /sdcard/a user@host:/tmp"))
    }

    @Test
    fun somethingItHasNeverSeenAsks() {
        assertEquals(Verdict.UNKNOWN, v("totallymysterytool --go"))
        assertEquals(Verdict.UNKNOWN, v("frobnicate /sdcard"))
        assertEquals(Verdict.UNKNOWN, v("ls && weirdthing --x"))
    }

    @Test
    fun theWorstPartOfTheLineDecides() {
        // A read followed by a write is a write, however it is joined.
        assertEquals(Verdict.CHANGES, v("ls ; rm x"))
        assertEquals(Verdict.CHANGES, v("ls && rm x"))
        assertEquals(Verdict.CHANGES, v("ls || rm x"))
        assertEquals(Verdict.SENDS, v("rm x ; curl https://example.com"))
        assertEquals(Verdict.UNKNOWN, v("ls ; frobnicate"))
    }

    @Test
    fun theToolItselfDecidesForToolsThatAreNotShellCommands() {
        assertEquals(Verdict.CHANGES, CommandSafety.forCall("shell_run", JSONObject().put("command", "rm /sdcard/x")))
        assertEquals(Verdict.READ_ONLY, CommandSafety.forCall("shell_run", JSONObject().put("command", "ls /sdcard")))
        assertEquals(Verdict.READ_ONLY, CommandSafety.forCall("device_info", JSONObject()))
        assertEquals(Verdict.READ_ONLY, CommandSafety.forCall("radio_scan", JSONObject().put("seconds", 5)))
    }

    @Test
    fun anIgnoredCardExpiresAsNo() = runBlocking {
        // The mind treats a false here as a cancel and logs "cancelled before running", so an
        // ignored card can never end with the command having fired.
        val ignored = CompletableDeferred<Boolean>()
        val started = System.currentTimeMillis()
        assertFalse(TapGate.await(ignored, windowMs = 40))
        assertTrue("the window was not waited out", System.currentTimeMillis() - started >= 30)
    }

    @Test
    fun aTapDecidesEitherWay() = runBlocking {
        val yes = CompletableDeferred<Boolean>()
        yes.complete(true)
        assertTrue(TapGate.await(yes, windowMs = 1_000))

        val no = CompletableDeferred<Boolean>()
        no.complete(false)
        assertFalse(TapGate.await(no, windowMs = 1_000))
    }

    @Test
    fun everyCommandAsksIncludingAPlainRead() {
        // What the mind checks before it runs anything: every verdict asks, a read included.
        for (verdict in Verdict.values()) {
            assertTrue("$verdict must ask", CommandSafety.mustAsk(verdict))
        }
        assertEquals(Verdict.READ_ONLY, CommandSafety.classify("ls /sdcard"))
        assertTrue(CommandSafety.mustAsk(CommandSafety.classify("ls /sdcard")))
        assertTrue(CommandSafety.mustAsk(CommandSafety.forCall("device_info", JSONObject())))
        assertTrue(CommandSafety.mustAsk(CommandSafety.forCall("radio_scan", JSONObject())))
        assertTrue(CommandSafety.mustAsk(CommandSafety.forCall("files_list", JSONObject())))
    }

    @Test
    fun aReadOnlyCommandDoesNotRunWhenTheCardIsIgnored() = runBlocking {
        // The case that used to run straight away: a plain read, card ignored, must not run.
        val verdict = CommandSafety.forCall("shell_run", JSONObject().put("command", "ls /sdcard"))
        assertEquals(Verdict.READ_ONLY, verdict)
        val approved = TapGate.await(CompletableDeferred<Boolean>(), windowMs = 40)
        assertTrue(CommandSafety.mustAsk(verdict))
        assertFalse("a read must not run when the card is ignored", approved)
    }

    @Test
    fun theCardStillSaysWhatTheCommandWouldDo() {
        // The verdict is not what asks any more, but it still titles the card, so it has to stay right.
        assertEquals("read only", CommandSafety.label(Verdict.READ_ONLY).second)
        assertEquals("changes something on the phone", CommandSafety.label(Verdict.CHANGES).second)
        assertEquals("sends something off the phone", CommandSafety.label(Verdict.SENDS).second)
        assertEquals("not recognised, needs your ok", CommandSafety.label(Verdict.UNKNOWN).second)
    }

    @Test
    fun anythingAimedOffHisNetworkAsks() {
        // A scan of his own network is a read; the same tool pointed outside it is traffic leaving
        // the phone, so it asks once.
        assertEquals(Verdict.READ_ONLY, v("nmap -sT 192.168.1.0/24"))
        assertEquals(Verdict.READ_ONLY, v("nmap 10.1.2.0/24"))
        assertEquals(Verdict.READ_ONLY, v("nmap 172.20.0.5"))
        assertEquals(Verdict.READ_ONLY, v("arp-scan --interface=wlan0 --localnet"))
        assertEquals(Verdict.READ_ONLY, v("masscan 192.168.1.0/24 -p80"))
        assertEquals(Verdict.READ_ONLY, v("nslookup 192.168.1.1"))

        assertEquals(Verdict.SENDS, v("ping -c 2 8.8.8.8"))
        assertEquals(Verdict.SENDS, v("nmap scanme.nmap.org"))
        assertEquals(Verdict.SENDS, v("nmap -A 8.8.8.8"))
        assertEquals(Verdict.SENDS, v("traceroute google.com"))
        assertEquals(Verdict.SENDS, v("dig example.com"))
        assertEquals(Verdict.SENDS, v("whois example.com"))
        assertEquals(Verdict.SENDS, v("fping 192.168.1.1 8.8.8.8"))
        assertEquals(Verdict.SENDS, v("masscan 0.0.0.0/0 -p80"))
    }

    @Test
    fun aClassifierThatThrowsNeverRunsTheCommand() {
        // Fail closed, not open: a classifier that cannot classify answers UNKNOWN, which asks.
        val verdict = CommandSafety.forCall(
            "shell_run",
            JSONObject().put("command", "ls /sdcard"),
            classifyCommand = { throw IllegalStateException("boom") },
        )
        assertEquals(Verdict.UNKNOWN, verdict)
        assertTrue("an UNKNOWN verdict must ask", CommandSafety.mustAsk(verdict))
        assertTrue("and every other verdict asks too", Verdict.values().all { CommandSafety.mustAsk(it) })
    }

    @Test
    fun anUnknownVerdictEndsWithoutRunningWhenTheCardIsIgnored() = runBlocking {
        val verdict = CommandSafety.forCall(
            "shell_run",
            JSONObject().put("command", "anything"),
            classifyCommand = { throw IllegalStateException("boom") },
        )
        val ignored = CompletableDeferred<Boolean>()
        val approved = TapGate.await(ignored, windowMs = 40)
        assertTrue(CommandSafety.mustAsk(verdict))
        assertFalse("the command must not run when the card is ignored", approved)
    }
}
