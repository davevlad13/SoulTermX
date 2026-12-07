package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.Prompt
import com.soultechnologies.soultermx.mind.Router
import com.soultechnologies.soultermx.tools.ToolManifest
import com.soultechnologies.soultermx.tools.Tools
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The manifest is the single source of truth for the tools. The model's catalogue, the GBNF
 * grammar, the registry the executor uses and the reference screen are all generated from it,
 * so these tests fail the build the moment any of them drift apart again.
 */
class ToolsManifestTest {

    private val all = ToolManifest.all
    private val modelNames = Tools.modelNames { true }

    private fun grammarToolLine(): String =
        Prompt.grammar(modelNames).lineSequence().first { it.trimStart().startsWith("tool ::=") }

    @Test
    fun `every tool is complete`() {
        assertTrue("the manifest lost tools", all.size >= 19)
        assertEquals("duplicate tool names", all.size, all.map { it.name }.toSet().size)
        val types = setOf("int", "string", "object")
        for (t in all) {
            assertTrue("${t.name}: snake_case name", Regex("^[a-z][a-z0-9_]*$").matches(t.name))
            assertTrue("${t.name}: Arabic title", t.titleAr.isNotBlank())
            assertTrue("${t.name}: Arabic description", t.doesAr.isNotBlank())
            assertTrue("${t.name}: English description", t.doesEn.isNotBlank())
            assertTrue("${t.name}: what it returns", t.returnsAr.isNotBlank())
            assertTrue("${t.name}: an example command", t.exampleAr.isNotBlank())
            assertEquals("${t.name}: declared twice", 1, all.count { it.name == t.name })
            assertEquals("${t.name}: params unique", t.params.size, t.params.map { it.name }.toSet().size)
            for (p in t.params) {
                assertTrue("${t.name}.${p.name}: snake_case", Regex("^[a-z][a-z0-9_]*$").matches(p.name))
                assertTrue("${t.name}.${p.name}: type", p.type in types)
                assertTrue("${t.name}.${p.name}: Arabic meaning", p.ar.isNotBlank())
            }
            // The example call must be real JSON and may only use arguments the tool declares.
            val args = JSONObject(t.exampleArgs)
            for (key in args.keys()) {
                assertNotNull("${t.name}: example uses an undeclared argument $key", t.params.firstOrNull { it.name == key })
            }
            for (p in t.params.filter { it.required }) {
                assertTrue("${t.name}: example omits the required argument ${p.name}", args.has(p.name))
            }
        }
    }

    @Test
    fun `the prompt catalogue and the grammar describe the same tools`() {
        val catalogue = Prompt.catalogue(modelNames)
        val toolLine = grammarToolLine()
        val visible = ToolManifest.forModel(modelNames).map { it.name }
        assertTrue("nothing to offer the model", visible.isNotEmpty())

        for (name in visible) {
            assertTrue("$name is in the grammar but not the catalogue", catalogue.contains("\"name\":\"$name\""))
            assertTrue("$name is in the catalogue but not the grammar", toolLine.contains(" $name "))
        }
        for (t in all) {
            val inCatalogue = catalogue.contains("\"name\":\"${t.name}\"")
            val inGrammar = toolLine.contains(" ${t.name} ")
            assertEquals("${t.name}: catalogue and grammar disagree", inCatalogue, inGrammar)
            if (t.matcherOnly) {
                assertFalse("${t.name}: a matcher-only tool reached the model", inCatalogue || inGrammar)
            }
        }
        assertTrue("the grammar must always allow none", toolLine.contains(" none "))
        assertTrue("the catalogue must keep the rules block", catalogue.isNotBlank())
    }

    @Test
    fun `the registry is generated from the manifest`() {
        assertEquals(all.size, Tools.all.size)
        for (t in all) {
            val spec = Tools.spec(t.name)
            assertNotNull("${t.name} is missing from Tools.all", spec)
            assertEquals(t.titleAr, spec!!.titleAr)
            assertEquals(t.doesEn, spec.desc)
            assertEquals(t.params.size, spec.params.size)
            assertEquals(t.writes, spec.writes)
            assertEquals(t.matcherOnly, spec.matcherOnly)
        }
    }

    @Test
    fun `every example routes to its own tool`() {
        // A tool whose example genuinely needs the model can be listed here. Today none do, so
        // the Arabic matcher is held to every example in the manifest, which is what stops the
        // debian_run/shell_run mix-up from coming back through an example.
        val modelOnly = emptySet<String>()
        for (t in all) {
            val call = Router.fast(t.exampleAr)
            if (t.name in modelOnly) {
                assertTrue("${t.name}: this example must be left to the model", call == null)
                continue
            }
            assertNotNull("${t.name}: the example «${t.exampleAr}» picked no tool", call)
            assertEquals("${t.name}: the example «${t.exampleAr}» picked the wrong tool", t.name, call!!.tool)
        }
    }

    @Test
    fun `the two shells stay apart`() {
        assertEquals("debian_run", Router.fast("نفذ ls -la في الديبيان")?.tool)
        assertEquals("debian_run", Router.fast("شغل python3 --version جوه ديبيان")?.tool)
        assertEquals("shell_run", Router.fast("شغل pm list packages في شل الأندرويد")?.tool)
        assertEquals("shell_run", Router.fast("$ getprop ro.product.model")?.tool)
        val debian = ToolManifest.byName("debian_run")!!.doesEn
        val shell = ToolManifest.byName("shell_run")!!.doesEn
        assertTrue("debian_run must say Debian", debian.contains("Debian"))
        assertTrue("shell_run must say Android", shell.contains("Android"))
        assertTrue("shell_run must say it is not Debian", shell.contains("Not Debian"))
    }

    @Test
    fun `the reference screen covers every category`() {
        val groups = ToolManifest.grouped("")
        assertEquals("every tool must land in a group", all.size, groups.sumOf { it.second.size })
        assertTrue("groups must not be empty", groups.isNotEmpty())
        // A search that matches nothing returns nothing rather than everything.
        assertTrue(ToolManifest.grouped("zzzz-no-such-tool").isEmpty())
        // A search on a tool name finds that tool.
        val hit = ToolManifest.grouped("debian_run").flatMap { it.second }.map { it.name }
        assertEquals(listOf("debian_run"), hit)
    }
}
