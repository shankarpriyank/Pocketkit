// Writes parity fixtures for the `password-generator` implementation.
// Run from anywhere: `node parity/harness/password-generator/harness.mjs`
// Offline: no network. PRIVATE: derived from the unlicensed Jellykit mirror; never publish.
//
// Randomness: `crypto.getRandomValues` is replaced by a replay of a fixed byte stream that wraps
// around at the end, exactly like Kotlin's `FixedRandomSource`. Each case stores its stream as hex.
// The site never calls Math.random in this tool, so nothing else needs replacing.

import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import * as ref from "./reference.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const outDir = join(here, "..", "..", "fixtures", "password-generator");
mkdirSync(outDir, { recursive: true });

// The site formats numbers with toLocaleString() in the visitor's locale; Pocketkit uses en-US.
const locale = new Intl.NumberFormat().resolvedOptions().locale;
if (locale !== "en-US") {
  console.error(`Run with an en-US default locale (got ${locale}), e.g. LANG=en_US.UTF-8 node harness.mjs`);
  process.exit(1);
}

// ---- fixed random stream ----
let stream = null;
let position = 0;
let consumed = 0;
Object.defineProperty(globalThis, "crypto", {
  configurable: true,
  value: {
    getRandomValues(typed) {
      const bytes = new Uint8Array(typed.buffer, typed.byteOffset, typed.byteLength);
      for (let i = 0; i < bytes.length; i++) {
        bytes[i] = stream[position];
        position = (position + 1) % stream.length;
        consumed++;
      }
      return typed;
    },
  },
});

function useStream(bytes) {
  stream = bytes;
  position = 0;
  consumed = 0;
}

const hex = (bytes) => Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");

// mulberry32: a tiny deterministic PRNG used only to make test streams.
function prng(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) & 0xff;
  };
}

function prngBytes(seed, length) {
  const next = prng(seed);
  return Uint8Array.from({ length }, next);
}

/**
 * Streams by style:
 * - random: PRNG bytes, sized to what the case consumes (capped at `cap`, after which it wraps).
 * - rejecting: like random, but every third 32-bit word is 0xffffffff, which randomInt rejects
 *   for any max that is not a power of two.
 * - nearlimit: words just under 2^32 (0xfffffffe, 0xfffff000...) mixed with random ones.
 * - zeros: eight zero bytes, so every draw is 0.
 * - short: 7 or 13 random bytes, so words straddle the wrap-around point.
 */
function makeStream(style, seed, run, cap = 1024) {
  if (style === "zeros") return new Uint8Array(8);
  if (style === "short") return prngBytes(seed, seed % 2 ? 7 : 13);
  // Dry run with a long stream from the same seed to learn how many bytes the case consumes.
  const long = buildStyled(style, seed, 1 << 16);
  useStream(long);
  run();
  const needed = Math.max(4, consumed);
  return buildStyled(style, seed, Math.min(needed, cap));
}

function buildStyled(style, seed, length) {
  const bytes = prngBytes(seed, length);
  if (style === "rejecting") {
    for (let w = 0; w * 4 + 3 < length; w += 3) bytes.fill(0xff, w * 4, w * 4 + 4);
  } else if (style === "nearlimit") {
    const specials = [0xfffffffe, 0xfffff000, 0xffffff00, 0xfffffff0, 0xffffffff];
    for (let w = 0, k = 0; w * 4 + 3 < length; w += 2, k++) {
      const v = specials[k % specials.length];
      bytes[w * 4] = v & 0xff;
      bytes[w * 4 + 1] = (v >>> 8) & 0xff;
      bytes[w * 4 + 2] = (v >>> 16) & 0xff;
      bytes[w * 4 + 3] = (v >>> 24) & 0xff;
    }
  }
  return bytes;
}

let seedCounter = 1;
function runCase(style, run, cap) {
  const seed = seedCounter++;
  const bytes = makeStream(style, seed, run, cap);
  useStream(bytes);
  const result = run();
  return { style, stream: hex(bytes), result };
}

