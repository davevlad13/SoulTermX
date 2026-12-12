package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptsTest {

    @Test
    fun scriptsSurviveTheirOwnEncoding() {
        val list = listOf(
            Scripts.Script(1, "تحديث", "apt update && apt upgrade -y", true),
            Scripts.Script(2, "مفاتيح", "ip -br a", false),
        )
        assertEquals(list, Scripts.decode(Scripts.encode(list)))
    }

    @Test
    fun aNewlineInACommandDoesNotSplitTheRecord() {
        val s = Scripts.Script(3, "متعدد", "echo a\necho b", true)
        val back = Scripts.decode(Scripts.encode(listOf(s)))
        assertEquals(1, back.size)
        assertEquals("echo a echo b", back[0].command)
    }

    @Test
    fun jsonToolNeedsANameAndACommand() {
        val ok = Scripts.fromJson("""{"name":"نسخ","command":"ls -l","shell":"android"}""")
        assertNotNull(ok.first)
        assertTrue(ok.first!!.command == "ls -l")
        assertEquals(false, ok.first!!.debian)

        val noName = Scripts.fromJson("""{"command":"ls"}""")
        assertNull(noName.first)
        assertTrue(noName.second.contains("name"))

        val noCommand = Scripts.fromJson("""{"name":"x"}""")
        assertNull(noCommand.first)

        val badShell = Scripts.fromJson("""{"name":"x","command":"y","shell":"zsh"}""")
        assertNull(badShell.first)

        val junk = Scripts.fromJson("not json")
        assertNull(junk.first)
        assertEquals("JSON مش مفهوم", junk.second)
    }
}
