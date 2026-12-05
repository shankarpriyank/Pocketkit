// Writes parity fixtures for the `qr-generator` implementation (qr-generator, wifi-qr, vcard-qr).
// Run from anywhere: `node parity/harness/qr-generator/harness.mjs`
// Offline: no network. PRIVATE: derived from the unlicensed Jellykit mirror; never publish.
//
// Two references are used:
//   - the site's ORIGINAL chunk (0efbqj_birxh9.js from the local mirror), loaded with `vm`, for
//     everything the site itself can compute: makeQr, qrPayload, describePayload, drawQr, safeColor;
//   - reference.mjs, a readable transcription of the same code with two test hooks (forced mask,
//     reported mask), for library-level cases the site never reaches: Numeric and Alphanumeric
//     segments, several segments, a forced version, a forced mask.
// Before writing anything the harness checks that the transcription produces the same matrices
// as the original for every site-level case, so both kinds of fixtures describe the same encoder.
//
// Fixtures (parity/fixtures/qr-generator/):
//   site.json       makeQr(text, level): version, size, mask, UTF-8 byte count, matrix rows
//   library.json    qrcode(version, level) + addData(segments) + make(mask?): version, size, mask, rows
//   payload.json    qrPayload(kind, fields) and describePayload(payload)
//   describe.json   describePayload(text) for odd strings
//   component.json  the tool's derived state: payload, error or status line, matrix rows
//   style.json      lowContrast(fg, bg), safeColor(value, fallback), drawQr canvas operations

import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import vm from "node:vm";
import * as ref from "./reference.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const outDir = join(here, "..", "..", "fixtures", "qr-generator");
mkdirSync(outDir, { recursive: true });

// ---- load the site's original chunk ----
const chunkPath = join(homedir(), "Projects", "jellykit-local", "site", "_next", "static", "chunks", "0efbqj_birxh9.js");
const sandbox = { TURBOPACK: [], unescape, encodeURIComponent, TextEncoder, URLSearchParams, Math, Array, Error };
sandbox.globalThis = sandbox;
vm.runInNewContext(readFileSync(chunkPath, "utf8"), sandbox, { filename: "0efbqj_birxh9.js" });
const factories = {};
{
  let pending = [];
  for (const item of sandbox.TURBOPACK[0].slice(1)) {
    if (typeof item === "number") pending.push(item);
    else {
      for (const id of pending) factories[id] = item;
      pending = [];
    }
  }
}
const moduleExports = {};
function requireModule(id) {
  if (moduleExports[id]) return moduleExports[id];
  if (!factories[id]) throw new Error(`module ${id} is not in this chunk`);
  moduleExports[id] = {};
  factories[id]({
    i: requireModule,
    s(list, target = id) {
      const out = (moduleExports[target] ??= {});
      for (let k = 0; k < list.length; k += 3) out[list[k]] = list[k + 2];
    },
  });
  return moduleExports[id];
}
const site = requireModule(522394);
const barcode = requireModule(153626);
for (const name of ["makeQr", "qrPayload", "describePayload", "drawQr", "QrTooLongError"])
  if (!site[name]) throw new Error(`missing site export ${name}`);

// ---- helpers ----
const LEVELS = ["L", "M", "Q", "H"];
const utf8Length = (s) => new TextEncoder().encode(s).length;
const rowsOf = (m) => {
  const rows = [];
  for (let r = 0; r < m.size; r++) {
    let line = "";
    for (let c = 0; c < m.size; c++) line += m.dark(r, c) ? "1" : "0";
    rows.push(line);
  }
  return rows;
};
const write = (name, cases, note) => {
  writeFileSync(join(outDir, name), JSON.stringify({ note, count: cases.length, cases }, null, 1) + "\n");
  console.log(`${name}: ${cases.length} cases`);
};

// Deterministic generator for "random" inputs (xorshift32), so fixtures are stable between runs.
let seed = 0x9e3779b9;
const rand = () => {
  seed ^= seed << 13;
  seed >>>= 0;
  seed ^= seed >>> 17;
  seed ^= seed << 5;
  seed >>>= 0;
  return seed / 4294967296;
};
const pick = (list) => list[Math.floor(rand() * list.length)];

