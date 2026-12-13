package com.soultechnologies.soultermx.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkInspectTest {

    private fun summary(
        perms: List<String> = emptyList(),
        exported: List<String> = emptyList(),
        target: Int = 29,
    ) = ApkInspect.Summary("com.x", "1.0", target, perms, exported, "aa:bb")

    @Test
    fun dangerousPermissionsComeFirst() {
        val h = ApkInspect.highlights(summary(perms = listOf("android.permission.SEND_SMS", "android.permission.INTERNET")))
        assertTrue(h.any { it.contains("SEND_SMS") })
        assertTrue(h.none { it.contains("INTERNET") })
    }

    @Test
    fun anExportedComponentIsNamed() {
        val h = ApkInspect.highlights(summary(exported = listOf("receiver .Boot")))
        assertTrue(h.any { it.contains(".Boot") })
    }

    @Test
    fun anOldTargetSdkIsCalledOut() {
        val h = ApkInspect.highlights(summary(target = 26))
        assertTrue(h.any { it.contains("targetSdk 26") })
    }

    @Test
    fun aCleanApkSaysSo() {
        val h = ApkInspect.highlights(summary(perms = listOf("android.permission.INTERNET")))
        assertEquals(listOf("مفيش حاجة لافتة في البيان"), h)
    }

    @Test
    fun theCountLineReadsLikeASentence() {
        val line = ApkInspect.count(summary(perms = listOf("a", "b"), exported = listOf("x")))
        assertTrue(line.contains("2 صلاحية"))
        assertTrue(line.contains("1 مكوّن"))
    }
}
