# Where this work stopped

Last updated: 2026-12-10, 12:51am (Africa/Cairo), by the build agent.

## Shipped and installable now

- `library-1.0.4` (full release, Latest, private): `SoulTermX-1.0.4.apk`, 55,454,264 bytes,
  sha256 `51d7b75c06c5e4c09077bcc06d5d379dba7b671bed9701ae515fe1c7e7bea840`, from `a7505a4` on
  `term-start`, versionCode 5. The terminal starts when the tab opens, the prompt is on screen before
  he types, switching sides starts the new session, and no keystroke or paste is eaten.
- Before it, `library-1.0.3` (55,453,962 bytes, sha256 `d4fe175c...`, versionCode 4) put the real pty
  and the xterm.js widget in. `library-1.0.2`, `library-1.0.1`, `library-1.0.0` and `mind-v3` stay as
  they are. The mind tags (`mind-v3`, `mind-v2`) stay prereleases on purpose.
- Every library build shares one signing certificate, fingerprint
  `3C:95:46:B4:08:00:23:05:31:4D:97:03:DA:E6:CA:58:5D:6B:90:F6:68:D9:65:57:38:D6:C2:21:05:B0:77:5F`,
  so each installs in place over the one before it. The APKs carry no weights; `mind_delivery=download`
  fetches them once on first run.

## Proven on the phone (recorded 12:50am, from his own screenshot)

- **The pty works on the Redmi Note 7 under proot.** 1.0.4 opened the terminal with the chip reading
  `pty`, the prompt `~ #` on screen before he typed, and his typing reaching bash. This is settled:
  nothing may be planned around "the pty might not work", and the piped fallback is a fallback, not
  the expected path.
- The blank screen in 1.0.3 was not the pty. Nothing called `Session.ensure()`, so no session ever
  started, and `onInput` dropped every keystroke at its early return.
- `nano` is not in the rootfs, so it answers `bash: nano: command not found` (exit 127). That is a
  missing package, not a defect: `apt update && apt install -y nano`.

## Queued for the next workflow pass (his call, not tonight)

- Publishing travels through Actions artifacts, which share a 500 MB quota with the Gradle caches, so
  step 15 is red on every run and a release only ships because step 17 publishes from the build job
  where the signed file already sits. Make that the only path and drop the artifact upload.
- Release pages carry the current version only; older versions stay in `CHANGELOG.md` and on their
  own release pages.

## Staged, not built: escalation to a bigger model

Branch `escalation`, versionCode 6 / 1.0.5, changelog written. Nothing is built or published: his
word is the gate. What it does and how each of the four open questions was settled:

- **Stuck** is not guessed. It is the two places this app already answered "مفهمتش الطلب ده": the
  model produced no parseable call and then no words, or the talk branch produced nothing. A model
  that asks for a tool that does not exist still falls through to the same place. A missing model
  (`!Engine.ready`) is *not* escalation: that is a different state and escalating there would make
  the big model the default.
- **The key** is his, typed on the control screen, and kept in `Secret` — AES-256-GCM with a key the
  Android keystore holds, ciphertext in app-private prefs. Never in the repo, never logged, never
  shown back; there is a way in and a way to forget it.
- **The UI**: a card that shows the exact text about to leave, with ابعت / لأ, and the answer comes
  back in the conversation under a small label naming the model. `Mind.PendingSend` is deliberately
  separate from `Mind.Pending`, which is a command: this one is a disclosure.
- **Rate limit and timeout**: connect 15s, read 90s, one retry only for a 429 whose Retry-After is
  15s or less, and a floor of one attempt per 3s and 20 an hour (`Escalate.Floor`, tested). Every
  failure has its own sentence: refused key, retired model id, rate limit, server error, no network.
- Only `text` reaches `Escalate.ask`. The retrieval block, the terminal transcript, the tool results
  and the shipping prompt are not reachable from that call, and `EscalateTest` pins that the request
  body carries one system line and his question and nothing else.

Left before it could ship: his yes. Then the usual dispatch with tag `library-1.0.5`, and the
release page patched to the 1.0.5 notes (build.yml takes them from the top of CHANGELOG.md).

## Known small defects, next pass, not urgent

- The command history pill above the terminal garbles Arabic. `TermScreen.kt` builds one string,
  `"${last.author.ar} · ${last.command.take(18)}"`, and draws it in `FontFamily.Monospace` at 9sp,
  so the Arabic label has no glyphs in that family (it shows as boxes) and the mixed run is bidi
  ordered with the Latin command wrapped around it. Seen on his phone as roughly `0ls▯▯▯▯ls`. The fix
  is to draw the label and the command as two Texts, the label in the default family and the command
  in monospace, or to isolate each part with U+2068/U+2069 and set the direction explicitly.

## Waiting on

**The corpus pass**, still blocked on his runner token: `<tool> --help` capture on the device, because
Debian man pages are stubs for many of the tools. Nothing else is blocking.

The tap rule is unchanged and is the shipped behaviour: every command the mind picks asks first, reads
included; his own typing in the terminal does not. 1.0.4 changed none of that.

## The hand-off from the training side (recorded 1:41pm)

ChatML written into the GGUF by convert_hf_to_gguf.py; no think block (closed, harmless); context
4096; trained on the full shipping prompt, 7,823 characters, sha256 `1507e42f...`, not the short
index; scored at temperature 0, greedy, top_k 1, repeat_penalty 1.0, 96 constrained / 140 free-form
tokens. The weights will arrive as a private release asset under a new tag `mind-v2-weights`, which
is additive; `latest`, `mind1`, `mind-weights`, `diag` and the gate-test tags stay untouched.