// Byte-mode capacity of a version at a level, from the library's own tables.
function dataCodewords(version, level) {
  const row = ref.RS_BLOCK_TABLE[(version - 1) * 4 + { L: 0, M: 1, Q: 2, H: 3 }[level]];
  let total = 0;
  for (let i = 0; i < row.length; i += 3) total += row[i] * row[i + 2];
  return total;
}
function capacity(version, level, mode) {
  const bits = 8 * dataCodewords(version, level) - 4 - ref.QRUtil.getLengthInBits({ Numeric: 1, Alphanumeric: 2, Byte: 4 }[mode], version);
  if (mode === "Byte") return Math.floor(bits / 8);
  if (mode === "Alphanumeric") return Math.floor(bits / 11) * 2 + (bits % 11 >= 6 ? 1 : 0);
  return Math.floor(bits / 10) * 3 + (bits % 10 >= 7 ? 2 : bits % 10 >= 4 ? 1 : 0);
}
const filler = (prefix, length, alphabet) => {
  let s = prefix;
  let i = 0;
  while (s.length < length) s += alphabet[i++ % alphabet.length];
  return s.slice(0, length);
};

// ---- site.json: makeQr over many texts and every level ----
const siteTexts = [
  "https://example.com",
  "Everything runs in your browser.",
  "",
  " ",
  "0",
  "1234567890",
  "01234567890123456789",
  "HELLO WORLD",
  "hello world",
  "AC-42 $%*+-./:",
  "Ünïcödé",
  "Grüße aus Köln",
  "日本語のテキスト",
  "😀🎉👍",
  "👨‍👩‍👧‍👦",
  "e\u0301",
  "مرحبا بالعالم",
  "a\nb\r\nc\td",
  "\u0000\u0001\u007f",
  "\u00ff\u0100€",
  "\ufeffBOM",
  "WIFI:T:WPA;S:Home Wi-Fi;P:;;",
  "BEGIN:VCARD\nVERSION:3.0\nN:Lovelace;Ada;;;\nFN:Ada Lovelace\nTEL;TYPE=CELL:+1 415 555 0100\nURL:https://example.com\nEND:VCARD",
  "mailto:ada@example.com?subject=Hello%20there",
  "tel:+14155550100",
  "SMSTO:+14155550100:See you at 6",
  "geo:51.5007,-0.1246",
  "https://www.example.com/products/item?id=12345&ref=newsletter&utm_source=qr#details",
  "\ud83d", // lone surrogate: encodeURIComponent throws URIError
  "ok\udc00ok",
];
const siteCases = [];
const siteCase = (text, level, label) => {
  let expect;
  try {
    const m = site.makeQr(text, level);
    const r = ref.makeQr(text, level);
    const rows = rowsOf(m);
    if (JSON.stringify(rows) !== JSON.stringify(rowsOf(r)) || r.version !== m.version)
      throw new Error(`reference differs from the site for ${JSON.stringify(text)} ${level}`);
    expect = { version: m.version, size: m.size, mask: r.mask, bytes: utf8Length(text), rows };
  } catch (e) {
    if (e instanceof Error && e.message.startsWith("reference differs")) throw e;
    // The site's QrTooLongError lives in the vm realm; compare by name.
    const kind = e?.constructor?.name === "URIError" ? "URIError" : e instanceof site.QrTooLongError ? "QrTooLongError" : String(e);
    let refKind;
    try {
      ref.makeQr(text, level);
      refKind = "none";
    } catch (r) {
      refKind = r instanceof URIError ? "URIError" : r instanceof ref.QrTooLongError ? "QrTooLongError" : String(r);
    }
    if (refKind !== kind) throw new Error(`reference error ${refKind} differs from site error ${kind}`);
    expect = { error: kind, message: kind === "QrTooLongError" ? e.message : null };
  }
  siteCases.push({ label, text, level, expect });
};
for (const text of siteTexts) for (const level of LEVELS) siteCase(text, level, "text");

// Version boundaries for byte mode: the longest text that fits a version, and one byte more.
const urlAlphabet = "abcdefghijklmnopqrstuvwxyz0123456789-_/";
for (const level of LEVELS)
  for (const version of [1, 2, 5, 6, 7, 9, 10, 15, 20, 26, 27, 33, 39, 40]) {
    const cap = capacity(version, level, "Byte");
    siteCase(filler("https://example.com/", cap, urlAlphabet), level, `byte capacity v${version}`);
    siteCase(filler("https://example.com/", cap + 1, urlAlphabet), level, `byte capacity v${version} + 1`);
  }
