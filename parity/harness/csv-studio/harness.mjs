// Writes the csv-studio parity fixtures. Offline: reads nothing but reference.mjs, writes JSON only.
//
//   TZ=UTC node parity/harness/csv-studio/harness.mjs
//
// The site treats strings without a zone as local time. Pocketkit treats local time as UTC, so the
// fixtures are generated with TZ=UTC. Number formatting uses the en-US locale.
// PRIVATE: never upload or share.
import { writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import * as ref from "./reference.mjs";

if (new Date(0).getTimezoneOffset() !== 0 || Intl.DateTimeFormat().resolvedOptions().timeZone !== "UTC") {
  throw new Error("Run with TZ=UTC");
}
if (Intl.NumberFormat().resolvedOptions().locale !== "en-US") throw new Error("Run with an en-US default locale");

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, "../../fixtures/csv-studio");
mkdirSync(out, { recursive: true });
const write = (name, data) => {
  writeFileSync(join(out, name), JSON.stringify(data, null, 1) + "\n");
  console.log(`${name}: ${Array.isArray(data) ? data.length : Object.keys(data).length} cases`);
};

// Numbers that may be fractional, negative zero, NaN or infinite travel as strings: String(x), or "-0".
const num = (x) => (x === undefined ? undefined : Object.is(x, -0) ? "-0" : String(x));

