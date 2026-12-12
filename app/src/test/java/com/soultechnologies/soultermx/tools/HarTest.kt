package com.soultechnologies.soultermx.tools

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HarTest {

    @Test
    fun anEntryCarriesItsRequestAndStatus() {
        val hit = ProxyCore.Hit("GET", "example.com", "/a", 200, 120, 15, false)
        val har = JSONObject(Har.build(listOf(hit)))
        val entry = har.getJSONObject("log").getJSONArray("entries").getJSONObject(0)
        assertEquals("GET", entry.getJSONObject("request").getString("method"))
        assertEquals("http://example.com/a", entry.getJSONObject("request").getString("url"))
        assertEquals(200, entry.getJSONObject("response").getInt("status"))
        assertEquals(120, entry.getJSONObject("response").getJSONObject("content").getInt("size"))
    }

    @Test
    fun contentAppearsOnlyWhereItWasDecrypted() {
        val hit = ProxyCore.Hit("GET", "example.com", "/a", 200, 120, 15, false)
        val tunnel = ProxyCore.Hit("CONNECT", "secure.example", "", 0, 500, 30, true)
        val bodies = listOf(Triple("GET example.com/a", "example.com", "the real body"))
        val entries = JSONObject(Har.build(listOf(hit, tunnel), bodies)).getJSONObject("log").getJSONArray("entries")
        assertEquals("the real body", entries.getJSONObject(0).getJSONObject("response").getJSONObject("content").getString("text"))
        assertTrue(!entries.getJSONObject(1).getJSONObject("response").getJSONObject("content").has("text"))
        assertTrue(entries.getJSONObject(1).getString("comment").contains("not decrypted"))
    }
}
