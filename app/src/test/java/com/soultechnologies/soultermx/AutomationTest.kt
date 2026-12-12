package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.tools.Automation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Items 107, 109 and 115, pinned on the JVM. */
class AutomationTest {

    @Test
    fun `a backup restores what it was given`() {
        val root = File(System.getProperty("java.io.tmpdir"), "bk-" + System.nanoTime())
        val a = File(root, "sub/a.txt").apply { parentFile.mkdirs(); writeText("hello") }
        val b = File(root, "b.txt").apply { writeText("world") }
        val zip = File(root.parentFile, "bk-" + System.nanoTime() + ".zip")
        assertTrue(Automation.backup(listOf(a, b), root, zip))
        a.delete(); b.delete()
        assertEquals(2, Automation.restore(zip, root))
        assertEquals("hello", File(root, "sub/a.txt").readText())
        assertEquals("world", File(root, "b.txt").readText())
        zip.delete()
    }

    @Test
    fun `a zip entry cannot escape the root`() {
        val root = File(System.getProperty("java.io.tmpdir"), "esc-" + System.nanoTime())
        root.mkdirs()
        val evil = File(root.parentFile, "evil-" + System.nanoTime() + ".zip")
        java.util.zip.ZipOutputStream(evil.outputStream()).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("../escaped.txt"))
            z.write("bad".toByteArray())
            z.closeEntry()
        }
        assertEquals(0, Automation.restore(evil, root))
        assertTrue(!File(root.parentFile, "escaped.txt").exists())
        evil.delete()
    }

    @Test
    fun `rules fire only when their conditions hold`() {
        val r1 = Automation.Rule(1, "اشرب مية", afterHour = 22)
        val r2 = Automation.Rule(2, "الشاحن اتوصل", onlyOnCharge = true)
        assertEquals(listOf(r2), Automation.due(listOf(r1, r2), hour = 9, charging = true))
        assertEquals(listOf(r1), Automation.due(listOf(r1, r2), hour = 23, charging = false))
        assertTrue(Automation.due(listOf(r1), hour = 23, charging = false, already = setOf(1)).isEmpty())
    }
}