// Multi-byte characters crossing a boundary: 4-byte emoji and 3-byte CJK.
for (const level of LEVELS) {
  const cap1 = capacity(1, level, "Byte");
  siteCase("😀".repeat(Math.floor(cap1 / 4)), level, "emoji at v1 capacity");
  siteCase("😀".repeat(Math.floor(cap1 / 4) + 1), level, "emoji past v1 capacity");
  const cap7 = capacity(7, level, "Byte");
  siteCase("語".repeat(Math.floor(cap7 / 3)), level, "CJK at v7 capacity");
  siteCase("語".repeat(Math.floor(cap7 / 3)) + "é", level, "CJK past v7 capacity");
}
// Pseudo-random texts from mixed alphabets.
const alphabets = [
  "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 .,;:!?-_/",
  "0123456789",
  "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 $%*+-./:",
  "àéîõüßçñøåæœ¡¿«»",
  "日本語中文한국어",
  "😀🎉👍🚀❤️🔥",
];
for (let i = 0; i < 60; i++) {
  const alphabet = [...pick(alphabets)];
  const length = 1 + Math.floor(rand() * rand() * 400);
  let text = "";
  for (let k = 0; k < length; k++) text += pick(alphabet);
  siteCase(text, pick(LEVELS), "random");
}
write("site.json", siteCases, "makeQr(text, level) from the site's own chunk. Byte mode, auto version, best mask. rows: '1' is dark. error: URIError (lone surrogate) or QrTooLongError.");

// ---- library.json: the bundled library with segments, forced version and forced mask ----
const libraryCases = [];
const libraryCase = (label, segments, level, version = 0, mask = null) => {
  const qr = ref.qrcode(version, level);
  let expect;
  try {
    for (const s of segments) qr.addData(s.mode === "Byte" ? unescape(encodeURIComponent(s.data)) : s.data, s.mode);
    qr.make(mask === null ? undefined : mask);
    const m = { size: qr.getModuleCount(), dark: (r, c) => qr.isDark(r, c) };
    expect = { version: qr.getTypeNumber(), size: m.size, mask: qr.getMaskPattern(), rows: rowsOf(m) };
  } catch (e) {
    expect = { error: String(e) };
  }
  libraryCases.push({ label, segments, level, version, mask, expect });
};
// Cross-check: the library path with one UTF-8 byte segment equals the site's makeQr.
for (const text of ["https://example.com", "Pocketkit", "😀"]) {
  for (const level of LEVELS) {
    const a = rowsOf(site.makeQr(text, level));
    const qr = ref.qrcode(0, level);
    qr.addData(unescape(encodeURIComponent(text)), "Byte");
    qr.make();
    if (JSON.stringify(a) !== JSON.stringify(rowsOf({ size: qr.getModuleCount(), dark: qr.isDark }))) throw new Error("library path differs");
  }
}
// Numeric and alphanumeric segments, short and at capacity.
for (const level of LEVELS) {
  for (const data of ["0", "7", "42", "123", "0123456789", "000000", "99999999999"]) libraryCase("numeric", [{ mode: "Numeric", data }], level);
  for (const data of ["A", "HELLO WORLD", "AC-42", "$%*+-./: ", "HTTPS://EXAMPLE.COM/ABC"]) libraryCase("alphanumeric", [{ mode: "Alphanumeric", data }], level);
  for (const version of [1, 9, 10, 26, 27, 40]) {
    const capN = capacity(version, level, "Numeric");
    libraryCase(`numeric capacity v${version}`, [{ mode: "Numeric", data: filler("", capN, "3141592653589793238462643383279502884197") }], level);
    libraryCase(`numeric capacity v${version} + 1`, [{ mode: "Numeric", data: filler("", capN + 1, "3141592653589793238462643383279502884197") }], level);
    const capA = capacity(version, level, "Alphanumeric");
    libraryCase(`alphanumeric capacity v${version}`, [{ mode: "Alphanumeric", data: filler("", capA, "HELLO WORLD 0123456789 $%*+-./:") }], level);
    libraryCase(`alphanumeric capacity v${version} + 1`, [{ mode: "Alphanumeric", data: filler("", capA + 1, "HELLO WORLD 0123456789 $%*+-./:") }], level);
  }
}
libraryCase("illegal numeric", [{ mode: "Numeric", data: "12a" }], "M");
libraryCase("illegal alphanumeric", [{ mode: "Alphanumeric", data: "hello" }], "M");
libraryCase("empty byte", [{ mode: "Byte", data: "" }], "M");
libraryCase("empty numeric", [{ mode: "Numeric", data: "" }], "L");
// Several segments.
libraryCase("mixed", [{ mode: "Alphanumeric", data: "HTTPS://" }, { mode: "Byte", data: "example.com/über" }], "M");
libraryCase("mixed", [{ mode: "Numeric", data: "0123456789" }, { mode: "Alphanumeric", data: "ABC" }, { mode: "Byte", data: "xyz" }], "Q");
libraryCase("mixed", [{ mode: "Byte", data: "日本" }, { mode: "Numeric", data: "2026" }], "H");
// Forced versions 1..40.
for (let version = 1; version <= 40; version++) libraryCase(`forced v${version}`, [{ mode: "Byte", data: "Pocketkit" }], version % 4 === 0 ? "H" : "M", version);
for (const level of LEVELS) libraryCase("forced v7 alphanumeric", [{ mode: "Alphanumeric", data: "HELLO" }], level, 7);
libraryCase("forced version too small", [{ mode: "Byte", data: filler("", 100, urlAlphabet) }], "M", 1);
libraryCase("forced version too small", [{ mode: "Numeric", data: filler("", 42, "0123456789") }], "L", 1);
// Forced masks.
for (let mask = 0; mask < 8; mask++) {
  libraryCase(`mask ${mask}`, [{ mode: "Byte", data: "https://example.com" }], "M", 0, mask);
  libraryCase(`mask ${mask}`, [{ mode: "Byte", data: "Pocketkit QR" }], "H", 0, mask);
  libraryCase(`mask ${mask} v7`, [{ mode: "Byte", data: filler("", 120, urlAlphabet) }], "L", 7, mask);
  libraryCase(`mask ${mask} v10`, [{ mode: "Alphanumeric", data: filler("", 200, "HELLO WORLD 0123456789") }], "Q", 10, mask);
}
write("library.json", libraryCases, "The bundled qrcode-generator: qrcode(version, level), addData per segment (Byte data is UTF-8 encoded first, as the site does), make(mask). version 0 = auto, mask null = best. rows: '1' is dark.");

