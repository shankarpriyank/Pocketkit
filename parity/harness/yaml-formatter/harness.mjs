// Writes parity fixtures for yaml-formatter (and the YAML library the json-studio YAML view uses).
// Offline: node parity/harness/yaml-formatter/harness.mjs
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { runYamlTool, yamlLibrary } from "./reference.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const outDir = path.resolve(here, "../../fixtures/yaml-formatter");
fs.mkdirSync(outDir, { recursive: true });

const SAMPLE = `# Service configuration
service:
  name: jellykit
  replicas: 3
  ports: [80, 443]
  env:
    LOG_LEVEL: info
    FEATURES:
      - local-first
      - offline
`;

const yamlDocs = [
  SAMPLE,
  "a: 1\nb: two\nc: 3.5\nd: true\ne: null\nf:\ng: ~\nh: yes\ni: 'quoted'\nj: \"dq\"\n",
  "- a\n- b\n-   - c\n    - d\n- key: value\n  other: 2\n- [x, y]\n- {p: 1, q: [2, 3]}\n",
  "version: '3.8'\nservices:\n  web:\n    image: nginx:1.25\n    ports:\n      - \"80:80\"\n      - 443:443\n    environment:\n      - DEBUG=false\n      - TZ=UTC\n    depends_on: [db]\n  db:\n    image: postgres:16\n    volumes:\n      - db-data:/var/lib/postgresql/data\nvolumes:\n  db-data: {}\n",
  "apiVersion: apps/v1\nkind: Deployment\nmetadata:\n  name: web\n  labels: {app: web, tier: frontend}\nspec:\n  replicas: 2\n  selector:\n    matchLabels:\n      app: web\n  template:\n    spec:\n      containers:\n        - name: web\n          image: \"nginx:latest\"\n          args: [\"--port\", \"8080\"]\n          resources:\n            limits: {cpu: 500m, memory: 128Mi}\n",
  "literal: |\n  line one\n  line two\n\n  after blank\nfolded: >\n  folded line\n  continues here\n\n  new paragraph\n    more indented\n  back\nstrip: |-\n  no newline\nkeep: |+\n  keep newlines\n\n\nlast: end\n",
  "indented: |2\n    two extra\n   one extra\nexplicit: >1\n  x\n   y\n",
  "plain: this is a\n  multi line\n\n  plain scalar\nsingle: 'it''s\n  folded'\ndouble: \"esc \\t tab \\n nl \\\\ bs \\x41 \\u00e9 \\U0001F600 \\\"q\\\"\n  cont\\\n  inued\"\n",
  "anchors:\n  base: &base\n    a: 1\n    b: 2\n  copy: *base\n  list: &l [1, 2]\n  again: *l\n  scalar: &s hello\n  ref: *s\n",
  "tagged:\n  s: !!str 123\n  i: !!int \"42\"\n  f: !!float 1\n  n: !!null \"\"\n  b: !!bool true\n  hex: !!int 0x1F\n  oct: !!int 0o17\n  bin: !!int 0b101\n  inf: !!float .inf\n  ninf: !!float -.Inf\n  nan: !!float .NaN\n  verbatim: !<tag:yaml.org,2002:str> 7\n  bang: ! 12\n  seq: !!seq [1]\n  map: !!map {a: 1}\n",
  "---\nfirst: 1\n---\nsecond: 2\n...\n---\n- third\n",
  "%YAML 1.2\n---\nwith: directive\n",
  "%TAG !e! tag:example.com,2000:\n---\nplain: value\n",
  "? complex key\n: complex value\n? |\n  block key\n: v\nsimple: ok\n",
  "# only a comment\n# another\n",
  "",
  "   \n\n",
  "\uFEFFbom: true\n",
  "crlf: yes\r\nlist:\r\n  - 1\r\n  - 2\r\n",
  "numbers:\n  - 1\n  - -1\n  - 0\n  - -0\n  - 1.0\n  - 1.5e3\n  - 1e3\n  - 012\n  - 0o17\n  - 0x1F\n  - 1_000\n  - .5\n  - +1\n  - 1e400\n  - 12345678901234567890\n  - 0.1\n  - -0.0\n  - .inf\n  - .nan\n",
  "strings:\n  - yes\n  - no\n  - on\n  - off\n  - y\n  - n\n  - True\n  - FALSE\n  - Null\n  - NULL\n  - ~\n  - 2026-01-01\n  - 2026-02-30\n  - 2026-01-01T10:00:00Z\n  - 1:30\n  - '<<'\n  - '='\n  - ''\n  - ' lead'\n  - 'trail '\n  - 'a: b'\n  - 'a #b'\n  - '#c'\n  - '- x'\n  - '[x]'\n  - '{y}'\n  - '@at'\n  - '`tick'\n  - '!bang'\n  - '&amp'\n  - '*star'\n  - '|pipe'\n  - '>gt'\n  - '%pc'\n  - \"'sq'\"\n  - '\"dq\"'\n  - '---'\n  - '...'\n  - '--- x'\n  - 'a\\b'\n",
  "unicode:\n  emoji: 😀\n  日本: 語\n  é: è\n  nbsp: \"a\\u00a0b\"\n  tab: \"a\\tb\"\n  nel: \"x\\Ny\"\n  ls: \"x\\Ly\"\n  bell: \"\\a\"\n  esc: \"\\e\"\n  zero: \"\\0\"\n  del: \"\\x7f\"\n  bom: \"\\ufeff\"\n",
  "long: " + "word ".repeat(40).trim() + "\nlonger: " + "lorem ipsum dolor sit amet ".repeat(8).trim() + "\nnospace: " + "x".repeat(150) + "\nmulti: \"line1\\nline2 " + "y ".repeat(70) + "end\"\n",
  "nested:\n" + Array.from({ length: 10 }, (_, i) => "  ".repeat(i + 1) + "l" + i + ":\n").join("") + "  ".repeat(11) + "leaf: 1\n",
  "keys:\n  1: one\n  b: bee\n  10: ten\n  2: two\n  true: t\n  null: n\n  1.5: f\n  \"01\": z\n  a: aa\n",
  "empty_flow:\n  m: {}\n  s: []\n  nested: [[], {}, [[]]]\n",
  "flow: {a: 1, b: [x, y, {c: d}], 'e f': \"g\", h: , ? i : j}\nseq: [a: 1, b, ? c : d]\n",
  "spaces:   value   \nafter: v # comment\nhash: a#b\n",
  "- &a x\n- *a\n- &b [1]\n- *b\n",
  "multiline_key_seq:\n- a\n- b\nnext: c\n",
  "a:\n  - b\n  -\n    c: d\n  - - e\n    - f\n",
  "x: 'line\n\n  two'\ny: \"a\n  \n  b\"\n",
  "str: !!str\nempty_tag: !\n",
  "deep: " + "[".repeat(60) + "1" + "]".repeat(60) + "\n",
  "name: CI\non:\n  push:\n    branches: [main]\n  pull_request:\njobs:\n  build:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v4\n      - name: Setup\n        uses: actions/setup-node@v4\n        with:\n          node-version: 20\n      - run: |\n          npm ci\n          npm test -- --coverage\n      - name: Long command\n        run: >-\n          echo one &&\n          echo two\n",
  "openapi: 3.0.0\ninfo:\n  title: Sample API\n  version: 0.1.9\npaths:\n  /users/{id}:\n    get:\n      summary: Returns a user by ID.\n      parameters:\n        - name: id\n          in: path\n          required: true\n          schema:\n            type: integer\n            format: int64\n            minimum: 1\n      responses:\n        '200':\n          description: OK\n        default:\n          description: Unexpected error\n",
  "- hosts: webservers\n  vars:\n    http_port: 80\n    max_clients: 200\n  remote_user: root\n  tasks:\n  - name: ensure apache is at the latest version\n    yum:\n      name: httpd\n      state: latest\n  - name: write the apache config file\n    template:\n      src: /srv/httpd.j2\n      dest: /etc/httpd.conf\n    notify:\n    - restart apache\n",
  "# comment\nkey: value # trailing\n# between\nother:\n  # inside\n  - a # item comment\n  # mid\n  - b\n",
  "seq_of_blocks:\n  - |\n    first\n    block\n  - >\n    folded\n    text\n  - |+\n    keep\n\n  - last\n",
  "defaults: &defaults\n  adapter: postgres\n  host: localhost\ndevelopment:\n  database: dev\n  <<: *defaults\n",
  "matrix: {os: [ubuntu, macos], node: [18, 20], include: [{os: windows, node: 20}]}\n",
  "quoted_keys:\n  \"a b\": 1\n  'c:d': 2\n  ? e\n  : 3\n",
  "times:\n  - 12:30:00\n  - 2026-12-05T10:00:00+05:30\n  - 1_000_000\n  - 0b1010\n  - 0x_FF\n  - +.5\n  - 6.02e+23\n  - 1e-7\n",
];

