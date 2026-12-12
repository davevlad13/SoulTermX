package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DeviceTest {

    @Test
    fun cpuPercentIsTheBusyShare() {
        // 100 jiffies passed, 25 of them idle: 75 percent busy.
        assertEquals(75, Device.cpuPercent(0L to 1000L, 25L to 1100L))
        assertEquals(0, Device.cpuPercent(0L to 1000L, 100L to 1100L))
        assertEquals(100, Device.cpuPercent(0L to 1000L, 0L to 1100L))
        assertNull(Device.cpuPercent(null, 0L to 100L))
        assertNull(Device.cpuPercent(0L to 5L, 0L to 5L))
    }

    @Test
    fun humanSizesReadLikeSizes() {
        assertEquals("512 B", Device.human(512))
        assertEquals("2 KB", Device.human(2048))
        assertEquals("3 MB", Device.human(3L * 1024 * 1024))
        assertEquals("1.5 GB", Device.human((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun bigFilesFindsOnlyFilesOverTheFloor() {
        val root = File("/tmp/soultermx-device-test").apply { mkdirs() }
        val small = File(root, "small.bin").apply { writeBytes(ByteArray(10)) }
        val big = File(root, "big.bin").apply { writeBytes(ByteArray(4096)) }
        val hidden = File(root, ".hidden.bin").apply { writeBytes(ByteArray(4096)) }
        val list = Device.bigFiles(root, minBytes = 1024, limit = 5)
        assertTrue(list.any { it.path == big.path })
        assertTrue(list.none { it.path == small.path })
        assertTrue(list.none { it.path == hidden.path })
        assertEquals(list.sortedByDescending { it.bytes }, list)
    }
}
