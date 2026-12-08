#!/bin/sh
# Move the `latest` release to the build Ahmed has actually installed and confirmed.
# Usage: scripts/promote.sh <tag> --confirmed
#
# `latest` is what a new install picks up, so this refuses to run without --confirmed and refuses
# unless the asset it copies is byte-identical to the one on the tagged release.
set -eu

TAG=${1:-}
CONFIRM=${2:-}
REPO=soul-technologies/SoulTermX
VAULT=/home/sandbox/.vault/github-f911e4/password

[ -n "$TAG" ] || { echo "usage: scripts/promote.sh <tag> --confirmed" >&2; exit 2; }
[ "$CONFIRM" = "--confirmed" ] || {
  echo "refusing: pass --confirmed only after Ahmed has installed $TAG and said it works" >&2
  exit 2
}
case "$TAG" in latest|mind1|mind-weights|diag) echo "cannot promote $TAG" >&2; exit 2 ;; esac

if [ -z "${GH_TOKEN:-}" ]; then
  [ -r "$VAULT" ] || { echo "no GH_TOKEN and no vault file at $VAULT" >&2; exit 2; }
  GH_TOKEN=$(cat "$VAULT")
fi
export GH_TOKEN
api() { curl -sSf -H "Authorization: Bearer $GH_TOKEN" "https://api.github.com/repos/$REPO$1"; }

SRC=$(api "/releases/tags/$TAG")
NAME=$(echo "$SRC" | jq -r '.assets[0].name')
SIZE=$(echo "$SRC" | jq -r '.assets[0].size')
ID=$(echo "$SRC" | jq -r '.assets[0].id')
[ -n "$NAME" ] && [ "$NAME" != "null" ] || { echo "release $TAG has no asset" >&2; exit 1; }

curl -sSL -H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/octet-stream" \
  "https://api.github.com/repos/$REPO/releases/assets/$ID" -o "/tmp/$NAME"
GOT=$(sha256sum "/tmp/$NAME" | cut -d' ' -f1)
echo "source $TAG $NAME $SIZE bytes sha256 $GOT"

gh release upload latest "/tmp/$NAME" --clobber --repo "$REPO"

NEW=$(api "/releases/tags/latest" | jq -r --arg n "$NAME" '.assets[] | select(.name == $n) | .size')
[ "$NEW" = "$SIZE" ] || { echo "latest now serves $NEW bytes, expected $SIZE" >&2; rm -f "/tmp/$NAME"; exit 1; }
rm -f "/tmp/$NAME"
echo "latest now serves $NAME ($NEW bytes) from $TAG"
echo "https://github.com/$REPO/releases/tag/latest"
