package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RfAlarmTest {

    @Test
    fun aStrongerAlarmFiresOncePerCrossing() {
        val r = RfAlarm.Rule("home", -60, true)
        assertTrue(RfAlarm.crosses(r, null, -55))      // first time, already above
        assertFalse(RfAlarm.crosses(r, -55, -50))      // still above, no second alarm
        assertTrue(RfAlarm.crosses(r, -70, -58))       // crossed upward
        assertFalse(RfAlarm.crosses(r, -70, -72))      // below the line
    }

    @Test
    fun aWeakerAlarmFiresWhenItFalls() {
        val r = RfAlarm.Rule("home", -80, false)
        assertTrue(RfAlarm.crosses(r, null, -85))
        assertFalse(RfAlarm.crosses(r, -85, -88))
        assertTrue(RfAlarm.crosses(r, -70, -82))
        assertFalse(RfAlarm.crosses(r, -70, -60))
    }

    @Test
    fun aRuleSurvivesItsOwnEncoding() {
        val r = RfAlarm.Rule("مقهى", -70, true)
        assertEquals(r, RfAlarm.decode(RfAlarm.encode(r)))
        assertNull(RfAlarm.decode(""))
        assertNull(RfAlarm.decode("x|notanumber|1"))
    }
}
