// Writes parity/fixtures/text-analyzer/*.json from reference.mjs. Run: node harness.mjs (offline).
import { writeFileSync, mkdirSync } from "node:fs";
import { analyzeText, formatMinutes, formatNumber } from "./reference.mjs";

const OUT = "/Users/priyank/AndroidStudioProjects/Pocketkit/parity/fixtures/text-analyzer/";
mkdirSync(OUT, { recursive: true });

// ICU segments these scripts with dictionaries the port doesn't have; only non-word counts are compared.
const dictionary = /[\p{sc=Han}\p{sc=Hiragana}\p{sc=Katakana}\p{sc=Thai}\p{sc=Lao}\p{sc=Khmer}\p{sc=Myanmar}]/u;

const essay = `The quick brown fox jumps over the lazy dog. It's a sentence that uses every letter!

Writing is thinking. Good writing is clear thinking made visible; it takes time, patience and practice.
Do you count words? Most editors do: they count words, characters, sentences and paragraphs.

“Smart quotes” and apostrophes—like don’t, can’t and won’t—should stay inside their words.
Numbers like 3.14, 1,000 and 2024 count as words too. So do e-mail, co-op and U.S.A. in some tools.`;

const inputs = [
  "", " ", "\n", "\n\n\n", "a", "I", "Hello", "Hello world", "Hello world.", "  padded text  ",
  "One. Two. Three.", "One! Two? Three…", "Mr. Smith went to Washington. He arrived at 3 p.m. today.",
  "e.g. this is fine. U.S.A. is big.", "Line one\nLine two\nLine three", "Line one\r\nLine two\r\nLine three\r\n",
  "Para one.\n\nPara two.\n\n\nPara three.", "Para one.\r\n\r\nPara two.", "Para one.\n \t \nPara two.",
  "tab\tseparated\tvalues and   multiple   spaces", "the the the and and of", "Apple apple APPLE Banana banana cherry",
  "café cafe Café résumé resume naïve", "über Über straße STRASSE", "Ελληνικά κείμενα εδώ. Και άλλη πρόταση.",
  "Русский текст здесь. Ещё одно предложение!", "עברית טקסט כאן. משפט נוסף.", "النص العربي هنا. جملة أخرى؟",
  "नमस्ते दुनिया। यह एक वाक्य है।", "한국어 텍스트입니다. 또 다른 문장!", "😀 emoji 👍🏽 test ❤️ family 👨‍👩‍👧‍👦 flags 🇺🇸🇬🇧",
  "🙂🙂🙂", "#hashtag @mention email@example.com https://example.com/path?q=1", "1 2 3 4 5 100 2024 3.14 1,000",
  "x_y snake_case kebab-case camelCase PascalCase", "don't can't won't it's they're", "don’t can’t won’t",
  "áé combining marks", "zero​width​space", "soft­hyphen and nbsp here",
  "ﬁ ligature ｆｕｌｌ width", "word-word word—word word–word", "(parenthesised) [bracketed] {braced}",
  "\"Quoted.\" Next one. 'Single.' Done", "Ellipsis... and more... end", "UPPER CASE SENTENCE. lower case sentence.",
  "repeat repeat repeat unique words here here", essay, essay.replace(/\n/g, "\r\n"),
  "中文文本测试。这是另一个句子！", "日本語のテキストです。カタカナもある。", "ภาษาไทยง่ายนิดเดียว",
  "Mixed English and 中文 text.", "\uD800 lone surrogate \uDC00 test",
];
// Long text: many paragraphs with varied words.
const words = "alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu xi omicron pi rho sigma tau upsilon phi chi psi omega river mountain forest ocean desert valley city village".split(" ");
let long = "";
let seed = 7;
const rnd = (n) => { seed = (seed * 1103515245 + 12345) & 0x7fffffff; return seed % n; };
for (let p = 0; p < 120; p++) {
  for (let s = 0; s < 6; s++) {
    const len = 4 + rnd(14);
    const ws = Array.from({ length: len }, () => words[rnd(words.length)]);
    ws[0] = ws[0][0].toUpperCase() + ws[0].slice(1);
    long += ws.join(" ") + [".", "!", "?"][rnd(3)] + " ";
  }
  long += "\n\n";
}
inputs.push(long);

const cases = [];
for (const text of inputs) {
  for (const wpm of [238, 50, 1000]) {
    if (wpm !== 238 && text.length > 200) continue;
    cases.push({ text, wpm, dictionary: dictionary.test(text), expected: analyzeText(text, { wpm }) });
  }
}
writeFileSync(OUT + "analyze.json", JSON.stringify({ note: "analyzeText(text, { wpm })", cases }));

const minutes = [0, 0.001, 0.004, 0.0083, 0.5, 0.99, 0.999, 1, 1.004, 1.5, 1.991, 2, 2.25, 10.75, 59.99, 61, 123.456, 1 / 3, 2 / 3, 248 / 238, 248 / 150];
writeFileSync(OUT + "format-minutes.json", JSON.stringify({ cases: minutes.map((m) => ({ minutes: m, expected: formatMinutes(m) })) }));
const numbers = [0, 1, 12, 999, 1000, 1234, 12345.678, 1234567, 0.005, 2.345, 1e21];
writeFileSync(OUT + "format-number.json", JSON.stringify({ cases: numbers.map((n) => ({ value: n, expected: formatNumber(n) })) }));
console.log("text-analyzer fixtures:", cases.length, "analyze,", minutes.length, "minutes,", numbers.length, "numbers");
