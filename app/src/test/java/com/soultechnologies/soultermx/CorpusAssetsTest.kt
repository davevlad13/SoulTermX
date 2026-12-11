package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.tools.CommandManifest
import com.soultechnologies.soultermx.tools.ToolManifest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The library screen ships a corpus of 342 tools as assets. These checks are about the assets
 * being complete and self-consistent, and about the corpus staying out of the model's way: the
 * tool manifest and the command manifest must be exactly the size they were before it existed,
 * because two fine-tunes are training on the prompt those generate.
 */
class CorpusAssetsTest {

    private val dir = File("src/main/assets/corpus")
    private val index: JSONArray by lazy { JSONArray(File(dir, "index.json").readText()) }

    @Test
    fun everyEntryIsPresentAndUnique() {
        assertEquals(342, index.length())
        val ids = HashSet<String>()
        val positions = HashSet<Int>()
        for (k in 0 until index.length()) {
            val o = index.getJSONObject(k)
            assertTrue("blank id at $k", o.optString("id").isNotBlank())
            assertTrue("blank title at $k", o.optString("a").isNotBlank())
            assertTrue("blank description at $k", o.optString("w").isNotBlank())
            assertTrue("blank category at $k", o.optString("c").isNotBlank())
            assertTrue("duplicate id ${o.optString("id")}", ids.add(o.optString("id")))
            assertTrue("duplicate position $k", positions.add(o.optInt("i")))
        }
        assertEquals((0 until 342).toSet(), positions)
    }

    @Test
    fun everyEntryHasItsOwnFileThatMatchesTheIndex() {
        for (k in 0 until index.length()) {
            val row = index.getJSONObject(k)
            val f = File(dir, "d/${row.optInt("i")}.json")
            assertTrue("missing ${f.path}", f.isFile)
            val entry = JSONObject(f.readText())
            assertEquals(row.optString("id"), entry.optString("id"))
        }
        assertEquals(342, File(dir, "d").listFiles()?.size)
    }

    @Test
    fun theCountsMatchTheSourceCorpus() {
        var examples = 0
        var records = 0
        var options = 0
        val programs = HashSet<String>()
        for (k in 0 until index.length()) {
            val entry = JSONObject(File(dir, "d/${index.getJSONObject(k).optInt("i")}.json").readText())
            val e = entry.optJSONArray("e") ?: JSONArray()
            assertTrue("${entry.optString("id")} has no example", e.length() > 0)
            examples += e.length()
            val m = entry.optJSONArray("m") ?: JSONArray()
            for (j in 0 until m.length()) {
                val rec = m.getJSONObject(j)
                records++
                if (rec.optString("b").isNotBlank()) programs.add(rec.optString("b"))
                options += (rec.optJSONArray("o") ?: JSONArray()).length()
            }
        }
        assertEquals(929, examples)
        assertEquals(1341, records)
        assertEquals(18392, options)
        assertEquals(1324, programs.size)
    }

    @Test
    fun theManPagesAreThereExactlyWhereTheIndexSaysTheyAre() {
        var files = 0
        for (k in 0 until index.length()) {
            val row = index.getJSONObject(k)
            val f = File(dir, "raw/${row.optInt("i")}.txt")
            if (row.optInt("r") == 1) {
                assertTrue("missing man page for ${row.optString("id")}", f.isFile)
                assertTrue("empty man page for ${row.optString("id")}", f.length() > 0)
                files++
            } else {
                assertTrue("unexpected man page for ${row.optString("id")}", !f.exists())
            }
        }
        assertEquals(102, files)
        assertEquals(102, File(dir, "raw").listFiles()?.size)
    }

    /**
     * Every tool says which side it is on and where it can run, because those two facts are the
     * whole point of the screen: a red/blue list that does not say what runs on this phone is a
     * wish list. A tool marked runnable has to carry the install line that makes that true.
     */
    @Test
    fun everyToolSaysItsSideAndWhereItRuns() {
        val sides = setOf("red", "blue", "both", "util")
        val tiers = setOf("proot", "root", "usb", "runner", "no")
        for (k in 0 until index.length()) {
            val row = index.getJSONObject(k)
            val id = row.optString("id")
            assertTrue("$id has no side", row.optString("s") in sides)
            assertTrue("$id has no tier", row.optString("x") in tiers)
            val entry = JSONObject(File(dir, "d/${row.optInt("i")}.json").readText())
            assertEquals("$id: side differs between index and entry", row.optString("s"), entry.optString("s"))
            assertEquals("$id: tier differs between index and entry", row.optString("x"), entry.optString("x"))
            assertTrue("$id has no install line", entry.optString("i").isNotBlank())
            if (row.optString("s") == "red" || row.optString("s") == "blue" || row.optString("s") == "both") {
                val e = entry.optJSONArray("e") ?: JSONArray()
                assertTrue("$id is a security tool with no example command", e.length() > 0)
            }
        }
    }

    @Test
    fun theCorpusDidNotTouchTheModelFacingManifests() {
        // The point is that the library adds nothing to what the model sees. These are this
        // branch's counts: the 19 tools and 60 commands it had before, plus the runner's
        // remote_run and remote_result and its three curated runner commands.
        assertEquals(25, ToolManifest.all.size)
        assertEquals(63, CommandManifest.all.size)
    }
}
