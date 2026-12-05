// Shared helpers for deriving Unicode segmentation properties from Node's own ICU (Intl.Segmenter),
// so the Kotlin tables reproduce exactly what the site's browser ICU does. Offline; no network.

export const SEP = " "; // A hard break for every granularity (Control / Newline / Sep).

export function* allCodePoints() {
  for (let cp = 0; cp < 0x110000; cp++) {
    if (cp >= 0xd800 && cp <= 0xdfff) continue;
    yield cp;
  }
}

/**
 * Probes one code point against a list of templates (strings with "X" standing for the code point).
 * Templates are joined with SEP and segmented once. Returns a signature string: for each template,
 * the internal boundary offsets (and, for words, the word-like flags).
 */
export function signature(segmenter, templates, cp, wordLike = false) {
  const x = String.fromCodePoint(cp);
  const parts = templates.map((t) => t.replaceAll("X", x));
  const text = parts.join(SEP);
  const starts = [];
  let pos = 0;
  for (const p of parts) {
    starts.push([pos, pos + p.length]);
    pos += p.length + SEP.length;
  }
  const bounds = new Set();
  const flags = new Map();
  for (const s of segmenter.segment(text)) {
    bounds.add(s.index);
    if (wordLike) flags.set(s.index, s.isWordLike ? 1 : 0);
  }
  const out = [];
  for (const [a, b] of starts) {
    // Offsets are counted in code points, so supplementary characters compare equal to BMP ones.
    let sig = "";
    let index = 0;
    for (let i = a; i < b; ) {
      if (i > a && bounds.has(i)) sig += index.toString(36);
      const c = text.codePointAt(i);
      i += c > 0xffff ? 2 : 1;
      index++;
    }
    if (wordLike) {
      sig += ":";
      for (let i = a; i < b; i++) if (flags.has(i)) sig += flags.get(i);
    }
    out.push(sig);
  }
  return out.join("|");
}

/** Turns a per-code-point value array into [start, end, value] ranges, skipping value 0. */
export function toRanges(values) {
  const ranges = [];
  let start = -1;
  let cur = 0;
  for (let cp = 0; cp <= 0x110000; cp++) {
    const v = cp < 0x110000 ? values[cp] : -1;
    if (v !== cur) {
      if (cur !== 0 && start >= 0) ranges.push([start, cp - 1, cur]);
      start = cp;
      cur = v;
    }
  }
  return ranges;
}
