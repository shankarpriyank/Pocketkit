// Writes parity fixtures for the `base64` implementation. Offline: no network.
// Run: node parity/harness/base64/harness.mjs
import { writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { textTab, formatBytes, sniffSignature, encodeText } from "./reference.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, "..", "..", "fixtures", "base64");
mkdirSync(out, { recursive: true });

const b64 = (bytes) => Buffer.from(bytes).toString("base64");
const long = (seed, n) => {
  let s = "";
  while (s.length < n) s += seed;
  return s.slice(0, n);
};

// ---- text inputs to encode ----
const texts = {
  empty: "",
  hello: "Hello, World!",
  one: "a",
  two: "ab",
  three: "abc",
  four: "abcd",
  plusSlash: ">>>???",
  plusSlash2: "ûÿþ",
  latin1: "café crème brûlée",
  cjk: "日本語のテキスト",
  arabic: "مرحبا بالعالم",
  emoji: "😀👍🏽 family 👨‍👩‍👧‍👦 flags 🇮🇳",
  controls: "\u0000\u0001\u001f\u007f",
  newlines: "line one\nline two\r\n\ttabbed",
  spaces: "   ",
  loneHigh: "\ud800",
  loneLow: "a\udc00b",
  reversedPair: "\udc00\ud800",
  bomText: "﻿BOM first",
  nbsp: "a b",
  maxCodePoint: "\u{10FFFF}",
  json: '{"name":"Pocketkit","ok":true,"n":[1,2,3]}',
  url: "https://example.com/path?q=café&x=1#frag",
  longAscii: long("The quick brown fox jumps over the lazy dog. ", 30000),
  longUnicode: long("Grüße, 世界! 🚀 ", 12000),
};

// ---- Base64 inputs to decode ----
const bytes = {
  png: [137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82],
  jpeg: [255, 216, 255, 224, 0, 16, 74, 70, 73, 70],
  gif: [...Buffer.from("GIF89a"), 1, 0, 1, 0, 128, 255],
  webp: [...Buffer.from("RIFF"), 0x24, 0, 0, 0, ...Buffer.from("WEBPVP8 "), 0xff],
  pdfBinary: [...Buffer.from("%PDF-1.7\n%"), 0xe2, 0xe3, 0xcf, 0xd3],
  zip: [80, 75, 3, 4, 20, 0, 0, 0, 8, 0, 0xff, 0xfe],
  ff: [0xff],
  cont: [0x80],
  overlong: [0xc0, 0x80],
  surrogate: [0xed, 0xa0, 0x80],
  tooBig: [0xf4, 0x90, 0x80, 0x80],
  truncated: [0xe2, 0x82],
  mixed: [...Buffer.from("ok "), 0xc3, 0x28, ...Buffer.from(" end")],
  bomHello: [0xef, 0xbb, 0xbf, ...Buffer.from("Hello")],
  doubleBom: [0xef, 0xbb, 0xbf, 0xef, 0xbb, 0xbf, 0x41],
  nul: [0x00, 0x41, 0x00],
  mp3: [255, 0xfb, 0x90, 0x64, 0x00],
  ico: [0, 0, 1, 0, 1, 0, 0xff],
  heic: [0, 0, 0, 0x18, ...Buffer.from("ftypheic"), 0xff],
  mp4: [0, 0, 0, 0x18, ...Buffer.from("ftypisom"), 0xff],
  oneK: new Array(1024).fill(0xff),
  belowK: new Array(1023).fill(0xfe),
  kb15: new Array(1536).fill(0xff),
  kb100: new Array(102400).fill(0xff),
};

const decodeInputs = {
  empty: "",
  hello: "SGVsbG8=",
  helloNoPad: "SGVsbG8",
  helloExtraPad: "SGVsbG8===",
  helloSpaces: "SGVs bG8=\n",
  helloTrim: "  SGVsbG8=  ",
  helloTab: "SGV\tsbG8=",
  helloNbsp: "SGVs bG8=",
  helloIdeographic: "　SGVsbG8=　",
  helloLineSep: "SGVs bG8= ",
  helloBomTrim: "﻿SGVsbG8=",
  helloVt: "SGVs\u000bbG8=\f",
  nelInvalid: "SGVs\u0085bG8=",
  zwspInvalid: "SGVs​bG8=",
  fsInvalid: "SGVs\u001cbG8=",
  mongolianInvalid: "SGVs᠎bG8=",
  dataUrl: "data:text/plain;base64,SGVsbG8=",
  dataUrlBare: "data:,SGVsbG8=",
  dataUrlCharset: "data:text/plain;charset=utf-8;base64,Y2Fmw6k=",
  dataUrlNotBase64: "data:text/plain,hello",
  dataUrlUpper: "DATA:text/plain;base64,SGVsbG8=",
  dataUrlPng: "data:image/png;base64," + b64(bytes.png),
  dataUrlUnknownBinary: "data:application/x-thing;base64," + b64(bytes.ff),
  dataUrlBinaryNoMime: "data:;base64," + b64(bytes.ff),
  bang: "SGVsbG8!",
  star: "SGVs*bG8",
  accent: "héllo",
  emojiInside: "SGVs😀",
  dot: "SGVs.bG8=",
  middlePad: "SGVs=bG8=",
  padOnly: "=",
  padFour: "====",
  truncated5: "SGVsb",
  oneChar: "A",
  twoChars: "QQ",
  threeChars: "QUI",
  nonZeroTrailingBits: "QR==",
  nonZeroTrailingBits2: "QUJ=",
  urlSafe: "-_-_",
  urlSafeMixed: "+/-_",
  whitespaceOnly: "   \n\t ",
  mimeWrapped: b64(Buffer.from(texts.longAscii.slice(0, 600))).replace(/(.{76})/g, "$1\r\n"),
};
for (const [k, v] of Object.entries(bytes)) decodeInputs["bytes_" + k] = b64(v);
for (const [k, v] of Object.entries(texts)) {
  decodeInputs["roundtrip_" + k] = encodeText(v, false);
  decodeInputs["roundtripUrl_" + k] = encodeText(v, true);
}

// ---- cases ----
const cases = [];
const add = (name, tool, preset, options, input) => {
  const r = textTab(input, options.dir ?? preset.dir ?? "encode", options.urlSafe ?? false);
  cases.push({ name, tool, preset, options, input, expect: r });
};

for (const [k, v] of Object.entries(texts)) {
  add(`encode/${k}`, "base64", { dir: "encode" }, {}, v);
  add(`encode-urlsafe/${k}`, "base64", { dir: "encode" }, { urlSafe: true }, v);
  add(`image-to-base64-text/${k}`, "image-to-base64", { tab: "file" }, {}, v);
}
for (const [k, v] of Object.entries(decodeInputs)) {
  add(`decode/${k}`, "base64-decode", { dir: "decode" }, {}, v);
}
// Direction switched by the person, against the preset, and the URL-safe switch ignored when decoding.
add("switch/base64-to-decode", "base64", { dir: "encode" }, { dir: "decode" }, "SGVsbG8=");
add("switch/decode-to-encode", "base64-decode", { dir: "decode" }, { dir: "encode" }, "Hello");
add("switch/decode-to-encode-urlsafe", "base64-decode", { dir: "decode" }, { dir: "encode", urlSafe: true }, ">>>???");
add("switch/urlsafe-ignored-on-decode", "base64-decode", { dir: "decode" }, { urlSafe: true }, "Pj4-Pz8_");
// No preset at all: the text-selection menu runs "Base64 encode" with default options.
add("default/no-preset", "base64", {}, {}, "Hello, World!");
add("default/no-preset-unicode", "base64", {}, {}, "Grüße 😀");

writeFileSync(join(out, "text.json"), JSON.stringify({ impl: "base64", cases }, null, 1));

// ---- helpers, directly ----
const sizes = [0, 1, 512, 1023, 1024, 1025, 1536, 10239, 10240, 102399, 102400, 102401, 1048575, 1048576,
  1572864, 104857600, 1073741824, 1099511627776, 1125899906842624, 52428, 1048064, 999999];
writeFileSync(join(out, "format-bytes.json"),
  JSON.stringify({ cases: sizes.map((n) => ({ bytes: n, expect: formatBytes(n) })) }, null, 1));

const sniffInputs = [
  ...Object.values(bytes).filter((b) => b.length < 64),
  [], [255], [255, 0xe0], [255, 0xe2], [66], [66, 77], [73, 73, 42, 0], [77, 77, 0, 42], [0, 1, 0, 0],
  [...Buffer.from("true")], [...Buffer.from("OTTO")], [...Buffer.from("wOFF")], [...Buffer.from("wOF2")],
  [80, 75, 5, 6], [...Buffer.from("ID3")], [...Buffer.from("RIFF"), 0, 0, 0, 0, ...Buffer.from("WAVE")],
  [...Buffer.from("fLaC")], [...Buffer.from("OggS")], [0, 0, 0, 0, ...Buffer.from("ftypavif")],
  [0, 0, 0, 0, ...Buffer.from("ftypM4A ")], [0, 0, 0, 0, ...Buffer.from("ftypqt  ")], [26, 69, 223, 163],
  [...Buffer.from("RIFF"), 0, 0, 0, 0, ...Buffer.from("AVI ")], [...Buffer.from("%PDF-")],
  [...Buffer.from("%PDF-x.y")], [...Buffer.from("GIF87a")], [...Buffer.from("RIFF"), 0, 0, 0, 0, ...Buffer.from("WEB")],
];
writeFileSync(join(out, "sniff.json"),
  JSON.stringify({
    cases: sniffInputs.map((b) => ({
      hex: Buffer.from(b).toString("hex"),
      expect: sniffSignature(Uint8Array.from(b))?.mime ?? null,
    })),
  }, null, 1));

console.log(`base64: ${cases.length} text cases, ${sizes.length} formatBytes cases, ${sniffInputs.length} sniff cases`);
