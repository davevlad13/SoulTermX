package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.radio.wardrive.Channels
import com.soultechnologies.soultermx.radio.wardrive.RxSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three things that made his device list useless: a signal every row shared, a channel that
 * was not a channel, and a number printed where there was no reading at all.
 */
class RxSignalTest {

    @Test
    fun chainMatchesTheKernelArithmetic() {
        // rt2800_agc_to_rssi: base - offset - lna_gain - raw, base = -12 on 2.4GHz.
        assertEquals(-52, RxSignal.chain(40, 0, 0))
        assertEquals(-56, RxSignal.chain(40, 2, 2))
        assertEquals(-20, RxSignal.chain(8, 0, 0))
    }

    @Test
    fun aZeroFieldIsNotASignal() {
        assertEquals(RxSignal.UNKNOWN, RxSignal.chain(0, 0, 0))
        assertFalse(RxSignal.known(RxSignal.chain(0, 0, 0)))
        assertEquals("—", RxSignal.show(RxSignal.UNKNOWN))
    }

    @Test
    fun theStrongestChainWins() {
        assertEquals(-45, RxSignal.best(-60, -45, -50))
        assertEquals(-45, RxSignal.best(RxSignal.UNKNOWN, -45, RxSignal.UNKNOWN))
    }

    @Test
    fun aValueNoReceiverCouldReportIsUnknownNotANumber() {
        // A passive 2.4GHz card cannot report a positive dBm. Printing it would be a number-shaped
        // lie, which is exactly what the old -120..-20 clamp did.
        assertEquals(RxSignal.UNKNOWN, RxSignal.best(8, 12, 3))
        assertEquals(RxSignal.UNKNOWN, RxSignal.best(-140))
        assertEquals(-70, RxSignal.best(-70))
    }

    @Test
    fun noReadingIsShownAsADash() {
        assertEquals("-64 dBm", RxSignal.show(-64))
        assertTrue(RxSignal.known(-64))
    }

    @Test
    fun onlyRealChannelsSurvive() {
        assertEquals(1, Channels.legal(1)!!.toInt())
        assertEquals(14, Channels.legal(14)!!.toInt())
        assertEquals(36, Channels.legal(36)!!.toInt())
        assertEquals(165, Channels.legal(165)!!.toInt())
        assertNull(Channels.legal(0))
        assertNull(Channels.legal(15))
        assertNull(Channels.legal(1207))
        assertNull(Channels.legal(-1))
    }
}
