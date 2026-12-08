# Model card: hammer-ft (Hammer2.1-1.5B personal fine-tune)

A private, personal build of a tool router for SoulTerm X. It runs on Ahmed's own
phone and is not distributed, published or sold.

Every fact below comes from the training notebook (`nb_final.json`), the training
set and prompt pin archived in the "SoulTerm mind training 2026-12-08" Drive folder,
and the base model's page on Hugging Face. Nothing here is estimated.

## What it is

- **Base model:** `MadeAgents/Hammer2.1-1.5b`, which is itself a fine-tune of
  `Qwen/Qwen2.5-Coder-1.5B-Instruct`.
- **Licence:** CC-BY-NC-4.0, inherited from the base model (checked on the base
  model's Hugging Face page). Non-commercial. Personal use only; not for
  redistribution or sale.
- **Job:** given one English sentence from Ahmed and a fixed system prompt that
  lists the app's tools, pick exactly one tool and its arguments, or answer
  `none` when the request is not a tool call.
- **Output:** a single JSON object, `{"tool": "<name>", "args": {...}}`, or
  `{"tool": "none", "args": {}}`. On the phone the output is constrained by a
  GBNF grammar to the tool enum and a JSON object, so the shape is always valid.

## The prompt pin

The model was trained and is served against one fixed system prompt:
`prompt_final.txt`, 7,823 bytes,
sha256 `1507e42f10b0d46e931393f59140e93e78be6ccc4408497baf12f4f6c73efe21`.
It lists 20 tools: the 18 app tools (radio, shell, Debian, files, apps, logs,
device info, skills) plus `remote_run` and `remote_result`. A tool that is not in
that prompt cannot be called.

## Training data

`train_final.jsonl`, 2,229 rows, 594,457 bytes,
sha256 `5747a78ebf7da3a6e530b96dbeb6174c7f68311ff3a5a8939eee5373a3d19ebf`.

| Source | Rows |
| --- | --- |
| `soulterm_en_train_v1` (adapted from the earlier 960-row English set) | 956 |
| `train_en_v1` + `train_en_v2` (NVIDIA teacher-generation pass) | 1,013 |
| `remote_run_draft_v1` | 168 |
| `remote_result_draft_v1` | 92 |

Composition: 860 rows (38.6%) are `none`, and 1,369 rows spread over the 20 tools.
The `none` share is deliberate: it targets the failure class the untuned base
model showed most, where an incomplete or non-actionable request still fired a
tool ("run the command", "read the file", "do the usual"), along with negations,
concept questions and requests with a missing argument.

Two batteries were held out and never trained on: a 150-row English acceptance
battery (`acc_en.jsonl`) and a 40-row refusal battery (`refbat.jsonl`). A 74-row
runner battery (`runner_bat.jsonl`) and CyberMetric-500 are used for scoring only.

## Training

- LoRA, rank 32, alpha 64, dropout 0.05, bias none, on every linear layer
  (`q_proj`, `k_proj`, `v_proj`, `o_proj`, `gate_proj`, `up_proj`, `down_proj`).
- Base model loaded in float32 on one free Kaggle GPU; float16 autocast.
- Batch size 1 with 16-step gradient accumulation, AdamW, learning rate 2e-4 with
  3% warmup then cosine decay, gradient clip 1.0, weight decay 0, seed 42.
- 2 epochs = 278 optimizer steps.
- ChatML template, system message is the prompt pin, loss computed on the
  assistant's JSON only.
- The adapter is merged into the base, converted to GGUF, then quantised to
  Q4_K_M (985,700,320 bytes).

## Where the weights live

Private GitHub release `mind-v2-weights` in `soul-technologies/SoulTermX`
(prerelease, private repo):

| File | Bytes | sha256 |
| --- | --- | --- |
| `mind-v2-Q4_K_M.gguf` | 985,700,320 | `a1992b9babf129713f02b07483a8770cfbbe0035ef96554c1be4bfe8f2fdb25b` |
| `mind-v2b-Q4_K_M.gguf` | 985,700,320 | `a142c8c8cabf8ced4518623f85b5cb703f86e61ea80a0f2c63c215c851861def` |

There is no Hugging Face copy and none is planned.

## Results

Untuned baseline, measured 2026-12-07 on the 150-row English acceptance battery,
greedy decoding, with that night's 18-tool grammar: strict exact 128/150 (85.3%),
tool 133/150 (88.7%), none false-positives 12/40, parse failures 0.

The tuned numbers for the final run (`hammer-ft-final`) are recorded in that run's
`REPORT.txt` and the release notes when it finishes: strict exact, functional, tool
and none false-positives on the 150-row battery, constrained and free-form refusal
behaviour on the 40-row battery, and CyberMetric-500 for general knowledge, base
against tuned. This card states them once they exist rather than predicting them.

## Limits

- **English only.** The model was trained and evaluated on English rows. An Arabic
  build was cancelled on 2026-12-08 before any data was made, so there is no
  Arabic capability claim.
- **One turn, one tool.** It picks a tool and arguments. It does not plan
  multi-step work, does not see tool results (apart from the `remote_run` /
  `remote_result` pair being part of the tool set), and does not hold a
  conversation.
- **Fixed tool set.** Only the 20 tools in the prompt pin exist for it.
- **Shape, not truth.** The grammar guarantees valid JSON. It does not guarantee
  the arguments are right.
- **Small evaluations.** Our own batteries only, not a public benchmark. The
  acceptance battery is 150 rows; treat the numbers as a smoke test, not a
  precision measurement.
- **No separate safety tuning.** The only guardrails are the `none` class and the
  grammar. Behaviour on unsafe or out-of-scope requests was measured, not trained
  for.
- **Licence-bound.** CC-BY-NC-4.0. Non-commercial, personal use, no distribution.
