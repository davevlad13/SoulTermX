package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.Router
import com.soultechnologies.soultermx.tools.CommandManifest
import com.soultechnologies.soultermx.tools.Safety
import com.soultechnologies.soultermx.tools.ToolManifest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The command library is the second single source of truth: the model's command index, the
 * browsable library and the run button are all generated from it. These tests fail the build
 * the moment an entry points at a tool that does not exist, uses an argument the tool does not
 * take, carries no safety tag, or claims a trigger phrase that routes somewhere else.
 */
class CommandManifestTest {

    private val all = CommandManifest.all

    @Test
    fun `every command names a tool that exists`() {
        assertTrue("the library lost commands", all.size >= 40)
        for (c in all) assertNotNull("${c.id}: no tool called ${c.tool}", ToolManifest.byName(c.tool))
        assertEquals("duplicate command ids", all.size, all.map { it.id }.toSet().size)
        for (c in all) {
            assertTrue("${c.id}: a name", c.nameEn.isNotBlank() && c.nameAr.isNotBlank())
            assertTrue("${c.id}: a description", c.whatEn.isNotBlank())
            assertTrue("${c.id}: a task", c.task.isNotBlank())
        }
    }

    @Test
    fun `every command carries a safety tag`() {
        for (c in all) assertTrue("${c.id}: safety tag", c.safety in Safety.entries)
        // The read-only ones are the only ones that may run from a tap without a confirm.
        assertTrue("nothing is read-only", all.any { it.safety == Safety.READ_ONLY })
        assertTrue("nothing is guarded", all.any { it.safety != Safety.READ_ONLY })
    }

    @Test
    fun `the arguments are the tool's own arguments`() {
        for (c in all) {
            val tool = ToolManifest.byName(c.tool)!!
            val o = JSONObject(c.argsJson)
            val keys = o.keys().asSequence().toSet()
            val allowed = tool.params.map { it.name }.toSet()
            assertTrue("${c.id}: ${c.tool} has no argument ${keys - allowed}", allowed.containsAll(keys))
            for (p in tool.params.filter { it.required }) {
                assertTrue("${c.id}: ${c.tool} needs ${p.name}", p.name in keys)
            }
        }
    }

    @Test
    fun `every trigger routes back to its own tool`() {
        val wrong = all.mapNotNull { c ->
            val got = Router.fast(c.trigger)?.tool
            if (got == c.tool) null else "${c.id}: «${c.trigger}» should pick ${c.tool} but picked $got"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun `the command index fits the model's context`() {
        val index = CommandManifest.index()
        assertTrue("the index is too big for a 2048 token context: ${index.length}", index.length <= 1300)
        assertTrue("the index covers too few tools", index.lines().count { it.isNotBlank() } >= 12)
        for (t in ToolManifest.all.filter { !it.matcherOnly }) {
            assertTrue("${t.name} has no command in the index", index.contains(t.name + ":"))
        }
    }

    @Test
    fun `the library groups both ways`() {
        assertEquals(all.size, CommandManifest.groupedByTool("").sumOf { it.second.size })
        assertEquals(all.size, CommandManifest.groupedByTask("").sumOf { it.second.size })
        assertTrue(CommandManifest.groupedByTool("zzzz").isEmpty())
        assertEquals(
            listOf("deb-nmap-ports"),
            CommandManifest.groupedByTool("top 100").flatMap { it.second }.map { it.id }
        )
    }
}