// ---- payload.json: qrPayload + describePayload ----
const payloadInputs = [
  ["url", { url: "https://example.com" }],
  ["url", { url: "  https://example.com/a b  \n" }],
  ["url", { url: "\u00a0\ufeffhttps://x.y\u2028" }],
  ["url", { url: "\u001chttps://x\u001c" }],
  ["url", { url: "\u0085x\u0085" }],
  ["url", { url: "\u3000全角\u3000" }],
  ["url", { url: "\u200bzero\u200b" }],
  ["url", { url: "\t\u000b\f\r\n\u1680\u2000\u200a\u2029\u202f\u205fmid\u205f" }],
  ["url", { url: "" }],
  ["url", {}],
  ["text", { text: "Everything runs in your browser." }],
  ["text", { text: "  keep spaces  " }],
  ["text", { text: "multi\nline" }],
  ["text", { text: "" }],
  ["text", {}],
  ["email", { to: "ada@example.com", subject: "Hello there", body: "Line 1\nLine 2 & more = 100% + tax" }],
  ["email", { to: "a b@c" }],
  ["email", { subject: "Ünïcødé 😀 ~!*()'_-.", body: "" }],
  ["email", { to: "x@y.z", body: "only body?#&=" }],
  ["email", { subject: "bad\ud800surrogate" }],
  ["email", { subject: "tab\there\r\nCRLF", body: "+plus+ %percent% /slash/ @at@" }],
  ["email", {}],
  ["phone", { phone: "+1 (415) 555-0100" }],
  ["phone", { phone: "０１２３" }],
  ["phone", { phone: "++12ab34" }],
  ["phone", { phone: "" }],
  ["phone", {}],
  ["sms", { phone: "+44 20 7946 0958", message: "See you at 6; bring snacks: chips, dip" }],
  ["sms", { phone: "", message: "" }],
  ["sms", { message: "line1\nline2" }],
  ["sms", {}],
  ["wifi", { ssid: "Home Wi-Fi", password: "", security: "WPA" }],
  ["wifi", { ssid: 'My;Net,work:"5G"\\', password: 'p@ss;w,o:r"d\\', security: "WPA", hidden: "true" }],
  ["wifi", { ssid: "Cafe", password: "ignored", security: "nopass" }],
  ["wifi", { ssid: "Old", password: "12345", security: "WEP", hidden: "false" }],
  ["wifi", { ssid: "x", password: "y", security: "" }],
  ["wifi", { ssid: "Café ☕", password: "пароль", security: "WPA" }],
  ["wifi", { ssid: "Upper", password: "z", security: "WPA", hidden: "TRUE" }],
  ["wifi", {}],
  ["vcard", { ...ref.DEFAULT_FIELDS }],
  ["vcard", { first: "Ada" }],
  ["vcard", { last: "Lovelace" }],
  ["vcard", {}],
  [
    "vcard",
    {
      first: "Jean;Luc",
      last: "Picard, Jr.",
      org: 'Starfleet: "Enterprise"',
      title: "Captain\\Cmdr",
      phone: "+1;555",
      email: "jl@x.y",
      url: "https://x.y/?a=1;b=2",
    },
  ],
  ["vcard", { first: "", last: "", org: "", title: "", phone: "", email: "", url: "" }],
  ["vcard", { first: "Zoë", last: "Ångström", org: "Café Ltd.", title: "Chef 👩‍🍳" }],
  ["vcard", { first: "  Spaced  ", last: " Name ", phone: " 123 " }],
  ["geo", { lat: "51.5007", lng: "-0.1246" }],
  ["geo", {}],
  ["geo", { lat: "", lng: "" }],
  ["geo", { lat: " 1 ", lng: "abc" }],
];
const payloadCases = payloadInputs.map(([kind, fields]) => {
  const payload = site.qrPayload(kind, fields);
  if (payload !== ref.qrPayload(kind, fields)) throw new Error(`payload reference differs for ${kind}`);
  return { kind, fields, payload, describe: site.describePayload(payload).label };
});
write("payload.json", payloadCases, "qrPayload(kind, fields) from the site's chunk; a missing field is undefined on the site (null-safe defaults apply). describe = describePayload(payload).label.");

