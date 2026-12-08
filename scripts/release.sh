#!/bin/sh
# Publish one SoulTerm X build to a private release tag and verify what the release serves.
# Usage: scripts/release.sh <tag> [--verify-download]
#
# Nothing here moves `latest`: that is scripts/promote.sh, run only after Ahmed has installed the
# build and said it works. The tag is his call, so this script refuses the reserved ones and never
# invents a name.
set -eu

TAG=${1:-}
VERIFY=${2:-}
REPO=soul-technologies/SoulTermX
BRANCH=toolsmanifest
VAULT=/home/sandbox/.vault/github-f911e4/password

[ -n "$TAG" ] || { echo "usage: scripts/release.sh <tag> [--verify-download]" >&2; exit 2; }
case "$TAG" in
  latest|mind1|mind-weights|diag) echo "refusing reserved tag: $TAG" >&2; exit 2 ;;
esac

# The corpus ships Debian manual pages, so the notices have to be in place before anything is
# published. This is a release gate on purpose: it is the one check that must not be skipped when
# the app stops being private.
[ -f THIRD-PARTY-NOTICES.md ] || { echo "refusing: THIRD-PARTY-NOTICES.md is missing" >&2; exit 2; }
grep -q "tools corpus" THIRD-PARTY-NOTICES.md \
  || { echo "refusing: THIRD-PARTY-NOTICES.md does not cover the tools corpus" >&2; exit 2; }
grep -q "manual pages" THIRD-PARTY-NOTICES.md \
  || { echo "refusing: THIRD-PARTY-NOTICES.md does not name the manual pages" >&2; exit 2; }

if [ -z "${GH_TOKEN:-}" ]; then
  [ -r "$VAULT" ] || { echo "no GH_TOKEN and no vault file at $VAULT" >&2; exit 2; }
  GH_TOKEN=$(cat "$VAULT")
fi
export GH_TOKEN
api() { curl -sSf -H "Authorization: Bearer $GH_TOKEN" "https://api.github.com/repos/$REPO$1"; }

SHA=$(git rev-parse HEAD)
BRANCH_SHA=$(api "/git/ref/heads/$BRANCH" | jq -r '.object.sha')
[ "$SHA" = "$BRANCH_SHA" ] || { echo "HEAD $SHA is not pushed to $BRANCH ($BRANCH_SHA)" >&2; exit 2; }
echo "publishing $SHA as tag $TAG"

BEFORE=$(api "/actions/runs?branch=$BRANCH&event=workflow_dispatch&per_page=1" | jq -r '.workflow_runs[0].id // 0')
curl -sSf -X POST -H "Authorization: Bearer $GH_TOKEN" \
  -H "Accept: application/vnd.github+json" \
  "https://api.github.com/repos/$REPO/actions/workflows/build.yml/dispatches" \
  -d "{\"ref\":\"$BRANCH\",\"inputs\":{\"tag\":\"$TAG\"}}" > /dev/null
echo "dispatched; waiting for the run"

RUN=""
for _ in $(seq 1 40); do
  sleep 10
  ID=$(api "/actions/runs?branch=$BRANCH&event=workflow_dispatch&per_page=5" \
    | jq -r --arg sha "$SHA" --argjson before "$BEFORE" \
      '[.workflow_runs[] | select(.head_sha == $sha and .id > $before)][0].id // empty')
  [ -n "$ID" ] && { RUN=$ID; break; }
done
[ -n "$RUN" ] || { echo "no run appeared for $SHA" >&2; exit 1; }
echo "run $RUN"

STATE=""
for _ in $(seq 1 90); do
  STATE=$(api "/actions/runs/$RUN" | jq -r '"\(.status)/\(.conclusion)"')
  case "$STATE" in completed/*) break ;; esac
  sleep 20
done
echo "run $RUN finished: $STATE"
case "$STATE" in
  completed/success) ;;
  *) api "/actions/runs/$RUN/jobs" | jq -r '.jobs[].steps[] | "  \(.number) \(.name) \(.conclusion)"' >&2
     echo "run $RUN is not green; nothing published" >&2; exit 1 ;;
esac

JOB=$(api "/actions/runs/$RUN/jobs" | jq -r '.jobs[0].id')
curl -sSL -H "Authorization: Bearer $GH_TOKEN" \
  "https://api.github.com/repos/$REPO/actions/jobs/$JOB/logs" > /tmp/release-log.txt
APK=$(grep -aoE 'SoulTermX-[0-9A-Za-z._-]+\.apk' /tmp/release-log.txt | head -1)
BUILT_SHA=$(grep -a "$APK" /tmp/release-log.txt | grep -aoE '^[0-9a-f]{64}' | head -1)
[ -n "$APK" ] && [ -n "$BUILT_SHA" ] || { echo "could not read the APK name and sha256 from the log" >&2; exit 1; }

ASSETS=$(api "/releases/tags/$TAG")
SERVED=$(echo "$ASSETS" | jq -r --arg n "$APK" '.assets[] | select(.name == $n) | .size')
SERVED_ID=$(echo "$ASSETS" | jq -r --arg n "$APK" '.assets[] | select(.name == $n) | .id')
[ -n "$SERVED" ] || { echo "release $TAG does not serve $APK" >&2; exit 1; }

echo "built   $APK sha256 $BUILT_SHA"
echo "served  $APK $SERVED bytes (asset $SERVED_ID)"
echo "release https://github.com/$REPO/releases/tag/$TAG"

if [ "$VERIFY" = "--verify-download" ]; then
  curl -sSL -H "Authorization: Bearer $GH_TOKEN" \
    -H "Accept: application/octet-stream" \
    "https://api.github.com/repos/$REPO/releases/assets/$SERVED_ID" -o /tmp/release-apk
  GOT=$(sha256sum /tmp/release-apk | cut -d' ' -f1)
  rm -f /tmp/release-apk
  [ "$GOT" = "$BUILT_SHA" ] || { echo "downloaded asset sha256 $GOT does not match the build" >&2; exit 1; }
  echo "downloaded copy matches the built APK byte for byte"
fi

echo "latest was not touched. After he installs this build and confirms it: scripts/promote.sh $TAG --confirmed"
