# Third-party notices

SoulTerm X is proprietary software, copyright (c) 2026 Soul Technologies / Ahmed Adel.
The components below are included in, or used by, the application and remain under their own
licenses. Each entry names the component, its license and the official source. Where a component
is GPL or LGPL, its source is available at the link given, as those licenses require.

| Component | License | Source |
| --- | --- | --- |
| llama.cpp (the inference runtime, built into the APK) | MIT | https://github.com/ggml-org/llama.cpp |
| Qwen3-0.6B base weights, and the Q4_K_M quantisation built from them | Apache-2.0 | https://huggingface.co/Qwen/Qwen3-0.6B |
| AndroidX, Jetpack Compose, Material 3 | Apache-2.0 | https://developer.android.com/jetpack |
| Kotlin standard library, kotlinx.coroutines | Apache-2.0 | https://kotlinlang.org/ |

## The tools corpus

`app/src/main/assets/corpus/` carries the tools corpus compiled for SoulTerm, the earlier app:
303 tools, their descriptions, example commands, option lists and install notes, plus 102 manual
pages. The descriptions, examples, options and Arabic notes are Soul Technologies' own text, taken
from this account's own repository (soul-technologies/SoulTerm, private). They are not third-party
material.

39 further entries (red and blue team tools: `netexec`, `certipy-ad`, `chisel`, `osquery`,
`trivy`, `capa` and the rest) were written for SoulTerm X. Their text is Soul Technologies' own,
written from each project's published documentation; they carry no manual pages, and each names
the project and its source URL in its own entry. No third-party text is reproduced in them.

The manual pages in `assets/corpus/raw/` are a different matter. Each one is the manual page that
the Debian package of that program ships, reproduced as text, and each remains the copyright of its
own project under that project's license, most of them GPL-2.0-or-later, LGPL, BSD or MIT. The
package and program each page belongs to is named inside the page itself, and the package's license
and source are published at https://packages.debian.org/ under that package name. Where a page's
package is GPL or LGPL, its complete corresponding source is available from Debian at the same
address, which is what those licenses require of a redistribution.

This corpus travels inside a private build for Ahmed's own phone and is not distributed. If this
app is ever handed to anyone outside this account, or published anywhere, these notices and the
license texts of the packages whose manual pages are included have to be checked and shipped with
it first. That check is a release gate, not a formality: `scripts/release.sh` refuses to publish
unless this file is present and still names the corpus.

## Bouncy Castle (bcprov, bcutil, bcpkix 1.78.1)
MIT-style licence (Bouncy Castle Licence). Used to build the X.509 CA and per-host leaf
certificates for the traffic inspector. https://www.bouncycastle.org/licence.html

## Reference implementations consulted, not vendored
- tausifzaman/T4xSuite, MIT: non-root per-app VPN MITM on Android, on-device CA. Read as a
  reference for structure only; no file copied.
- dmitryshelomanov/lenswire, MIT: TUN to local MITM chain, HAR export, fail-open behaviour.
  Read as a reference for the export format and failure modes only; no file copied.