const yamlErrors = [
  "a: 1\n b: 2\n",
  "a: 1\na: 2\n",
  "key: [1, 2\n",
  "key: {a: 1\n",
  "key: 'unterminated\n",
  "key: \"unterminated\n",
  "\tkey: tab\n",
  "a:\n\t- b\n",
  "- a\n - b\n",
  "a: b: c\n",
  "[a, b]: c\n",
  "? [a]\n: b\n",
  "*undefined\n",
  "&a\n&b x\n",
  "!!binary aGVsbG8=\n",
  "!!timestamp 2020-01-01\n",
  "!custom foo\n",
  "!e!x foo\n",
  "!!bool yes\n",
  "!!int 1.5\n",
  "!!set {a}\n",
  "!!omap [a: 1]\n",
  "%YAML 2.0\n---\na: 1\n",
  "%YAML 1.1\n%YAML 1.2\n---\na\n",
  "%FOO bar\nnot: allowed\n",
  "a: \"bad \\q escape\"\n",
  "a: \"\\xZZ\"\n",
  "--- a\n--- b\n--- 'c\n",
  "a: |\n  ok\n bad\n",
  "a: |0\n  x\n",
  "a: |++\n  x\n",
  "a: |x\n",
  "key: value\n  extra: indented\n",
  "- [a, b] c\n",
  "{a: 1, a: 2}\n",
  "[a, , b]\n",
  "a\0b\n",
  "a: \u0001\n",
  "a: 'x\u0002'\n",
  "[\n",
  "{\n",
  "deep: " + "[".repeat(101) + "1" + "]".repeat(101) + "\n",
  "--- &a !!str\n...\n*a\n",
  "a: &x [*x]\n",
  "...\n--- x\n... y\n",
  "key:\n- a\n -b\n",
  "a: b\n- c\n",
  "- a\nb: c\n",
  "? a\n? b\nc\n",
  "foo: \"bar\nbaz\n---\n",
  "@reserved\n",
  "`reserved\n",
  "a: [b]c\n",
  "!<tag:yaml.org,2002:int> x\n",
  "!!str &a !!int 1\n",
];