const meter = (bits) => ref.strengthMeter(bits);

function write(name, description, cases) {
  const file = join(outDir, name);
  writeFileSync(file, JSON.stringify({ description, count: cases.length, cases }, null, 1) + "\n");
  console.log(`${name}: ${cases.length} cases`);
  return cases.length;
}

let total = 0;

// ---- constants ----
writeFileSync(
  join(outDir, "constants.json"),
  JSON.stringify(
    { words: ref.WORDS, charsets: ref.CHARSETS, alphabets: ref.ALPHABETS, modes: ref.MODES, presetAlphabets: ref.PRESET_ALPHABETS },
    null,
    1,
  ) + "\n",
);
console.log("constants.json: word list, charsets, alphabets");

// ---- password ----
{
  const cases = [];
  const classKeys = ["lower", "upper", "digits", "symbols"];
  const combos = [];
  for (let mask = 0; mask < 16; mask++)
    for (const avoidAmbiguous of [false, true]) {
      const opts = { avoidAmbiguous };
      classKeys.forEach((k, i) => (opts[k] = Boolean(mask & (1 << i))));
      combos.push(opts);
    }
  const add = (opts, style = "random") => {
    const c = runCase(style, () => ref.generatePassword(opts));
    const bits = ref.entropyBits(ref.poolSize(opts), opts.length);
    const m = meter(bits);
    cases.push({
      options: opts,
      style: c.style,
      stream: c.stream,
      password: c.result,
      poolSize: ref.poolSize(opts),
      entropyBits: bits,
      label: m.label,
      level: m.level,
      crackTime: ref.crackTime(bits),
      detail: m.detail,
    });
  };
  for (const combo of combos) for (const length of [1, 6, 20, 128]) add({ length, ...combo });
  for (const avoidAmbiguous of [false, true])
    for (const length of [0, 2, 3, 4, 5, 7.9, 8, 12, 16, 32, 64, 100, 255, 256, 300, 1000, -5])
      add({ length, lower: true, upper: true, digits: true, symbols: true, avoidAmbiguous });
  // Only one class, at the slider's ends and the function's cap.
  for (const key of classKeys)
    for (const avoidAmbiguous of [false, true])
      for (const length of [6, 128, 256]) {
        const opts = { length, lower: false, upper: false, digits: false, symbols: false, avoidAmbiguous };
        opts[key] = true;
        add(opts);
      }
  // Stream styles: rejection sampling, wrap-around, constant draws.
  const styled = [
    { length: 20, lower: true, upper: true, digits: true, symbols: true, avoidAmbiguous: false },
    { length: 20, lower: true, upper: true, digits: true, symbols: true, avoidAmbiguous: true },
    { length: 6, lower: false, upper: false, digits: true, symbols: false, avoidAmbiguous: false },
    { length: 6, lower: false, upper: false, digits: true, symbols: false, avoidAmbiguous: true },
    { length: 64, lower: true, upper: false, digits: true, symbols: false, avoidAmbiguous: false },
    { length: 128, lower: true, upper: true, digits: true, symbols: true, avoidAmbiguous: false },
    { length: 16, lower: true, upper: true, digits: false, symbols: false, avoidAmbiguous: true },
  ];
  for (const style of ["rejecting", "nearlimit", "zeros", "short"]) for (const opts of styled) add({ ...opts }, style);
  total += write("password.json", "generatePassword, poolSize, entropyBits, strength meter per option set", cases);
}

