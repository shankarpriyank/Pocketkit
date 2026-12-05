// Writes parity fixtures for json-studio. Offline; run with a big stack so the site's recursive
// validator reaches its own "Nesting is too deep." check instead of a stack overflow:
//   node --stack-size=8000 parity/harness/json-studio/harness.mjs
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { parseJson, worker, formatBytes, formatNumber } from "./reference.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const outDir = path.resolve(here, "../../fixtures/json-studio");
fs.mkdirSync(outDir, { recursive: true });

const SAMPLE = `{
  "project": "Jellykit",
  "version": 1.2,
  "local": true,
  "tags": ["privacy", "offline", "tools"],
  "owner": { "name": "Ada Lovelace", "email": "ada@example.com" },
  "items": [
    { "id": 1, "name": "Photo Editor", "category": "create", "rating": 4.8, "updated": "2026-09-01T10:00:00Z" },
    { "id": 2, "name": "PDF Studio", "category": "documents", "rating": 4.6, "updated": "2026-08-14T08:30:00Z" },
    { "id": 3, "name": "CSV Studio", "category": "data", "rating": null, "updated": "2026-07-22T17:45:00Z" }
  ]
}`;

const nested = (n) => "[".repeat(n) + "]".repeat(n);
const nestedObj = (n) => '{"a":'.repeat(n) + "1" + "}".repeat(n);

const valid = [
  SAMPLE,
  "{}",
  "[]",
  "  {\n}  ",
  '{"a":{},"b":[],"c":[{}],"d":[[]]}',
  "42",
  '"just a string"',
  "true",
  "false",
  "null",
  "-0",
  "0",
  "[1.0, 1e21, 1e-7, 0.1, 1E+2, 100, 1e20, 123e-20, 0.000001, 1.5e300, 2.5E-5]",
  "[123456789012345678901234567890, 9007199254740993, 9007199254740992, -9007199254740993]",
  "[1e400, -1e400, 5e-324, 2e-324, 1.7976931348623157e308, 4.9e-324, 1e-400]",
  "[0.30000000000000004, 3.14159265358979323846, 1e-6, 1e-7, 123456.789e3, -1.0e-10]",
  '["\\u0000", "\\u001f", "\\u007f", "\\b\\f\\n\\r\\t", "\\/", "\\"quoted\\"", "back\\\\slash"]',
  '["\\ud800", "\\udc00x", "\\ud83d\\ude00", "😀", "\\u2028\\u2029", "é", "\\u00e9", "日本語"]',
  '{"b":1,"a":2,"1":3,"10":4,"2":5,"01":6,"-1":7,"4294967295":8,"4294967294":9,"1.5":10,"":11," ":12}',
  '{"a":1,"b":2,"a":3}',
  '{"__proto__":{"x":1},"constructor":2,"toString":3}',
  '[{"__proto__":5,"a":1},{"__proto__":{"x":1},"b":2},{"__proto__":null,"c":3},{"d":{"__proto__":[1,2]}},{"e":{"__proto__":{}}}]',
  '{"__proto__":[{"a":1}],"rows":[{"__proto__":1}]}',
  '{"zeta":{"b":[{"d":1,"c":2}],"a":null},"Alpha":true,"alpha":false,"_x":1,"Ä":2,"z":3,"10":4,"9":5}',
  '{"emoji😀":1,"ключ":2,"\\u00e9":3,"e\\u0301":4}',
  "\uFEFF{\"bom\":true}",
  "\n\t {\"ws\" : [ 1 , 2 ] } \r\n",
  nested(50),
  nestedObj(40),
  nested(200),
  JSON.stringify(Array.from({ length: 300 }, (_, i) => ({ i, sq: i * i, half: i / 2, s: "x".repeat(i % 7) }))),
  '[{"a":1,"b":{"c":2,"d":[1,2,3]},"e":[{"f":1},{"g":2}]},{"a":"x","h":null,"b":{"c":"y"}},{"z":{}}]',
  '{"meta":{"count":2},"rows":[{"id":1,"tags":["a","b"],"note":"has, comma"},{"id":2,"tags":[],"note":" padded "}]}',
  '{"meta":{"count":2},"empty":[],"nums":[1,2],"rows":[[1,2],[3,4]]}',
  '[[1,2],[3,"x"],[{"a":1}]]',
  '[1, "two", null, true, 4.5]',
  '[null, {"a":1}]',
  '{"a":"line\\nbreak","b":"quote\\"inside","c":"cr\\rx","d":"bom\\ufeffx","e":1e21}',
  '[{"1":"one","b":2},{"0":"zero","b":3}]',
  '[[{"a":1},5]]',
  '{"x":{"y":{"z":[{"deep":true}]}}}',
  '[{"a":[{"b":1}]},{"a":[]},{"a":{}}]',
  '{"s1":"2026-09-01T10:00:00Z","s2":"2026-09-01","s3":"ada@example.com","s4":"https://example.com/x","s5":"123e4567-e89b-12d3-a456-426614174000","s6":"192.168.0.1","s7":"2026-09-01 10:00","s8":"2026-09-01T10:00:00.123+05:30","s9":"ada\\u00a0@x.com","s10":"HTTP://EX.COM","s11":"999.999.999.999","s12":"2026-09-01\\n","s13":"a@b.c d","s14":"ftp://x y"}',
  '[1, 2.5, 3]',
  '[1, "a"]',
  '[1, null, "a", true]',
  '[{"a":1,"b":"x"},{"a":2.5,"c":true},{"a":null}]',
  '[[1],[2.5],["x"]]',
  '[[], [1]]',
  '[{"a":1}, [1]]',
  '[{"a":1}, [1], "x"]',
  '[{"a":1}, 2, {"b":2}]',
  '["2026-01-01", "2026-01-02T00:00:00Z", "x"]',
  '["a@b.co", "c@d.co"]',
  '[{"p":{"q":1}},{"p":{"r":"s"}},{"p":{"q":2.5,"r":"t"}}]',
  '{"id":1e300,"neg":-5,"fl":-0.5,"big":1e21}',
];

