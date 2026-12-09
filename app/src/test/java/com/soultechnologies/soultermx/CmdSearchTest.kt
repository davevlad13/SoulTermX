package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.corpus.CmdSearch
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The command search that sits behind "ابحث في الأوامر". It has to find a word inside a command
 * line, not just inside a tool name, and it has to hand back something runnable.
 */
class CmdSearchTest {

    private val dir = File("src/main/assets/corpus")

    private fun entry(i: Int): JSONObject = JSONObject(File(dir, "d/$i.json").readText())

    @Test
    fun aWordInsideAnOptionFindsTheWholeCommand() {
        // cowpatty's first subcommand line is `cowpatty -r dump.cap -f words.txt -s SSID`.
        val lines = CmdSearch.lines(entry(139), "dump.cap")
        println("LINES dump.cap -> $lines")
        assertTrue("no line carried the option: $lines", lines.any { it.contains("dump.cap") })
        assertTrue("the line is not runnable: $lines", lines.any { it.startsWith("cowpatty ") })
    }

    @Test
    fun anExampleIsFoundByItsOwnText() {
        val lines = CmdSearch.lines(entry(139), "wordlists")
        println("LINES wordlists -> $lines")
        assertTrue("the example was not found: $lines", lines.any { it.contains("rockyou") })
    }

    @Test
    fun aMissReturnsNothing() {
        assertTrue(CmdSearch.lines(entry(139), "zzzznotaword").isEmpty())
        assertTrue(CmdSearch.lines(entry(139), "  ").isEmpty())
    }

    @Test
    fun theResultIsCappedSoOneHugeToolCannotFillTheScreen() {
        // git carries 2,301 options; the cap has to hold.
        val lines = CmdSearch.lines(entry(76), "a", max = 5)
        assertTrue("the cap did not hold: ${lines.size}", lines.size == 5)
    }
}
