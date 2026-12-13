package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.Prompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Item 4: the grammar is built once per tool list and handed back from then on.
 *
 * The cache is only worth having if it can never answer with the grammar of a different list, so
 * that is what these pin: the cached string is byte-identical to a fresh build, and a list that
 * changed gets its own grammar instead of the previous one.
 */
class GrammarCacheTest {

    private val two = listOf("radio_scan", "shell_run")
    private val one = listOf("radio_scan")

    @Test
    fun `the cached grammar is the grammar`() {
        assertEquals(Prompt.grammarFor(two), Prompt.grammar(two))
        assertEquals(Prompt.grammarFor(two), Prompt.grammar(two))
    }

    @Test
    fun `a different tool list is not the previous answer`() {
        Prompt.grammar(two)
        assertEquals(Prompt.grammarFor(one), Prompt.grammar(one))
        assertEquals(Prompt.grammarFor(two), Prompt.grammar(two))
    }

    @Test
    fun `the grammar still allows exactly the tools it was given`() {
        // The names appear bare inside a GBNF literal, and the literal's own quotes are escaped:
        // tool ::= "\"" radio_scan "\"" | "\"" none "\"". So the name, not the quoted name.
        val g = Prompt.grammar(one)
        assertTrue("the offered tool must be allowed", g.contains("radio_scan"))
        assertFalse("a tool that was not offered must not be allowed", g.contains("shell_run"))
        assertTrue("none is always allowed", g.contains("none"))
    }
}
