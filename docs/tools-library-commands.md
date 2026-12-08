# The commands inside each library entry

Every entry under `corpus/d/` now carries one more field, `cmd`, added on top of the schema that
was already there. No existing field was renamed, removed or reordered, and `index.json`,
`search.json`, `raw/` and the two model-facing manifests are untouched.

## Shape

```json
"cmd": {
  "doc": 1,
  "kind": "man",                       // "man", "repo", or "none"
  "suite": "debian trixie",            // read back from the URL that was actually fetched
  "src": "https://manpages.debian.org/trixie/nmap/nmap.1.en.html",
  "ver": "7.95+dfsg-3",                // the version the page documents
  "date": "2025-03-28",                // the page's own last-updated date
  "pkg": "nmap",
  "progs": [{"p": "nmap", "src": "...", "ver": "...", "use": "nmap [ Scan Type ...] [ Options ] { target specification }"}],
  "ex": ["nmap -v scanme.nmap.org"],   // documented example command lines
  "sub": ["image", "filesystem, fs"]   // documented subcommands, where the tool has them
}
```

An entry with nothing to copy carries:

```json
"cmd": {"doc": 0, "kind": "none", "why": "no man page in Debian trixie and no upstream repository carrying usage"}
```

## Where the commands came from

- `man`: the tool's own man page on manpages.debian.org, suite `trixie`, which is the Debian the
  app's rootfs runs (`Debian.kt`, `TOP = debian-trixie-aarch64`). The version and the source date
  are the ones the page prints, so a mismatch with the installed package is traceable.
- `repo`: the project's own repository README, when the tool has no Debian man page. The record
  keeps the repository URL, the README path and the release tag or last push date.
- `none`: nothing documented was found, or what was found could not be copied verbatim.

Every string in `use`, `ex` and `sub` is copied from the page. A wrapped line is joined with a
space; a code-block line that holds several commands is split at the next program name. Nothing
was written from memory, and no flag was added to fill a gap.

## Counts as of this commit

- 310 of 342 entries carry documented commands: 258 from a man page, 52 from a repository README.
- 516 documented example command lines and 1101 documented subcommands in total.
- 32 entries are undocumented and say so: nmap-common, apktool, libsmali-java, frida, mitmproxy, python3-venv, python3-requests, libxml-writer-perl, kismet, mfcuk, bettercap, amass, exploitdb, metasploit, dex2jar, impacket, zeek, plaso, rarcrack, hashcat-utils, zaproxy, corsy, jwt-tool, objection, mobsf, bundletool, zsh, netexec, bloodhound-python, certipy-ad, ligolo-ng, linpeas.

The option reference for the tools that have a man page was already in `m` (18392 documented
options across 1324 programs) and is unchanged by this work; `cmd` adds the invocations and the
provenance around it.
