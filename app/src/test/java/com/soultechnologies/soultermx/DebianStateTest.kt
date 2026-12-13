package com.soultechnologies.soultermx

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Debian.state is in memory and starts at Missing in every new process. It used to be the only
 * thing the control screen believed, and nothing ever corrected it, so a phone with a perfectly
 * good rootfs on disk was told to install Debian again after every restart, and the install button
 * then deleted that rootfs. These two checks pin the correction: the filesystem is the truth.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DebianStateTest {

    @Test
    fun aRootfsOnDiskReadsAsInstalledAfterRefresh() {
        Env.app = ApplicationProvider.getApplicationContext()
        val bash = File(Env.root, "usr/bin/bash")
        bash.parentFile?.mkdirs()
        bash.writeText("#!/bin/sh\n")
        Debian.refresh()
        assertTrue("a rootfs on disk must read as installed, got ${Debian.state}", Debian.state is DState.Ready)
    }

    @Test
    fun anEmptyFilesDirReadsAsMissing() {
        Env.app = ApplicationProvider.getApplicationContext()
        Debian.refresh()
        assertEquals(DState.Missing, Debian.state)
    }
}
