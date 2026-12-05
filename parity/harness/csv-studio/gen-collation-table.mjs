// Builds the collation table the Kotlin port uses to imitate
// `new Intl.Collator(undefined, { numeric: true, sensitivity: "base" })` (ICU root order, en-US).
// The data comes from the local ICU in Node (Unicode CLDR collation data), not from the site.
//
//   node parity/harness/csv-studio/gen-collation-table.mjs <out.kt>
//
// It also checks the algorithm (prototyped here in JS) against fixtures/csv-studio/collation.json.
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const coll = new Intl.Collator(undefined, { numeric: true, sensitivity: "base" });
const here = dirname(fileURLToPath(import.meta.url));

const ranges = [
  [0x09, 0x0d], [0x20, 0x7e], [0x80, 0x24f], [0x250, 0x2af], [0x2b0, 0x2ff], [0x370, 0x3ff], [0x400, 0x4ff],
  [0x1e00, 0x1eff], [0x2000, 0x206f], [0x2070, 0x209f], [0x20a0, 0x20c0], [0x2100, 0x214f], [0x2150, 0x218f],
  [0x2190, 0x21ff], [0x2200, 0x22ff], [0x2300, 0x23ff], [0x2500, 0x257f], [0x25a0, 0x25ff], [0x2600, 0x26ff],
  [0x2700, 0x27bf], [0x3000, 0x303f], [0xff01, 0xff5e],
];
const isDigitChar = (c) => /^\p{Nd}$/u.test(c);
const lower = "abcdefghijklmnopqrstuvwxyz";
const digraphs = [];
for (const a of lower) for (const b of lower) digraphs.push(a + b);

const ignorable = [];
const expansions = new Map(); // cp -> ascii string
const singles = [];
for (const [lo, hi] of ranges) {
  for (let cp = lo; cp <= hi; cp++) {
    const c = String.fromCodePoint(cp);
    if (/^\p{Cs}$/u.test(c)) continue;
    if (isDigitChar(c)) continue; // digits are handled numerically
    if (coll.compare(c, "") === 0) { ignorable.push(cp); continue; }
    // Equal to a digit at base strength (superscripts, fractions...): store the digits.
    const asDigits = ["0", "1", "2", "3", "4", "5", "6", "7", "8", "9"].find((d) => coll.compare(c, d) === 0);
    if (asDigits !== undefined) { expansions.set(cp, asDigits); continue; }
    singles.push(c);
  }
}
// Characters equal to two ASCII letters (æ = ae, ß = ss) expand.
const singleSet = new Set(singles);
for (const c of [...singles]) {
  if (/^[\x00-\x7f]$/.test(c)) continue;
  const anySingleEqual = singles.some((o) => o !== c && /^[\x00-\x7f]$/.test(o) && coll.compare(c, o) === 0);
  if (anySingleEqual) continue;
  const d = digraphs.find((s) => coll.compare(c, s) === 0);
  if (d !== undefined) { expansions.set(c.codePointAt(0), d); singleSet.delete(c); }
}
const ranked = [...singleSet].sort((a, b) => coll.compare(a, b) || a.codePointAt(0) - b.codePointAt(0));
const rank = new Map();
let r = 0;
for (let i = 0; i < ranked.length; i++) {
  if (i === 0 || coll.compare(ranked[i - 1], ranked[i]) !== 0) r += 1;
  rank.set(ranked[i].codePointAt(0), r);
}
const maxRank = r;
// Where numbers sit: just before the first rank that sorts after "0".
const numberRank = (() => {
  const after = ranked.find((c) => coll.compare(c, "0") > 0);
  return rank.get(after.codePointAt(0)); // numbers compare below this rank and above everything before it
})();
const dollarRank = rank.get("$".codePointAt(0));

