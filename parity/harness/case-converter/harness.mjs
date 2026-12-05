// Writes parity/fixtures/case-converter/convert.json. Run: node harness.mjs (offline).
import { writeFileSync, mkdirSync } from "node:fs";
import { CASES, convert } from "./reference.mjs";

const OUT = "/Users/priyank/AndroidStudioProjects/Pocketkit/parity/fixtures/case-converter/";
mkdirSync(OUT, { recursive: true });

const inputs = [
  "", " ", "\n", "hello world", "Hello World", "HELLO WORLD", "hello", "a", "I", "i am here and i think so",
  "the lord of the rings", "a tale of two cities", "war and peace", "THE NASA API and the FBI", "an apple a day",
  "helloWorld", "HelloWorld", "hello_world", "hello-world", "hello.world", "hello/world", "XMLHttpRequest", "getHTTPResponseCode",
  "iPhone 15 Pro", "version2Update", "ABCDef", "aBC", "a1B2C", "user_id", "__private__", "  leading and trailing  ",
  "multiple   spaces\tand\ttabs", "first line\nsecond line\nTHIRD LINE", "crlf line one\r\ncrlf line two\r\n",
  "one. two! three? four", "hello.   world", "what?no space", "  indented start", "it's a dog's life", "rock ’n’ roll don’t",
  "café au lait", "Ünïcödé ßtraße", "ΣΑΣ σας Οδυσσέας", "ǆungla ǅ Ǆ", "İstanbul ıi", "ﬁnance ﬂow", "ŉ ǰ",
  "Москва — столица России", "עברית ABC", "مرحبا world", "नमस्ते दुनिया", "中文 English 日本語", "한국어 텍스트",
  "😀 emoji 👍🏽 family 👨‍👩‍👧 flags 🇺🇸", "𝐁𝐨𝐥𝐝 𝐌𝐚𝐭𝐡", "𐐨𐐩 deseret 𐐀", "école résumé",
  "123 456", "!!!", "---", "1st 2nd 3rd", "x", "X", "xY", "Xy", "of", "The Of And", "per vs via",
  "mixed CASE words with ACRONYMS like URL and ID", "snake_case_to_camel and kebab-case-too",
  "\uD800 lone \uDC00 surrogates",
];
let long = "";
for (let i = 0; i < 400; i++) long += `Line ${i}: The quick brown fox jumps over the lazy dog, said user_${i} via HTTPServer.\n`;
inputs.push(long);

const cases = [];
for (const text of inputs) for (const c of CASES) cases.push({ text, case: c.id, expected: convert(text, c.id) });
writeFileSync(OUT + "convert.json", JSON.stringify({ cases: CASES.map((c) => c.id), fixtures: cases }));
console.log("case-converter fixtures:", cases.length);
