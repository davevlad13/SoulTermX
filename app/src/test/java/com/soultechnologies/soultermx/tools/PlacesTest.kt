package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesTest {

    @Test
    fun distanceBetweenTwoKnownPointsIsRight() {
        // Cairo tower to Giza pyramids, about 13.2 km in a straight line.
        val d = Places.distanceM(30.0459, 31.2243, 29.9792, 31.1342)
        assertTrue("was $d", d in 11_000.0..12_000.0)
    }

    @Test
    fun aPlaceIsInsideOnlyWithinItsRadius() {
        val p = Places.Place(1, "البيت", 30.0, 31.0, 200)
        assertTrue(Places.inside(p, 30.0005, 31.0))   // ~55 m away
        assertFalse(Places.inside(p, 30.01, 31.0))    // ~1.1 km away
    }

    @Test
    fun placesSurviveTheirOwnEncoding() {
        val list = listOf(Places.Place(1, "البيت", 30.0, 31.0, 200), Places.Place(2, "الشغل", 30.1, 31.2, 500))
        val back = Places.decode(Places.encode(list))
        assertEquals(list, back)
        assertEquals(emptyList<Places.Place>(), Places.decode("garbage"))
    }
}
