# Where this work stopped

Last updated: 2026-12-08, 1:40pm (Africa/Cairo), by the build agent.

## Shipped and installable now

- Release `gate-test-ar-ui` (prerelease, private): `SoulTermX-1.0.0.apk`, 451,902,170 bytes,
  sha256 `cfc9f5025f26c27d5b2b470a063e49590808ea1b115c2be3cc9b55704fe66692`, built from `88d2d2a`.
  Arabic interface, every command asks for a tap, English mind with the frozen prompt.
- Earlier: `gate-test-3a22057` (the pre-Arabic-interface build), `mind1` (pre-gate), `latest` (no mind
  inside), `mind-weights` (the GGUF), `diag` (old test APKs). Do not move or delete any of them.

## Waiting on

**The trained English model.** The moment it exists, one dispatch turns it into the installable APK:
see `docs/swap-mind.md`. Nothing else about the app needs to change for it.

Still unproven: the tap on his phone. He will install once, when the final model is in, and that
install is what proves the card appears and that nothing runs without it.

Deferred by him, do not ask: bundle the weights in the APK or ship them as a first-run download.
Both are one input (`mind_delivery`), default is bundled. Put the real numbers to him when the file
size is known.

## The hand-off from the training side (recorded 1:41pm)

ChatML written into the GGUF by convert_hf_to_gguf.py; no think block (closed, harmless); context
4096; trained on the full shipping prompt, 7,072 characters, sha256 `7830a21e...`, not the short
index; scored at temperature 0, greedy, top_k 1, repeat_penalty 1.0, 96 constrained / 140 free-form
tokens. The weights will arrive as a private release asset under a new tag `mind-v2-weights`, which
is additive; `latest`, `mind1`, `mind-weights`, `diag` and the gate-test tags stay untouched.

The swap clobbers the `mind-Q4_K_M.gguf` asset in `mind-weights`, because that is where the build
fetches from. The 0.6B weights currently there stay recoverable from the APK inside the
`gate-test-3a22057` and `gate-test-ar-ui` releases if they are ever needed again.

## Invariants, do not break

- The prompt bytes are frozen: two fine-tunes train on `build/sp_en_full.txt` (7,072 chars,
  sha256 `7830a21e...`). `SystemPromptExportTest` pins both shipped prompts by hash.
- The interface is Arabic, the mind is English, and they are separate: `Lang` is the interface
  (Arabic, fixed), `MindLang` is the mind (English, no switch). No prompt-side code reads `Lang`.
- Every command the mind picks shows the card and waits for a tap, reads included. Nothing is
  refused. `CommandSafety.mustAsk` is the single place that decides.
- The repo stays private, nothing is published anywhere public, `main` is not merged to, no tag is
  moved except by a dispatch that names it.
- The APK artifact upload is red on the 500 MB Actions quota by design; the release asset is the
  delivery route.

## How the build runs

`gh workflow run build.yml --ref toolsmanifest -f tag=<tag>` publishes; `-f tag=` empty only builds.
The build fetches the GGUF from the private `mind-weights` release and refuses to build unless its
sha256 matches `ModelConfig.kt`.

## Where this stands (Dec 8, ~3:25pm)

- The trained mind is real and private: tag `mind-v2-weights`, asset `mind-v2-Q4_K_M.gguf`,
  985,700,320 bytes, sha256 `a1992b9babf129713f02b07483a8770cfbbe0035ef96554c1be4bfe8f2fdb25b`
  (qwen2, 1.5B, 28 blocks, 2 KV heads). Scored 96.0% strict exact against 80.0% untuned.
- **The release is on hold by the parent**: Ahmed wants to see what the next training set produces
  before anything is bundled. No tagged build has been dispatched. Tag `mind-v2` is reserved for
  the delivery build and nothing else.
- The dispatch that is ready: `tag=mind-v2`, `mind_url=https://github.com/soul-technologies/SoulTermX/
  releases/download/mind-v2-weights/mind-v2-Q4_K_M.gguf`, `mind_template=chatml`, `mind_ctx=4096`,
  `mind_nothink=true`, `mind_delivery=bundled`. The swap step fetches it with `gh release download`
  under the workflow token, so a private asset works; a bare curl of that URL does not.
- Fixed for the swap to be possible at all: `ModelConfigTest` no longer pins the old bytes and hash
  (a real swap would have failed the unit tests), and the assistant head is one newline then the
  brace (`Prompt.assistantPrefix`, pinned by a test) instead of the four-newline Qwen3 block.
- Shipped defaults: `Control.TRAINED_TALKER_TOKENS = 140` in both profiles and the release profile
  active, for fresh installs. A stored budget is NOT pulled down on an existing install: the app
  saves both profiles at startup, so a stored 220 cannot be told apart from a value he chose, and
  his own setting wins. The slider now records that he chose one (`talker_tokens_chosen`) so a
  later migration can tell the difference.

## The runner tools and the frozen prompt (Dec 8, ~4:15pm)