The swap clobbers the `mind-Q4_K_M.gguf` asset in `mind-weights`, because that is where the build
fetches from. The 0.6B weights currently there stay recoverable from the APK inside the
`gate-test-3a22057` and `gate-test-ar-ui` releases if they are ever needed again.

## Invariants, do not break

- The prompt bytes are frozen: two fine-tunes train on `build/sp_en_full.txt` (7,072 chars,
  sha256 `1507e42f...`). `SystemPromptExportTest` pins both shipped prompts by hash.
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

## Where this stands (Dec 10, ~12:20pm): branch `escalation`, unbuilt

- `library-1.0.4` (versionCode 5) is what he runs; the pty is proven on his phone (chip `pty`,
  prompt before typing, nano saves). `library-1.0.5` is staged on `escalation` at versionCode 6 and
  has NOT been built: the bigger-model escalation, the hardware-layer doc, the `scanWifi` fix, and
  the terminal state fix below.
- **The terminal lost his work when he left the tab.** Cause: `MainActivity` renders the tab with
  `when (tab) { ... 5 -> TermScreen() }`, so switching tabs disposed the whole composition;
  `TermScreen` had built the WebView inside `AndroidView.factory` and set `Session.sink = null` in
  `onDispose`, so xterm.js (which keeps scrollback in the page) died with the view and output
  produced while he was away went nowhere. The session itself survived: `Session.close()` has no
  callers.
- Fix: `term/TermSurface.kt` owns one WebView for the process, its own pump thread and pending
  buffer, and repaints from `Session.scrollback()` (or `term/scrollback.txt` under `Env.files`
  after a process death). `TermScreen` only attaches it. `SoulApp` installs the sink at startup, so
  output is captured before the tab is ever opened. `Session.mode`/`notice`/`history` are Compose
  state, so the strip is right on re-entry.
- Not proven: this is uncompiled. No build has been dispatched since 1.0.4, and none may be until
  he says so.

## Build plan for the devices work (designed Dec 10, nothing built)

`docs/devices-drilldown.md` is the design Ahmed asked for at 12:18pm: tap a device, tap a network,
act inside it. It goes into the build as five steps, each shippable alone, none of which needs
transmit, root, a new permission or a new dependency:

1. `Target` (the one pin: device, optionally a network) + three levels + per-device lists, so the
   phone's radio and the card stop writing into one list. `radio/Target.kt`, `ui/DevicesScreen.kt`,
   `ui/DeviceScreen.kt`, `ui/NetScreen.kt` are new; `Radio.kt` keeps results per device;
   `RadioScreen.kt` becomes the device list.
2. Network detail from `RadioMemory` (BSSID, channel, RSSI history, clients, first/last seen).
3. Scoped actions: the pin as `ST_DEVICE`/`ST_IFACE`/`ST_BSSID`/`ST_CH`/`ST_SSID` in
   `Session.envFor()`, a pin line in the terminal strip, a run box, a copy block.
4. Channel lock and scoped listen on the card (`UsbBeast.setLock`), scoped export.
5. Mind scoping: the pin injected into the user turn, an optional target on `radio_scan`/`radio_now`.

`Target` is an object, not screen state, for the same reason `TermSurface` is: the tab is thrown
away on every switch, so anything that must survive a switch cannot live in the composition.

Two of the three open questions are settled by him (12:22pm): the cellular radio is a fourth device,
and the internal radio gets full control (connect, disconnect, forget, Wi-Fi on/off) rather than a
read-only view - which the app can do because it pins `targetSdk = 28`, keeping the legacy
`WifiManager` connect API available on Android 10, to be proven on his phone. Still open: whether
"watch this network" is the reappearance alert, a scoped capture that runs until he stops it, or
both. Nothing is built, and step 1 does not start until he has gone through the design.

## Staged for 1.0.6 (Dec 10, ~12:27pm), unbuilt

Branch `escalation`, versionCode 7 / 1.0.6. It carries everything 1.0.5 was holding plus the devices
work: `radio/Target.kt` (the pin: device, optionally a network, as an object so it survives a tab
switch), `Radio.scanDevice` per device, `ui/RadioScreen.kt` rewritten as three levels (devices, one
device's list, one network with scoped actions), the pin in `Session.envFor`, the pin line in the
terminal strip, the pin in the mind's user turn, and `radio_scan`/`radio_now` honoring the pin.
Internal radio gets connect/disconnect/forget and a Wi-Fi switch through the legacy `WifiManager`
path that `targetSdk = 28` keeps available on Android 10.

Compile status: not compiled here (no Android SDK on the agent side). The first compile is the CI
build, and the first proof is his install. Nothing dispatched.

## The card, as it actually reports itself (from his own bring-up log)

His "RT5370" enumerates as pid 5370 but reports chip id **0x5390** in MAC_CSR0 (rev 0x0502), so the
monitor takes the RT5390 route (`rt2800_init_rfcsr_5390` + `init_bbp_53xx`). The device exposes one
bulk-IN endpoint (0x81) and **six bulk-OUT endpoints (0x01-0x06, 512 B)**, one per AC queue, which
is what rt2x00usb expects; so transmit is not blocked by a missing pipe. `USB_DMA_CFG` already has
`tx_bulk=1 rx_bulk=1` and `MAC_SYS_CTRL` is 0x0c (ENABLE_TX | ENABLE_RX). What is missing for TX is
the TXINFO/TXWI frame path, TX power (the EEPROM did not read back cleanly: NIC_CONF/LNA/RSSI words
are 0xffff), and TX_STA_FIFO polling. 1.0.6 carries one button for exactly that test.
