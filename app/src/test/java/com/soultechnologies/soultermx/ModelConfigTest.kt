package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.ModelConfigs
import com.soultechnologies.soultermx.mind.Templates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The model wiring is configuration, so the configuration is what gets checked: the prompt the
 * Qwen bases see must stay byte for byte what it was before the wiring was pulled into one
 * place, and every entry in the catalog has to be complete enough to download and run.
 */
class ModelConfigTest {

    @Test
    fun `chatml turns are exactly the qwen prompt`() {
        val t = Templates.CHATML
        assertEquals("<|im_start|>system\nS<|im_end|>\n", t.turn("system", "S"))
        assertEquals("<|im_start|>user\nU<|im_end|>\n", t.turn("user", "U"))
        assertEquals("<|im_start|>assistant\n", t.open("assistant"))
        assertEquals("<|im_start|>assistant\n\n\n\n\n", t.open("assistant", "\n\n\n\n"))
        // The router prefix is the system turn followed by an open user turn, nothing else.
        assertEquals(
            t.turn("system", "S") + "<|im_start|>user\n",
            t.turn("system", "S") + t.open("user"),
        )
    }

    @Test
    fun `llama3 turns carry header ids and eot`() {
        val t = Templates.LLAMA3
        assertEquals(
            "<|start_header_id|>user<|end_header_id|>\n\nU<|eot_id|>\n",
            t.turn("user", "U"),
        )
        assertEquals("<|start_header_id|>assistant<|end_header_id|>\n\n", t.open("assistant"))
    }

    @Test
    fun `an unknown template id falls back to chatml`() {
        assertEquals("chatml", Templates.of("nonsense").id)
        assertEquals("chatml", Templates.of("").id)
    }

    @Test
    fun `every configured base is complete`() {
        assertTrue(ModelConfigs.catalog.isNotEmpty())
        assertEquals(ModelConfigs.DEFAULT, ModelConfigs.catalog.first())
        assertEquals(ModelConfigs.DEFAULT, ModelConfigs.byId(ModelConfigs.DEFAULT.id))
        assertEquals(ModelConfigs.catalog.size, ModelConfigs.catalog.map { it.id }.toSet().size)
        for (c in ModelConfigs.catalog) {
            assertTrue("${c.id}: file name", c.fileName.endsWith(".gguf"))
            assertTrue("${c.id}: https url", c.url.startsWith("https://"))
            assertTrue("${c.id}: exact size", c.bytes > 0)
            assertTrue("${c.id}: hash is 64 hex chars", Regex("^[0-9a-f]{64}$").matches(c.sha256))
            assertTrue("${c.id}: ctx", c.ctx >= 512)
            assertTrue("${c.id}: display name", c.displayName.isNotBlank())
            assertNotNull("${c.id}: template", Templates.all.firstOrNull { it.id == c.templateId })
        }
    }
}
