package com.soultechnologies.soultermx.mind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RetrievalTest {

    @Test
    fun textIsSplitIntoOverlappingChunks() {
        val text = "a".repeat(1200)
        val chunks = Retrieval.chunk(text, size = 500, overlap = 80)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 500 })
        assertTrue(chunks.first().endsWith("a"))
    }

    @Test
    fun aShortTextStaysOneChunk() {
        assertEquals(listOf("hello"), Retrieval.chunk("hello"))
        assertEquals(emptyList<String>(), Retrieval.chunk("  "))
    }

    @Test
    fun theRightPassageWins() {
        val chunks = listOf(
            "notes/a.txt" to "the router password is on the sticker",
            "notes/b.txt" to "the printer is out of paper",
            "notes/c.txt" to "router firmware update failed with error 5",
        )
        val hits = Retrieval.search(chunks, "router firmware")
        assertTrue(hits.isNotEmpty())
        assertEquals("notes/c.txt", hits.first().source)
    }

    @Test
    fun aQueryWithNoMatchReturnsNothing() {
        val chunks = listOf("a.txt" to "hello world")
        assertTrue(Retrieval.search(chunks, "zebra").isEmpty())
        assertTrue(Retrieval.search(emptyList(), "hello").isEmpty())
        assertTrue(Retrieval.search(chunks, "   ").isEmpty())
    }

    @Test
    fun onlyTextFilesAreIndexed() {
        val dir = File("/tmp/soultermx-retrieval").apply { mkdirs() }
        File(dir, "keep.txt").writeText("router notes")
        File(dir, "skip.bin").writeBytes(ByteArray(10))
        val names = Retrieval.files(listOf(dir)).map { it.name }
        assertTrue(names.contains("keep.txt"))
        assertTrue(!names.contains("skip.bin"))
    }
}
