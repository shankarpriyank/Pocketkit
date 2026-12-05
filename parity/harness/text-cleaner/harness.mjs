// Writes parity/fixtures/text-cleaner/*.json. Run: node harness.mjs (offline).
import { writeFileSync, mkdirSync } from "node:fs";
import { OPS, KINDS, run, setRandomStream } from "./reference.mjs";

const OUT = "/Users/priyank/AndroidStudioProjects/Pocketkit/parity/fixtures/text-cleaner/";
mkdirSync(OUT, { recursive: true });

const lines = `banana
Apple
apple
  cherry  
banana

10 items
2 items
1 item
Zebra
éclair
eclair
Éclair
  
date	with	tabs
file10.txt
file2.txt
file1.txt
x
😀 emoji line
APPLE`;
const html = `<html><head><style>body { color: red }</style><script type="text/javascript">alert("<b>hi</b>")</script></head>
<body><h1 class="title">Title &amp; more</h1><p>Some&nbsp;text with &lt;tags&gt; &quot;quoted&quot; and &#39;single&#39;.</p>
<SCRIPT>bad()</script><STYLE>p{}</Style><br/><img src="x.png" alt="pic"> &amp;lt; double</body></html>`;
const prose = `Visit https://example.com/path?q=1&r=2, or www.example.org/page. Also (http://foo.bar/baz) and https://a.b/c...
Email me at jane.doe+tag@example.co.uk or JOHN_SMITH@Mail.Example.COM; not an email: foo@bar or @handle.
Hashtags: #KMP #kotlin_2 #日本語 #café ##double a#b #123 #. Mentions: @alice @bob.smith @carol_ @dave. @x @user@example.com
Write to support@company.io and ping @company.io @team. Numbers: 42, -7, 3.14, 1,000,000, 1 000, -0.5, 2024-12-05, v1.2.3, 12ab 007.
Phones: +1 (555) 123-4567, 555.123.4567, +44 20 7946 0958, 123-45, 0800 123 4567.
“Smart” ‘quotes’ – dashes — ellipsis… ‚low‛ „low double“ prime′ double″.`;
const numbered = ` 1. First
2) Second
3: Third
4] Fourth
5 Fifth
  12.   Twelfth
13Not numbered
1.5 decimal
  7.\tTabbed`;
const spaces = "  lots   of    spaces  \nand\ttabs\t\there  \n nbsp  here em\r\n   leading three\n single lead\ntrailing    after ls  para";
const crlf = "one\r\ntwo\r\n\r\ntwo\r\nthree  \r\n  four\r\n";
const inputs = { empty: "", newline: "\n", lines, html, prose, numbered, spaces, crlf, unicode: "Ünïcödé\nünïcödé\nΣΑΣ\nσας\n中文\n日本\nعربي\n😀\n👍🏽\n", long: "" };
for (let i = 0; i < 300; i++) inputs.long += `line ${(i * 7919) % 101} item${i % 13} https://site${i % 5}.com/${i} user${i}@mail${i % 3}.com\n`;

const cases = [];
const add = (name, options) => {
  for (const [inputName, text] of Object.entries(inputs)) cases.push({ name, input: inputName, text, options, expected: run(text, options) });
};
for (const op of OPS) if (op.id !== "shuffleLines") add(`op ${op.id}`, { ops: op.id });
add("default ops", {});
add("several ops", { ops: "trimLines,collapseSpaces,removeEmptyLines,dedupeLinesInsensitive,sortNatural,smartQuotesToStraight" });
add("reverse and dedupe", { ops: "dedupeLines,reverseLines,stripHtml,removeUrls,removeEmails" });
for (const k of KINDS) for (const unique of [true, false]) add(`extract ${k.id} unique=${unique}`, { mode: "extract", kind: k.id, unique });

// Shuffles with a fixed random stream (fresh at the start of each case).
const stream = new Uint8Array(512);
let s = 0x1234567;
for (let i = 0; i < stream.length; i++) { s = (Math.imul(s, 1103515245) + 12345) >>> 0; stream[i] = s >>> 24; }
const shuffles = [];
for (const [inputName, text] of Object.entries(inputs)) {
  setRandomStream(stream);
  shuffles.push({ input: inputName, text, options: { ops: "shuffleLines" }, expected: run(text, { ops: "shuffleLines" }) });
  setRandomStream(stream);
  shuffles.push({ input: inputName, text, options: { ops: "trimLines,shuffleLines" }, expected: run(text, { ops: "trimLines,shuffleLines" }) });
}
writeFileSync(OUT + "clean-extract.json", JSON.stringify({ cases }));
writeFileSync(OUT + "shuffle.json", JSON.stringify({ streamHex: Buffer.from(stream).toString("hex"), cases: shuffles }));
console.log("text-cleaner fixtures:", cases.length, "clean/extract,", shuffles.length, "shuffle");