// ---- passphrase ----
{
  const cases = [];
  const add = (opts, style = "random") => {
    const c = runCase(style, () => ref.generatePassphrase(opts));
    const bits = ref.passphraseEntropy(opts);
    const m = meter(bits);
    cases.push({
      options: opts,
      style: c.style,
      stream: c.stream,
      passphrase: c.result,
      entropyBits: bits,
      label: m.label,
      level: m.level,
      crackTime: ref.crackTime(bits),
      detail: m.detail,
    });
  };
  for (const words of [0, 1, 2, 3, 4, 6, 8, 12, 20, 21, 50])
    for (const capitalize of [true, false])
      for (const includeNumber of [true, false]) add({ words, separator: "-", capitalize, includeNumber });
  for (const separator of ["-", "", " ", ".", "_", "_-_", "  ", "€", "😀", "ü", "\t"])
    for (const includeNumber of [true, false]) add({ words: 6, separator, capitalize: true, includeNumber });
  for (const words of [2.5, 6.7, 11.999]) add({ words, separator: "-", capitalize: true, includeNumber: true });
  for (const style of ["rejecting", "nearlimit", "zeros", "short"])
    for (const words of [3, 6, 12]) add({ words, separator: "-", capitalize: true, includeNumber: true }, style);
  total += write("passphrase.json", "generatePassphrase and passphraseEntropy", cases);
}

// ---- random string ----
{
  const cases = [];
  const add = (length, alphabetKey, custom, style = "random") => {
    const alphabet = alphabetKey === "custom" ? custom : ref.ALPHABETS[alphabetKey];
    const c = runCase(style, () => ref.randomString(length, alphabet));
    const bits = ref.entropyBits(new Set(alphabet).size, length);
    const m = meter(bits);
    cases.push({
      length,
      alphabet: alphabetKey,
      custom,
      style: c.style,
      stream: c.stream,
      value: c.result,
      distinct: new Set(alphabet).size,
      entropyBits: bits,
      label: m.label,
      level: m.level,
      crackTime: ref.crackTime(bits),
      detail: m.detail,
    });
  };
  for (const key of Object.keys(ref.ALPHABETS))
    for (const length of [1, 2, 4, 6, 8, 10, 15, 16, 20, 32, 64, 128, 256]) add(length, key, "");
  for (const key of ["alnum", "hex", "digits"]) for (const length of [0, -3, 7.5, 300, 4096, 5000]) add(length, key, "");
  const customs = [
    "",
    "a",
    "aaaa",
    "ab",
    "abcabc",
    "AaBbCc",
    "0O1lI",
    " .-",
    "01",
    "ACGT",
    "ab😀",
    "😀😁🎉",
    "日本語テキスト",
    "x́y",
    "!@#$%^&*()",
    "aéîõü",
  ];
  for (const custom of customs) for (const length of [1, 16, 64]) add(length, "custom", custom);
  for (const style of ["rejecting", "nearlimit", "zeros", "short"]) {
    add(32, "alnum", "", style);
    add(6, "digits", "", style);
    add(32, "hex", "", style);
    add(22, "base58", "", style);
    add(12, "custom", "ab😀", style);
  }
  total += write("random.json", "randomString with every alphabet, custom alphabets and lengths", cases);
}

// ---- secret ----
{
  const cases = [];
  const add = (bytes, style = "random") => {
    const c = runCase(style, () => ref.toHex(ref.randomBytes(bytes)));
    const keyBytes = c.result ? new Uint8Array(c.result.match(/../g).map((p) => parseInt(p, 16))) : new Uint8Array(0);
    const bits = 8 * bytes;
    const m = meter(bits);
    cases.push({
      bytes,
      style: c.style,
      stream: c.stream,
      hex: c.result,
      base64: ref.toBase64(keyBytes),
      base64url: ref.toBase64(keyBytes, true),
      encodings: ref.secretEncodings("secret", c.result),
      entropyBits: bits,
      label: m.label,
      level: m.level,
      crackTime: ref.crackTime(bits),
      detail: m.detail,
    });
  };
  for (const bytes of [16, 24, 32, 48, 64, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 31, 33, 100]) add(bytes);
  for (const style of ["rejecting", "nearlimit", "zeros", "short"]) for (const bytes of [16, 32, 64]) add(bytes, style);
  total += write("secret.json", "randomBytes as hex, Base64 and Base64URL", cases);
}

