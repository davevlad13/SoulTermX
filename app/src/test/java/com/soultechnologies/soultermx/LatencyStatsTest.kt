package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The latency line on the answer card comes from the native side. These tests pin the parsing
 * and the arithmetic, so a change in the C++ stats string fails here instead of quietly showing
 * a wrong number on his phone.
 */
class LatencyStatsTest {

    @Test
    fun `the native stats line parses`() {
        val st = Engine.Stats.parse("reused=704 decoded=12 prefix=704 talk=own prefill_ms=820 gen_ms=1400 gen_tokens=42")
        assertEquals(820L, st!!.prefillMs)
        assertEquals(1400L, st.genMs)
        assertEquals(42, st.genTokens)
        assertEquals(704, st.reused)
        assertEquals(12, st.decoded)
    }

    @Test
    fun `tokens per second is generation only`() {
        val st = Engine.Stats.parse("reused=704 decoded=12 prefix=704 talk=own prefill_ms=820 gen_ms=2000 gen_tokens=20")
        assertEquals(10.0, st!!.tokensPerSec, 0.001)
        // A reused prefix must not be counted as generation speed.
        val cold = Engine.Stats.parse("reused=0 decoded=716 prefix=704 talk=own prefill_ms=9000 gen_ms=2000 gen_tokens=20")
        assertEquals(10.0, cold!!.tokensPerSec, 0.001)
    }

    @Test
    fun `an empty or useless line gives nothing`() {
        assertNull(Engine.Stats.parse(""))
        assertNull(Engine.Stats.parse("reused=0 decoded=0 prefix=0 talk=own prefill_ms=0 gen_ms=0 gen_tokens=0"))
    }

    @Test
    fun `the card line reads like a sentence`() {
        val line = Engine.Stats.parse("reused=704 decoded=12 prefix=704 talk=own prefill_ms=820 gen_ms=1400 gen_tokens=42")!!.line()
        assertTrue(line, line.contains("prefill 820 ms"))
        assertTrue(line, line.contains("gen 1.4 s"))
        assertTrue(line, line.contains("30.0 tok/s"))
        assertTrue(line, line.contains("cached 704"))
    }
}
