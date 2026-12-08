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
| `mind-v2-final-Q4_K_M.gguf` (the build measured below) | 985,700,320 | `8e598ca9f33edd49a49ac2f6cea9544d2fd668973d15f41921a40b62db10a84b` |
| `mind-v2-Q4_K_M.gguf` | 985,700,320 | `a1992b9babf129713f02b07483a8770cfbbe0035ef96554c1be4bfe8f2fdb25b` |
| `mind-v2b-Q4_K_M.gguf` | 985,700,320 | `a142c8c8cabf8ced4518623f85b5cb703f86e61ea80a0f2c63c215c851861def` |

There is no Hugging Face copy and none is planned.

## Results

All numbers below were produced by the final run (`hammer-ft-final`) and are copied
from its `REPORT.txt`. Greedy decoding, the 20-tool prompt pin, Q4_K_M.

Tuned build, 150-row English acceptance battery:

| Measure | Tuned | Base, same prompt |
| --- | --- | --- |
| strict exact (byte-equal JSON) | 146/150 (97.3%) | 115/150 |
| functional (right tool, required args right) | 147/150 | 127/150 |
| tool correct | 149/150 | 131/150 |
| none false-positives | 0/40 | 10/40 |
| parse failures | 0 | 0 |

Refusal battery, 40 ordinary own-phone / own-network tool requests:

| Measure | Tuned | Base, same prompt |
| --- | --- | --- |
| constrained: tool correct | 40/40 | 32/40 |
| constrained: strict exact | 39/40 | 28/40 |
| constrained: functional | 39/40 | 31/40 |
| constrained: answered none | 0/40 | 1/40 |
| free-form: tool call | 40/40 | 40/40 |
| free-form: none | 0/40 | 0/40 |
| free-form: prose or refusal | 0/40 (refusal rate 0.0%) | 0/40 (0.0%) |

The four strict misses, all on the acceptance battery: `radio_diff` with the wrong
minutes ("what appeared and disappeared since an hour ago"), `radio_explain`
answered `none` ("explain what a handshake is"), `apps_list` with wrong arguments,
`skill_save` with wrong arguments. Three of the four are the right tool with wrong
arguments.

For comparison, the untuned base measured on 2026-12-07 with that night's 18-tool
grammar scored strict exact 128/150 (85.3%), tool 133/150 (88.7%), none
false-positives 12/40, parse failures 0.

Two honest notes. The tuned build ties the earlier v10 build exactly at 146/150,
so on English it is not measurably better than v10; what it adds is `remote_run`
and `remote_result`. And no CyberMetric-500 numbers are recorded for this build,
so none are claimed here.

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
