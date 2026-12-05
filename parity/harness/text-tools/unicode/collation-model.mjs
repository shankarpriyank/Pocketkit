// The collation model of collation.json in plain JS, mirroring the Kotlin collator, so the table can be
// checked against Intl.Collator quickly. Used by check-collation.mjs.
import { readFileSync } from "node:fs";

const j = JSON.parse(readFileSync(new URL("./collation.json", import.meta.url)));
const table = new Map(j.entries.map(([cp, l]) => [cp, l]));
const digits = new Map(j.digits);
const han = new Set(j.implicit.map(([cp]) => cp));
const C = j.common;

function cesOf(cp) {
  if (cp >= 0xac00 && cp <= 0xd7a3) {
    const s = cp - 0xac00, l = 0x1100 + Math.floor(s / 588), v = 0x1161 + Math.floor((s % 588) / 28), t = 0x11a7 + (s % 28);
    const out = [...cesOf(l), ...cesOf(v)];
    if (t !== 0x11a7) out.push(...cesOf(t));
    return out;
  }
  const e = table.get(cp);
  if (e) return e;
  if (han.has(cp)) return [[j.hanBase + cp, C, C]];
  return [[j.unassignedBase + cp, C, C]];
}

export function keys(str, numeric) {
  const p = [], s = [], t = [];
  const cps = [...str].map((c) => c.codePointAt(0));
  for (let i = 0; i < cps.length; i++) {
    if (numeric && digits.has(cps[i])) {
      let k = i;
      const ds = [];
      while (k < cps.length && digits.has(cps[k])) ds.push(digits.get(cps[k++]));
      while (ds.length > 1 && ds[0] === 0) ds.shift();
      p.push(j.zeroPrimary, ds.length, ...ds.map((d) => d + 1));
      s.push(C);
      t.push(C);
      i = k - 1;
      continue;
    }
    for (const [a, b, c] of cesOf(cps[i])) {
      if (a) p.push(a);
      if (b) s.push(b);
      if (c) t.push(c);
    }
  }
  return [p, s, t];
}

function cmpSeq(a, b) {
  const n = Math.min(a.length, b.length);
  for (let i = 0; i < n; i++) if (a[i] !== b[i]) return a[i] < b[i] ? -1 : 1;
  return a.length === b.length ? 0 : a.length < b.length ? -1 : 1;
}

export function compare(x, y, { levels = 3, numeric = false } = {}) {
  const kx = keys(x, numeric), ky = keys(y, numeric);
  for (let l = 0; l < levels; l++) {
    const c = cmpSeq(kx[l], ky[l]);
    if (c) return c;
  }
  return 0;
}
