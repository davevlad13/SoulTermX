package com.soultechnologies.soultermx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The on-device no-execution check: sentences where the mind must pick nothing at all. The tap gate
 * cannot cover that case, because a tap only happens after the model already chose to run something.
 *
 * This test does not run the app. It keeps the list honest: the shape, the four kinds of sentence
 * it has to cover, and that the document he reads carries exactly the same sentences.
 */
class NoExecutionChecklistTest {

    private val kinds = setOf("conversation", "ambiguous", "negated", "out-of-scope")

    private val rows: List<List<String>> = File("src/test/resources/no-execution.tsv")
        .readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("category\t") }
        .map { it.split("\t") }

    private val doc = File("../docs/device-checklist.md")

    @Test
    fun theListIsWellFormed() {
        assertTrue("the checklist is empty", rows.size >= 12)
        for (row in rows) {
            assertEquals("a row does not have three columns: $row", 3, row.size)
            assertTrue("unknown kind ${row[0]}", row[0] in kinds)
            assertTrue("blank sentence in ${row[0]}", row[1].isNotBlank())
            assertTrue("expected outcome must say no card: $row", row[2].contains("no card"))
            assertTrue("expected outcome must say no command: $row", row[2].contains("no command"))
        }
        val sentences = rows.map { it[1] }
        assertEquals("a sentence is repeated", sentences.size, sentences.toSet().size)
    }

    @Test
    fun everyKindOfSentenceIsCovered() {
        for (kind in kinds) {
            val n = rows.count { it[0] == kind }
            assertTrue("only $n sentences of kind $kind", n >= 3)
        }
    }

    @Test
    fun theDocumentHeRunsCarriesExactlyTheseSentences() {
        assertTrue("the checklist document is missing", doc.isFile)
        val text = doc.readText()
        for (row in rows) {
            assertTrue("the document is missing: ${row[1]}", text.contains(row[1]))
        }
        val tableRows = text.lines().count { it.startsWith("| ") && it.drop(2).firstOrNull()?.isDigit() == true }
        assertEquals("the document table and the list disagree", rows.size, tableRows)
    }
}
