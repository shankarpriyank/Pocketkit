// Writes the parity fixtures for `unit-converter` (and its seven preset tools) into
// parity/fixtures/unit-converter/. Offline: no network, no randomness except a fixed-seed PRNG.
// PRIVATE: derived from an unlicensed site; never publish or upload.
//
// Run: LANG=en_US.UTF-8 node parity/harness/unit-converter/harness.mjs
//
// Doubles are stored as 16-digit hex of their IEEE-754 bits, so NaN, ±Infinity and -0 survive JSON.

import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import {
  CATEGORIES,
  TOOLS,
  convert,
  deriveView,
  formatNumber,
  initialState,
  selectCategory,
} from "./reference.mjs";

// The site formats with the browser's default locale (`toLocaleString(void 0, ...)`); the port targets en-US.
const locale = new Intl.NumberFormat().resolvedOptions().locale;
if (locale !== "en-US") {
  console.error(`Default locale is ${locale}; run with LANG=en_US.UTF-8 so fixtures use en-US.`);
  process.exit(1);
}

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, "..", "..", "fixtures", "unit-converter");
mkdirSync(out, { recursive: true });

const view = new DataView(new ArrayBuffer(8));
function bits(x) {
  view.setFloat64(0, x);
  return view.getBigUint64(0).toString(16).padStart(16, "0");
}
function fromBits(hex) {
  view.setBigUint64(0, BigInt("0x" + hex));
  return view.getFloat64(0);
}

