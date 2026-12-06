package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.Arabic
import com.soultechnologies.soultermx.mind.Prompt
import com.soultechnologies.soultermx.mind.Router
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The parts of the mind that must not depend on a model being loaded:
 * the Arabic matcher, the JSON extraction and the normaliser.
 */
class MindTest {

    @Test
    fun `normalises hamza and ta marbuta`() {
        assertEquals("امسح الشبكات", Arabic.normalize("إمسح الشبكات"))
        assertEquals("شبكه", Arabic.normalize("شبكة"))
        assertEquals("مصطفي", Arabic.normalize("مصطفى"))
    }

    @Test
    fun `everyday commands route without a model`() {
        assertEquals("radio_scan", Router.fast("امسح الواي فاي حواليا")?.tool)
        assertEquals("radio_scan", Router.fast("سكان")?.tool)
        assertEquals("radio_now", Router.fast("اللي شايفه دلوقتي")?.tool)
        assertEquals("radio_devices", Router.fast("الأجهزة اللي حواليا")?.tool)
        assertEquals("radio_network_history", Router.fast("تاريخ الشبكات")?.tool)
        assertEquals("radio_diff", Router.fast("ايه الجديد؟")?.tool)
        assertEquals("device_info", Router.fast("البطارية كام؟")?.tool)
        assertEquals("skills_list", Router.fast("المهارات")?.tool)
        assertEquals("log_recent", Router.fast("السجل")?.tool)
    }

    @Test
    fun `shell lines keep their command`() {
        val call = Router.fast("نفذ ls -la /sdcard")
        assertNotNull(call)
        assertEquals("shell_run", call!!.tool)
        assertEquals("ls -la /sdcard", call.args.getString("command"))

        val dollar = Router.fast("\$ id")
        assertEquals("shell_run", dollar?.tool)
        assertEquals("id", dollar?.args?.getString("command"))
    }

    @Test
    fun `debian commands go to the debian shell`() {
        val call = Router.fast("ديبيان apt update")
        assertEquals("debian_run", call?.tool)
        assertEquals("apt update", call?.args?.getString("command"))
    }

    @Test
    fun `watch and explain carry their target`() {
        val w = Router.fast("راقب شبكة Vodafone")
        assertEquals("radio_watch", w?.tool)
        assertEquals("شبكة Vodafone", w?.args?.getString("ssid"))

        val e = Router.fast("اشرح WE_Home")
        assertEquals("radio_explain", e?.tool)
        assertEquals("WE_Home", e?.args?.getString("target"))
    }

    @Test
    fun `open questions are left for the model`() {
        assertNull(Router.fast("ايه رأيك في الشبكات اللي حواليا"))
        assertNull(Router.fast("ازاي أحسن إشارة الواي فاي"))
    }

    @Test
    fun `extracts a tool call from chatty model output`() {
        val raw = "أكيد!\n{\"tool\":\"radio_scan\",\"args\":{\"seconds\":\"20\"}}\nشكرا"
        val json = Prompt.extractJson(raw)
        assertNotNull(json)
        val call = Router.fromModel(raw)
        assertEquals("radio_scan", call?.tool)
        assertEquals("20", call?.args?.getString("seconds"))
    }

    @Test
    fun `extraction survives braces inside strings`() {
        val raw = "{\"tool\":\"shell_run\",\"args\":{\"command\":\"echo {a} {b}\"}}"
        val call = Router.fromModel(raw)
        assertEquals("shell_run", call?.tool)
        assertEquals("echo {a} {b}", call?.args?.getString("command"))
    }

    @Test
    fun `a none answer means talk instead of act`() {
        assertNull(Router.fromModel("{\"tool\":\"none\",\"args\":{}}"))
        assertNull(Router.fromModel("مفيش أداة"))
    }
}
