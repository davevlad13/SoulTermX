package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.ModelConfigs
import com.soultechnologies.soultermx.mind.Prompt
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
            if (c.assetName.isBlank()) {
                // Nothing travels inside the APK, so it has to be fetchable: either a public url or
                // our own private release, named field by field. Never both.
                val private = c.ghOwner.isNotBlank() && c.ghRepo.isNotBlank() &&
                    c.ghTag.isNotBlank() && c.ghAsset.endsWith(".gguf")
                val public = c.url.startsWith("https://")
                assertTrue("${c.id}: a url or a private release", private || public)
                assertTrue("${c.id}: one source, not two", private != public)
            } else {
                assertEquals("${c.id}: asset name is the file name", c.fileName, c.assetName)
                assertTrue("${c.id}: a bundled base downloads nothing", c.url.isEmpty())
            }
            assertTrue("${c.id}: exact size", c.bytes > 0)
            assertTrue("${c.id}: hash is 64 hex chars", Regex("^[0-9a-f]{64}$").matches(c.sha256))
            assertTrue("${c.id}: ctx", c.ctx >= 512)
            assertTrue("${c.id}: display name", c.displayName.isNotBlank())
            assertNotNull("${c.id}: template", Templates.all.firstOrNull { it.id == c.templateId })
        }
    }

    @Test
    fun `the shipped default is the trained mind, fetched once`() {
        val d = ModelConfigs.DEFAULT
        assertEquals("mind_q4", d.id)
        assertEquals("mind-Q4_K_M.gguf", d.fileName)
        // Nothing travels inside the APK any more: the package has to stay small enough to install
        // on his phone, so the weights come from our own private release on the first run.
        assertEquals("", d.assetName)
        assertEquals("soul-technologies", d.ghOwner)
        assertEquals("SoulTermX", d.ghRepo)
        assertEquals("mind-v2-final-Q4_K_M.gguf", d.ghAsset)
        assertTrue("the release the weights live on", d.ghTag.isNotBlank())
        // The size and the hash are the trained mind's, and the trained mind is swapped by CI: a
        // build with mind_url rewrites this entry before the tests run. Pinning the numbers here
        // would fail every swap instead of checking it, so the shape is what is checked. The real
        // check on the bytes is the downloader, which refuses anything but exactly these two.
        assertTrue("the trained mind is a real quantised file", d.bytes > 100_000_000L)
        assertTrue("the trained mind carries a hash", Regex("^[0-9a-f]{64}$").matches(d.sha256))
        assertEquals("chatml", d.templateId)
        assertTrue("the trained mind has no think block, so the head is a single newline", d.noThink)
        // Never a public url: the weights are ours and they stay on the private release.
        assertTrue(d.url.isEmpty())
    }

    @Test
    fun `the assistant head is one newline and then the brace`() {
        // What the training harness wrote, byte for byte: `<|im_start|>assistant\n{`.
        // Four newlines here instead of one is a different prefix from the one the model was
        // trained and scored on, which costs rows quietly, so the bytes are pinned.
        assertEquals(
            "<|im_start|>assistant\n",
            Prompt.assistantPrefix(templateId = "chatml", noThink = true),
        )
        // A base that does think gets a closed think block prefilled instead.
        assertEquals(
            "<|im_start|>assistant\n\n\n\n\n",
            Prompt.assistantPrefix(templateId = "chatml", noThink = false),
        )
        // And the shipped base is the first of those two.
        assertEquals(
            "<|im_start|>assistant\n",
            Prompt.assistantPrefix(
                templateId = ModelConfigs.DEFAULT.templateId,
                noThink = ModelConfigs.DEFAULT.noThink,
            ),
        )
    }
}
