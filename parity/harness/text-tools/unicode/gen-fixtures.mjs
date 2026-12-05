// Fixtures for the Kotlin segmenters and collator: random strings built from every property class,
// with Intl.Segmenter boundaries and Intl.Collator results. Writes parity/fixtures/text-tools/.
// Deterministic (seeded); offline. Run after gen-segmentation.mjs.
import { readFileSync, writeFileSync, mkdirSync } from "node:fs";

const FIXTURES = "/Users/priyank/AndroidStudioProjects/Pocketkit/parity/fixtures/text-tools/";
mkdirSync(FIXTURES, { recursive: true });
const seg = JSON.parse(readFileSync(new URL("./segmentation.json", import.meta.url)));

let seed = 0x5eed;
const rnd = (n) => {
  seed = (Math.imul(seed, 1103515245) + 12345) >>> 0;
  return (seed >>> 8) % n;
};

// Dictionary scripts: ICU segments their words with dictionaries the port doesn't have.
const dictionary = /[\p{sc=Han}\p{sc=Hiragana}\p{sc=Katakana}\p{sc=Thai}\p{sc=Lao}\p{sc=Khmer}\p{sc=Myanmar}\p{sc=Tai_Le}\p{sc=New_Tai_Lue}\p{sc=Tai_Tham}\p{sc=Tai_Viet}\p{Ideographic}ーｰ]/u;

function pools(ranges, mask, skipDictionary) {
  const byClass = new Map();
  for (const [s, e, v] of ranges) {
    const k = v & mask;
    const l = byClass.get(k) ?? [];
    l.push([s, e]);
    byClass.set(k, l);
  }
  const out = [];
  for (const [k, rs] of byClass) {
    const cps = [];
    for (const [s, e] of rs) for (let cp = s; cp <= e && cps.length < 4000; cp++) {
      if (skipDictionary && dictionary.test(String.fromCodePoint(cp))) continue;
      cps.push(cp);
    }
    if (cps.length) out.push({ k, cps });
  }
  return out;
}

const common = [..."aAzZ019 .,;:!?'\"()-_#@\r\n\t  ́‍\u{1F600}\u{1F1FA}\u{1F1F8}éßİΣσςж"].map((c) => c.codePointAt(0));

function randomStrings(classPools, count, maxLen) {
  const out = [];
  for (let i = 0; i < count; i++) {
    const len = 1 + rnd(maxLen);
    let s = "";
    for (let j = 0; j < len; j++) {
      if (rnd(3) === 0) s += String.fromCodePoint(common[rnd(common.length)]);
      else {
        const p = classPools[rnd(classPools.length)];
        s += String.fromCodePoint(p.cps[rnd(p.cps.length)]);
      }
    }
    out.push(s);
  }
  return out;
}

const realistic = [
  "", " ", "Hello world.", "Hello, world! How are you? I'm fine.", "Mr. Smith went to Washington. He arrived at 3 p.m.",
  "e.g. this is fine. U.S.A. is a country. 3.14 is pi.", "Line one\nLine two\r\nLine three\rFour",
  "“Quoted.” Next sentence… And another!? Yes.", "Don’t stop—believe in “smart quotes”. It’s 1,000,000.",
  "👨‍👩‍👧‍👦 family 🇺🇸🇬🇧 flags 👍🏽 thumbs ❤️ heart", "Ça va? Très bien. Ελληνικά κείμενα. Русский текст. עברית טקסט.",
  "नमस्ते दुनिया। क्षत्रिय", "عربي نص ١٢٣٫٤٥ هنا.", "a_b c-d e.f g:h 1,2 3.4 5:6 7'8 \"q\"", "tab\tseparated\tvalues",
  "UPPER lower Title CamelCase snake_case kebab-case", "x́ÿz⃝", "ﾊﾝｶｸ halfwidth ＦＵＬＬ", "e-mail me@ex.com or #tag @user",
  "Wait... what?! (Really.) [Yes.] {OK.}", "He said \"Stop.\" Then left.", "1. First\n2. Second\n\n3. Third", "a. b. c\u0085d",
];

function graphemes(strings) {
  const g = new Intl.Segmenter("en", { granularity: "grapheme" });
  return strings.map((s) => ({ text: s, boundaries: [...g.segment(s)].map((x) => x.index) }));
}
function words(strings) {
  const w = new Intl.Segmenter("en", { granularity: "word" });
  return strings.map((s) => ({ text: s, segments: [...w.segment(s)].map((x) => [x.index, x.isWordLike ? 1 : 0]) }));
}
function sentences(strings) {
  const t = new Intl.Segmenter("en", { granularity: "sentence" });
  return strings.map((s) => ({ text: s, boundaries: [...t.segment(s)].map((x) => x.index) }));
}

const gPools = pools(seg.graphemeRanges, 0xff, false);
const wPools = pools(seg.wordRanges, 0x7f, true);
const sPools = pools(seg.sentenceRanges, 0xff, false);
const realisticWords = realistic.filter((s) => !dictionary.test(s));

writeFileSync(FIXTURES + "graphemes.json", JSON.stringify({ unicode: process.versions.unicode, cases: graphemes([...realistic, ...randomStrings(gPools, 3000, 10)]) }));
writeFileSync(FIXTURES + "words.json", JSON.stringify({ unicode: process.versions.unicode, cases: words([...realisticWords, ...randomStrings(wPools, 4000, 10)]) }));
writeFileSync(FIXTURES + "sentences.json", JSON.stringify({ unicode: process.versions.unicode, cases: sentences([...realistic, ...randomStrings(sPools, 4000, 12)]) }));

// Collation: random words over several alphabets, compared three ways.
const full = new Intl.Collator(undefined), base = new Intl.Collator(undefined, { sensitivity: "base" });
const natural = new Intl.Collator(undefined, { numeric: true, sensitivity: "base" });
const alphabets = [
  "abcdefghijklmnopqrstuvwxyz0123456789'’.,:_- ABCXYZ",
  "aàáâãäåæbcçdðeèéêëfghiìíîïjklłmnñoòóôõöøœpqrsßtþuùúûüvwxyýÿzĳŀ0129'’-ABÉ",
  "aбвгдеёжзиαβγδεאבגابت١٢٣123한국어😀🇺🇸!?#$%&*()[]ﬁ½①ｆ",
  "file1 file2 file10 file02 a1b a01b x9 x10 v1.2 v1.10 00 0",
];
const pairs = [];
for (let i = 0; i < 6000; i++) {
  const chars = [...alphabets[i % alphabets.length]];
  const word = () => Array.from({ length: 1 + rnd(7) }, () => chars[rnd(chars.length)]).join("");
  const a = word(), b = word();
  pairs.push([a, b, Math.sign(full.compare(a, b)), Math.sign(base.compare(a, b)), Math.sign(natural.compare(a, b))]);
}
writeFileSync(FIXTURES + "collation.json", JSON.stringify({ icu: process.versions.icu, note: "[a, b, localeCompare, base, numeric+base]", pairs }));
console.log("fixtures written", { gPools: gPools.length, wPools: wPools.length, sPools: sPools.length });
