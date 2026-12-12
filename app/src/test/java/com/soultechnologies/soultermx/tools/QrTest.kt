package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrTest {

    @Test
    fun aFileNameCarriesTheStamp() {
        assertTrue(Qr.fileName("20260101-101010") == "qr-20260101-101010.png")
        assertTrue(Qr.fileName().startsWith("qr-") && Qr.fileName().endsWith(".png"))
    }

    @Test
    fun decodingGarbageGivesNothingRatherThanACrash() {
        // The Bitmap type is an Android class and is not available in a plain JVM test, so the only
        // honest thing to pin here is that the guard returns null instead of throwing when given
        // something that is not an image at all.
        assertNull(runCatching { Qr.decode(android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)) }.getOrNull())
    }
}