// ---- the algorithm, as the Kotlin port runs it ----
const SUB = 0x110000;
function isIgnorableFallback(cp) {
  return (cp >= 0x300 && cp <= 0x36f) || (cp >= 0x1ab0 && cp <= 0x1aff) || (cp >= 0x1dc0 && cp <= 0x1dff) ||
    (cp >= 0x20d0 && cp <= 0x20ff) || (cp >= 0xfe20 && cp <= 0xfe2f) || (cp >= 0xfe00 && cp <= 0xfe0f) ||
    (cp >= 0xe0100 && cp <= 0xe01ef) || cp === 0xfeff || (cp >= 0xe0000 && cp <= 0xe007f) || cp < 0x20 || (cp >= 0x7f && cp <= 0x9f);
}
// Keys: { n: digitString } for numbers, or a number weight.
function keys(s) {
  const out = [];
  const cps = Array.from(s);
  let digits = null;
  const flush = () => { if (digits !== null) { out.push({ n: digits.replace(/^0+(?=\d)/, "") }); digits = null; } };
  const pushChar = (c) => {
    const cp = c.codePointAt(0);
    if (isDigitChar(c)) { digits = (digits ?? "") + String(Number.parseInt(c.normalize("NFKD"), 10) || digitValue(c)); return; }
    if (expansions.has(cp)) { for (const e of expansions.get(cp)) pushChar(e); return; }
    if (rank.has(cp)) { flush(); out.push(rank.get(cp) * SUB); return; }
    if (ignorableSet.has(cp) || isIgnorableFallback(cp)) return; // does not break a digit run? (ICU: ignorables are skipped)
    flush();
    if (/^\p{L}$/u.test(c)) out.push((maxRank + 1) * SUB + cp);
    else if (/^\p{Z}$/u.test(c)) out.push(rank.get(0x20) * SUB);
    else out.push((dollarRank - 1) * SUB + cp + 1);
  };
  for (const c of cps) pushChar(c);
  flush();
  return out;
}
function digitValue(c) {
  // Unicode Nd digits come in runs of ten starting at a code point ending in 0 for most scripts.
  const cp = c.codePointAt(0);
  for (let z = cp; z > cp - 10; z--) if (!isDigitChar(String.fromCodePoint(z - 1)) || (z - 1) < cp - 9) return cp - z;
  return 0;
}
const ignorableSet = new Set(ignorable);
function compareNumbers(a, b) {
  if (a.length !== b.length) return a.length < b.length ? -1 : 1;
  return a < b ? -1 : a > b ? 1 : 0;
}
function cmp(a, b) {
  const ka = keys(a), kb = keys(b);
  for (let i = 0; i < Math.min(ka.length, kb.length); i++) {
    const x = ka[i], y = kb[i];
    if (typeof x === "object" && typeof y === "object") { const c = compareNumbers(x.n, y.n); if (c) return c; continue; }
    const wx = typeof x === "object" ? numberRank * SUB - 1 : x;
    const wy = typeof y === "object" ? numberRank * SUB - 1 : y;
    if (wx !== wy) return wx < wy ? -1 : 1;
  }
  return Math.sign(ka.length - kb.length);
}

const cases = JSON.parse(readFileSync(join(here, "../../fixtures/csv-studio/collation.json"), "utf8"));
let bad = 0;
const badList = [];
for (const c of cases) {
  if (cmp(c.a, c.b) !== c.c) { bad++; if (badList.length < 30) badList.push([c.a, c.b, c.c, cmp(c.a, c.b)]); }
}
console.log(`table: ${rank.size} ranked, ${expansions.size} expansions, ${ignorable.length} ignorable; maxRank ${maxRank}, numberRank ${numberRank}, dollarRank ${dollarRank}`);
console.log(`prototype mismatches: ${bad} of ${cases.length}`);
for (const b of badList) console.log(JSON.stringify(b));

const outPath = process.argv[2];
if (outPath) {
  const rankEntries = [...rank.entries()].sort((a, b) => a[0] - b[0]);
  // Compress runs of consecutive code points: "cp:rank:len:step" where rank increases by step per char.
  const runs = [];
  for (const [cp, rk] of rankEntries) {
    const last = runs[runs.length - 1];
    if (last && cp === last.cp + last.len) {
      const step = rk - (last.rk + (last.len - 1) * last.step);
      if (last.len === 1 && (step === 0 || step === 1 || step === 2)) { last.step = step; last.len++; continue; }
      if (last.len > 1 && step === last.step) { last.len++; continue; }
    }
    runs.push({ cp, rk, len: 1, step: 0 });
  }
  const rankData = runs.map((x) => `${x.cp.toString(36)}.${x.rk.toString(36)}.${x.len.toString(36)}.${x.step}`).join(",");
  const expData = [...expansions.entries()].sort((a, b) => a[0] - b[0]).map(([cp, s]) => `${cp.toString(36)}.${s}`).join(",");
  const ignRuns = [];
  for (const cp of ignorable.sort((a, b) => a - b)) {
    const last = ignRuns[ignRuns.length - 1];
    if (last && cp === last[1] + 1) last[1] = cp; else ignRuns.push([cp, cp]);
  }
  const ignData = ignRuns.map(([a, b]) => `${a.toString(36)}.${b.toString(36)}`).join(",");
  const chunk = (s) => s.match(/.{1,100}/g).map((p) => `        "${p}"`).join(" +\n");
  const kt = `package app.pocketkit.engines.data.csv

// Generated by parity/harness/csv-studio/gen-collation-table.mjs from the ICU data in Node (Unicode CLDR root
// collation, en-US). Do not edit by hand.
internal object CollationTable {
    const val MAX_RANK = ${maxRank}
    const val NUMBER_RANK = ${numberRank}
    const val DOLLAR_RANK = ${dollarRank}
    const val SPACE_RANK = ${rank.get(0x20)}

    /** Runs of "codePoint.rank.length.step" in base 36: rank of each character at base strength. */
    const val RANKS =
${chunk(rankData)}

    /** "codePoint.text": characters equal to these ASCII letters or digits at base strength. */
    const val EXPANSIONS =
${chunk(expData)}

    /** "from.to" code point ranges ignored at base strength. */
    const val IGNORABLE =
${chunk(ignData)}
}
`;
  writeFileSync(outPath, kt);
  console.log(`wrote ${outPath}`);
}
