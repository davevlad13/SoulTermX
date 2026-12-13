package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.tools.ToolCache
import com.soultechnologies.soultermx.tools.ToolResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Item 11: the short-lived cache behind the cheap repeated reads.
 *
 * What matters here is that it never answers a question it was not asked (a different argument set
 * is a different call) and that it never hands back an answer older than the window it declares.
 */
class ToolCacheTest {

    private fun r(text: String) = ToolResult(true, text, summary = text)

    @Test
    fun `a fresh answer comes back and an old one does not`() {
        ToolCache.clear()
        val key = ToolCache.key("device_info", JSONObject())
        ToolCache.put("device_info", key, r("battery 80"), now = 1_000)
        assertEquals("battery 80", ToolCache.get("device_info", key, now = 1_100)?.ar)
        assertNull("past its window", ToolCache.get("device_info", key, now = 1_000 + 16_000))
    }

    @Test
    fun `arguments are part of the key`() {
        ToolCache.clear()
        val a = ToolCache.key("apps_list", JSONObject().put("query", "term"))
        val b = ToolCache.key("apps_list", JSONObject().put("query", "wifi"))
        ToolCache.put("apps_list", a, r("terminal"), now = 1_000)
        assertNotNull(ToolCache.get("apps_list", a, now = 1_000))
        assertNull("another query is another call", ToolCache.get("apps_list", b, now = 1_000))
    }

    @Test
    fun `tools with no window are never cached`() {
        ToolCache.clear()
        val key = ToolCache.key("shell_run", JSONObject().put("command", "id"))
        ToolCache.put("shell_run", key, r("uid=0"), now = 1_000)
        assertNull(ToolCache.get("shell_run", key, now = 1_000))
        assertEquals(0L, ToolCache.ttlMs("shell_run"))
    }

    @Test
    fun `only the three cheap reads have a window`() {
        val withWindow = listOf("device_info", "apps_list", "radio_now").filter { ToolCache.ttlMs(it) > 0 }
        assertEquals(3, withWindow.size)
        assertEquals(0L, ToolCache.ttlMs("radio_scan"))
        assertEquals(0L, ToolCache.ttlMs("files_list"))
        assertEquals(0L, ToolCache.ttlMs("log_recent"))
    }
}
