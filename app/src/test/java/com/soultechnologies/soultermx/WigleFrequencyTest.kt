package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.radio.RadioMemory
import org.junit.Assert.assertEquals
import org.junit.Test

/** Item 67: the frequencies the WiGLE export writes, pinned so a 5 GHz row can never be wrong again. */
class WigleFrequencyTest {

    @Test
    fun `2_4 GHz channels map to their real frequencies`() {
        assertEquals(2412, RadioMemory.freqOf(1))
        assertEquals(2437, RadioMemory.freqOf(6))
        assertEquals(2472, RadioMemory.freqOf(13))
        assertEquals(2484, RadioMemory.freqOf(14))
    }

    @Test
    fun `5 GHz channels are 5000 plus five times the channel`() {
        assertEquals(5180, RadioMemory.freqOf(36))
        assertEquals(5220, RadioMemory.freqOf(44))
        assertEquals(5500, RadioMemory.freqOf(100))
        assertEquals(5745, RadioMemory.freqOf(149))
        assertEquals(5825, RadioMemory.freqOf(165))
    }

    @Test
    fun `an unknown channel exports zero rather than a guess`() {
        assertEquals(0, RadioMemory.freqOf(0))
        assertEquals(0, RadioMemory.freqOf(-1))
    }
}
