// Derives a collation-element table from Node's own ICU collator (Intl.Collator, root/en rules),
// so the Kotlin collator orders words and lines the way the site's localeCompare and
// Intl.Collator({ sensitivity: "base", numeric }) do. Writes collation.json. Offline.
//
// Model (a simplified UCA):
//  - Every character maps to a list of collation elements [primary, secondary, tertiary].
//  - Canonically decomposable characters map to the elements of their NFD form.
//  - Primaries are the rank of each "single" base-equal group in ICU's sort order. Characters that
//    sort as several primaries (æ = a+e, ß = s+s, ﬁ = f+i, ½ = 1⁄2) are found by binary search.
//  - Secondary/tertiary weights are ranks inside a group (accents, then case and width variants),
//    and combining marks get secondary ranks of their own.
//  - Unified ideographs, Hangul syllables (via jamo) and unassigned code points use implicit weights.
import { writeFileSync } from "node:fs";
import { allCodePoints } from "./probe-lib.mjs";

const full = new Intl.Collator(undefined);
const accent = new Intl.Collator(undefined, { sensitivity: "accent" });
const base = new Intl.Collator(undefined, { sensitivity: "base" });
const COMMON = 0x20;
const MAX = "￿"; // ICU gives U+FFFF the highest primary.

const assigned = /^\p{Assigned}$/u;
const excluded = /^[\p{Cs}\p{Co}\p{Unified_Ideograph}]$/u;
const atomic = [];
const decomposable = [];
for (const cp of allCodePoints()) {
  if (cp >= 0xac00 && cp <= 0xd7a3) continue; // Hangul syllables: decomposed to jamo at run time.
  if (cp === 0xfffe || cp === 0xffff) continue;
  const x = String.fromCodePoint(cp);
  if (!assigned.test(x) || excluded.test(x)) continue;
  const nfd = x.normalize("NFD");
  if (nfd !== x) decomposable.push([cp, nfd]);
  else atomic.push(x);
}

const ignorable = [];
const marks = [];
const primaries = [];
for (const x of atomic) {
  if (full.compare(x, "") === 0) ignorable.push(x);
  else if (base.compare(x, "") === 0) marks.push(x);
  else primaries.push(x);
}

// Primary groups in ICU order.
primaries.sort((a, b) => base.compare(a, b) || full.compare(a, b));
const groups = [];
for (const x of primaries) {
  const g = groups[groups.length - 1];
  if (g && base.compare(g.rep, x) === 0) g.members.push(x);
  else groups.push({ rep: x, members: [x] });
}

// Split groups into single primaries and expansions.
const singles = [];
for (const g of groups) {
  const h = singles[singles.length - 1];
  g.expansion = !!h && base.compare(h.rep, g.rep) < 0 && base.compare(h.rep + MAX, g.rep) > 0;
  if (!g.expansion) {
    g.primary = singles.length + 1;
    singles.push(g);
  }
}
const singlesByOldPrimary = new Map(singles.map((g) => [g.primary, g]));
const hanProbe = "一";
let tail = 0;
for (const g of singles) if (base.compare(g.rep, hanProbe) > 0) { g.afterImplicit = true; tail++; }

function expand(target) {
  const parts = [];
  let prefix = "";
  for (let depth = 0; depth < 6; depth++) {
    let lo = 0, hi = singles.length - 1, best = -1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (base.compare(prefix + singles[mid].rep, target) <= 0) { best = mid; lo = mid + 1; } else hi = mid - 1;
    }
    if (best < 0) return null;
    const s = singles[best];
    const c = base.compare(prefix + s.rep, target);
    parts.push(s);
    if (c === 0) return parts;
    if (base.compare(target, prefix + s.rep + MAX) >= 0) return null;
    prefix += s.rep;
  }
  return null;
}

// Secondary ranks of combining marks, measured on "a" + mark.
marks.sort((a, b) => accent.compare("a" + a, "a" + b) || full.compare("a" + a, "a" + b));
const markCe = new Map();
{
  let sRank = 0, tRank = 0, prev = "a";
  // Rank 0 is "no secondary difference from a".
  for (const m of marks) {
    const s = "a" + m;
    if (accent.compare(prev, s) !== 0) { sRank++; tRank = 0; }
    else if (full.compare(prev, s) !== 0) tRank++;
    prev = s;
    markCe.set(m, [0, sRank === 0 ? 0 : COMMON + sRank, sRank === 0 && tRank === 0 ? 0 : COMMON + tRank]);
  }
  var markRanks = sRank;
}
const GROUP_SECONDARY_BASE = COMMON + markRanks + 1;

