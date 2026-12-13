# Publishing a SoulTerm X build

One private repo, one asset per build, and `latest` only moves after Ahmed has installed and
confirmed. Nothing here is public: the repo stays private, no release notes go out, no download
link is handed to anyone outside the two of us.

## What goes up

| Asset | Name | Where it comes from |
| --- | --- | --- |
| The app | `SoulTermX-<versionName>.apk` | built and signed in the `apk` job, asset name fixed by `versionName` in `app/build.gradle.kts` |
| The mind | `mind-<variant>-Q4_K_M.gguf` | only when the bundled GGUF changes; the current one lives on the private `mind-weights` release and the build refuses to run unless its sha256 matches `ModelConfig.kt` |

The APK carries the mind inside it (~447 MB with the 0.6B Q4). That is why the build pulls the
weights from the private `mind-weights` release instead of a public host, and why the artifact
upload is not the delivery path: the Actions artifact quota is 500 MB and the release asset is the
copy that counts.

## The one step

```sh
scripts/release.sh <tag>
```

It dispatches the `build` workflow on `toolsmanifest` with that tag, waits for the run, and checks
that the release serves an asset byte-identical to the signed APK. It does not touch `latest`.
Pick the tag with Ahmed, not before: a release on his repo is his call.

Rules the script enforces:

- refuses `latest`, `mind1`, `mind-weights`, `diag` (reserved)
- refuses if local `HEAD` is not pushed
- refuses unless `THIRD-PARTY-NOTICES.md` exists and still covers the tools corpus and its manual
  pages, because those pages belong to the Debian packages they came from. The corpus is private
  today; the moment it is handed to anyone else, that file has to be right first
- fails if the run is not green, if the asset size differs from the built APK, or if the APK
  artifact was not stored (the workflow now fails on that instead of reporting success)

## After he installs it

```sh
scripts/promote.sh <tag> --confirmed
```

That copies the same asset onto the `latest` release, which is what a new install picks up. It
requires `--confirmed`, so it cannot happen by accident before he says the build works. `latest`
is the only thing that moves; the tagged release stays as the record of what he tested.

## What a green run means now

- unit tests passed
- release APK built and signed (`apksigner verify` printed the cert)
- the APK artifact was stored and is listed by the API, or the run is red with the reason
- if a tag was given, the release asset size matches the built APK

## Checks worth doing before handing a build over

```sh
TOK=$(cat /home/sandbox/.vault/github-f911e4/password)
curl -s -H "Authorization: Bearer $TOK" \
  https://api.github.com/repos/soul-technologies/SoulTermX/releases/tags/<tag> \
  | jq -r '.draft, .prerelease, (.assets[] | "\(.name) \(.size)")'
```

The APK must be the size and sha256 printed by the run's "Name the APK after the version" step,
and the version name must be the one in the branch you built. Do not paste the asset URL anywhere
public, and do not add release notes.
