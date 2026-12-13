package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.Mind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Item 3: what the talker is allowed to remember.
 *
 * The block goes into the talker's user turn only, so the pinned system prompt and the router's
 * turn are untouched; these tests pin the shape of the block itself: who said what, the cap on how
 * much is carried, and the fact that nothing is added when there is nothing to add.
 */
class TalkHistoryTest {

    private fun rows(vararg pairs: Pair<String, String>) = pairs.toList()

    @Test
    fun `no history adds nothing to the turn`() {
        assertEquals("", Mind.talkHistory(emptyList(), en = true))
        assertEquals("", Mind.talkHistory(rows("user" to "   "), en = true))
    }

    @Test
    fun `the exchange keeps its speakers`() {
        val block = Mind.talkHistory(rows("user" to "الشبكات اللي حواليا", "assistant" to "لقيت ١٢ شبكة"), en = false)
        assertTrue(block.contains("أحمد: الشبكات اللي حواليا"))
        assertTrue(block.contains("انت: لقيت ١٢ شبكة"))
        assertTrue("the block ends with a blank line before his sentence", block.endsWith("\n\n"))
    }

    @Test
    fun `only the last few turns are carried`() {
        val many = (1..10).map { "user" to "message $it" }
        val block = Mind.talkHistory(many, en = true, turns = 3)
        assertTrue(block.contains("message 10"))
        assertTrue(block.contains("message 8"))
        assertFalse("older turns are dropped", block.contains("message 7"))
    }

    @Test
    fun `a long answer is shortened and flattened`() {
        val block = Mind.talkHistory(rows("assistant" to "x".repeat(500) + "\nsecond line"), en = true)
        assertFalse("no raw newline inside a line", block.contains("x".repeat(400)))
        assertTrue(block.contains("x".repeat(300)))
    }
}
