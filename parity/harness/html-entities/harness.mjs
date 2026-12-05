// Writes parity fixtures for the `html-entities` implementation. Offline: no network.
// Run: node parity/harness/html-entities/harness.mjs
import { writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { view, NAMED } from "./reference.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, "..", "..", "fixtures", "html-entities");
mkdirSync(out, { recursive: true });

const long = (seed, n) => {
  let s = "";
  while (s.length < n) s += seed;
  return s.slice(0, n);
};

const encodeInputs = {
  empty: "",
  siteSample: '<p class="note">Café & crème © 2025</p>',
  plain: "Hello world",
  specials: `& < > " '`,
  alreadyEscaped: "&amp; &lt;",
  script: `<script>alert('x' + "y")</script>`,
  latin1: "café crème brûlée ñ ü ß",
  del: "a\u007fb~",
  controls: "\u0000\u0001\t\n\r",
  cjk: "日本語のテキスト",
  emoji: "😀👍🏽 👨‍👩‍👧‍👦 🇮🇳",
  loneHigh: "a\ud800b",
  loneLow: "\udc00z",
  nbsp: "a b",
  maxCodePoint: "\u{10FFFF}",
  typography: "“Quotes” — dashes – ellipsis… €100",
  long: long(`<div class="x">Café & "crème" — 😀</div>\n`, 20000),
};

const decodeInputs = {
  empty: "",
  siteSample: "&lt;p class=&quot;note&quot;&gt;Caf&eacute; &amp; cr&#xE8;me &copy; 2025&lt;/p&gt;",
  plain: "no entities here",
  allNamed: Object.keys(NAMED).map((k) => `&${k};`).join(" "),
  upperNamed: Object.keys(NAMED).map((k) => `&${k.toUpperCase()};`).join(" "),
  mixedCaseNamed: "&Amp; &LT; &Eacute; &EAcute; &NbSp;",
  unknownNamed: "&foo; &hearts2; &a1; &nbsp &amp",
  decimal: "&#65;&#66;&#67; &#233; &#128512; &#0065;",
  hex: "&#x41;&#X42;&#xe9;&#XE9;&#x1F600;&#x0041;",
  zero: "&#0; &#x0;",
  surrogateRefs: "&#xD800;&#xDFFF;&#55357;&#56832;",
  maxRef: "&#x10FFFF; &#1114111;",
  tooBig: "&#x110000; &#1114112; &#99999999999999999999; &#xFFFFFFFFFFFFFFFF;",
  missingSemicolon: "&#65 &#x41 &amp &lt",
  emptyRefs: "&#; &#x; &; &1; &#x;; &#xg;",
  nested: "&amp;lt; &amp;amp;",
  doubleAmp: "&&amp;; &;amp;",
  digitsAfterName: "&frac12; &frac14x; &frac34;",
  rawUnicode: "café 日本 😀 &copy;",
  loneSurrogate: "\ud800&amp;\udc00",
  long: long("&lt;b&gt;Caf&eacute; &amp; &#x1F600; &mdash; &unknown;&lt;/b&gt;\n", 20000),
};

const cases = [];
const add = (name, tool, preset, options, input) => {
  const dir = options.dir ?? preset.dir ?? "encode";
  const r = view(input, dir, options.nonAscii ?? false, options.quotes ?? true);
  cases.push({ name, tool, preset, options, input, expect: r });
};
for (const [k, v] of Object.entries(encodeInputs)) {
  add(`encode/${k}`, "html-entities", { dir: "encode" }, {}, v);
  add(`encode-no-quotes/${k}`, "html-entities", { dir: "encode" }, { quotes: false }, v);
  add(`encode-non-ascii/${k}`, "html-entities", { dir: "encode" }, { nonAscii: true }, v);
  add(`encode-non-ascii-no-quotes/${k}`, "html-entities", { dir: "encode" }, { nonAscii: true, quotes: false }, v);
}
for (const [k, v] of Object.entries(decodeInputs)) {
  add(`decode/${k}`, "html-decode", { dir: "decode" }, {}, v);
  add(`decode-options-ignored/${k}`, "html-decode", { dir: "decode" }, { nonAscii: true, quotes: false }, v);
}
add("switch/encoder-to-decode", "html-entities", { dir: "encode" }, { dir: "decode" }, "&lt;b&gt;");
add("switch/decoder-to-encode", "html-decode", { dir: "decode" }, { dir: "encode" }, "<b>é</b>");
add("default/no-preset", "html-entities", {}, {}, `<a href="x">'hi'</a>`);

writeFileSync(join(out, "text.json"), JSON.stringify({ impl: "html-entities", cases }, null, 1));
console.log(`html-entities: ${cases.length} text cases`);