const jsonInputs = [
  '{"a":1,"b":[1,2,{"c":null}],"d":"text","e":true}',
  '{"name":"x","list":[],"obj":{},"nested":[[1,[2,[3]]]]}',
  '[1,2.5,-0,1e21,1e-7,123456789012345678901234567890,0.1]',
  '"just a string"',
  "null",
  "42",
  '{"b":1,"a":2,"10":3,"2":4,"01":5}',
  '{"yes":"no","on":"off","null":"~","n":"y","true":"false","1":"2"}',
  '{"strs":["", " ", "  x", "x  ", "a: b", "#x", "- y", "a #b", "it\'s", "say \\"hi\\"", "multi\\nline", "multi\\nline\\n", "trail\\n\\n", "\\n", "\\nlead", "  \\nsp", "tab\\there", "ctl\\u0001x", "\\u00a0", "😀", "\\ud800", "2026-01-01", "1:30", "0x10", "1_0", "=", "<<", "---", "... x", "@", "`", "%", "!", "&", "*", "|", ">", "?", "?x", "-", "-x", ":", ":x", "x:", "x:y", "x: y", "{", "}", "[", "]", ",", "a,b", "~", ".inf", ".nan", "1e3", "1.0", "+1", ".5", "0o7", "07", "08"]}',
  '{"long":"' + "word ".repeat(40).trim() + '","verylong":"' + "lorem ipsum dolor sit amet ".repeat(12).trim() + '","indented":"  ' + "a ".repeat(60) + '","multi":"' + "first line that is quite long ".repeat(5) + '\\nsecond"}',
  '{"text":"line1\\nline2\\n\\nline4","lead":" leading space\\nnext","keep":"a\\n\\n\\n","nl":"\\n","nl2":"\\n\\n","cr":"a\\rb","mixed":"a \\nb","sp_end":"a\\n "}',
  '{"k\\ney":"multi-line key","long key ' + "k".repeat(1100) + '":1,"":"empty key"," ":"space key"}',
  '[[1,2],[[3]],[],{"a":[{"b":[]}]}]',
  '[{"a":1,"b":2},{"c":[1,2]},[{"d":1}],"x"]',
  '{"a":"b"',
  "{'a':1}",
  "",
  "[1,]",
];

