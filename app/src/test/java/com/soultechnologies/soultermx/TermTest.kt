package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.term.Term
import com.soultechnologies.soultermx.tools.SysTools
import com.soultechnologies.soultermx.tools.Timeouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The terminal's own rules, without a phone: what the exit chip says, and that the two shells take
 * the same time cap.
 *
 * The cap is the one thing that used to differ by accident: the Android shell took run()'s 30
 * second default while Debian took a minute, so the same slow command was cut at a different moment
 * depending on which side he was standing on. Both now go through SysTools.capFor.
 */
class TermTest {

    @Test
    fun theExitChipSpeaksPlainly() {
        assertEquals("exit 0", Term.exitLabel(0))
        assertEquals("exit 2", Term.exitLabel(2))
        assertEquals("exit 127", Term.exitLabel(127))
        // -1 is the timeout, and "exit -1" would tell him nothing about what happened.
        assertEquals("اتقطع بالوقت", Term.exitLabel(SysTools.EXIT_TIMEOUT))
        assertEquals("مشتغلش", Term.exitLabel(SysTools.EXIT_NO_PROCESS))
        assertEquals("أمر فاضي", Term.exitLabel(SysTools.EXIT_EMPTY))
        assertEquals("ديبيان مش متثبت", Term.exitLabel(SysTools.EXIT_NO_DEBIAN))
    }

    @Test
    fun bothShellsTakeTheSameCap() {
        assertEquals(
            SysTools.capFor(SysTools.Shell.DEBIAN, "apt update"),
            SysTools.capFor(SysTools.Shell.ANDROID, "apt update")
        )
        assertEquals(Timeouts.PACKAGE_MS, SysTools.capFor(SysTools.Shell.ANDROID, "dpkg -i x.deb"))
        assertEquals(Timeouts.NORMAL_MS, SysTools.capFor(SysTools.Shell.ANDROID, "getprop ro.product.model"))
        assertEquals(Timeouts.NORMAL_MS, SysTools.capFor(SysTools.Shell.DEBIAN, "ls -la /root"))
    }

    @Test
    fun aFailedCommandDoesNotReadAsSuccess() {
        // A non-zero exit is never shown as exit 0, whichever number it is.
        assertTrue(!Term.exitLabel(1).contains("exit 0"))
        assertTrue(!Term.exitLabel(127).contains("exit 0"))
        assertNotEquals(Term.chipColor(0), Term.chipColor(1))
        assertNotEquals(Term.chipColor(0), Term.chipColor(SysTools.EXIT_TIMEOUT))
    }
}
