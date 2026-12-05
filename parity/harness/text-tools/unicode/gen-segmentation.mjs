// Derives the Unicode properties that Intl.Segmenter (ICU) uses for grapheme, word and sentence
// boundaries by probing Node's own segmenter for every code point, then writes them to
// segmentation.json. Run: node gen-segmentation.mjs   (about a minute; offline)
//
// Each class is found by behaviour: a code point gets the class whose representative produces the
// same boundaries in a set of short contexts. Flags (Extended_Pictographic, Indic conjunct break)
// are tested directly. Classes that behave identically everywhere (Extend and Format for words) are
// merged on purpose.
import { writeFileSync } from "node:fs";
import { signature, allCodePoints, toRanges, SEP } from "./probe-lib.mjs";

const OUT = new URL("./segmentation.json", import.meta.url);

function boundaryBefore(segmenter, text, offsetFromEnd) {
  // True when there is a boundary `offsetFromEnd` code units before the end of `text`.
  const target = text.length - offsetFromEnd;
  for (const s of segmenter.segment(text)) if (s.index === target) return true;
  return false;
}

function classify(name, segmenter, reps, templates, wordLike, flagFn) {
  const repSig = new Map();
  for (const [k, v] of Object.entries(reps)) {
    const s = signature(segmenter, templates, v.cp, wordLike);
    if (repSig.has(s)) throw new Error(`${name}: ${k} behaves like ${repSig.get(s)}`);
    repSig.set(s, v.id);
  }
  const values = new Int32Array(0x110000);
  const unmatched = new Map();
  for (const cp of allCodePoints()) {
    const s = signature(segmenter, templates, cp, wordLike);
    let id = repSig.get(s);
    if (id === undefined) {
      const l = unmatched.get(s) ?? [];
      l.push(cp);
      unmatched.set(s, l);
      id = 0;
    }
    values[cp] = id | (flagFn ? flagFn(cp, id) : 0);
  }
  for (const [s, l] of unmatched) {
    console.log(`${name} unmatched ${l.length}:`, l.slice(0, 16).map((c) => c.toString(16)).join(" "));
    const parts = s.split("|");
    for (const [k, v] of Object.entries(reps)) {
      const rs = signature(segmenter, templates, v.cp, wordLike).split("|");
      const diff = templates.map((t, i) => (rs[i] !== parts[i] ? `${JSON.stringify(t)} ${parts[i]}/${rs[i]}` : null)).filter(Boolean);
      if (diff.length <= 3) console.log(`   vs ${k}: ${diff.join("; ")}`);
    }
  }
  return values;
}

const ch = (cp) => String.fromCodePoint(cp);

// ---- Grapheme clusters ----
const grapheme = new Intl.Segmenter("en", { granularity: "grapheme" });
const GCB = { Other: 0, CR: 1, LF: 2, Control: 3, Extend: 4, ZWJ: 5, RI: 6, Prepend: 7, SpacingMark: 8, L: 9, V: 10, T: 11, LV: 12, LVT: 13 };
const GCB_FLAG = { ExtPict: 16, InCBConsonant: 32, InCBLinker: 64, InCBExtend: 128 };
{
  const reps = {
    Other: 0x61, CR: 0x0d, LF: 0x0a, Control: 0x01, Extend: 0x0301, ZWJ: 0x200d, RI: 0x1f1e6, Prepend: 0x0600,
    SpacingMark: 0x0903, L: 0x1100, V: 0x1161, T: 0x11a8, LV: 0xac00, LVT: 0xac01,
  };
  const r = Object.fromEntries(Object.entries(reps).map(([k, cp]) => [k, { cp, id: GCB[k] }]));
  r.OtherPictographic = { cp: 0x1f600, id: GCB.Other }; // Other, plus the Extended_Pictographic flag below.
  const templates = ["X"];
  for (const cp of Object.values(reps)) templates.push(ch(cp) + "X", "X" + ch(cp));
  templates.push("\u{1F600}X\u{1F600}", "\u{1F600}X\u200D\u{1F600}", "\u{1F1E6}X\u{1F1E6}");
  const values = classify("grapheme", grapheme, r, templates, false, (cp, id) => {
    const x = ch(cp);
    let f = 0;
    if (/\p{Extended_Pictographic}/u.test(x)) f |= GCB_FLAG.ExtPict; // ICU uses the property as is.
    const noBreakAfterLinker = !boundaryBefore(grapheme, "क्" + x, x.length);
    if (noBreakAfterLinker && ![GCB.Extend, GCB.ZWJ, GCB.SpacingMark].includes(id)) f |= GCB_FLAG.InCBConsonant;
    if (!boundaryBefore(grapheme, "क" + x + "क", 1) && id !== GCB.SpacingMark) f |= GCB_FLAG.InCBLinker;
    else if (!boundaryBefore(grapheme, "क्" + x + "क", 1)) f |= GCB_FLAG.InCBExtend;
    return f;
  });
  var graphemeRanges = toRanges(values);
}

