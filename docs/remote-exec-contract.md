# SoulTermX-Runner: app-side contract

Off-phone execution for SoulTerm X. The app dispatches a command, a GitHub-hosted
Linux runner runs it inside a Docker container, and the app reads stdout, stderr
and the exit code back.

- Repo: `soul-technologies/SoulTermX-Runner` (private)
- Workflow: `.github/workflows/remote-exec.yml` on `main`
- Results: `results/<job_id>.json` on the `results` branch

Verified against live runs on 6 Dec 2026; evidence at the end.

## 1. Dispatch

```
POST https://api.github.com/repos/soul-technologies/SoulTermX-Runner/actions/workflows/remote-exec.yml/dispatches
Authorization: Bearer <token>
Accept: application/vnd.github+json
X-GitHub-Api-Version: 2022-11-28

{"ref":"main","inputs":{
  "job_id":"3f9c1d7a-2b44-4f6e-9c11-8a7d5e2b6f01",
  "command":"uname -a; df -h /",
  "timeout_seconds":"300",
  "image":"ubuntu:24.04"
}}
```

- **job_id**: 8-60 characters of `A-Z a-z 0-9 _ -`. Generate a fresh UUID per job.
  - Fewer than 8 characters is accepted with a 204 and then fails inside the
    workflow's input check, so the job never runs and no result ever appears.
  - Reusing a job_id overwrites the previous result file, so a poll can read a
    stale answer. Always generate a new one.
- **command**: runs as `sh -lc <command>` inside the container. Newlines allowed.
- **timeout_seconds**: 1-1800, default 300.
- **image**: any public Docker image, default `ubuntu:24.04`.
- Success is `204` with an empty body. The response carries no run id, which is
  why job_id exists.

## 2. Read the result

```
GET https://api.github.com/repos/soul-technologies/SoulTermX-Runner/contents/results/<job_id>.json?ref=results
```

`404` means not published yet (also returned when the branch has no commit yet).
When it answers, base64-decode `content` and parse:

```json
{"schema":1,
 "job_id":"timeout-2","repository":"soul-technologies/SoulTermX-Runner",
 "run_id":"47669768303","run_attempt":"1",
 "run_url":"https://github.com/soul-technologies/SoulTermX-Runner/actions/runs/47669768303",
 "runner_os":"Linux","image":"ubuntu:24.04","command":"sleep 30","timeout_seconds":"5",
 "exit_code":137,"timed_out":true,"signal":9,"run_seconds":16,"error":null,
 "started_at":"2026-12-06T15:54:36Z","finished_at":"2026-12-06T15:54:53Z",
 "stdout":"","stderr":"",
 "stdout_truncated":false,"stderr_truncated":false,"output_limit_bytes":200000}
```

Read these fields, in this order:

| field | meaning |
| --- | --- |
| `exit_code` | what the command returned. `0` is success |
| `timed_out` | `true` when the wall-clock limit fired. Read this, never infer from the exit code |
| `signal` | `exit_code - 128` when the process died from a signal (`9` = SIGKILL, often the timeout or an OOM kill) |
| `run_seconds` | how long the container actually ran |
| `error` | `"docker_pull_failed"` when the image could not be pulled (`exit_code` 125) |
| `stdout` / `stderr` | capped at 200 KB each; `*_truncated` says when |
| `run_url` | link for a human |

A workflow run that ends `success` only means the runner executed the command.
The command's own outcome is `exit_code`.

## 3. States the app must tell apart

| what you see | what it means | what the app does |
| --- | --- | --- |
| dispatch `204` | accepted | start polling |
| dispatch `404` | usually GitHub has not indexed a newly committed workflow yet | retry with backoff up to 2 min, then treat as missing repo or missing access |
| dispatch `401` / `403` | token expired, revoked, or lacking scope | stop, tell the user the token needs renewing |
| dispatch `422` | inputs rejected (bad job_id, timeout out of range) | fix the request, do not retry blindly |
| no run and no result after ~60 s | Actions allowance exhausted or Actions unavailable | say so plainly; do not wait |
| result `404` | still running | keep polling until the deadline |
| `exit_code` 0 | the command succeeded | show stdout |
| `exit_code` non-zero, `timed_out` false | the command failed | show stderr and the code |
| `timed_out` true | the limit fired | tell the user it was cut off, offer a longer limit |
| `error` `docker_pull_failed` | image name wrong or unreachable | fix the image |

## 4. Deadlines

The runner's kill path is TERM, then 10 seconds of kill-after, then teardown: a
5-second limit measured 16 seconds of wall clock. Never declare a job failed
before `timeout_seconds + 12s` on top of queue and image-pull allowance.

Practical formula: `deadline = timeout_seconds + 6 minutes` (queue, pull, publish,
retries). The job's own hard cap is 35 minutes; a command can never exceed 1800 s.

Runs are serialized by a concurrency group, so a second job waits for the first.
Do not dispatch in a loop.

## 5. Images

`ubuntu:24.04` is bare: no python3, no node, no curl. When the command needs an
interpreter or a tool, pass the image (`python:3.12-slim`, `node:20-slim`,
`alpine:3.20`) or install it inside the command. The mind picks the command, so
the image choice is the app's job.

## 6. Credential (for the device)

- Fine-grained personal access token, resource owner `soul-technologies`,
  repository access "Only select repositories" -> `SoulTermX-Runner`.
- Permissions: **Actions: Read and write** (dispatch, run status) and
  **Contents: Read** (read `results/<job_id>.json`). Metadata: Read is automatic.
  Nothing else: no Administration, no Secrets, no Workflows, no account access.
- Expiry 90 days, then rotate. Create it once, close to first use, not before.
- On the phone: AES-GCM key in the Android Keystore (non-exportable,
  hardware-backed where available) wrapping the token; ciphertext in app-private
  storage only. Never in the repo, never in the action log, never in a URL.
  Redact the Authorization header on every logged request. Revoking or
  uninstalling wipes it.

## 7. Limits and cost

- Private-repo Actions on GitHub Free draws from $12 of included compute per
  month, about 2,000 Linux 2-core minutes at $0.006/min, plus 500 MB artifact
  storage. With no payment method on the account, usage is blocked when that is
  consumed rather than billed. The account's live remaining allowance was not
  read; treat the billing page as the source.
- Results are commits on the `results` branch and stay in the repository history.
  Keep commands from printing secrets: nothing deletes history.

## 8. Evidence (live runs, 6 Dec 2026)

| job_id | what it proved | result |
| --- | --- | --- |
| verify-1 | stdout, stderr, non-zero exit, container isolation | `exit_code` 7, stdout `hello from PRETTY_NAME="Ubuntu 24.04.5 LTS"` and `2` (nproc), stderr `sh: 1: python3: not found` |
| verify-2 | multi-line command, exit 0 | stdout `line one` / `line two` / `n=1..3` / timestamp, `exit_code` 0 |
| image-01 | image override | `python:3.12-slim`, stdout `1024`, `exit_code` 0, 3 s |
| timeout-1 | found the bug: with the first version, a real timeout reported `exit_code` 137 and `timed_out` false | fixed in the current workflow |
| timeout-2 | the fix | `exit_code` 137, `timed_out` true, `signal` 9, `run_seconds` 16 for a 5 s limit |
