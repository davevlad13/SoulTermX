package com.soultechnologies.soultermx

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.soultechnologies.soultermx.control.BackupManager
import com.soultechnologies.soultermx.mind.AiPersona
import com.soultechnologies.soultermx.mind.CommandSuggest
import com.soultechnologies.soultermx.mind.MissionRunner
import com.soultechnologies.soultermx.mind.ShellExplainer
import com.soultechnologies.soultermx.mind.VoiceNotes
import com.soultechnologies.soultermx.mind.Workspaces
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.tools.CryptoTools
import com.soultechnologies.soultermx.tools.DebianTools
import com.soultechnologies.soultermx.tools.DnsVpnService
import com.soultechnologies.soultermx.tools.SysTools
import com.soultechnologies.soultermx.ui.MdBlock
import com.soultechnologies.soultermx.ui.parseMarkdownBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NewFeaturesTest {

    @Before
    fun setUp() {
        Env.app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun shellExplainerFlagsRiskAndDryRun() {
        val danger = ShellExplainer.explain("rm -rf /tmp/testdir")
        assertEquals(2, danger.riskLevel)
        assertTrue(danger.flags.any { it.first == "-rf" })
        assertTrue(danger.dryRunCommand?.startsWith("ls -la") == true)

        val mod = ShellExplainer.explain("apt install -y nmap")
        assertEquals(1, mod.riskLevel)
        assertEquals("apt install -y nmap --dry-run", mod.dryRunCommand)

        val safe = ShellExplainer.explain("nmap -sV 192.168.1.1")
        assertEquals(0, safe.riskLevel)
        assertTrue(safe.flags.any { it.first == "-sV" })
        assertNull(safe.dryRunCommand)
    }

    @Test
    fun shellExplainerSummarizesLongOutputInThreeLines() {
        val out = """
            Starting Nmap 7.93
            error: Host seems down
            Nmap done: 1 IP address scanned
        """.trimIndent()
        val summary = ShellExplainer.summarizeOutput(out)
        assertTrue(summary.contains("3 سطر"))
        assertTrue(summary.contains("سطر خطأ"))
        assertTrue(summary.contains("error: Host seems down"))
        assertTrue(summary.lines().size <= 3)
    }

    @Test
    fun commandSuggestMatchesArabicAndSlashPrefix() {
        assertTrue(CommandSuggest.match("").isEmpty())
        assertTrue(CommandSuggest.match("/").size >= 6)
        assertTrue(CommandSuggest.match("سجل").any { it.cmd.contains("السجل") })
        assertTrue(CommandSuggest.match("/pl").any { it.cmd.startsWith("/plan") })
    }

    @Test
    fun debianToolsParsesDpkgStatusAndSortsBySize() {
        val status = """
            Package: curl
            Status: install ok installed
            Version: 7.88.1-10
            Installed-Size: 420
            Description: command line tool for transferring data

            Package: half-pkg
            Status: deinstall ok config-files
            Version: 1.0
            Installed-Size: 9999

            Package: nmap
            Status: install ok installed
            Version: 7.93
            Installed-Size: 25000
            Description: The Network Mapper
        """.trimIndent()

        val pkgs = DebianTools.parseDpkgStatus(status)
        assertEquals(2, pkgs.size)
        assertEquals("nmap", pkgs[0].name)
        assertEquals(25000L, pkgs[0].installedKb)
        assertEquals("curl", pkgs[1].name)
    }

    @Test
    fun cryptoToolsRoundTripsAndDecodesJwt() {
        val b64 = CryptoTools.base64Encode("SoulTermX-أمان")
        assertEquals("SoulTermX-أمان", CryptoTools.base64Decode(b64))

        val hex = CryptoTools.hexEncode("ABC")
        assertEquals("414243", hex)
        assertEquals("ABC", CryptoTools.hexDecode(hex))

        val url = CryptoTools.urlEncode("a b&c=1")
        assertEquals("a b&c=1", CryptoTools.urlDecode(url))

        assertEquals(64, CryptoTools.digest("SHA-256", "hello").length)
        assertEquals(64, CryptoTools.hmacSha256("secret", "payload").length)

        val h = CryptoTools.base64Encode("""{"alg":"HS256","typ":"JWT"}""").trimEnd('=')
        val p = CryptoTools.base64Encode("""{"sub":"42","exp":1700000000}""").trimEnd('=')
        val jwt = CryptoTools.decodeJwt("$h.$p.sig")
        assertNotNull(jwt)
        assertTrue(jwt!!.payloadJson.contains("\"sub\": \"42\""))
        assertEquals(true, jwt.expired)
    }

    @Test
    fun dnsSuspiciousDetectionAndNxdomainResponse() {
        assertTrue(DnsVpnService.isSuspicious("beacon.tracker-ads.xyz"))
        assertTrue(DnsVpnService.isSuspicious("very-long-subdomain-with-lots-of-data-exfil-here.example.com"))
        assertFalse(DnsVpnService.isSuspicious("example.com"))

        val query = ByteArray(28)
        query[0] = 0x12; query[1] = 0x34 // Transaction ID
        query[2] = 0x01; query[3] = 0x00 // Standard query RD=1
        query[4] = 0x00; query[5] = 0x01 // QDCOUNT=1
        val resp = DnsVpnService.nxdomainResponse(query)!!
        assertEquals(0x12.toByte(), resp[0])
        assertEquals(0x34.toByte(), resp[1])
        assertEquals(0x81.toByte(), resp[2]) // QR=1, RD=1
        assertEquals(0x83.toByte(), resp[3]) // RA=1, RCODE=3 (NXDOMAIN)
        assertEquals(0, resp[6].toInt())
        assertEquals(0, resp[7].toInt())
    }

    @Test
    fun markdownParserExtractsFencedCodeBlocks() {
        val raw = "جرب الأمر ده:\n```bash\nnmap -sV 10.0.0.1\n```\nوبعدين شوف النتيجة."
        val blocks = parseMarkdownBlocks(raw)
        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is MdBlock.TextBlock)
        val code = blocks[1] as MdBlock.CodeBlock
        assertEquals("bash", code.lang)
        assertEquals("nmap -sV 10.0.0.1", code.code)
        assertTrue(blocks[2] is MdBlock.TextBlock)
    }

    @Test
    fun workspacesVoiceNotesAndBackupRoundTrip() {
        VoiceNotes.add("ملاحظة تجريبية", "WiFi 5GHz")
        Workspaces.create("اختبار الشبكة")
        DnsVpnService.blockDomain("telemetry.test.xyz")

        val bundle = BackupManager.exportFullJson()
        assertTrue(bundle.contains("\"schema\": 1"))
        assertTrue(bundle.contains("telemetry.test.xyz"))

        DnsVpnService.unblockDomain("telemetry.test.xyz")
        val report = BackupManager.importFullJson(bundle)
        assertTrue(report.ok)
        assertTrue(DnsVpnService.isBlocked("telemetry.test.xyz"))
    }

    @Test
    fun personaAndSessionMultiTabLifecycle() {
        AiPersona.select(AiPersona.NET_ANALYST)
        assertEquals(AiPersona.NET_ANALYST, AiPersona.current)
        AiPersona.select(AiPersona.BALANCED)

        val initialCount = Session.tabs.size
        val tab = Session.newTab(SysTools.Shell.ANDROID)
        assertEquals(initialCount + 1, Session.tabs.size)
        assertEquals(tab.id, Session.activeTabId)
        Session.closeTab(tab.id)
        assertEquals(initialCount, Session.tabs.size)
    }

    @Test
    fun missionRunnerTracksStepEditsAndSkip() {
        MissionRunner.dismiss()
        MissionRunner.steps.add(MissionRunner.MissionStep(1, "امسح الشبكة"))
        MissionRunner.editStep(0, "امسح البلوتوث")
        assertEquals("امسح البلوتوث", MissionRunner.steps[0].text)
        MissionRunner.skipStep(0)
        assertEquals(MissionRunner.StepState.SKIPPED, MissionRunner.steps[0].state)
        MissionRunner.dismiss()
    }
}
