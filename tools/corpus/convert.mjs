// Turns the old SoulTerm tools corpus into assets for SoulTerm X.
//
// Source (private repo soul-technologies/SoulTerm):
//   app/src/main/assets/www/data/all.js      window.TOOLS=[...]  303 entries
//   app/src/main/assets/www/data/r_<id>.js   window.RAW["id"]=[...]  man page text, lazily loaded
//
// Output (app/src/main/assets/corpus):
//   index.json      one small row per tool, for the search list
//   d/<n>.json      the full entry, read only when a tool is opened
//   raw/<n>.txt     the man page text, only for the tools that carry one
//
// <n> is the entry's position in all.js, so no tool id ever becomes a file name.
import fs from "node:fs";
import path from "node:path";

const src = process.argv[2] || "/downloads/corpus-src";
const out = process.argv[3] || path.join(process.cwd(), "app/src/main/assets/corpus");

const all = fs.readFileSync(path.join(src, "all.js"), "utf8")
  .replace(/^window\.TOOLS\s*=\s*/, "").replace(/;\s*$/, "");
const tools = JSON.parse(all);

for (const d of [out, path.join(out, "d"), path.join(out, "raw")]) fs.mkdirSync(d, { recursive: true });

const rawById = new Map();
for (const f of fs.readdirSync(src)) {
  if (!f.startsWith("r_") || !f.endsWith(".js")) continue;
  const text = fs.readFileSync(path.join(src, f), "utf8");
  const m = text.match(/window\.RAW\["([^"]+)"\]\s*=\s*/);
  if (!m) continue;
  const body = text.slice(m.index + m[0].length).replace(/;\s*$/, "");
  let chunks;
  try { chunks = JSON.parse(body); } catch { chunks = new Function("return " + body)(); }
  rawById.set(m[1], chunks);
}

const index = [];
let examples = 0, manuals = 0, options = 0, rawWritten = 0;
const programs = new Set();
const seen = new Set();

tools.forEach((t, i) => {
  if (seen.has(t.id)) throw new Error("duplicate tool id: " + t.id);
  seen.add(t.id);
  examples += (t.e || []).length;
  for (const rec of t.m || []) {
    manuals++;
    if (rec.b) programs.add(rec.b);
    options += (rec.o || []).length;
  }
  fs.writeFileSync(path.join(out, "d", `${i}.json`), JSON.stringify(t));
  const chunks = rawById.get(t.id);
  if (chunks && chunks.length) {
    fs.writeFileSync(path.join(out, "raw", `${i}.txt`), chunks.join("\n\n"));
    rawWritten++;
    rawById.delete(t.id);
  }
  index.push({ i, id: t.id, a: t.a || "", c: t.c || "", w: t.w || "", r: chunks && chunks.length ? 1 : 0 });
});

fs.writeFileSync(path.join(out, "index.json"), JSON.stringify(index));

console.log(JSON.stringify({
  tools: tools.length,
  examples,
  manualRecords: manuals,
  options,
  distinctPrograms: programs.size,
  rawFilesMatched: rawWritten,
  rawFilesUnmatched: [...rawById.keys()],
}, null, 1));
