package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.Arabic
import com.soultechnologies.soultermx.mind.Prompt
import com.soultechnologies.soultermx.mind.Router
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        assertEquals("Vodafone", w?.args?.getString("ssid"))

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
    fun `questions and complaints about the radio never fire a tool`() {
        assertTrue(Router.noTool("الواي فاي بيقطع عندي ليه؟"))
        assertTrue(Router.noTool("عايز نصيحة تحسن التغطية"))
        assertTrue(Router.noTool("ازاي أستخدم التطبيق؟"))
        assertTrue(Router.noTool("هو ده آمن؟"))
        assertTrue(Router.noTool("ايه رأيك في الشبكات دي؟"))
        // a real command still goes through
        assertFalse(Router.noTool("امسح الواي فاي حواليا"))
        assertFalse(Router.noTool("قولي معلومات الجهاز"))
    }

    @Test
    fun `saving a skill saves it instead of running the inner call`() {
        val quoted = Router.fast("احفظ مهارة اسمها «مسح سريع» تنفذ radio_scan")
        assertEquals("skill_save", quoted?.tool)
        assertEquals("مسح سريع", quoted?.args?.getString("name"))
        assertEquals("radio_scan", quoted?.args?.getString("tool"))

        val plain = Router.fast("احفظ مهارة اسمها مسح سريع تنفذ radio_scan")
        assertEquals("skill_save", plain?.tool)
        assertEquals("مسح سريع", plain?.args?.getString("name"))
    }

    @Test
    fun `numbers and names come out of the sentence`() {
        assertEquals(30, Router.fast("اعمل مسح للشبكات لمدة 30 ثانية")?.args?.getInt("seconds"))
        assertEquals(60, Router.fast("امسح لمدة دقيقة")?.args?.getInt("seconds"))
        assertEquals(30, Router.fast("إيه الجديد في آخر نص ساعة")?.args?.getInt("minutes"))
        assertEquals(150, Router.fast("قارن آخر ساعتين ونص")?.args?.getInt("minutes"))
        assertEquals(15, Router.fast("هات تاريخ 15 جهاز")?.args?.getInt("limit"))
        assertEquals("radio_device_history", Router.fast("تاريخ الأجهزة")?.tool)
        assertEquals("/sdcard/ملفات/تقرير.txt", Router.fast("اقرأ /sdcard/ملفات/تقرير.txt")?.args?.getString("path"))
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

    @Test
    fun `a repo link is an onboarding request, and it stays out of the model's reach`() {
        val call = Router.fast("يا سولترم افتح الريبو ده https://github.com/soul-technologies/SoulTermX وقولي إيه اللي محتاجه")
        assertEquals("repo_onboard", call?.tool)
        assertEquals("https://github.com/soul-technologies/SoulTermX", call?.args?.getString("url"))

        // The measured grammar and prompt must not grow just because the matcher learned a new
        // trick: repo_onboard is matcher-only, so the model never sees it. Checked against the
        // pure list the prompt is built from, because the profile behind it needs a phone.
        assertTrue(com.soultechnologies.soultermx.tools.Tools.spec("repo_onboard")?.matcherOnly == true)
        val modelNames = com.soultechnologies.soultermx.tools.Tools.modelNames { true }
        assertFalse(modelNames.contains("repo_onboard"))
        assertFalse(Prompt.grammar(modelNames).contains("repo_onboard"))
    }

    @Test
    fun `an apk is an install on the phone, never a debian run`() {
        val line = com.soultechnologies.soultermx.tools.RepoTools.apkLine
        assertTrue(line.contains("ديبيان"))
        assertTrue(com.soultechnologies.soultermx.tools.RepoTools.isApkLink("نزل الـAPK ده"))
        assertTrue(com.soultechnologies.soultermx.tools.RepoTools.isApkLink("https://example.com/app.apk"))
        assertFalse(com.soultechnologies.soultermx.tools.RepoTools.isApkLink("امسح الشبكات"))
        // No tool may be chosen for it: it is words, not an action.
        assertNull(Router.fast("نزل الـAPK ده"))
    }
}