// ---- describe.json ----
const describeTexts = [
  "HTTPS://X",
  "http:/x",
  "http://",
  "Mailto:a",
  "TEL:1",
  "wifi:S:Net\\;Name;T:WPA;;",
  "WIFI:T:WPA;S:;;",
  "WIFI:T:WPA;S:a\\\nb;;",
  "WIFI:S:x\\",
  "WIFI:",
  "WIFI:T:WEP;P:S:abc;S:real;;",
  "WIFI:S:\\\\\\;\\,\\:\\\";;",
  "WIFI:S:\u2028line\\\u2028;;",
  "begin:vcard\nEND:VCARD",
  "GEO:1,2",
  "smsto:1:hi",
  "\u017Fmsto:1:x",
  "W\u0130FI:S:x;;",
  "\u212Aplain",
  "plain",
  "",
  " https://leading-space",
];
const describeCases = describeTexts.map((text) => ({ text, label: site.describePayload(text).label, kind: site.describePayload(text).kind }));
write("describe.json", describeCases, "describePayload(text) from the site's chunk.");

// ---- component.json: the tool's derived state ----
const componentCases = [];
const componentCase = (label, kind, fields, level) => {
  const state = ref.componentState(kind, fields, level);
  // The status line and payload come from the transcription; check the payload and matrix against the site.
  if (state.payload !== site.qrPayload(kind, fields)) throw new Error("component payload differs");
  let rows = null;
  if (state.m) {
    rows = rowsOf(state.m);
    if (JSON.stringify(rows) !== JSON.stringify(rowsOf(site.makeQr(state.payload, level)))) throw new Error("component matrix differs");
  }
  componentCases.push({
    label,
    kind,
    fields,
    level,
    expect: state.error
      ? { payload: state.payload, error: state.error }
      : { payload: state.payload, status: state.status, version: state.m.version, size: state.m.size, mask: state.m.mask, bytes: utf8Length(state.payload), rows },
  });
};
const presets = [{}, { kind: "wifi" }, { kind: "vcard" }, { kind: "bogus" }, { kind: 5 }, { kind: "text" }];
const initialKinds = presets.map((preset) => ({ preset, kind: ref.initialKind(preset) }));
for (const { value } of ref.KINDS) componentCase(`defaults ${value}`, value, { ...ref.DEFAULT_FIELDS }, "M");
for (const level of LEVELS) {
  componentCase("defaults wifi", "wifi", { ...ref.DEFAULT_FIELDS }, level);
  componentCase("defaults vcard", "vcard", { ...ref.DEFAULT_FIELDS }, level);
}
componentCase("blank text", "text", { ...ref.DEFAULT_FIELDS, text: "   \n\t" }, "M");
componentCase("empty link", "url", { ...ref.DEFAULT_FIELDS, url: "" }, "M");
componentCase("text with spaces", "text", { ...ref.DEFAULT_FIELDS, text: "  padded  " }, "M");
componentCase("lone surrogate", "text", { ...ref.DEFAULT_FIELDS, text: "a\ud800b" }, "M");
componentCase("too long at H", "text", { ...ref.DEFAULT_FIELDS, text: filler("", 1300, urlAlphabet) }, "H");
componentCase("v40 at L", "text", { ...ref.DEFAULT_FIELDS, text: filler("", 2953, urlAlphabet) }, "L");
componentCase("too long at L", "text", { ...ref.DEFAULT_FIELDS, text: filler("", 2954, urlAlphabet) }, "L");
componentCase("wifi special", "wifi", { ...ref.DEFAULT_FIELDS, ssid: 'My;Net,work:"5G"\\', password: "p;w", hidden: "true" }, "Q");
componentCase("wifi open", "wifi", { ...ref.DEFAULT_FIELDS, security: "nopass", password: "unused" }, "M");
componentCase("vcard full", "vcard", { ...ref.DEFAULT_FIELDS, org: "Analytical Engines Ltd.", title: "Programmer", email: "ada@example.com" }, "M");
componentCase("vcard unicode", "vcard", { ...ref.DEFAULT_FIELDS, first: "Zoë", last: "Ångström", url: "" }, "L");
componentCase("email", "email", { ...ref.DEFAULT_FIELDS, to: "ada@example.com", subject: "Hi there", body: "Line 1\nLine 2" }, "M");
componentCase("sms", "sms", { ...ref.DEFAULT_FIELDS, message: "Running late; 10 min" }, "M");
componentCase("geo", "geo", { ...ref.DEFAULT_FIELDS, lat: "40.6892", lng: "-74.0445" }, "H");
componentCase("emoji text", "text", { ...ref.DEFAULT_FIELDS, text: "😀🎉👍 party" }, "Q");
write("component.json", componentCases, `The tool's derived state for kind + fields + level. initialKinds: ${JSON.stringify(initialKinds)}`);
writeFileSync(join(outDir, "presets.json"), JSON.stringify({ note: "initialKind(preset): the type a registry preset opens with", cases: initialKinds, defaults: ref.DEFAULT_FIELDS, style: ref.DEFAULT_STYLE }, null, 1) + "\n");
console.log(`presets.json: ${initialKinds.length} cases`);