// ---- strength meter and crack time over a grid of entropy values ----
{
  const cases = [];
  const bitsList = new Set();
  for (let b = 0; b <= 720; b += 0.25) bitsList.add(b);
  for (let b = 0; b <= 140; b += 0.1) bitsList.add(Math.round(b * 10) / 10 + 0.0001);
  for (const b of [39.999999, 40, 40.000001, 59.999999, 60, 79.999999, 80, 127.999999, 128, 1023, 1024, 1025, 2000])
    bitsList.add(b);
  // Just around every unit boundary: seconds = 2^(bits-1) / 1e10.
  for (const unit of [1, 60, 3600, 86400, 0x1e187e0, 315576e5, 0x1e187e0 * 1e6, 0x1e187e0 * 1e9, 0x1e187e0 * 1e12]) {
    const b = Math.log2(unit * 2 * 1e10);
    for (const d of [-1e-9, -1e-12, 0, 1e-12, 1e-9]) bitsList.add(b + d);
  }
  // Values where the rounded count is about to tip over (x.5 of a unit).
  for (const unit of [60, 3600, 86400, 0x1e187e0, 315576e5])
    for (const n of [1.5, 2.5, 10.5, 59.5, 999.5]) bitsList.add(Math.log2(unit * n * 2 * 1e10));
  // Real entropies the tool shows.
  for (let n = 1; n <= 256; n++) for (const pool of [8, 10, 16, 24, 26, 36, 52, 58, 62, 94]) bitsList.add(n * Math.log2(pool));
  for (let w = 2; w <= 20; w++) bitsList.add(w * Math.log2(936) + Math.log2(10 * w));
  for (const bits of [...bitsList].sort((a, b) => a - b)) {
    const m = meter(bits);
    cases.push({ bits, label: m.label, level: m.level, crackTime: ref.crackTime(bits), detail: m.detail, text: m.text });
  }
  total += write("strength.json", "strengthLabel, crackTime and the meter sentence for many entropy values", cases);
}

// ---- math primitives the port reimplements ----
{
  const cases = [];
  const next = prng(4242);
  const u32 = () => ((next() | (next() << 8) | (next() << 16) | (next() << 24)) >>> 0);
  const view = new DataView(new ArrayBuffer(8));
  const xs = new Set();
  for (let i = 1; i <= 5000; i++) xs.add(i);
  for (let k = -1074; k <= 1023; k += 7) xs.add(2 ** k);
  for (let i = 0; i < 3000; i++) {
    view.setUint32(0, u32() & 0x7fffffff);
    view.setUint32(4, u32());
    const x = view.getFloat64(0);
    if (Number.isFinite(x)) xs.add(x);
  }
  for (let i = 0; i < 2000; i++) xs.add(1 + u32() / 2 ** 31);
  for (const x of [0, Number.MIN_VALUE, Number.MAX_VALUE, Infinity, 1e-310, 0.5, Math.SQRT2, Math.SQRT1_2]) xs.add(x);
  for (const x of xs) cases.push({ fn: "log2", x, y: Math.log2(x) });
  for (const x of [0.5, 1.5, 2.5, -0.5, 0.49999999999999994, 4503599627370495.5, 1e300, 2.4999999999999996, 123456.5])
    cases.push({ fn: "round", x, y: Math.round(x) });
  // 2 ** bits over the entropies the tool shows. V8 hands `**` to the platform libm (on macOS this
  // matches Apple's pow exactly), so these values are the macOS ones; the port uses kotlin.math.pow,
  // which is that same libm on iOS and bionic's pow on Android, and its test allows 1 ulp here.
  const powXs = new Set();
  for (let b = 0; b <= 720; b += 0.25) powXs.add(b);
  for (let n = 1; n <= 256; n++) for (const pool of [8, 10, 24, 26, 36, 52, 58, 62, 94]) powXs.add(n * Math.log2(pool));
  for (let w = 2; w <= 20; w++) powXs.add(w * Math.log2(936) + Math.log2(10 * w));
  for (let i = 0; i < 2000; i++) powXs.add((u32() / 2 ** 32) * 1100);
  for (const x of powXs) cases.push({ fn: "pow2", x, y: 2 ** x });
  // JSON has no Infinity and writes -0 as 0; spell those as strings.
  const spell = (v) => (!Number.isFinite(v) ? String(v) : Object.is(v, -0) ? "-0" : v);
  for (const c of cases) {
    c.x = spell(c.x);
    c.y = spell(c.y);
  }
  total += write("math.json", "Math.log2, Math.round and 2 ** x as V8 computes them", cases);
}

