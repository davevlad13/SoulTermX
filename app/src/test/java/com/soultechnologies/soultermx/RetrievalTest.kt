package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.corpus.Retrieval
import com.soultechnologies.soultermx.mind.Lang
import com.soultechnologies.soultermx.mind.Prompt
import com.soultechnologies.soultermx.tools.ToolManifest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The library lookup that rides in the user turn. These checks pin the three things that matter:
 * a real request finds the right tool, an unrelated sentence adds nothing at all, and the block
 * never reaches the system prompt, because that string is what two fine-tunes are training on.
 */
class RetrievalTest {

    private val dir = File("src/main/assets/corpus")
    private val index = Retrieval.parse(JSONArray(File(dir, "search.json").readText()))

    private fun entry(i: Int): JSONObject = JSONObject(File(dir, "d/$i.json").readText())

    private fun blockFor(q: String): String? = Retrieval.block(Retrieval.score(index, q), q) { entry(it) }

    @Test
    fun aPingSweepFindsNmapWithRealCommands() {
        val block = blockFor("run a ping sweep on my network")
        assertNotNull("nothing matched a ping sweep", block)
        assertTrue("nmap is not in the block: $block", block!!.contains("nmap"))
        assertTrue("no nmap command in the block: $block", Regex("(?m)^nmap: .+nmap ").containsMatchIn(block))
        println("BLOCK ping sweep ->\n$block")
    }

    @Test
    fun anUnrelatedSentenceAddsNothing() {
        assertNull("a joke should not pull in a tool", blockFor("tell me a joke"))
        assertNull("greeting should not pull in a tool", blockFor("good morning"))
    }

    @Test
    fun arabicWordingFindsTheSameTool() {
        val block = blockFor("امسح الشبكة")
        assertNotNull("the Arabic cue did not match", block)
        assertTrue("nmap missing from the Arabic hit: $block", block!!.contains("nmap"))
    }

    @Test
    fun theBlockStaysSmallForEveryShapeOfRequest() {
        val queries = listOf(
            "run a ping sweep on my network",
            "scan my network and tell me the open ports",
            "hash a file and download it",
            "decompile an apk and extract an archive",
            "امسح الشبكة وقولي الأجهزة اللي عليها",
        )
        for (q in queries) {
            val b = blockFor(q) ?: continue
            assertTrue("block too long for '$q': ${b.length} chars", b.length <= 700)
            assertTrue("block has no header: $b", b.startsWith("Library:"))
        }
    }

    @Test
    fun theSystemPromptNeverCarriesALibraryBlock() {
        val names = ToolManifest.all.filter { !it.matcherOnly }.map { it.name }
        val prompt = Prompt.system(names, Lang.EN, fullIndex = true)
        assertFalse("the library block leaked into the system prompt", prompt.contains("Library:"))
        assertFalse("the library block leaked into the system prompt", prompt.contains("nmap 192.168"))
    }
}