// ---- style.json ----
const colours = ["#111111", "#ffffff", "#000000", "#777777", "#1d4ed8", "#fef08a", "#FFFFFF", "#ff0000", "#00ff00", "#0000ff", "#abc", "#12345678", "red", "", "#ggg000", "#999999", "#666666"];
const contrastCases = [];
for (const fg of colours) for (const bg of colours) contrastCases.push({ fg, bg, low: ref.lowContrast(fg, bg) });
const safeColorCases = ["#abc", "#abcd", "#abcde", "#abcdef", "#abcdef0", "#abcdef01", "#abcdef012", "#ABCDEF", "abcdef", "#xyz", "", "red", " #abcdef"].map((value) => ({
  value,
  result: barcode.safeColor(value, "#000000"),
}));
const drawCases = [];
for (const [text, level, margin, scale] of [
  ["hi", "L", 0, 1],
  ["hi", "M", 4, 2],
  ["https://example.com", "M", 4, 3],
  ["Pocketkit", "H", 2, 5],
]) {
  const m = site.makeQr(text, level);
  const ops = [];
  const ctx = {
    canvas: {},
    set fillStyle(v) {
      ops.push(["style", v]);
    },
    fillRect: (x, y, w, h) => ops.push(["rect", x, y, w, h]),
  };
  site.drawQr(ctx, m, { fg: "#123456", bg: "#fedcba", margin, rounded: false }, scale);
  drawCases.push({ text, level, margin, scale, width: ctx.canvas.width, height: ctx.canvas.height, ops });
}
writeFileSync(
  join(outDir, "style.json"),
  JSON.stringify({ note: "lowContrast(fg, bg) from the component; safeColor from module 153626; drawQr canvas operations with fg #123456 and bg #fedcba.", contrast: contrastCases, safeColor: safeColorCases, draw: drawCases }) + "\n",
);
console.log(`style.json: ${contrastCases.length} contrast, ${safeColorCases.length} safeColor, ${drawCases.length} draw cases`);