- Branch `remote-run-prompt` (head 890a3a2) carries the next training prompt: `remote_run` and
  `remote_result` in the manifest, their library entries, their index lines, the honest
  "not available in this build yet" caveats, and the pins moved to the new strings.
  **Full index 7,823 chars, sha256 `1507e42f10b0d46e931393f59140e93e78be6ccc4408497baf12f4f6c73efe21`**
  (short index 7,387, `7f122fc9...`). Exact bytes in `docs/prompt-remote-run.txt` on that branch.
- Main and `toolsmanifest` still pin the OLD prompt on purpose: the branch must not be merged or
  built until a model trained on the new bytes exists, so a mistaken build fails instead of
  shipping a mismatch.
- Neither runner tool has an executor case, so neither can run. The dispatcher (two commits:
  dispatch, then polling and failure paths) is planned but not written; the token is to be baked
  in at build time from a repository secret with a Keystore override on the control screen.
- Baselines: v2 = `mind-v2-Q4_K_M.gguf`, asset 850558924, sha256 `a1992b9b...`, 96.0% strict exact.
  v10 = `mind-v2b-Q4_K_M.gguf`, asset 850748997, sha256
  `a142c8c8cabf8ced4518623f85b5cb703f86e61ea80a0f2c63c215c851861def`, 97.3%, 0/40 false positives,
  the fallback if the final run does not beat it. Both on the private tag `mind-v2-weights`.
- The final model is trained on the 7,823-char prompt; when it lands the swap is one dispatch of
  build.yml with `mind_url` and `tag=mind-v2`, then delivery is Ahmed's call.

## Runner dispatcher: written, never compiled (Dec 8, ~4:18pm)

- Branch `remote-run-prompt` (head `7570e15`) now carries, on top of the prompt commits, the two
  dispatcher commits: token resolution plus dispatch (`runner/RemoteToken.kt`, `runner/RemoteRunner.kt`,
  the two executor cases in `Tools.kt`, `BuildConfig.RUNNER_TOKEN` from the `RUNNER_TOKEN` env var,
  and the workflow passing `secrets.RUNNER_TOKEN`), then the polling with a hard deadline and the
  runs-list check that separates "still running" from "the run died without a result". Sixteen tests
  against a fake transport.
- **Never compiled.** The first compile of this code will be the swap build. If it fails there, it
  is my bug, not the model's.
- **If v10 ships, this branch must not merge, because its pin is the 7,823 prompt and v10 never
  saw it.** v10 was trained on the old 7,072-character prompt without these two tools, so shipping
  v10 means main as it stands plus the ModelConfig swap, and nothing from this branch.
- Base-model licence, so nobody rebuilds a commercial plan on the wrong base: Hammer2.1-1.5b is
  **CC BY-NC 4.0, non-commercial only**. Our training, our data, our prompt and our tools are ours,
  but the base is not, so this build is fine for Ahmed's own use and not for selling. Hammer was
  built from **Qwen2.5-Coder-1.5B-Instruct, Apache 2.0, no commercial restriction**: if he ever
  wants to sell it, the fix is retraining the same data on the Qwen base. That is his decision, not
  ours, and nothing changes until he makes it.

## Which branch a build comes from, and what the delivery message must say

- **Never from `main`.** `main` is at `fcb16ed` and is behind everything from 8 December; a build
  from main would ship yesterday's app.
- **The dispatch ref is the branch whose prompt pin matches the prompt the training run logged.**
  A build cannot know which prompt its GGUF saw: `SystemPromptExportTest` only checks a branch
  against itself, so a wrong pairing compiles green and ships silently wrong. The two pairings:
  - **Final model, trained on the frozen 7,823-character string: `ref: remote-run-prompt`**
    (head `7570e15`). Pins full 7,823 / sha256
    `1507e42f10b0d46e931393f59140e93e78be6ccc4408497baf12f4f6c73efe21`, short 7,387 /
    `7f122fc9713cfb1e6437a2fdf756c4b4d7f40da997ab90089033f3e5d352b8d4`. This is the only tree with
    `remote_run` and `remote_result` in it, so it is also the only tree where the runner exists for
    the model to call. No merge is needed: it is `toolsmanifest` plus five commits, so dispatching
    the branch gives everything and leaves "do not merge" intact.
  - **v10 (`mind-v2b-Q4_K_M.gguf`): `ref: toolsmanifest`** (head `69141ad`). Pins full 7,072 /
    sha256 `7830a21e6ecb0c597d08f59493fc2f35c37f97fc311e10d70ad23cd3ba86fa5a`, short 6,598 /
    `212d38139c97157128395998bdf2d07e8830906b34c82b6996853ed6d7d6d8e2`, exactly what v10 saw. The
    app then has no runner tool at all, and the delivery message must say so.
- **Before dispatching either one**, hash the prompt the training run dumped in its log and compare
  it with the pin above. Match: dispatch that branch. No match: stop and report, do not dispatch.
- The delivery message for the final build must say, in plain words, that this build fixes a string
  that promised something the app could not do: `repo_onboard` used to tell him it would send work to
  the off-phone runner, and nothing in the app could dispatch. It shipped that way in the APK he
  already has. He should not have to discover it himself.