const linesInputs = [
  '{"a":1}\n{"b":2}\n',
  '{"a":1}\r\n{"b":2}\r\n\r\n[3]\n"x"',
  '\n\n{"only":true}\n\n',
  '{"z":1,"a":2}\n{"b":[1,{"y":1,"x":2}]}',
  '1\n2\n3',
  '{"a":1}\n{"b":2,}\n{"c":3}',
  '{"a":1}\n  \n{"b" 2}',
  '{"a":1}\r\n{"b":"\\q"}',
  "",
  "   \n  ",
  "\uFEFF{\"a\":1}\n{\"b\":2}",
];

const invalid = [
  "   ",
  "",
  "\uFEFF",
  "{",
  "[",
  '{"a":1,}',
  "[1,2,]",
  "[,]",
  "{,}",
  "{a:1}",
  "{$x:1}",
  "{'a':1}",
  "['a']",
  "[undefined]",
  "[NaN]",
  "[Infinity]",
  "[-Infinity]",
  '{"a" 1}',
  '{"a":1 "b":2}',
  "[1 2]",
  '"abc',
  '"a\nb"',
  '"a\tb"',
  '"\\x"',
  '"\\u12G4"',
  '"\\u12"',
  '"\\',
  '"abc\\',
  "01",
  "-01",
  "-",
  "1.",
  "1.e5",
  "1e",
  "1e+",
  ".5",
  "+1",
  "{} x",
  "[1]]",
  "tru",
  "nul",
  "True",
  "}",
  "]",
  ":",
  '{"a":}',
  '{"a":1}\n{"b":2}',
  '{\n  "name": "x",\n  "list": [1, 2,\n  ]\n}',
  '{\n  "a": 1\n  "b": 2\n}',
  '{\n\t"key": "value",\n\t"bad": \'single\'\n}',
  "😀",
  '{"a":😀}',
  '["ok", ]',
  '{"a":1}}',
  "[\n1,\n2\n",
  '{"a":"b"\r\n,"c"}',
  "null null",
  "\uFEFF\uFEFF{}",
  '{"a":1}\u00a0',
  "[1,\u2028 2]",
  '{"key\nbroken":1}',
  "[-]",
  "[1e5.5]",
  "[0x10]",
  "[1_000]",
  "{\"a\":[1,{\"b\":[}]}",
  "[\"\\ud800\" \"x\"]",
  "[".repeat(100),
  "[".repeat(10001),
  "[".repeat(10000) + "1" + "]".repeat(9999),
  '{"a":'.repeat(10001) + "1" + "}".repeat(10000),
  '{"a":'.repeat(500) + "1" + "}".repeat(499),
];

const indents = [2, 4, "\t", 0];
const formatCases = [];
for (const text of valid) {
  for (const indent of indents) {
    for (const sortKeys of [false, true]) formatCases.push({ text, indent, sortKeys, lines: false, result: worker.format({ text, indent, sortKeys, lines: false }) });
  }
}
for (const text of [nested(10000), nestedObj(3000)]) formatCases.push({ text, indent: 0, sortKeys: true, lines: false, result: worker.format({ text, indent: 0, sortKeys: true, lines: false }) });
for (const text of invalid) formatCases.push({ text, indent: 2, sortKeys: false, lines: false, result: worker.format({ text, indent: 2, sortKeys: false, lines: false }) });
for (const text of linesInputs) {
  for (const indent of indents) {
    for (const sortKeys of [false, true]) formatCases.push({ text, indent, sortKeys, lines: true, result: worker.format({ text, indent, sortKeys, lines: true }) });
  }
}

const viewCases = [];
for (const text of [...valid, ...invalid.slice(0, 20)]) {
  for (const lines of [false]) {
    const entry = { text, lines };
    entry.analyze = worker.analyze({ text, lines });
    entry.schema = worker.schema({ text, lines });
    entry.yaml = worker.yaml({ text, lines });
    try {
      entry.csv = worker.csv({ text, lines });
    } catch (e) {
      entry.csv = { throws: e.message };
    }
    viewCases.push(entry);
  }
}
for (const text of linesInputs) {
  const entry = { text, lines: true };
  entry.analyze = worker.analyze({ text, lines: true });
  entry.schema = worker.schema({ text, lines: true });
  entry.yaml = worker.yaml({ text, lines: true });
  try {
    entry.csv = worker.csv({ text, lines: true });
  } catch (e) {
    entry.csv = { throws: e.message };
  }
  viewCases.push(entry);
}

const helperCases = {
  formatBytes: [0, 1, 214, 1023, 1024, 1536, 10240, 102400, 1048575, 1048576, 1572864, 123456789, 5e12, 3e15].map((n) => ({ n, out: formatBytes(n) })),
  formatNumber: [0, 1, 12, 1234, 1234567, 0.5, 2.345, 1e21].map((n) => ({ n, out: formatNumber(n) })),
};

const write = (name, data) => fs.writeFileSync(path.join(outDir, name), JSON.stringify(data, null, 1) + "\n");
write("format.json", formatCases);
write("views.json", viewCases);
write("helpers.json", helperCases);
console.log(`format: ${formatCases.length}, views: ${viewCases.length}, helpers: ${helperCases.formatBytes.length + helperCases.formatNumber.length}`);