// ---- Words ----
const word = new Intl.Segmenter("en", { granularity: "word" });
const WB = {
  Other: 0, CR: 1, LF: 2, Newline: 3, ExtendFormat: 4, ZWJ: 5, RI: 6, Katakana: 7, Hebrew: 8, ALetter: 9,
  SingleQuote: 10, DoubleQuote: 11, MidNumLet: 12, MidLetter: 13, MidNum: 14, Numeric: 15, ExtendNumLet: 16,
  WSegSpace: 17, HangulSyllable: 18, Ideographic: 19,
};
const WB_FLAG = { ExtPict: 32, Ideographic: 64 };
{
  const reps = {
    Other: 0x21, CR: 0x0d, LF: 0x0a, Newline: 0x0b, ExtendFormat: 0x0301, ZWJ: 0x200d, RI: 0x1f1e6, Katakana: 0x30a2,
    Hebrew: 0x05d0, ALetter: 0x61, SingleQuote: 0x27, DoubleQuote: 0x22, MidNumLet: 0x2e, MidLetter: 0x3a,
    MidNum: 0x2c, Numeric: 0x31, ExtendNumLet: 0x5f, WSegSpace: 0x20, HangulSyllable: 0xac00, Ideographic: 0x17000,
  };
  const r = Object.fromEntries(Object.entries(reps).map(([k, cp]) => [k, { cp, id: WB[k] }]));
  r.OtherPictographic = { cp: 0x1f600, id: WB.Other };
  r.ALetterPictographic = { cp: 0x2139, id: WB.ALetter };
  // Katakana and Han neighbours are left out: ICU hands those runs to its CJK dictionary.
  const ctx = ["a", "1", "א", "_", " ", "!", "\r", "\n", "\v", "́", "‍", "\u{1F1E6}", "가", "\u{17000}"];
  const templates = ["X"];
  for (const c of ctx) templates.push(c + "X", "X" + c);
  templates.push("X\u{1F600}", "a:X", "1,X", "X'", 'X"א', "X:a", "X,1", "aXa", "1X1", "אXא", "\u{1F1E6}X\u{1F1E6}");
  const values = classify("word", word, r, templates, true, null);
  // Extended_Pictographic is used as is by ICU (rule 3c, ZWJ × ExtPict).
  for (const cp of allCodePoints()) if (/\p{Extended_Pictographic}/u.test(ch(cp))) values[cp] |= WB_FLAG.ExtPict;
  // A few combining marks are also Ideographic (U+16FE4): they extend like marks, but a run that
  // starts with one is word-like ($Ideographic $ExFm* {400}).
  for (const cp of allCodePoints()) {
    const x = ch(cp);
    if ((values[cp] & 31) === WB.Other && /\p{Ideographic}/u.test(x) && /\p{Grapheme_Extend}/u.test(x))
      values[cp] = (values[cp] & ~31) | WB.ExtendFormat | WB_FLAG.Ideographic;
  }
  var wordRanges = toRanges(values);
}

// ---- Sentences ----
const sentence = new Intl.Segmenter("en", { granularity: "sentence" });
const SB = {
  Other: 0, CR: 1, LF: 2, Sep: 3, Extend: 4, Format: 5, Sp: 6, Lower: 7, Upper: 8, OLetter: 9, Numeric: 10,
  ATerm: 11, SContinue: 12, STerm: 13, Close: 14,
};
// Extend and Format behave identically for sentences (SB5), so Format is folded into Extend.
{
  const reps = {
    Other: 0x23, CR: 0x0d, LF: 0x0a, Sep: 0x2028, Extend: 0x0301, Sp: 0x20, Lower: 0x61, Upper: 0x41,
    OLetter: 0x05d0, Numeric: 0x31, ATerm: 0x2e, SContinue: 0x2c, STerm: 0x21, Close: 0x29,
  };
  const r = Object.fromEntries(Object.entries(reps).map(([k, cp]) => [k, { cp, id: SB[k] }]));
  const ctx = ["a", "A", "א", "1", ".", "!", ",", ")", " ", "#", "\r", "\n", " ", "́", "­"];
  const templates = ["X"];
  for (const c of ctx) templates.push(c + "X", "X" + c);
  templates.push(
    "Hi. X", "Hi. Xa", "Hi. XA", "Hi.X", "Hi.Xa", "Hi.XA", "a.X", "A.X", "א.X", "X.A", "X. A", "X! A",
    "Hi X A", "Hi X a", "Hi.X A", "Hi!X A", "Hi.)X A", "Hi. X b", "aX. A", "a.­X", "a.X­A", "Hi.X́A",
    "Hi XX A", "Hi. XXa",
  );
  const values = classify("sentence", sentence, r, templates, false, null);
  var sentenceRanges = toRanges(values);
}

writeFileSync(
  OUT,
  JSON.stringify({ unicode: process.versions.unicode, icu: process.versions.icu, GCB, GCB_FLAG, WB, WB_FLAG, SB, graphemeRanges, wordRanges, sentenceRanges }),
);
console.log("grapheme ranges", graphemeRanges.length, "word ranges", wordRanges.length, "sentence ranges", sentenceRanges.length);
void SEP;
