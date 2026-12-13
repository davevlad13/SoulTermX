# Swapping in the trained mind, in one pass

The app names its bundled model in exactly one place: `ModelConfigs.BUNDLED` in
`app/src/main/java/com/soultechnologies/soultermx/mind/ModelConfig.kt`. A swap is a single dispatch of
the build workflow that rewrites that one entry, stores the weights where the build fetches them,
commits the pointer, and then builds and publishes under a tag.

## The dispatch

```
gh workflow run build.yml --ref toolsmanifest \
  -f tag=mind2 \
  -f mind_url=<url of the trained GGUF> \
  -f mind_template=chatml -f mind_ctx=4096 -f mind_nothink=true \
  -f mind_display="SoulTerm X mind - trained (Q4_K_M)" \
  -f mind_delivery=bundled
```

`mind_url` may be a private release asset on this repo
(`https://github.com/soul-technologies/SoulTermX/releases/download/<tag>/<asset>`), which the run
downloads with the build token, or any public direct link.

## What the run does, in order

1. **Fetch and check.** Downloads the file, refuses anything whose first four bytes are not `GGUF`,
   and computes the size and sha256 itself. Nothing is taken on trust from the training side.
2. **Rewrite the pointer.** `tools/swap-mind.py` rewrites only the `BUNDLED` entry:
   `bytes`, `sha256`, `templateId`, `ctx`, `noThink`, `displayName`, and for delivery `assetName`
   and `url`. It is idempotent: the same file twice leaves the tree byte-identical, and switching
   delivery back to bundled removes the `url` line rather than leaving an empty field.
3. **Store the weights.** Uploads to the private `mind-weights` release, clobbering
   `mind-Q4_K_M.gguf`, then checks what the release actually serves.
4. **Commit the pointer**, if it changed.
5. **Build.** The prompt tests run first: both shipped prompts are pinned by sha256
   (`7f122fc9...` short, `1507e42f...` full index), so a swap that moved a prompt byte fails the
   build instead of shipping. Then the fetched weights are checked against the hash in
   `ModelConfig`, the model is bundled, the APK is signed and its certificate confirmed.
6. **Publish** under the tag named in the dispatch, and the run fails unless the release serves
   byte-for-byte the APK it built.

## What the training side must supply

1. **The file**: a Q4_K_M GGUF, as a URL. Not a size, not a hash.
2. **The chat template** (`chatml` or `llama3`) and **whether it thinks**. `noThink=true` means the
   base has no think block at all (Qwen2.5): the assistant head is one newline and then the brace.
   `noThink=false` means it does think (Qwen3), and the prompt opens a closed think block so it
   cannot think out loud. Get this backwards and the prefix is not the one the model was scored on.
3. **The context window** to hand llama.cpp (4096 today).
4. **The prompt hash it trained against**: `build/sp_en_full.txt`, 7,823 characters,
   sha256 `1507e42f10b0d46e931393f59140e93e78be6ccc4408497baf12f4f6c73efe21`. If the trainers trained
   on the short index or a different tool catalogue, it is not a swap. The build's prompt test
   catches code drift, not a model trained on something else, so this has to be stated.
5. **Any sampling the training assumed** (temperature, top-p, top-k), if it differs from the app's
   defaults.

## Sampling: the phone must route the way the model was scored

The training side scores every number at **temperature 0**: greedy, top_k 1, repeat_penalty 1.0,
seed irrelevant once greedy, 96 constrained tokens for a routed call and 140 for free-form.

The app already routes that way and this is why: `Mind.runCall` calls the router with temperature
`0.0f`, and `soulmind.cpp` takes `llama_sampler_init_greedy()` whenever `temp <= 0.01`, so top_k and
top_p are never consulted and the chain carries no repeat penalty. The profile's temperature (0.2)
reaches only the talker, which writes prose, never a tool call. The router budget is
`Control.TRAINED_ROUTER_TOKENS = 96`, the value the model was scored at, and a stored profile from an
older build is lifted to it on load.

The free-form budget is `Control.TRAINED_TALKER_TOKENS = 140`, the value the numbers were measured
at. It costs no memory: the talker runs in its own context, `min(ctx, 1024)` tokens, allocated once
at load, so the budget only decides how much of that window an answer may use.

The assistant head is pinned too. `Prompt.assistantPrefix` writes `<|im_start|>assistant\n` for a
no-think base, one newline and then the brace, which is what the training harness writes, and the
closed think block otherwise. `ModelConfigTest` pins both strings and the shipped base's, so a swap
that needs the other one fails the build instead of quietly costing rows.

If any of that changes, the reported accuracy no longer describes the phone.

## Delivery: bundled or download

`mind_delivery=bundled` (the default, and what the app does today) puts the weights inside the APK
and copies them out on first launch: no network, but a big APK and a second copy on the phone.

`mind_delivery=download` sets `assetName = ""` and a `url`, so the app fetches the weights once on
first run and the APK stays small. It needs a URL the phone can reach **without a token**, which for
our own weights would mean hosting them publicly. The project's rule is that nothing is public, so
download mode is only usable if that rule changes. Until then, bundled.

## What is not automated

- Producing and evaluating the model.
- Choosing the tag.
- The on-device check after installing: that the card appears with the real command, and that
  nothing runs until the tap. No unit test can prove that.
