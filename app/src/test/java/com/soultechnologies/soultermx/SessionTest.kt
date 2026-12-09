package com.soultechnologies.soultermx

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.tools.SysTools
import com.soultechnologies.soultermx.tools.Timeouts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The shared session's own rules, without a phone and without running anything.
 *
 * The one that matters most is the framing: with no pty there is no prompt to wait for, so the end
 * of a command is the marker line the shell prints with its exit code. If that parsing is wrong the
 * terminal either hangs or reports the wrong command's output as the current one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SessionTest {

    @Before
    fun setUp() {
        Env.app = ApplicationProvider.getApplicationContext()
        Session.blocks.clear()
    }

    @After
    fun tearDown() {
        Session.blocks.clear()
    }

    @Test
    fun theMarkerCarriesTheExitCode() {
        val cut = Session.Frame.cut("hello\nworld\n__ST_DONE__0__\n")
        assertEquals("hello\nworld", cut!!.first)
        assertEquals(0, cut.second)
    }

    @Test
    fun aFailedCommandKeepsItsOwnCode() {
        assertEquals(2, Session.Frame.cut("ls: /root: Permission denied\n__ST_DONE__2__\n")!!.second)
        assertEquals(137, Session.Frame.cut("__ST_DONE__137__\n")!!.second)
    }

    @Test
    fun aHalfWrittenMarkerIsNotTheEnd() {
        // The reader sees the pipe in chunks: a marker split across two reads must not be taken
        // as a finished command, or the output would be cut mid-line.
        assertNull(Session.Frame.cut("still running..."))
        assertNull(Session.Frame.cut("x\n__ST_DONE__"))
        assertNull(Session.Frame.cut("x\n__ST_DONE__1"))
    }

    @Test
    fun whatComesAfterTheMarkerIsKeptForTheNextCommand() {
        val cut = Session.Frame.cut("out\n__ST_DONE__0__\nnext command output")!!
        assertEquals("out", cut.first)
        assertEquals("next command output", cut.third)
    }

    @Test
    fun theFrameAsksForTheExitCodeAfterTheCommand() {
        assertEquals("ls -la\n__st_mark \$?\n", Session.Frame.frame("ls -la"))
        // A trailing newline he typed must not turn into a second empty command.
        assertEquals("ls -la\n__st_mark \$?\n", Session.Frame.frame("ls -la\n"))
    }

    @Test
    fun theBootSilencesThePromptAndDefinesTheMarker() {
        val boot = Session.Frame.boot()
        assertTrue("the prompt has to be off, there is no pty to draw it on", boot.startsWith("PS1="))
        assertTrue(boot.contains("__st_mark()"))
        assertTrue(boot.contains(Session.Frame.MARK))
    }

    @Test
    fun bothShellsTakeTheSameCap() {
        assertEquals(
            SysTools.capFor(SysTools.Shell.DEBIAN, "apt update"),
            SysTools.capFor(SysTools.Shell.ANDROID, "apt update")
        )
        assertEquals(Timeouts.PACKAGE_MS, SysTools.capFor(SysTools.Shell.ANDROID, "dpkg -i x.deb"))
        assertEquals(Timeouts.NORMAL_MS, SysTools.capFor(SysTools.Shell.DEBIAN, "ls -la /root"))
    }

    @Test
    fun theExitChipSpeaksPlainly() {
        assertEquals("exit 0", Session.exitLabel(0))
        assertEquals("exit 127", Session.exitLabel(127))
        assertEquals("اتقطع بالوقت", Session.exitLabel(SysTools.EXIT_TIMEOUT))
        assertEquals("ديبيان مش متثبت", Session.exitLabel(SysTools.EXIT_NO_DEBIAN))
        assertNotEquals(Session.chipColor(0), Session.chipColor(1))
    }

    @Test
    fun nothingToSayMeansTheUserTurnIsUntouched() {
        assertEquals("امسح الشبكات", Session.inject("امسح الشبكات"))
    }

    @Test
    fun theTranscriptCarriesBothAuthorsAndStaysInBudget() {
        Session.blocks.addAll(
            listOf(
                Session.Block(1, Session.Author.ME, SysTools.Shell.DEBIAN, "cd /tmp", "", 0, 5),
                Session.Block(2, Session.Author.MIND, SysTools.Shell.DEBIAN, "ls -la", "total 0", 0, 7),
            )
        )
        val t = Session.transcript(900)!!
        assertTrue("his command has to be in it", t.contains("cd /tmp"))
        assertTrue("the mind's own command has to be in it", t.contains("ls -la"))
        assertTrue(t.contains("هو"))
        assertTrue(t.contains("أنا"))
        assertTrue(t.contains("exit 0"))

        // The budget is what keeps this from eating the router's context: the newest lines survive.
        val short = Session.transcript(120)!!
        assertTrue("budget blown: ${short.length}", short.length <= 120)
        assertTrue("the newest command has to survive the cut", short.contains("ls -la"))
    }

    @Test
    fun theTranscriptGoesIntoTheUserTurnNotThePrompt() {
        Session.blocks.add(Session.Block(1, Session.Author.ME, SysTools.Shell.DEBIAN, "nmap -sT 10.0.0.0/24", "", 0, 9))
        val turn = Session.inject("امسح الشبكة")
        assertTrue("his own words stay first", turn.startsWith("امسح الشبكة"))
        assertTrue("the session rides after them", turn.contains("nmap -sT 10.0.0.0/24"))
    }
}
