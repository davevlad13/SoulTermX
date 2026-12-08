package com.soultechnologies.soultermx.mind

/**
 * The one place a base model is described.
 *
 * Nothing else in the app names a download URL, a file name, a byte size, a hash, an asset or a
 * chat template. Swapping the base is editing one entry here: the settings screen, the
 * downloader, the hash check, the asset copy and the prompt all read their values from it.
 */
data class ModelConfig(
    /** Stable id kept in preferences. Changing it only resets the selected-model choice. */
    val id: String,
    /** What the settings screen shows. */
    val displayName: String,
    /** File name under filesDir/models. Must keep the .gguf extension. */
    val fileName: String,
    /**
     * When non-empty the model ships inside the APK at this assets path and is copied out to
     * filesDir once on first run. A bundled entry needs no URL and never touches the network.
     */
    val assetName: String = "",
    /** Direct download URL that returns the GGUF bytes (redirects are followed). Empty = bundled. */
    val url: String = "",
    /** Exact size of the file in bytes. The copy and the downloader both refuse anything else. */
    val bytes: Long,
    /** sha256 of the file. Empty disables the check; anything else is enforced. */
    val sha256: String,
    /** Which chat template the base was trained on. See [Templates]. */
    val templateId: String,
    /** Context window handed to llama.cpp. */
    val ctx: Int,
    /** One line of Arabic-facing detail under the name on the settings screen. */
    val note: String,
    /**
     * True when the base has no think block at all, so the assistant head is a single newline and
     * then the brace. False when it does think (Qwen3) and the prompt has to open a closed think
     * block to keep it quiet. See [Prompt.assistantPrefix]: the exact bytes are pinned by a test.
     */
    val noThink: Boolean = false,
)

/**
 * How a base wants its turns wrapped. A template is a marker set, not a code path: the prompt
 * builder writes every turn through whichever one the config names.
 */
data class ChatTemplate(
    val id: String,
    /** Written before the role word, e.g. "<|im_start|>". */
    val roleOpen: String,
    /** Written after the role word and before the body. */
    val roleClose: String,
    /** Written at the end of every turn. */
    val turnEnd: String,
) {
    /** A whole turn: markers, body, end marker, then the newline the next turn starts after. */
    fun turn(role: String, body: String): String =
        roleOpen + role + roleClose + body + turnEnd + "\n"

    /** The start of a turn whose body the model is about to write. */
    fun open(role: String, head: String = ""): String =
        roleOpen + role + roleClose + head
}

object Templates {

    /** Qwen2.5 and Qwen3: "<|im_start|>role\n body <|im_end|>". */
    val CHATML = ChatTemplate(
        id = "chatml",
        roleOpen = "<|im_start|>",
        roleClose = "\n",
        turnEnd = "<|im_end|>",
    )

    /**
     * Llama 3.x instruct: header ids, body after a blank line, turns end with <|eot_id|>.
     * Registered so a Llama base is a config change too. Untested against a real Llama base:
     * if one is ever shipped, its first run has to be checked on the phone.
     */
    val LLAMA3 = ChatTemplate(
        id = "llama3",
        roleOpen = "<|start_header_id|>",
        roleClose = "<|end_header_id|>\n\n",
        turnEnd = "<|eot_id|>",
    )

    val all = listOf(CHATML, LLAMA3)

    fun of(id: String): ChatTemplate = all.firstOrNull { it.id == id } ?: CHATML
}

object ModelConfigs {

    /**
     * THE MIND THAT SHIPS INSIDE THE APK.
     *
     * The trained one: Qwen3 0.6B merged with our own LoRA, quantised Q4_K_M. The file lives at
     * app/src/main/assets/mind-Q4_K_M.gguf and the build refuses to produce an APK without it,
     * so nothing downloads on first run. First launch copies it out of the APK once.
     */
    val BUNDLED = ModelConfig(
        id = "mind_q4",
        displayName = "SoulTerm X mind - Qwen3 0.6B + LoRA (Q4_K_M)",
        fileName = "mind-Q4_K_M.gguf",
        assetName = "mind-Q4_K_M.gguf",
        bytes = 396_704_608L,
        sha256 = "c25715e2551e37c3b2283cefc9d5f1c5c292f3672228a1b00cc2d16dcc946df1",
        templateId = "chatml",
        // The router window: the full command index plus his sentence. The answer context is
        // derived in C++ as min(ctx, 1024), so this number does not double the cache.
        ctx = 4096,
        note = "الموديل المتدرب بتاعنا، جوّه التطبيق. مفيش تنزيل ومش محتاج نت خالص.",
        // Qwen2.5: no think block anywhere, so the head is one newline and then the call.
        noThink = true,
    )

    /** The base the app uses out of the box: the bundled mind, so nothing downloads. */
    val DEFAULT: ModelConfig = BUNDLED

    /**
     * Everything else the settings screen offers, for swapping later. Sizes and hashes are the
     * real ones from the publisher's LFS metadata, and the downloader enforces both.
     */
    val alternatives = listOf(
        ModelConfig(
            id = "qwen3_06b_abl",
            displayName = "Qwen3 0.6B Q4 - uncensored (abliterated)",
            fileName = "qwen3-0.6b-abliterated.Q4_K_M.gguf",
            url = "https://huggingface.co/mradermacher/Qwen3-0.6B-abliterated-GGUF/resolve/main/Qwen3-0.6B-abliterated.Q4_K_M.gguf",
            bytes = 396_704_896L,
            sha256 = "405ecd904c83015cabaf2f30a8ecb52b5d71711752a78a363f7abad5fa1b5c97",
            templateId = "chatml",
            ctx = 4096,
            note = "397 ميجا على القرص، حوالي 0.45 جيجا رام وهو محمّل. موديل واحد للاختيار والكلام، والتفكير مقفول.",
            // Abliterated Qwen3 still thinks, so the prompt opens a closed block for it.
            noThink = false,
        ),
        ModelConfig(
            id = "qwen05_abl",
            displayName = "Qwen2.5 0.5B Q4 - uncensored (abliterated)",
            fileName = "qwen2.5-0.5b-instruct-abliterated.Q4_K_M.gguf",
            url = "https://huggingface.co/mradermacher/Qwen2.5-0.5B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-abliterated.Q4_K_M.gguf",
            bytes = 397_808_512L,
            sha256 = "eddb18fbeee320a9eca35cefc88efdb938d9ebe106922f3d91e261f3cbc1c9f6",
            templateId = "chatml",
            ctx = 4096,
            note = "البوق السريع. صغير أوي إنه يختار الأداة لوحده: سيبه موديل تاني لو عايز الكلام أرخص.",
        ),
        ModelConfig(
            id = "qwen15_abl",
            displayName = "Qwen2.5 1.5B Q4 - uncensored (abliterated)",
            fileName = "qwen2.5-1.5b-instruct-abliterated.Q4_K_M.gguf",
            url = "https://huggingface.co/mradermacher/Qwen2.5-1.5B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-abliterated.Q4_K_M.gguf",
            bytes = 986_049_088L,
            sha256 = "59aa9f44bde5349dbe292d7024d197db605f422b8baf65f3246a59abbde4e8e9",
            templateId = "chatml",
            ctx = 4096,
            note = "986 ميجا على القرص، حوالي 1.1 جيجا رام. عربي أحسن، أبطأ، وتقيل على موبايل 4 جيجا.",
        ),
    )

    val catalog: List<ModelConfig> = listOf(BUNDLED) + alternatives

    fun byId(id: String): ModelConfig? = catalog.firstOrNull { it.id == id }
}
