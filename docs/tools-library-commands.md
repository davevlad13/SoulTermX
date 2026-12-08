# The commands inside each library entry

Every entry under `corpus/d/` carries one more field, `cmd`, and every row in `corpus/index.json`
carries one more field, `d` (1 = this entry has documented commands, 0 = it does not). No existing
field was renamed, removed or reordered. `search.json`, `raw/` and the two model-facing manifests
are untouched.

## Shape

```json
"cmd": {
  "doc": 1,
  "kind": "man",
  "suite": "debian trixie",
  "src": "https://manpages.debian.org/trixie/nmap/nmap.1.en.html",
  "ver": "7.95+dfsg-3",
  "date": "2025-03-28",
  "pkg": "nmap",
  "progs": [{"p": "nmap", "src": "...", "ver": "...", "use": "nmap [ Scan Type ... ] [ Options ] { target specification }"}],
  "ex": ["nmap -v scanme.nmap.org"],
  "sub": ["image", "filesystem, fs"]
}
```

An entry with nothing to copy carries:

```json
"cmd": {"doc": 0, "kind": "none", "why": "no man page in Debian trixie and no upstream repository carrying usage"}
```

## Where the commands came from

- `man`: the tool's own man page on manpages.debian.org, suite `trixie`, the Debian the app's
  rootfs runs (`Debian.kt`, `TOP = debian-trixie-aarch64`). The version and date are the ones the
  page prints, so a mismatch with the installed package is traceable.
- `repo`: the project's own repository README, when the tool has no Debian man page.
- `site`: the project's own documentation site, where the README carries no command line.
- `none`: nothing documented was found, or what was found could not be copied verbatim.

Every string in `use`, `ex` and `sub` is copied from the source. A wrapped line is joined with a
space; a code-block line holding several commands is split at the next program name. Nothing was
written from memory, and no flag was added to fill a gap.

## Counts as of this commit

- 315 of 342 entries carry documented commands: 258 from a man page, 51 from a repository README, 6 from a documentation site.
- 562 documented example command lines and 1101 documented subcommands in total.
- 27 entries are undocumented and say why: nmap-common, apktool, libsmali-java, frida, python3-venv, python3-requests, libxml-writer-perl, kismet, bettercap, amass, exploitdb, metasploit, dex2jar, impacket, plaso, rarcrack, hashcat-utils, zaproxy, corsy, jwt-tool, objection, mobsf, bundletool, netexec, bloodhound-python, certipy-ad, ligolo-ng.