// ---- whole tool flow per registry tool: what the page shows after one "New" ----
{
  const tools = {
    "password-generator": { mode: "password" },
    "passphrase-generator": { mode: "passphrase" },
    "random-string": { mode: "random" },
    "secret-generator": { mode: "secret" },
    "random-hex": { mode: "random", alphabet: "hex" },
    "random-base64": { mode: "secret" },
    "pin-generator": { mode: "random", alphabet: "digits" },
  };
  // Options the person changes, in the site's state keys (secretBytes is the key size, count is "How many").
  const variants = {
    password: [
      {},
      { count: 5 },
      { count: 1, length: 6 },
      { count: 3, length: 128, symbols: false },
      { count: 2, length: 12, avoidAmbiguous: true },
      { count: 1, length: 8, lower: false, upper: false, symbols: false },
      { count: 1, length: 20, lower: false, upper: false, digits: false, symbols: false },
      { count: 50, length: 16 },
    ],
    passphrase: [
      {},
      { count: 4 },
      { count: 1, words: 3, separator: " ", capitalize: false, includeNumber: false },
      { count: 2, words: 12, separator: "", includeNumber: true },
      { count: 1, words: 8, separator: "_-_", capitalize: false },
    ],
    random: [
      {},
      { count: 5 },
      { count: 1, length: 1 },
      { count: 2, length: 256 },
      { count: 1, length: 4, alphabet: "digits" },
      { count: 3, length: 24, alphabet: "base58" },
      { count: 1, length: 40, alphabet: "lower" },
      { count: 2, length: 10, alphabet: "custom", custom: "ACGT" },
      { count: 1, length: 8, alphabet: "custom", custom: "" },
      { count: 1, length: 8, alphabet: "custom", custom: "ab😀" },
      { count: 1, length: 64, alphabet: "hex" },
    ],
    secret: [{}, { count: 3 }, { count: 1, secretBytes: 16 }, { count: 1, secretBytes: 24 }, { count: 2, secretBytes: 48 }, { count: 1, secretBytes: 64 }],
  };
  const cases = [];
  for (const [tool, preset] of Object.entries(tools)) {
    const mode = ref.initialState(preset).mode;
    for (const user of variants[mode]) {
      const state = ref.initialState(preset);
      if ("count" in user) state.count = user.count;
      if ("secretBytes" in user) state.secretBytes = user.secretBytes;
      const target = mode === "secret" ? null : state[mode];
      if (target) for (const [k, v] of Object.entries(user)) if (k !== "count" && k !== "secretBytes") target[k] = v;
      const c = runCase("random", () => ref.generateAll(state), 2048);
      const values = c.result;
      const bits = ref.entropyFor(state);
      const m = meter(bits);
      cases.push({
        tool,
        preset,
        user,
        state,
        stream: c.stream,
        values,
        entropyBits: bits,
        label: m.label,
        level: m.level,
        detail: m.detail,
        encodings: ref.secretEncodings(state.mode, values[0]),
      });
    }
  }
  total += write("engine.json", "Whole flow per registry tool: preset + changed options -> values, meter and encodings", cases);
}

console.log(`total: ${total} cases in ${outDir}`);