// mulberry32, fixed seed: deterministic "random" numbers for the format grid.
function prng(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function write(name, data) {
  const path = join(out, name);
  writeFileSync(path, JSON.stringify(data, null, 1) + "\n");
  return path;
}

const counts = {};

// ---- units.json: every category and unit, factors as exact bits ----
{
  const categories = CATEGORIES.map((c) => ({
    id: c.id,
    name: c.name,
    units: c.units.map((u) =>
      u.toBase
        ? { id: u.id, name: u.name, symbol: u.symbol, kind: "formula" }
        : { id: u.id, name: u.name, symbol: u.symbol, kind: "factor", factor: bits(u.factor), factorText: String(u.factor) },
    ),
  }));
  write("units.json", { categories });
  counts["units.json"] = categories.reduce((n, c) => n + c.units.length, 0);
}

// ---- tools.json: the tools, their presets, and the component's initial state for each preset ----
{
  const tools = TOOLS.map((t) => ({
    id: t.id,
    name: t.name,
    impl: t.impl,
    preset: t.preset ?? {},
    initial: initialState(t.preset),
  }));
  // Every category as a preset (the site's presetString accepts any category id), plus bad presets.
  const presets = [
    ...CATEGORIES.map((c) => ({ category: c.id })),
    {},
    { category: "nope" },
    { category: "Length" },
    { category: 5 },
  ].map((preset) => ({ preset, initial: initialState(preset) }));
  // What a click on each category tab selects (documented; the port uses the initial-state defaults).
  const tabClicks = CATEGORIES.map((c) => ({ category: c.id, state: selectCategory(initialState({}), c.id) }));
  write("tools.json", { tools, presets, tabClicks });
  counts["tools.json"] = tools.length + presets.length;
}

// ---- parse.json: how the value field is read (comma stripping, trim, Number()) ----
const parseInputs = [
  "1", "5", "0", "-0", "+0", "-5", "+5", "2.5", ".5", "5.", "-.5", "+.5", "5.e3", "1e3", "1E3", "1e+3", "1e-3",
  "1.5e-7", "00012", "007.50", "1,000", "1,234.5", "1,2,3", ",5", "5,", ",", ",,,", " , ", "1,000,000.25",
  "", " ", "   ", "\t", "\n", " 5 ", "\t5\n", " 5 ", "﻿5", " 5　", " " + "5" + " ",
  "᠎5", "​5", "abc", "5abc", "abc5", "5 5", "1 000", "--5", "+-5", "-", "+", ".", "e5", "1e", "1e+",
  "1.2.3", "Infinity", "-Infinity", "+Infinity", "infinity", "Inf", "NaN", "nan", "1e308", "1e309", "-1e309",
  "1.7976931348623157e308", "1.7976931348623159e308", "1e-400", "-1e-400", "5e-324", "2e-324", "4.9406564584124654e-324",
  "1e0000000000000000000005", "1e-0000000000000000000005", "123456789012345678901234567890",
  "0.1", "0.30000000000000004", "3.141592653589793238462643383279",
  "9007199254740993", "9007199254740995", "0.000000000000000000000000000001",
  "0x1F", "0X1f", "0x", "0xG", "-0x10", "+0x10", "0x1.8", "0b101", "0B11", "0b2", "0o17", "0O7", "0o8", "017",
  "0x1fffffffffffff", "0x20000000000001", "0x20000000000003", "0xffffffffffffffffffff",
  "0b" + "1".repeat(60), "0o7777777777777777777777", "0x" + "f".repeat(256), "0x" + "f".repeat(300),
  "1_000", "1n", "5f", "5d", "5L", "0x1p3", "١٢٣", "１２", "5%", "$5", "5px", "1/2", "½",
];
{
  const cases = parseInputs.map((input) => {
    const v = deriveView({ category: "length", from: "m", to: "m", value: input });
    return { input, parsed: bits(v.parsed), valid: v.valid };
  });
  write("parse.json", { cases });
  counts["parse.json"] = cases.length;
}

// ---- format.json: the number formatter `x` over a wide grid ----
{
  const values = new Set();
  const add = (x) => values.add(bits(x));
  for (const x of [
    0, -0, NaN, Infinity, -Infinity, Number.MIN_VALUE, -Number.MIN_VALUE, Number.MAX_VALUE, -Number.MAX_VALUE,
    1, -1, 0.1, 0.2, 0.1 + 0.2, 1 / 3, 2 / 3, -2 / 3, 0.5, 1.5, 2.5, 1234.5, 12345.678, 3.107, 3.10685596118667,
    1e15, -1e15, 999999999999999.9, 999999999999999.875, 1e15 + 0.125, 9.9999999995e14, 9.99999999949e14,
    1e-9, -1e-9, 9.999999999999999e-10, 1.0000000000000001e-9, 1.00000000005e-9, 1.23456789e-9,
    1e-7, 1e-6, 1e-5, 1e-4, 1e-3, 0.01, 0.99999999995, 0.999999999949, 9999999999.5, 99999.99995, 12345678.125,
    12345678.135, 1.0000000005, 1.00000000049, 123456789.123456789, 1e14, 123456789012345, 1e21, 1e100, 1e-100,
    1.5e300, 1e-300, 4.94e-322, 2.2250738585072014e-308, 0.0001234567895, 0.00001234567895, 0.001234567895,
    0.0000001234567895, 0.000000001234567895, 1.9999999999999998, 299792458, 6.02214076e23, 6.62607015e-34,
    5000, 16404.199475065616, 5468.066491688539, 2.6997840172786174, 3.1068559611866697, 1609.344,
    -40, -273.15, 33.8, 273.15, 491.67, 0.0254 / 72, 0.0254 / 96, 1 / 3.6, 1852 / 3600, Math.PI, Math.E,
  ]) {
    add(x);
  }
  // Ties that only the shortest-digits-then-half-expand rule of toLocaleString resolves.
  for (let n = 1; n <= 8; n++) {
    for (const mantissa of ["1234567895", "1000000005", "9999999995", "5000000005", "1999999995"]) {
      add(Number(`0.${"0".repeat(n)}${mantissa}`));
      add(-Number(`0.${"0".repeat(n)}${mantissa}`));
    }
  }
  // Powers of ten and their neighbours.
  for (let e = -330; e <= 310; e++) {
    const x = Number(`1e${e}`);
    if (Number.isFinite(x) && x !== 0) {
      add(x);
      add(-x);
      add(x * 1.5);
      add(x * 9.999999999);
    }
  }
  // Random decimals: random significant digits over every magnitude, denser where toLocaleString is used.
  const rnd = prng(0x5eed);
  for (let i = 0; i < 3000; i++) {
    const digits = 1 + Math.floor(rnd() * 17);
    let mantissa = String(1 + Math.floor(rnd() * 9));
    for (let d = 1; d < digits; d++) mantissa += Math.floor(rnd() * 10);
    const exp = i % 3 === 0 ? Math.floor(rnd() * 641) - 330 : Math.floor(rnd() * 25) - 10;
    const sign = rnd() < 0.3 ? "-" : "";
    const x = Number(`${sign}${mantissa}e${exp - digits + 1}`);
    if (Number.isFinite(x)) add(x);
  }
  // Random bit patterns.
  for (let i = 0; i < 500; i++) {
    const hi = Math.floor(rnd() * 0x100000000);
    const lo = Math.floor(rnd() * 0x100000000);
    const hex = hi.toString(16).padStart(8, "0") + lo.toString(16).padStart(8, "0");
    const x = fromBits(hex);
    if (!Number.isNaN(x)) add(x);
  }
  const cases = [...values].map((hex) => [hex, formatNumber(fromBits(hex))]);
  write("format.json", { cases });
  counts["format.json"] = cases.length;
}

// ---- pairs.json: every unit pair of every category over a grid of values ----
const pairValues = [
  "1", "0", "-0", "-1", "5", "2.5", "-40", "100", "-273.15", "0.001", "123456.789", "1e-12", "1e20", "9.99e14",
  "1e300", "-1e300", "5e-324",
];
{
  let n = 0;
  const categories = CATEGORIES.map((c) => ({
    id: c.id,
    pairs: c.units.flatMap((from) =>
      c.units.map((to) => ({
        from: from.id,
        to: to.id,
        results: pairValues.map((value) => {
          const v = deriveView({ category: c.id, from: from.id, to: to.id, value });
          const m = convert(v.parsed, from, to);
          n++;
          return [bits(m), v.result, v.resultCopy];
        }),
      })),
    ),
  }));
  write("pairs.json", { values: pairValues, categories });
  counts["pairs.json"] = n;
}

// ---- views.json: the whole rendered result (status, result, heading, every-unit rows, note) ----
{
  const states = [];
  // Every category's initial state.
  for (const c of CATEGORIES) states.push(initialState({ category: c.id }));
  // Every from-unit of every category, converting to the next unit, with a few values.
  for (const c of CATEGORIES) {
    c.units.forEach((from, i) => {
      const to = c.units[(i + 1) % c.units.length];
      for (const value of ["5", "-3.5", "1,234.5", "0.000123", "1e16"]) {
        states.push({ category: c.id, from: from.id, to: to.id, value });
      }
    });
  }
  // The design's example and unknown unit ids (the site falls back to the first and second unit).
  states.push({ category: "length", from: "km", to: "mi", value: "5" });
  states.push({ category: "length", from: "zz", to: "mi", value: "5" });
  states.push({ category: "length", from: "km", to: "zz", value: "5" });
  states.push({ category: "temperature", from: "zz", to: "zz", value: "100" });
  states.push({ category: "data", from: "B", to: "B", value: "1024" });
  // Value-field edge cases on one pair.
  for (const value of parseInputs) states.push({ category: "length", from: "km", to: "mi", value });
  for (const value of ["-40", "0", "-459.67", "1e300", "", "x"]) {
    states.push({ category: "temperature", from: "f", to: "c", value });
    states.push({ category: "temperature", from: "r", to: "k", value });
  }
  const cases = states.map((state) => {
    const v = deriveView(state);
    const { parsed, ...expected } = v;
    return { state, expected };
  });
  write("views.json", { cases });
  counts["views.json"] = cases.length;
}

const total = Object.values(counts).reduce((a, b) => a + b, 0);
console.log(JSON.stringify(counts), "total", total);
