# The tools library

One list of real tools, shipped as data, read by two readers: the library screen he browses and
the lookup that puts matching commands into the mind's user turn. Nothing here is a prose
document, and nothing here reaches the prompt or the grammar.

```
app/src/main/assets/corpus/
  index.json    one row per tool: i, id, a (title), c (category), w (what), r (has man page), s, x
  d/<n>.json    the whole entry, read when a tool is opened
  raw/<n>.txt   the Debian man page text, for the 102 tools that carry one
  search.json   what the lookup matches his words against: i, id, p (programs), k (keywords)
```

`<n>` is the entry's position, so a tool id never becomes a file name.

## The two fields this adds

Every entry carries `s` (side) and `x` (tier). They are what makes the list useful instead of
impressive.

| `s` | meaning |
| --- | --- |
| `red` | offensive: recon, exploitation, credential work, wireless, post-exploitation |
| `blue` | defensive: detection, log and packet analysis, forensics, hardening, monitoring |
| `both` | genuinely used on both sides (`nmap`, `tcpdump`, `yara`, TLS and SSH audits) |
| `util` | a plain tool the work runs on (`jq`, `git`, `python3`, `tmux`) |

| `x` | meaning |
| --- | --- |
| `proot` | runs today inside the app's Debian environment |
| `root` | needs a rooted phone: raw sockets, live capture, netlink, monitor mode |
| `usb` | needs the external adapter or a USB device; proot cannot see `/dev/bus/usb` |
| `runner` | needs a real Linux host: kernel modules, eBPF, TUN, a service, docker |
| `no` | not practical on a phone at all (heavy GUI, or another OS) |

Current shape: **342 tools** — 113 red, 56 blue, 53 both, 120 utility. By tier: 256 runnable in
proot today, 56 need root, 15 need the USB adapter, 12 need the runner, 3 are not practical.

The tier is a claim about this phone, not about the tool. `nmap` is `proot` because `-sT` works
unprivileged; `tcpdump` is `root` because capture does not. Where an entry already carried an
Arabic note explaining the Android limit, the note stays and the tier is its short form.

## Adding a tool

1. Put the entry in `tools/corpus/extra-red.json` or `extra-blue.json` (or the source corpus for
   a tool that belongs to the inherited list). Fields: `id, c, a, w, u, e[], i, v, g, l, s, x`,
   plus `k` for the English keywords the lookup should match, and `n` for an Android caveat.
2. Run `node tools/corpus/apply.mjs`. It writes `d/<n>.json` for every entry, rewrites
   `index.json` and `search.json`, and prints the counts the assets test pins.
3. Update the numbers in `CorpusAssetsTest` if they moved, and the tool count in
   `THIRD-PARTY-NOTICES.md`.

`apply.mjs` refuses an entry with no example command, a missing field, an unknown side or tier, or
a duplicate id. Example commands are the part that must be right: a flag nobody can check is worse
than no example at all.

## What the mind sees, and what it does not

The lookup in `corpus/Retrieval.kt` scores the library against his sentence and appends up to
three matching tools, with their real commands, to the **user turn**. It never touches the system
prompt, so the prefix stays byte-identical, the prefix cache survives, and the two fine-tunes keep
seeing exactly the prompt they trained on. `RetrievalTest` pins that.

`ToolManifest` (19 tools) and `CommandManifest` (60 commands) are untouched by any of this, and
`CorpusAssetsTest` fails the build if either count moves. A new model-callable tool is a prompt
change and needs the model retrained; a new library entry is just data.

## Provenance of the example commands

The inherited 303 entries came from the old SoulTerm corpus with their examples and man pages. The
39 added here were written against the projects' own documentation (READMEs and official docs) and
the Debian package names checked against packages.debian.org. Where a flag could not be confirmed,
it was left out rather than guessed; the entries carry the smallest set of invocations that is
certain. `oscap` needs a profile id that `oscap info` prints, and that is the only command with a
placeholder in it.
