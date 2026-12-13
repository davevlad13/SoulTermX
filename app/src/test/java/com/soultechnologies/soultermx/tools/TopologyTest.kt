package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TopologyTest {

    @Test
    fun nodesSitInsideTheCanvas() {
        val nodes = Topology.layout(listOf("phone", "a", "b", "c"), 300f, 200f)
        assertEquals(4, nodes.size)
        assertTrue(nodes.all { it.x in 0f..300f && it.y in 0f..200f })
    }

    @Test
    fun thePhoneIsFirstAndMarked() {
        val nodes = Topology.layout(listOf("phone", "a"), 100f, 100f)
        assertTrue(nodes[0].self)
        assertTrue(!nodes[1].self)
    }

    @Test
    fun anEmptyNetworkDrawsNothing() {
        assertTrue(Topology.layout(emptyList(), 100f, 100f).isEmpty())
    }

    @Test
    fun theSummarySaysItIsNotALiveScan() {
        val s = Topology.summary("192.168.1.1", 7, 12)
        assertTrue(s.contains("192.168.1.1"))
        assertTrue(s.contains("7"))
        assertTrue(s.contains("مش مسح"))
        assertTrue(Topology.summary(null, 0, null).contains("مش معروف"))
    }
}
