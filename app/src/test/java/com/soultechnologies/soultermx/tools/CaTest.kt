package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaTest {

    @Test
    fun theCaSignsItsOwnCertificate() {
        val ca = Ca.makeCa()
        ca.cert.verify(ca.keyPair.public)
        assertTrue(ca.cert.basicConstraints >= 0)
        assertNotNull(Ca.parsePem(Ca.pem(ca.cert)))
    }

    @Test
    fun aLeafCarriesItsHostAndVerifiesAgainstTheCa() {
        val ca = Ca.makeCa()
        val leaf = Ca.makeLeaf(ca, "example.com")
        assertTrue(Ca.leafIsValid(ca.cert, leaf.cert, "example.com"))
        assertFalse(Ca.leafIsValid(ca.cert, leaf.cert, "other.example"))
    }

    @Test
    fun anotherCaDoesNotValidateOurLeaf() {
        val ca = Ca.makeCa()
        val other = Ca.makeCa("Other CA")
        val leaf = Ca.makeLeaf(ca, "example.com")
        assertFalse(Ca.leafIsValid(other.cert, leaf.cert, "example.com"))
    }

    @Test
    fun pemSurvivesTheRoundTrip() {
        val ca = Ca.makeCa()
        val back = Ca.parsePem(Ca.pem(ca.cert))
        assertNotNull(back)
        assertEquals(ca.cert.subjectX500Principal.name, back!!.subjectX500Principal.name)
        assertTrue(back.encoded.contentEquals(ca.cert.encoded))
    }
}
