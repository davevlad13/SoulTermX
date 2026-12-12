package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CampaignTest {

    @Test
    fun aProfileSurvivesItsOwnEncoding() {
        val p = Campaign.Profile(
            7, "بيت", "AA:BB:CC:DD:EE:FF",
            listOf(
                Campaign.Step("المسح", "iw dev", true),
                Campaign.Step("الجيران", "ip neigh", false),
            ),
        )
        val back = Campaign.decode(Campaign.encode(listOf(p)))
        assertEquals(1, back.size)
        assertEquals("بيت", back[0].name)
        assertEquals("AA:BB:CC:DD:EE:FF", back[0].target)
        assertEquals(2, back[0].steps.size)
        assertEquals("iw dev", back[0].steps[0].command)
        assertTrue(back[0].steps[1].command == "ip neigh")
    }

    @Test
    fun twoProfilesDoNotRunTogether() {
        val a = Campaign.Profile(1, "أ", "", listOf(Campaign.Step("s", "echo a", true)))
        val b = Campaign.Profile(2, "ب", "", listOf(Campaign.Step("t", "echo b", false)))
        val back = Campaign.decode(Campaign.encode(listOf(a, b)))
        assertEquals(2, back.size)
        assertEquals("echo a", back[0].steps.single().command)
        assertEquals("echo b", back[1].steps.single().command)
    }

    @Test
    fun anEmptyStringIsNoProfiles() {
        assertEquals(emptyList<Campaign.Profile>(), Campaign.decode(""))
    }

    @Test
    fun aStepSaysWhichShellItRunsIn() {
        assertTrue(Campaign.describe(Campaign.Step("x", "ls", true)).startsWith("ديبيان"))
        assertTrue(Campaign.describe(Campaign.Step("x", "ls", false)).startsWith("أندرويد"))
    }
}