const ces = new Map(); // character -> list of [p, s, t]
for (const x of ignorable) ces.set(x, []);
for (const [m, ce] of markCe) ces.set(m, [ce]);
let failedExpansions = [];
for (const g of groups) {
  // Order members by accent, then by everything else.
  g.members.sort((a, b) => accent.compare(a, b) || full.compare(a, b));
  let sRank = 0, tRank = 0, prev = g.members[0];
  for (const x of g.members) {
    if (accent.compare(prev, x) !== 0) { sRank++; tRank = 0; }
    else if (full.compare(prev, x) !== 0) tRank++;
    prev = x;
    const sec = sRank === 0 ? COMMON : GROUP_SECONDARY_BASE + sRank;
    const ter = COMMON + tRank;
    if (!g.expansion) {
      ces.set(x, [[g.primary, sec, ter]]);
    } else {
      const parts = expand(x);
      if (!parts) { failedExpansions.push(x); continue; }
      const list = parts.map((p) => [p.primary, COMMON, COMMON]);
      const plain = parts.map((p) => p.rep).join("");
      const a = accent.compare(x, plain);
      if (a !== 0) list[0][1] = a > 0 ? GROUP_SECONDARY_BASE + 1 + sRank : COMMON - 1;
      else {
        const f = full.compare(x, plain);
        if (f !== 0) list[0][2] = f > 0 ? COMMON + 1 + tRank : COMMON - 1;
      }
      ces.set(x, list);
    }
  }
}
// Implicit primaries, shared with the Kotlin collator: explicit ranks, then unified ideographs by
// code point (ICU actually orders Han radical-stroke; not reproduced), then the few explicit
// characters ICU sorts after Han (radicals, U+FFFD), then unassigned and private-use code points.
export const HAN_BASE = 100000, TAIL_BASE = 400000, UNASSIGNED_BASE = 500000;
{
  let i = 0;
  for (const g of singles) if (g.afterImplicit) g.primary = TAIL_BASE + i++;
}
for (const [x, list] of ces) {
  for (const ce of list) {
    if (ce[0] === 0) continue;
    const g = singlesByOldPrimary.get(ce[0]);
    if (g) ce[0] = g.primary;
  }
}
for (const [cp, nfd] of decomposable) {
  const list = [];
  let ok = true;
  for (const c of nfd) {
    const e = ces.get(c);
    if (e) list.push(...e.map((v) => [...v]));
    else if (/^\p{Unified_Ideograph}$/u.test(c)) list.push([HAN_BASE + c.codePointAt(0), COMMON, COMMON]);
    else { ok = false; break; }
  }
  if (ok) ces.set(String.fromCodePoint(cp), list);
}

// Digit values for numeric collation (decimal digits, any script).
const digits = [];
for (const cp of allCodePoints()) {
  const x = String.fromCodePoint(cp);
  if (!/^\p{Nd}$/u.test(x)) continue;
  for (let d = 0; d <= 9; d++) if (base.compare(x, String(d)) === 0) { digits.push([cp, d]); break; }
}

// Implicit weight groups: 1 = core unified ideographs, 2 = other unified ideographs.
const implicit = [];
for (const cp of allCodePoints()) {
  const x = String.fromCodePoint(cp);
  if (!/^\p{Unified_Ideograph}$/u.test(x)) continue;
  const core = (cp >= 0x4e00 && cp <= 0x9fff) || (cp >= 0xf900 && cp <= 0xfaff);
  implicit.push([cp, core ? 1 : 2]);
}

const entries = [...ces.entries()].map(([x, l]) => [x.codePointAt(0), l]).sort((a, b) => a[0] - b[0]);
writeFileSync(
  new URL("./collation.json", import.meta.url),
  JSON.stringify({
    unicode: process.versions.unicode, icu: process.versions.icu, common: COMMON,
    hanBase: HAN_BASE, tailBase: TAIL_BASE, unassignedBase: UNASSIGNED_BASE,
    primaryCount: singles.length, tailCount: tail, zeroPrimary: singles.find((g) => g.rep === "0").primary,
    entries, digits, implicit,
  }),
);
console.log({ atomic: atomic.length, decomposable: decomposable.length, ignorable: ignorable.length, marks: marks.length,
  groups: groups.length, singles: singles.length, expansions: groups.length - singles.length, failed: failedExpansions.length,
  failedSample: failedExpansions.slice(0, 20).map((x) => x.codePointAt(0).toString(16)), tail, markRanks });