// Small seeded PRNG (mulberry32) so fixtures are stable.
function prng(seed) {
  return () => {
    seed |= 0;
    seed = (seed + 0x6d2b79f5) | 0;
    let t = Math.imul(seed ^ (seed >>> 15), 1 | seed);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
const rand = prng(20261205);
const pick = (arr) => arr[Math.floor(rand() * arr.length)];
const randInt = (lo, hi) => lo + Math.floor(rand() * (hi - lo + 1));

// ---------------------------------------------------------------------------------------------
// Corpus
// ---------------------------------------------------------------------------------------------
function makeSales(n) {
  const regions = ["North", "South", "East", "West", "Central", "north", "Nordic", "Île-de-France", "Zürich", "Ålesund", "east ", "São Paulo"];
  const products = Array.from({ length: 40 }, (_, i) => `Product ${i + 1}`);
  const lines = ["id,date,region,product,qty,price,discount,active,note,revenue"];
  for (let i = 1; i <= n; i++) {
    const d = new Date(Date.UTC(2023, 0, 1) + randInt(0, 700) * 86400000).toISOString().slice(0, 10);
    const qty = randInt(-2, 40);
    const price = (randInt(100, 99999) / 100).toFixed(2);
    const discount = rand() < 0.2 ? pick(["", "NA", "n/a", "-"]) : String(randInt(0, 30) / 100);
    const active = pick(["yes", "no", "Yes", "NO", "y"]);
    const note = rand() < 0.15 ? `"has, comma ""${i}"""` : rand() < 0.1 ? "" : pick(["ok", "late", "Late", "returned", "gift wrap"]);
    const rev = rand() < 0.5 ? `"${(qty * 1234).toLocaleString("en-US")}"` : String(qty * 1234);
    lines.push([i, d, pick(regions), pick(products), qty, price, discount, active, note, rev].join(","));
  }
  for (let k = 0; k < 6; k++) lines.push(lines[randInt(1, n)]); // exact duplicates
  return lines.join("\n") + "\n";
}

const corpus = {
  simple: "name,age,city\nAlice,30,London\nBob,25,Paris\nCarol,35,London\nDave,,Berlin\n",
  quoted:
    'id,comment,amount\n1,"Hello, world",10\n2,"Line one\nLine two",20\n3,"She said ""hi""",30\n4,"  padded  ",40\n5,plain,50\n',
  semicolon: "Name;Preis;Datum\nApfel;1,5;01.02.2020\nBirne;2,25;15.03.2021\nKiwi;0,99;31.12.2019\nApfel;1,5;01.02.2020\n",
  tab: "city\tpopulation\tcountry\nTokyo\t37400068\tJapan\nDelhi\t28514000\tIndia\nShanghai\t25582000\tChina\n",
  pipe: "a|b|c\n1|2|3\n4|5|6\n7|8|9\n",
  bom: "﻿colA,colB\nx,1\ny,2\n",
  doubleBom: "﻿﻿colA,colB\nx,1\n",
  crlf: "h1,h2\r\nv1,1\r\nv2,2\r\nv3,3\r\n",
  cr: "h1,h2\rv1,1\rv2,2\r",
  mixedNewlines: "a,b\r\n1,2\n3,4\r\n5,6\n",
  quotedCrlf: 'x,y\r\n"multi\r\nline",1\r\n"b",2\r\n',
  ragged: "a,b,c\n1,2\n3,4,5,6\n7\n8,9,10\n",
  ragged1: "a,b\n1,2,3\n4,5\n",
  missing: "k,v,w\na,NA,\nb,null,x\nc,N/A,-\nd,none,  \ne,NaN,y\nf,1,z\n",
  numbers:
    'int,dec,thou,sci,mixed,neg\n1,1.5,"1,234",1e3,12%,-4\n2,-2.25,"12,345,678",2.5E-2,$5,-0\n3,0.1,"999",-1e-7,7,+3\n4,.5,"1,000",1E+2,abc,0x1A\n5,10.,"10,00",3e,8,-.5\n',
  dates:
    "iso,dt,us,eu,dots,bad\n2020-01-05,2020-01-05T10:30:00Z,1/5/2020,25/12/2020,1.2.2020,2020-13-45\n2021-02-28,2021-02-28 08:15,12/31/2021,31/01/2021,15.06.2021,32/01/2020\n2019-12-31,2019-12-31T23:59:59.999+05:30,2/29/2020,01/02/2019,31.12.2019,hello\n2020-02-30,2020-06-15T12:00,7/4/21,13/13/2013,1.13.2020,2020-1-5\n",
  booleans: "flag,yn,tf,mix\ntrue,yes,T,1\nfalse,no,F,0\nTRUE,Y,t,yes\nFalse,n,f,maybe\n",
  dupHeaders: "name,name,,name, ,value\na,b,c,d,e,f\n",
  dupHeaders2: "x,x (2),x\n1,2,3\n",
  singleColumn: "word\napple\nbanana\ncherry\n",
  headerOnly: "a,b,c\n",
  empty: "",
  whitespaceOnly: "   \n\n  \n",
  onlyDelims: "a,b\n,\n1,2\n,,\n  ,  \n",
  blankLines: "a,b\n\n1,2\n\n\n3,4\n",
  unterminated: 'a,b\n1,"open quote\n2,3\n',
  malformed: 'a,b\n"bad"x,1\n"ok" ,2\n"sp"  \n"last",3',
  quoteEnd: 'a,b\n1,"x"',
  noTrailingNewline: "a,b\n1,2\n3,4",
  unicode: "名前,emoji,accent\n東京,😀,café\n大阪,🎉,Crème brûlée\nnaïve,👍🏽,ÉCOLE\n",
  spaces: "  first , second  ,third\n  a  ,  b b  ,c   c\nx\t,\ty,  z  \n",
  dupRows: "a,b\n1,2\n1,2\n3,4\n1,2\n3,4\n5, 6\n5,6\n",
  typeThreshold:
    "n90,n80,b90\n" + Array.from({ length: 20 }, (_, i) => `${i < 18 ? i : "x"},${i < 16 ? i : "y"},${i < 18 ? "yes" : "maybe"}`).join("\n") + "\n",
  sales: makeSales(260),
  pivot: "item,2021,2020,10,2,__proto__,constructor\nA,1,2,3,4,5,6\nB,7,,9,10,11,12\n",
  longGroups: "cat,val\n" + Array.from({ length: 45 }, (_, i) => `g${i % 37},${(i * 7) % 11}`).join("\n") + "\n",
  sameValues: "v,w\n5,a\n5,a\n5,b\n",
  hugeNumbers: "big,small\n123456789012345678901,0.000001\n9007199254740993,1e-300\n1e308,-1e-310\n",
  negativeStats: "x,y\n-5,a\n-3,b\n-1,c\n0,d\n2,e\n",
  hexAndText: "code,label\n0x1F,ten\n0b11,eleven\nInfinity,twelve\n1_000,x\n",
  lineChart: "month,sales,when\nMar,30,2020-03-01\nJan,10,2020-01-01\nFeb,20,2020-02-01\nJan,5,2020-01-01\n",
  numericX: "year,value\n2010,5\n2000,3\n1990,7\n2005,1\n",
  commaTsvMix: "a\tb,c\n1\t2,3\n4\t5,6\n",
  semicolonQuoted: 'x;y\n"a;b";1\n"c""d";2\n',
};

// A pool of extra strings for the date, number and collation fuzzers.
const cellPool = new Set();
const loads = {};
for (const [name, text] of Object.entries(corpus)) {
  loads[name] = ref.loadCsv(text, true);
  for (const r of loads[name].dataset.rows) for (const c of r) cellPool.add(c);
  for (const c of loads[name].dataset.columns) cellPool.add(c);
}

// ---------------------------------------------------------------------------------------------
// 1. Parsing (parseCsv on top of Papa), corpus + header off + fuzz
// ---------------------------------------------------------------------------------------------
const parseCases = [];
const addParse = (input, header) => {
  const r = ref.parseCsv(input, { header });
  parseCases.push({ input, header, columns: r.dataset.columns, rows: r.dataset.rows, delimiter: r.delimiter, warnings: r.warnings });
};
for (const text of Object.values(corpus)) {
  addParse(text, true);
  addParse(text, false);
}
const fuzzAlphabet = ["a", "b", "1", ",", ",", ";", "\t", "|", '"', '"', "\n", "\n", "\r", "\r\n", " ", "x y", '""', "﻿"];
for (let i = 0; i < 700; i++) {
  const len = randInt(0, 28);
  let s = "";
  for (let k = 0; k < len; k++) s += pick(fuzzAlphabet);
  addParse(s, rand() < 0.8);
}
// Structured fuzz: realistic rows with random quoting and delimiters.
for (let i = 0; i < 200; i++) {
  const delim = pick([",", ";", "\t", "|"]);
  const nl = pick(["\n", "\r\n", "\r"]);
  const cols = randInt(1, 5);
  const rows = randInt(1, 8);
  const lines = [];
  for (let r = 0; r < rows; r++) {
    const cells = [];
    const n = rand() < 0.15 ? randInt(1, 7) : cols;
    for (let c = 0; c < n; c++) {
      let v = pick(["", "abc", "1", "2.5", "x y", " pad ", "q\"t", "a,b", "a;b", "line\nbreak", "tab\there", "NA", "é"]);
      if (rand() < 0.4 || v.includes(delim) || v.includes('"') || v.includes("\n")) v = '"' + v.replace(/"/g, '""') + '"';
      cells.push(v);
    }
    lines.push(cells.join(delim));
  }
  addParse(lines.join(nl) + (rand() < 0.5 ? nl : ""), true);
}
write("parse.json", parseCases);

// ---------------------------------------------------------------------------------------------
// 2. Profiles and 3. column stats
// ---------------------------------------------------------------------------------------------
const encStats = (s) => ({
  name: s.name,
  type: s.type,
  count: s.count,
  missing: s.missing,
  unique: s.unique,
  top: s.top,
  minLength: s.minLength,
  maxLength: s.maxLength,
  min: typeof s.min === "number" ? num(s.min) : s.min,
  max: typeof s.max === "number" ? num(s.max) : s.max,
  minIsNumber: typeof s.min === "number",
  sum: num(s.sum),
  mean: num(s.mean),
  median: num(s.median),
  std: num(s.std),
  histogram: s.histogram?.map((b) => ({ from: num(b.from), to: num(b.to), count: b.count })),
});
const profileCases = [];
const statsCases = [];
for (const [name, text] of Object.entries(corpus)) {
  for (const header of [true, false]) {
    const L = ref.loadCsv(text, header);
    profileCases.push({ name, header, profile: { ...L.profile, missingRatio: num(L.profile.missingRatio) } });
    if (!header && name !== "sales") continue;
    L.profile.columns.forEach((col) => {
      statsCases.push({ name, header, col: col.index, type: col.type, stats: encStats(ref.columnStats(L.dataset, col.index, col.type)) });
    });
  }
}
// Stats with an explicit type other than the detected one (the worker always passes the profile type,
// but the helper is total, so exercise every branch).
for (const name of ["numbers", "dates", "simple", "missing"]) {
  const L = loads[name];
  for (const type of ["integer", "number", "date", "text", "boolean", "empty"]) {
    L.dataset.columns.forEach((_, col) => statsCases.push({ name, header: true, col, type, stats: encStats(ref.columnStats(L.dataset, col, type)) }));
  }
}
write("profile.json", profileCases);
write("stats.json", statsCases);

// ---------------------------------------------------------------------------------------------
// 4. Queries: search, filters, sort
// ---------------------------------------------------------------------------------------------
const filterOps = ["contains", "equals", "notEquals", "startsWith", "gt", "gte", "lt", "lte", "empty", "notEmpty"];
const queryCases = [];
const addQuery = (name, q) => {
  const L = loads[name];
  const types = L.profile.columns.map((c) => c.type);
  queryCases.push({ name, q, indexes: Array.from(ref.queryIndexes(L.dataset, types, q)) });
};
for (const name of Object.keys(corpus)) {
  const L = loads[name];
  if (!L.profile.columnCount) continue;
  addQuery(name, { search: "", filters: [], sort: null });
  for (let col = 0; col < L.profile.columnCount; col++) {
    addQuery(name, { search: "", filters: [], sort: { col, dir: "asc" } });
    addQuery(name, { search: "", filters: [], sort: { col, dir: "desc" } });
  }
  const values = [...new Set(L.dataset.rows.flat())].slice(0, 6).concat(["", "a", "1", "2020-01-01", "10", "-1"]);
  for (let k = 0; k < 14; k++) {
    const col = randInt(0, L.profile.columnCount - 1);
    const op = pick(filterOps);
    const sort = rand() < 0.5 ? { col: randInt(0, L.profile.columnCount - 1), dir: pick(["asc", "desc"]) } : null;
    addQuery(name, { search: rand() < 0.3 ? pick([" a ", "LON", "o", "2020", "é", "x"]) : "", filters: [{ col, op, value: pick(values) }], sort });
  }
}
// Multiple filters and searches on the big table.
for (let k = 0; k < 40; k++) {
  const filters = Array.from({ length: randInt(0, 3) }, () => ({ col: randInt(0, 9), op: pick(filterOps), value: pick(["North", "10", "2023-06-01", "0.1", "yes", "", "Product 1", "1,234", "-1"]) }));
  addQuery("sales", { search: pick(["", "", "north", "LATE", "product 1", "2024-"]), filters, sort: rand() < 0.7 ? { col: randInt(0, 9), dir: pick(["asc", "desc"]) } : null });
}
write("query.json", queryCases);

// ---------------------------------------------------------------------------------------------
// 5. Cleaning operations
// ---------------------------------------------------------------------------------------------
const cleanCases = [];
const addClean = (name, op) => {
  const L = loads[name];
  let r;
  try {
    r = ref.applyClean(L.dataset, op);
  } catch (e) {
    cleanCases.push({ name, op, error: String(e.message) });
    return;
  }
  cleanCases.push({ name, op, columns: r.dataset.columns, rows: r.dataset.rows, summary: r.summary });
};
for (const name of Object.keys(corpus)) {
  const L = loads[name];
  const n = L.profile.columnCount;
  if (!n) continue;
  addClean(name, { op: "trim", cols: "all" });
  addClean(name, { op: "dedupe" });
  addClean(name, { op: "removeEmptyRows" });
  addClean(name, { op: "removeEmptyColumns" });
  for (let col = 0; col < Math.min(n, 4); col++) {
    addClean(name, { op: "case", col, mode: "upper" });
    addClean(name, { op: "case", col, mode: "lower" });
    addClean(name, { op: "case", col, mode: "title" });
    for (const to of ["number", "integer", "boolean", "date", "text"]) addClean(name, { op: "convert", col, to });
    addClean(name, { op: "fillMissing", col, value: "0" });
    addClean(name, { op: "split", col, delimiter: pick([",", " ", "-", "/", ".", "e"]), keep: false });
    addClean(name, { op: "deleteColumn", col });
    addClean(name, { op: "rename", col, name: pick(["  New name ", "name", L.dataset.columns[(col + 1) % n], "", "x"]) });
  }
  if (n >= 2) {
    addClean(name, { op: "merge", cols: [1, 0], separator: " ", name: "", keep: false });
    addClean(name, { op: "merge", cols: [0, n - 1], separator: "-", name: " Joined ", keep: false });
  }
  if (n >= 3) addClean(name, { op: "merge", cols: [2, 0, 1], separator: "", name: L.dataset.columns[0], keep: false });
  for (const find of ["a", "A", ".", "1", "o", " ", "$&", "na"]) {
    addClean(name, { op: "findReplace", cols: "all", find, replace: pick(["", "X", "[$&]", "$$", "<$`|$'>", "$1", "$0"]), regex: false, caseSensitive: rand() < 0.5, wholeCell: rand() < 0.3 });
  }
}
// Regex find & replace in the shared JS/Kotlin subset.
for (const [find, replace] of [
  ["\\d+", "#"],
  ["^(\\w+)\\s+(\\w+)$", "$2 $1"],
  ["[aeiou]", ""],
  ["(o)(n)", "$2$1"],
  ["l+", "L"],
  ["^$", "EMPTY"],
  ["x*", "-"],
  ["(?<first>\\w)(\\w*)", "$<first>."],
  [",", ";"],
  ["\\.", ","],
]) {
  for (const name of ["simple", "quoted", "sales", "spaces", "unicode", "numbers"]) {
    for (const caseSensitive of [true, false]) {
      addClean(name, { op: "findReplace", cols: "all", find, replace, regex: true, caseSensitive, wholeCell: false });
    }
    addClean(name, { op: "findReplace", cols: [1], find, replace, regex: true, caseSensitive: false, wholeCell: true });
  }
}
// Split with many parts (cap at 50) and title case details.
const wide = "v\n" + Array.from({ length: 60 }, (_, i) => i).join(";") + "\n";
corpus.wideSplit = wide;
loads.wideSplit = ref.loadCsv(wide, true);
addClean("wideSplit", { op: "split", col: 0, delimiter: ";", keep: false });
const titles = "t\nhello world\nO'NEIL-smith\nfoo_bar/baz(qux)\n  leading space\nélan vital\nÉCOLE normale\nmcdonald's\n123abc def\nα-beta\n nbsp em\n";
corpus.titles = titles;
loads.titles = ref.loadCsv(titles, true);
addClean("titles", { op: "case", col: 0, mode: "title" });
addClean("titles", { op: "case", col: 0, mode: "upper" });
addClean("titles", { op: "trim", cols: "all" });
write("clean.json", cleanCases);

// ---------------------------------------------------------------------------------------------
// 6. Charts
// ---------------------------------------------------------------------------------------------
const encChart = (c) => ({
  kind: c.kind,
  points: c.points.map((p) => ({ label: p.label, x: num(p.x), value: num(p.value) })),
  xLabel: c.xLabel,
  yLabel: c.yLabel,
  truncated: c.truncated,
  sampled: c.sampled,
});
const chartCases = [];
const addChart = (name, state, q = { search: "", filters: [], sort: null }) => {
  const L = loads[name];
  const types = L.profile.columns.map((c) => c.type);
  const spec = ref.chartSpec(L.profile, state);
  const idx = ref.queryIndexes(L.dataset, types, q);
  const result = ref.chartData(L.dataset, idx, spec);
  chartCases.push({
    name,
    state,
    q,
    spec,
    result: encChart(result),
    labels: result.points.map((p) => ref.chartLabel(p.value)),
  });
};
for (const name of Object.keys(corpus)) {
  const L = loads[name];
  if (!L.profile.columnCount) continue;
  for (const kind of ["bar", "line", "area", "histogram", "scatter", "pie"]) {
    addChart(name, { kind });
    for (const agg of ["sum", "mean", "min", "max"]) if (kind !== "histogram") addChart(name, { kind, agg });
  }
  for (let x = 0; x < Math.min(L.profile.columnCount, 6); x++) {
    addChart(name, { kind: pick(["bar", "line", "pie", "area"]), x, agg: pick(["count", "sum", "mean"]) });
    addChart(name, { kind: pick(["histogram", "scatter"]), x });
  }
}
addChart("sales", { kind: "bar", x: 3 });
addChart("sales", { kind: "pie", x: 3 });
addChart("sales", { kind: "pie", x: 2, agg: "sum", y: 5 });
addChart("sales", { kind: "line", x: 1, agg: "sum", y: 9 });
addChart("sales", { kind: "area", x: 1, agg: "mean", y: 5 });
addChart("sales", { kind: "line", x: 2 });
addChart("sales", { kind: "line", x: 3 });
addChart("sales", { kind: "scatter", x: 4, y: 5 });
addChart("sales", { kind: "bar", x: 2 }, { search: "late", filters: [], sort: null });
addChart("sales", { kind: "bar", x: 2, agg: "max", y: 4 }, { search: "", filters: [{ col: 4, op: "gt", value: "10" }], sort: null });
addChart("sales", { kind: "pie", x: 2 }, { search: "", filters: [], sort: { col: 2, dir: "desc" } });
write("chart.json", chartCases);

// ---------------------------------------------------------------------------------------------
// 7. Export (the text the site puts in the downloaded file, minus the BOM)
// ---------------------------------------------------------------------------------------------
const exportCases = [];
for (const name of Object.keys(corpus)) {
  const L = loads[name];
  if (!L.profile.columnCount) continue;
  for (const format of ["csv", "tsv", "json"]) {
    exportCases.push({ name, format, text: ref.exportData(L.dataset, L.delimiter, L.profile, format) });
  }
}
// Exports with a query applied (what the table shows).
for (const qc of queryCases.filter((_, i) => i % 7 === 0)) {
  const L = loads[qc.name];
  const format = pick(["csv", "tsv", "json"]);
  const idx = ref.queryIndexes(L.dataset, L.profile.columns.map((c) => c.type), qc.q);
  exportCases.push({ name: qc.name, format, q: qc.q, text: ref.exportData(L.dataset, L.delimiter, L.profile, format, idx) });
}
// Unparse edge cases: values needing quotes.
const tricky = { columns: ["a b", " lead", "trail ", 'q"uote', "semi;colon", "tab\tx", "nl\nx", "cr\rx", "bom﻿x", "=sum", "plain"], rows: [["1", " 2", "3 ", '"', ";", "\t", "\n", "\r", "﻿", "=1+1", ""]] };
for (const d of [",", ";", "\t", "|"]) {
  exportCases.push({ name: "tricky", dataset: tricky, delimiter: d, text: ref.toDelimited(tricky, d) });
}
write("export.json", exportCases);

// ---------------------------------------------------------------------------------------------
// 8. Date.parse (V8) and toISOString
// ---------------------------------------------------------------------------------------------
const dateStrings = new Set([
  "", "2020", "2020-01", "2020-01-05", "2020-1-5", "2020-01-05T10:30", "2020-01-05T10:30:15", "2020-01-05T10:30:15.1",
  "2020-01-05T10:30:15.12", "2020-01-05T10:30:15.123", "2020-01-05T10:30:15.123456", "2020-01-05T10:30Z", "2020-01-05T10:30+05:30",
  "2020-01-05T10:30-0800", "2020-01-05T10:30+5:30", "2020-01-05T24:00", "2020-01-05T24:00:01", "2020-01-05T25:00", "2020-01-05T10:60",
  "2020-01-05 10:30", "2020-01-05 10:30:15", "2020-01-05 10:30 PM", "2020-01-05t10:30", "2020-02-30", "2020-02-31", "2021-02-29",
  "2020-13-01", "2020-00-10", "2020-01-32", "2020-01-00", "+002020-01-05", "-000001-01-01T00:00:00Z", "-000000-01-01", "+275760-09-13",
  "+275760-09-14", "-271821-04-20", "-271821-04-19", "0000-01-01", "0099-12-31", "1/5/2020", "01/05/2020", "12/31/2021", "13/25/2020",
  "2/29/2021", "7/4/21", "7/4/49", "7/4/50", "7/4/99", "7/4/100", "1-5-20", "1.5.2020", "25.12.2020", "1.13.2020", "Jan 5", "Jan 5 2020",
  "5 Jan 2020", "January 5, 2020", "5 January 2020 10:00", "Sun Jan 05 2020 10:00:00 GMT+0000", "Mon, 05 Jan 2020 10:00:00 GMT",
  "Mon, 05 Jan 2020 10:00:00 EST", "Jan 5 2020 10:00 pm", "Jan 5 2020 12:00 am", "Jan 5 2020 13:00 pm", "June 2020", "2020 June",
  "Product 1", "foo 12", "foo 13", "x 1 y", "a1", "1a", "1.5", "3.14", "10", "99", "50", "49 1", "12345", "123456789", "1234567890123",
  "12:30", "12 pm", "12:30 pm", "10:00 2020-01-05", "(note) 2020-01-05", "2020-01-05 (note)", "Jan (x) 5 2020", "Jan 5 2020 UTC",
  "Jan 5 2020 UTC+5", "Jan 5 2020 GMT-0800", "Jan 5 2020 GMT-08:00", "Jan 5 2020 10:00 +0100", "Jan 5 2020 10:00 -1", "Jan 5 2020 10:00 Z",
  "Jan 5 2020 10:00:30.5", "Jan 5 2020 10::", "Jan 5 2020 10:30:", "2020/01/05", "2020/1/5 10:00", "05-Jan-2020", "Jan-05-2020",
  "Tue 2020-01-05", "T", "Z", "today", "now", "NaN", "-1", "+1", "1e5", "0x10", "  2020-01-05  ", "2020-01-05\n", "\t1/2/2020",
  "2020-01-05T10:30:15.123Zjunk", "2020-01-05X", "20200105", "2020-01-05T1030", "1 2 3", "1 2 3 4", "31 12 2020", "2020 12 31",
  "Feb 30 2020", "dec 25", "DECEMBER 25 1999", "sept 9 2009", "mayday 1", "jun.5.2020", "5.jun.2020", "1:2:3", "1:2:3 2020-1-2",
  "1/2/2020 1:2:3.4567", "1/2/2020 24:00", "1/2/2020 24:01", "1/2/2020 12:00 am", "1/2/2020 0:00 am", "1/2/2020 13:00 am",
  "Jan 1 0", "Jan 1 49", "Jan 1 50", "Jan 1 100", "Jan 1 1000000000", "Jan 1 -5", "2020-01-05T10:30:15+24:00", "2020-01-05T10:30:15+23:59",
  " Jan 5 2020", "Jän 5 2020", "2020-01-05\u0000junk", "1/2/2020 PST", "1/2/2020 10:00 PDT", "1/2/2020 10:00 mst",
]);
for (const c of cellPool) dateStrings.add(c);
for (const c of cellPool) dateStrings.add(c.trim().replace(/^(\d{1,2})[/.](\d{1,2})[/.](\d{4})$/, "$3-$2-$1"));
const dateTokens = ["2020", "1", "05", "12", "31", "13", "99", "0", "123", "1234", "-", "/", ".", ":", " ", ",", "T", "Z", "+", "Jan", "march", "pm", "AM", "utc", "GMT", "EST", "(x)", ")", "foo", "t", "00", "24", "59", "60"];
for (let i = 0; i < 2500; i++) {
  let s = "";
  const n = randInt(1, 9);
  for (let k = 0; k < n; k++) s += pick(dateTokens);
  dateStrings.add(s);
}
const dateCases = [...dateStrings].map((s) => {
  const v = Date.parse(s);
  return { s, v: num(v), iso: Number.isNaN(v) ? undefined : new Date(v).toISOString() };
});
write("dates.json", dateCases);

// ---------------------------------------------------------------------------------------------
// 9. toNumber (the site's l()), 10. collation, 11. number formatting
// ---------------------------------------------------------------------------------------------
const numberStrings = new Set([
  "", " ", "0", "-0", "+0", "1", "-1", "+1", "1.5", ".5", "5.", "-.5", "1e3", "1E-3", "1e", "e5", "1,234", "1,234,567", "1,2345", "12,34",
  "1,234.5", "1,234a", ",123", "1, 234", "0x1F", "0X1f", "-0x1F", "0b101", "0o17", "0b2", "Infinity", "-Infinity", "NaN", "1_000",
  "  42  ", " 42 ", "﻿7", "4 5", "007", "1.2.3", "--1", "+-1", "1e400", "-1e400", "1e-400", "9007199254740993",
  "123456789012345678901234567890", "0.1", "0.30000000000000004", "1,000,000.000001", "$5", "12%", "1 000", "١٢", "１２", "1d", "1f",
  "0x", "0x1g", "1,234,", "1,234,5678", "1,234,567,890", "12,345.67e2", "1e+5", "1e-5", "4,2", "100,000 ", " ,000",
]);
for (const c of cellPool) numberStrings.add(c);
for (let i = 0; i < 400; i++) {
  let s = "";
  const n = randInt(1, 8);
  for (let k = 0; k < n; k++) s += pick(["1", "2", "0", "9", ",", ".", "e", "-", "+", " ", "x", "123", ",000", "E"]);
  numberStrings.add(s);
}
write("numbers.json", [...numberStrings].map((s) => ({ s, v: num(ref.toNumber(s)), missing: ref.isMissing(s) })));

const collStrings = [...cellPool].filter((s) => s.length < 40);
const collExtra = ["", "a", "A", "b", "B", "á", "Á", "ä", "æ", "ae", "ß", "ss", "ø", "o", "œ", "oe", "ı", "i", "þ", "z", "a1", "a01", "a2", "a10", "a 1", "a-1", "a_1",
  "1", "01", "001", "0", "00", "10", "9", "1.5", "1.10", "1,5", "x9y", "x10y", "x9", "x09", "$", "€", "£", "#1", "(a)", "[a]", "!", "?", ".", "a\tb", "a b", "ab",
  "Ab", "aB", "café", "cafe", "Cafe", "naïve", "naive", "résumé", "resume", "Zürich", "Zurich", "Ålesund", "Alesund", "São", "Sao", "Île", "Ile", "Ñu", "Nu",
  "東京", "大阪", "😀", "🎉", "α", "β", "Ω", "я", "日本", " a", " a", "a­", "a​", "é", "é", "Product 2", "Product 10", "product 1", "item-2",
  "item-10", "v1.2.3", "v1.10.0", "-5", "-10", "+5", "1e3", "1000", "2020-01-05", "2020-1-5", "1/5/2020", "10/5/2020", "Jan", "jan", "°C", "©", "§1", "¿qué?", "«x»",
  "×", "÷", "±1", "µ", "Þorn", "ð", "Đ", "ŋ", "ĸ", "Ŧ", "ƒ", "ǝ", "ȷ"];
const collAll = [...new Set([...collStrings, ...collExtra])];
const collCases = [];
for (let i = 0; i < 6000; i++) {
  const a = pick(collAll);
  const b = rand() < 0.3 ? pick(collExtra) : pick(collAll);
  collCases.push({ a, b, c: Math.sign(ref.collator.compare(a, b)) });
}
for (let i = 0; i < 1500; i++) {
  const mk = () => {
    let s = "";
    const n = randInt(0, 6);
    for (let k = 0; k < n; k++) s += pick(["a", "B", "c", "1", "2", "0", "10", "09", " ", "-", "_", ".", ",", "é", "E", "z", "Z", "$", "#", "\t", "~", "ø", "ß", "s"]);
    return s;
  };
  const a = mk(), b = mk();
  collCases.push({ a, b, c: Math.sign(ref.collator.compare(a, b)) });
}
write("collation.json", collCases);

const formatValues = new Set([0, -0, 1, -1, 0.5, 0.125, 0.1235, 1.005, 2.5, 3.14159265, 12.3456, 999.95, 1234.5678, 9999.5, 10000, 12345.678, 99999, 999999, 1e6, 1234567.89,
  -1234567.89, 1e9, 2.5e9, -3e9, 1e12, 1e21, 1e-7, 0.00012345, 123456789.123, 0.3333333333333333, 2 / 3, 1 / 7, 1e-10, 5e-324, 1.7976931348623157e308, NaN, Infinity, -Infinity, 0.045, 0.0005]);
for (let i = 0; i < 300; i++) formatValues.add((rand() - 0.5) * 10 ** randInt(-6, 12));
for (const c of statsCases) for (const k of ["min", "max", "sum", "mean", "median", "std"]) if (c.stats[k] !== undefined && c.stats.minIsNumber) formatValues.add(Number(c.stats[k]));
write("format.json", [...formatValues].map((x) => ({
  x: num(x),
  formatNumber: ref.formatNumber(x),
  formatNumber4: ref.formatNumber(x, 4),
  formatPercent: ref.formatPercent(x),
  chartLabel: Number.isFinite(x) ? ref.chartLabel(x) : undefined,
  histogramLabel: Number.isFinite(x) ? Number(x.toPrecision(4)).toLocaleString() : undefined,
  localeString: x.toLocaleString(),
})));

write("corpus.json", corpus);
