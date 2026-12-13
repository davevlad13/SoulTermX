package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TowersTest {

    @Test
    fun lteBandsComeFromTheStandardEdges() {
        assertEquals(3, Towers.lteBand(1650))     // 1800 MHz
        assertEquals(1, Towers.lteBand(300))      // 2100 MHz
        assertEquals(20, Towers.lteBand(6300))    // 800 MHz
        assertEquals(8, Towers.lteBand(3600))     // 900 MHz
        assertEquals(40, Towers.lteBand(38650))   // 2300 MHz
        assertEquals(38, Towers.lteBand(38000))
        assertEquals(39, Towers.lteBand(38500))
        assertEquals(37, Towers.lteBand(37600))
        assertEquals(36, Towers.lteBand(37000))
        assertEquals(7, Towers.lteBand(3100))     // 2600 MHz
        assertNull(Towers.lteBand(999999))
    }

    @Test
    fun egyptianOperatorsAreNamed() {
        assertEquals("Vodafone مصر", Towers.operator(602, 1))
        assertEquals("WE", Towers.operator(602, 4))
        assertTrue(Towers.operator(602, 99).contains("مش في الجدول"))
    }

    @Test
    fun aSightingIsNamedByTheNearestReferencePoint() {
        val (city, distance) = Towers.nearest(30.05, 31.24)!!
        assertEquals("القاهرة", city.name)
        assertTrue(distance < 3000)
        val far = Towers.nearest(24.1, 32.9)!!
        assertEquals("أسوان", far.first.name)
    }

    @Test
    fun theCoverageLinesSayWhatIsMissing() {
        assertTrue(Towers.coverageCell().contains("مش مبني"))
        assertTrue(Towers.coverageMap().contains("مش مبني"))
    }
}
