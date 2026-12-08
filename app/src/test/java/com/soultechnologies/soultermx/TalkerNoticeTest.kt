package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.control.talkerNoticeNeeded
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one-time line about the answer budget. It may ask, and it may only ask once: his setting is
 * his, so a decline is final and the question never comes back.
 */
class TalkerNoticeTest {

    @Test
    fun `the budget line is shown only when the budget differs and he has not answered`() {
        assertTrue("a profile on 220 has not been told", talkerNoticeNeeded(done = false, budget = 220))
        assertFalse("already the scored value", talkerNoticeNeeded(done = false, budget = 140))
        assertFalse("he answered, by applying it or declining", talkerNoticeNeeded(done = true, budget = 220))
    }
}
