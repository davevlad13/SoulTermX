# SoulTerm X

The mind is the app. An on-device agent for Android that runs entirely on the phone:
no server, no API key, no subscription, no computer.

He talks (or types) in Egyptian Arabic. The mind picks a tool, the tool runs on the
phone, the result comes back, and the answer is Arabic.

## What is in it

- **The loop.** A small model (Qwen2.5 0.5B Q4 by default, llama.cpp on the CPU, 4
  threads) reads the sentence and emits a tool call under a grammar, so the output is
  always well formed JSON. A deterministic Arabic matcher handles the everyday commands
  with no model at all, so the app answers before a model has even finished loading.
- **Two eyes on the radio.** With a supported USB adapter plugged in, the userspace
  RT5370/MT7612U/RTL8812AU/RTL8814AU/AR9271 drivers from SoulTerm hear raw frames:
  probe requests, hidden networks, clients that never join. Without one, the phone's own
  radio still gives visible access points, their names and signal, plus Bluetooth
  neighbours. The mind always says which eye it is using.
- **It remembers.** Every access point and device is stored with first seen, last seen,
  signal history and how often it was seen. `radio_diff` narrates what appeared and what
  vanished. Client device addresses are stored as a salted hash, on the phone only.
- **It sleeps.** A nightly pass (JobScheduler, charging required) replays the day, turns
  repeated successful calls into small skills, drops duplicates, and leaves one Arabic
  morning card saying what it learned.
- **It executes.** Android shell, a full Debian shell (proot, bundled rootfs), device
  facts, installed apps, files, and the radio catalogue.
- **He owns it.** The control screen edits the system prompt, the refusal rules, the
  enabled tools, the limits and the model, in two editable profiles (test = fully open,
  release = what he would ship). Everything saves into one JSON he can export and paste
  back. Nothing about the mind's behaviour is hidden in the code.
- **It logs itself.** Every tool call, its arguments, its result and the time land in the
  action log tab.

## Build

GitHub Actions builds and publishes the APK: push to `main`, or run the `build` workflow.
The workflow clones llama.cpp at a pinned commit into `app/src/main/cpp/llama.cpp`, then
runs Gradle with the Android NDK. Locally:

```
git clone https://github.com/ggml-org/llama.cpp.git app/src/main/cpp/llama.cpp
cd app/src/main/cpp/llama.cpp && git checkout 8b8662c3707ca0b23bfb8ff69096d34e089e8b3d && cd -
gradle assembleRelease
```

## Notes

- targetSdk 28 on purpose: Android 10 blocks `exec()` of files in app storage above that,
  and the shell tools need it. Sideload only.
- The APK is signed with the keystore in `app/` so updates install over the previous one.
- Hardware truth: the RT5370 path in this app is receive-only. Nothing here depends on
  transmitting.

## Licences

- The app: Soul Technologies.
- `radio/wardrive/` is ported from Wardrive Go (GPLv3) and stays GPLv3, see
  `LICENSE-WARDRIVE-GPL3.txt`.
- llama.cpp: MIT. Qwen2.5 models: Apache-2.0 (Qwen licence).
