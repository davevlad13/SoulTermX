// Adds the red/blue side and the runtime tier to the tool library, and appends the tools the
// old SoulTerm corpus never carried.
//
// Inputs (all in this folder):
//   library-meta.json   side/tier for the 303 inherited tools, plus a default per category
//   extra-red.json      new red-team entries, written in the same shape as the corpus
//   extra-blue.json     new blue-team entries
//
// Output (app/src/main/assets/corpus):
//   d/<n>.json   every entry, now carrying "s" (side) and "x" (tier)
//   index.json   one row per tool: i, id, a, c, w, r, s, x
//   search.json  the lookup index Retrieval matches his words against: i, id, p, k
//
// The model-facing manifests (ToolManifest, CommandManifest) are not touched here and must not
// be: two fine-tunes are training on the prompt they generate.
import fs from "node:fs";
import path from "node:path";

const here = path.dirname(new URL(import.meta.url).pathname);
const root = path.resolve(here, "../..");
const out = path.join(root, "app/src/main/assets/corpus");

const SIDES = new Set(["red", "blue", "both", "util"]);
const TIERS = new Set(["proot", "root", "usb", "runner", "no"]);

const meta = JSON.parse(fs.readFileSync(path.join(here, "library-meta.json"), "utf8"));
const extra = [
  ...JSON.parse(fs.readFileSync(path.join(here, "extra-red.json"), "utf8")),
  ...JSON.parse(fs.readFileSync(path.join(here, "extra-blue.json"), "utf8")),
];

// ---- the entries that are already there ----
const index = JSON.parse(fs.readFileSync(path.join(out, "index.json"), "utf8"));
const entries = index.map((row) => JSON.parse(fs.readFileSync(path.join(out, "d", `${row.i}.json`), "utf8")));

const missing = [];
for (const e of entries) {
  const v = meta.tools[e.id] || meta.defaults[e.c];
  if (!v) {
    missing.push(`${e.id} (${e.c})`);
    continue;
  }
  const [s, x] = v.split("/");
  e.s = s;
  e.x = x;
}
if (missing.length) {
  console.error("no side/tier for: " + missing.join(", "));
  process.exit(1);
}

// ---- the entries this change adds, or updates in place when it already ran ----
const byId = new Map(entries.map((e, i) => [e.id, i]));
for (const t of extra) {
  for (const k of ["id", "c", "a", "w", "u", "e", "i", "v", "g", "l", "s", "x"]) {
    if (t[k] === undefined || t[k] === "") throw new Error(`${t.id} is missing ${k}`);
  }
  if (!SIDES.has(t.s)) throw new Error(`${t.id} has a bad side: ${t.s}`);
  if (!TIERS.has(t.x)) throw new Error(`${t.id} has a bad tier: ${t.x}`);
  if (!Array.isArray(t.e) || t.e.length === 0) throw new Error(`${t.id} has no examples`);
  for (const ex of t.e) {
    if (!ex.c || !ex.w) throw new Error(`${t.id} has an example without a command or a note`);
  }
  const at = byId.get(t.id);
  if (at === undefined) {
    byId.set(t.id, entries.length);
    entries.push({ ...t, m: [] });
  } else {
    entries[at] = { ...t, m: entries[at].m || [] };
  }
}

// ---- write every entry back, and the index ----
for (const [i, e] of entries.entries()) {
  if (!SIDES.has(e.s)) throw new Error(`${e.id} has a bad side: ${e.s}`);
  if (!TIERS.has(e.x)) throw new Error(`${e.id} has a bad tier: ${e.x}`);
  fs.writeFileSync(path.join(out, "d", `${i}.json`), JSON.stringify(e));
}
const rows = entries.map((e, i) => ({
  i,
  id: e.id,
  a: e.a || "",
  c: e.c || "",
  w: e.w || "",
  r: fs.existsSync(path.join(out, "raw", `${i}.txt`)) ? 1 : 0,
  s: e.s,
  x: e.x,
}));
fs.writeFileSync(path.join(out, "index.json"), JSON.stringify(rows));

// ---- rebuild search.json the way convert.mjs did, plus the English keywords new entries carry ----
const words = (s) => (s || "").toLowerCase().match(/[\p{L}\p{N}][\p{L}\p{N}+._-]*/gu) || [];
const search = entries.map((t, i) => {
  const seenWords = new Set();
  const add = (list) => {
    for (const w of list) if (w.length > 1 && seenWords.size < 160) seenWords.add(w);
  };
  add(words(t.id));
  for (const rec of t.m || []) {
    add(words(rec.b));
    add(words(rec.n));
    add(words(rec.y));
  }
  add(words(t.a));
  add(words((t.w || "").slice(0, 220)));
  add(words(t.k || ""));
  const progs = [...new Set((t.m || []).map((r) => r.b).filter(Boolean))].slice(0, 8);
  return { i, id: t.id, p: progs, k: [...seenWords].join(" ").slice(0, 700) };
});
fs.writeFileSync(path.join(out, "search.json"), JSON.stringify(search));

// ---- the numbers the assets test pins ----
let examples = 0, records = 0, options = 0, manuals = 0;
const programs = new Set();
for (const [i, e] of entries.entries()) {
  examples += (e.e || []).length;
  for (const rec of e.m || []) {
    records++;
    if (rec.b) programs.add(rec.b);
    options += (rec.o || []).length;
  }
  if (fs.existsSync(path.join(out, "raw", `${i}.txt`))) manuals++;
}
const by = (f) => entries.reduce((a, e) => ((a[f(e)] = (a[f(e)] || 0) + 1), a), {});
console.log(JSON.stringify({
  tools: entries.length,
  examples,
  records,
  options,
  programs: programs.size,
  manuals,
  sides: by((e) => e.s),
  tiers: by((e) => e.x),
}, null, 2));