const strings = [
  "", " ", "a", "hello world", "  lead", "trail  ", "a: b", "a:b", "a #b", "a#b", "#x", "- x", "-x", "? x", "?x", ": x", ":x", "[x]", "{x}", "x]", "x,y",
  "'", '"', "it's", "@x", "`x", "!x", "&x", "*x", "|x", ">x", "%x", "yes", "No", "ON", "off", "y", "N", "true", "False", "null", "Null", "~", "-", "--", "---", "--- x", "...", "... x",
  "123", "-1", "+1", "1.5", ".5", "1e3", "1E3", "1.5e3", "0x1F", "0o17", "017", "0b101", "1_000", "1:30", "190:20:30", "1:30.5", ".inf", "-.inf", ".NaN", "1.", "-", "-.", ".", "._",
  "2026-01-01", "2026-1-1", "2026-02-29", "2024-02-29", "2026-02-30", "2026-13-01", "2026-00-10", "2026-01-01T10:00:00Z", "2026-01-01 10:00:00", "2026-01-01T25:00:00Z", "2026-01-01t10:00:00.5+05:30", "2026-01-01T10:00:00 +5",
  "<<", "=", "==", "a=b", "\t", "a\tb", "\u007f", "\u0085", "\u00a0", "\u2028", "\ufeff", "\ufffe", "\u0001", "\u001b", "\u0000", "\ud800", "\udc00", "😀", "日本語", "é", "a\\b",
  "multi\nline", "multi\nline\n", "trail\n\n", "\n", "\n\n", "\nlead", " \nx", "x\n ", "a \nb", "a\n b", "a\n\nb", "a\r\nb", "a\rb", "  x\n  y",
  "word ".repeat(30).trim(), "lorem ipsum ".repeat(15).trim(), "x".repeat(130), "a ".repeat(25) + "b".repeat(80) + " c", " " + "y ".repeat(60), "first " + "z".repeat(45) + " " + "w".repeat(45) + " end",
  "para one " + "q ".repeat(50) + "\n\n  indented line\nnext " + "r ".repeat(50), "x".repeat(1030), "k ".repeat(600),
];

const toolCases = [];
for (const text of [...yamlDocs, ...yamlErrors]) {
  for (const mode of ["format", "to-json"]) {
    for (const indent of ["2", "4"]) {
      for (const sortKeys of mode === "format" ? [false, true] : [false]) {
        toolCases.push({ text, mode, indent, sortKeys, result: runYamlTool(text, mode, indent, sortKeys) });
      }
    }
  }
}
for (const text of jsonInputs) {
  for (const indent of ["2", "4"]) {
    for (const sortKeys of [false, true]) toolCases.push({ text, mode: "from-json", indent, sortKeys, result: runYamlTool(text, "from-json", indent, sortKeys) });
  }
}

// Direct dumps of tricky strings in several positions, for both widths the site uses.
const lib = yamlLibrary();
const dumpCases = [];
for (const s of strings) {
  for (const [lineWidth, indent] of [[100, 2], [120, 2], [100, 4]]) {
    for (const [shape, value] of [["top", s], ["value", { key: s }], ["item", [s]], ["key", { [s]: 1 }], ["nested", { a: { b: [s, { c: s }] } }]]) {
      let out;
      try {
        out = { ok: true, text: lib.dump(value, { indent, lineWidth, noRefs: true }) };
      } catch (e) {
        out = { ok: false, error: e.message };
      }
      dumpCases.push({ s, shape, lineWidth, indent, out });
    }
  }
}

const write = (name, data) => fs.writeFileSync(path.join(outDir, name), JSON.stringify(data, null, 1) + "\n");
write("tool.json", toolCases);
write("dump.json", dumpCases);
console.log(`tool: ${toolCases.length}, dump: ${dumpCases.length}`);
