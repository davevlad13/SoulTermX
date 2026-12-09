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
space; a code-block line holding several commands is split at the next program name; a shell or
console prompt in front of the line (`$`, `kali@kali:~$`, `msf >`) is dropped, because it is the
page's prompt and not part of the command. Nothing was
written from memory, and no flag was added to fill a gap.

## Counts as of this commit

- 336 of 342 entries carry documented commands: 258 from a man page, 53 from a repository README, 25 from a documentation site.
- 674 documented example command lines and 1101 documented subcommands in total.
- 6 entries are undocumented and say why in `why`:
  - `python3-requests`, `libxml-writer-perl`: libraries, not command line tools.
  - `impacket`: upstream ships no usage docs; each `impacket-*` script documents itself only through its own `--help`.
  - `bloodhound-python`: the README documents options but shows no example command line, and BloodHound's docs site no longer carries a page for it.
  - `hashcat-utils`: the README documents only how to build the binaries.
  - `rarcrack`: the SourceForge project pages no longer serve the readme, and Debian ships the binary without a man page.

An entry whose source is a wiki also carries `pages`, naming the wiki page each line came from. A
placeholder the source itself prints is kept as printed (`<zap-script>` in ZAP's command line docs,
`JWT_HERE` in jwt_tool's wiki) so the line matches the documentation word for word.
