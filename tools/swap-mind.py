#!/usr/bin/env python3
"""Point the app at a new trained mind, in one pass.

The bundled model is described in exactly one place, ModelConfigs.BUNDLED. This rewrites that one
entry (size, hash, template, context, think flag, display name) and touches nothing else, so the
swap cannot drift into the prompt, the catalogue or the interface.

  tools/swap-mind.py --size 396704608 --sha <64 hex> [--template chatml] [--ctx 4096]
                     [--nothink true] [--display "SoulTerm X mind - trained (Q4_K_M)"]
"""
import argparse, re, sys

PATH = "app/src/main/java/com/soultechnologies/soultermx/mind/ModelConfig.kt"

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--size", required=True, type=int)
    ap.add_argument("--sha", required=True)
    ap.add_argument("--template", default="chatml")
    ap.add_argument("--ctx", default="4096")
    ap.add_argument("--nothink", default="true")
    ap.add_argument("--delivery", default="bundled", choices=["bundled", "download"],
                    help="bundled: the weights travel inside the APK (the app's behaviour today). "
                         "download: the app fetches them once on first run, which needs a url the "
                         "phone can reach without a token.")
    ap.add_argument("--url", default="", help="the download url, required when --delivery download")
    ap.add_argument("--gh-owner", default="", help="owner of the private repo the weights live on")
    ap.add_argument("--gh-repo", default="", help="repo name, without the owner")
    ap.add_argument("--gh-tag", default="", help="release tag that carries the weight file")
    ap.add_argument("--gh-asset", default="", help="asset file name on that release")
    ap.add_argument("--display", default="SoulTerm X mind - trained (Q4_K_M)")
    a = ap.parse_args()

    if not re.fullmatch(r"[0-9a-f]{64}", a.sha):
        sys.exit("sha must be 64 lowercase hex characters")
    if a.size < 100_000_000:
        sys.exit("size looks wrong for a quantised model: %d" % a.size)
    if a.template not in ("chatml", "llama3"):
        sys.exit("unknown template %r" % a.template)
    if a.delivery == "download" and not a.url.startswith("http") and not a.gh_asset:
        sys.exit("--delivery download needs --url, or --gh-owner/--gh-repo/--gh-tag/--gh-asset")
    gh = {}
    if a.gh_asset:
        pairs = {
            "ghOwner": a.gh_owner,
            "ghRepo": a.gh_repo,
            "ghTag": a.gh_tag,
            "ghAsset": a.gh_asset,
        }
        if not all(pairs.values()):
            sys.exit("--gh-asset needs all four: owner, repo, tag and asset")
        gh = pairs

    s = open(PATH).read()
    start = s.index("    val BUNDLED = ModelConfig(")
    end = s.index("\n    )\n", start) + len("\n    )\n")
    block = s[start:end]

    def sub(pattern, repl, text):
        new, n = re.subn(pattern, repl, text, count=1)
        if n != 1:
            sys.exit("could not rewrite %r in the BUNDLED entry" % pattern)
        return new

    block = sub(r'displayName = "[^"]*"', 'displayName = "%s"' % a.display.replace('"', "'"), block)
    block = sub(r'bytes = [0-9_]+L', 'bytes = %sL' % format(a.size, "_").replace("_", "_"), block)
    # format(396704608, "_") gives 396_704_608, the same shape the file uses
    block = sub(r'sha256 = "[0-9a-f]*"', 'sha256 = "%s"' % a.sha, block)
    block = sub(r'templateId = "[a-z0-9]*"', 'templateId = "%s"' % a.template, block)
    block = sub(r'\n        ctx = [0-9]+', '\n        ctx = %s' % a.ctx, block)
    block = sub(r'noThink = (true|false)', 'noThink = %s' % ("true" if a.nothink.lower() == "true" else "false"), block)
    def set_url(text, value):
        """The url field may be absent, because the data class defaults it to empty.

        Bundled is the default shape: no url line at all. Download adds one. Switching back removes
        it, so a round trip leaves the file byte-identical instead of accumulating an empty field.
        """
        present = re.search(r'\n        url = "[^"]*"', text) is not None
        if not value:
            return re.sub(r'\n        url = "[^"]*",', "", text, count=1) if present else text
        if present:
            return sub(r'url = "[^"]*"', 'url = "%s"' % value, text)
        return sub(r'(assetName = "[^"]*"),?', r'\1,\n        url = "%s",' % value, text)

    GH_FIELDS = ("ghOwner", "ghRepo", "ghTag", "ghAsset")
    def set_gh(text, values):
        """The private-release descriptor, written only when the weights come from GitHub.

        A public url needs none of it and a bundled entry needs nothing at all, so the four lines
        are removed first and added back only for a private download. A round trip therefore
        leaves the file byte-identical instead of accumulating empty fields.
        """
        for f in GH_FIELDS:
            text = re.sub(r'\n        %s = "[^"]*",' % f, "", text, count=1)
        if not values:
            return text
        lines = "".join('\n        %s = "%s",' % (f, values[f]) for f in GH_FIELDS)
        return sub(r'(assetName = "[^"]*",)', r'\1' + lines, text)

    if a.delivery == "bundled":
        block = sub(r'assetName = "[^"]*"', 'assetName = "mind-Q4_K_M.gguf"', block)
        block = set_url(block, "")
        block = set_gh(block, {})
    else:
        block = sub(r'assetName = "[^"]*"', 'assetName = ""', block)
        block = set_url(block, a.url.replace('"', ""))
        block = set_gh(block, gh)

    open(PATH, "w").write(s[:start] + block + s[end:])
    print(block)

if __name__ == "__main__":
    main()
