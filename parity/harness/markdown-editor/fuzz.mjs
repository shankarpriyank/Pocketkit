// Writes parity/fixtures/markdown-editor/fuzz.json: thousands of seeded random Markdown documents
// built from tricky fragments (every block and inline rule, their edge cases, CRLF, tabs, U+2028),
// plus longer documents whose blocks reach far ahead (unclosed fences, HTML blocks across blank
// lines, emphasis closed much later, big tables and lists). For each: marked's HTML, and for every
// fifth one the site's sanitized HTML. Guards the position-based lexer. Run: node fuzz.mjs (offline).
import { writeFileSync, mkdirSync } from "node:fs";
import { markdownToHtml, render } from "./reference.mjs";

const OUT = "/Users/priyank/AndroidStudioProjects/Pocketkit/parity/fixtures/markdown-editor/";
mkdirSync(OUT, { recursive: true });

// mulberry32: a small seeded generator with a long period (a plain LCG's low bits repeat quickly).
let seed = 20261205;
const rnd = (n) => {
  seed = (seed + 0x6d2b79f5) | 0;
  let t = seed;
  t = Math.imul(t ^ (t >>> 15), t | 1);
  t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
  return (((t ^ (t >>> 14)) >>> 0) % n);
};
const pick = (a) => a[rnd(a.length)];
const chance = (p) => rnd(1000) < p * 1000;

const blocks = [
  "# h", "## h ##", "#no", "####### x", "   # h", "    # code", "#\ttab", "# h #", "#  ", "# `c` *e*", "###### six", "## trailing #s ###",
  "===", "---", "  ===  ", "= =", "-- -", "==", "--",
  "***", "- - -", "___", " * * * ", "---\t", "_ _ _ _",
  "```", "```js", "~~~", "````", "``` x `y`", "   ```", "~~~~ info", "```\t", "  ~~~", "```python title=\"x\"", "````md",
  "<div>", "<div class=\"a\">", "</div>", "<DIV>", "<script>", "</script>", "<pre>", "</PRE>", "<style>x", "</style>", "<textarea>",
  "</textarea>", "<!-- c", "-->", "<!-->", "<!--->", "<?php", "?>", "<!DOCTYPE html>", "<![CDATA[", "]]>", "<custom-el a=\"1\">",
  "<span>", "</span>", "<a href='x'>", "</foo  >", "<details>", "<summary>s</summary>", "<p", "<x-y/>", "<br/>", "<table>",
  "<td>", "<script src=x>", "<ScRiPt>", "<div\n>", "<img src=\"a\" alt='b' x=y>", "<foo bar=\"baz\" />", "</div>trailing",
  "[a]: /u", "[a]: /u \"t\"", "[A  b]: <x y> 't'", "[a]:\n/u", "[a]: /u\n\"title\nmore\"", "[a]: /u (paren)", "[ ]: x",
  "[a\\]b]: x", "[foo]: /bar 'x", "[x]: y z", "[ref]: https://e.com/r \"R\"", "[Ü]: /uml", "[a]: <>", "[b]:  /b  ",
  "| a | b |", "|---|---|", "a | b", "--- | ---", "|:-:|-:|", "| x |", "|", "| a \\| b |", "|:--|", "| 1 | 2 | 3 |", "-|-",
  "- a", "* a", "+ a", "1. a", "2) b", "10. x", "-", "- [ ] t", "- [x] t", "  - nested", "    - deeper", "-\ttab", "1.",
  "1234567890. no", "* [X] up", "-  two", "1)  x", "- - x", "+ > q",
  "> q", ">q", "> > n", ">", "   > x", "> - li", "> ```", "> # h", "> ---", ">>> deep",
  "    code", "\tcode", "      more", "     ", "  \t  x",
];
const inlines = [
  "*em*", "**st**", "_u_", "__uu__", "***x***", "*a **b** c*", "a*b*c", "foo_bar_", "*", "**", "_", "__", "~~del~~", "~d~", "~~~",
  "`code`", "``a`b``", "` `", "`unclosed", "[l](u)", "[l](u \"t\")", "[l](<a b>)", "[l]( u )", "![i](s)", "![i](s 't')", "[r][a]",
  "[a][]", "[a]", "[A b]", "[x](y", "[[n]](u)", "[l](u(v)w)", "[l](u\\)", "<https://a.b>", "<a@b.co>", "https://x.y/z.",
  "www.x.org,", "a@b.cd", "mailto:a@b.cd", "xmpp:a@b.cd/r", "\\*", "\\\\", "\\", "\\[", "&amp;", "&#169;", "&#x1F600;", "&#0;",
  "&#12345678;", "&nbsp;", "&foo", "&foo;", "<b>", "</b>", "<!-- c -->", "<?x?>", "<!X y>", "<![CDATA[z]]>", "a  ", "x\\",
  "😀", "中文", "ü", "'", "\"", "<", ">", "&", "(", ")", "!", "#", "|", "ftp://f.g", "http://", "HTTP://X.Y", "_a_b", "*a*b",
  "a**b", "**a*", "*a**", "__a_", "_(_a_)_", "*(*a*)*", "**foo \"*bar*\" foo**", "~~a~", "~a~~", "word", "words here", "x",
  "lorem ipsum", "Dolor", "1", "42.", "e.g.", "U.S.A.", "snake_case_name", "a_b_c", "@x", "#tag", "a b", " ",
  "<a href=\"x\">a</a>", "<kbd>K</kbd>", "<span title=\"a>b\">s</span>", "``", "```", "\t", "  ", "![", "](", "][",
  "[a](b \"c\" )", "[a](</my url>)", "[link *em* `c`](/u)", "**[l](u)**", "*`c`*", "<www.x.y>", "https://a.b/c_(d)_e",
  "www.a.b/c?d=e&f=g.", "https://a.b/c;", "x@y.z_", "a.b@c.d.", "&copy;&reg;", "\\~\\~", "~~**a**~~",
];
const prefixes = ["", "", "", "", " ", "  ", "   ", "    ", "\t", "> ", "- ", "1. ", "* ", ">", "  - ", "> > ", "   > "];

function inlineLine() {
  const n = 1 + rnd(6);
  let s = "";
  for (let i = 0; i < n; i++) s += (i ? pick([" ", " ", "", "  ", "\t", " - "]) : "") + pick(inlines);
  return s;
}

function line() {
  const r = rnd(10);
  let s;
  if (r < 4) s = pick(blocks);
  else if (r < 6) s = pick(blocks) + " " + inlineLine();
  else if (r < 9) s = inlineLine();
  else s = pick(["", "", "   ", "\t"]);
  return (chance(0.3) ? pick(prefixes) : "") + s;
}

function doc(lines) {
  const out = [];
  for (let i = 0; i < lines; i++) out.push(line());
  let d = out.join("\n");
  if (chance(0.05)) d = d.replace(/\n/g, "\r\n");
  else if (chance(0.03)) d = d.replace(/\n/g, "\r");
  if (chance(0.5)) d += "\n";
  return d;
}

// Long-range documents: a block opens, a lot of ordinary text follows, then (maybe) it closes.
const filler = (n) => {
  const parts = [];
  for (let i = 0; i < n; i++) parts.push(chance(0.2) ? "" : inlineLine());
  return parts.join("\n");
};
const longOpeners = [
  ["```", "```"], ["~~~", "~~~"], ["````js", "````"], ["<script>", "</script>"], ["<pre>", "</pre> after"], ["<style>", "</STYLE>"],
  ["<!--", "-->"], ["<?x", "?>"], ["<!DOCTYPE", ">"], ["<![CDATA[", "]]>"], ["<div>", ""], ["<custom-tag>", ""], ["</closing>", ""],
  ["[label]: /url \"title", "end\""], ["[label]: /url (paren", "end)"], ["*start", "end*"], ["**start", "end**"], ["~~start", "end~~"],
  ["`start", "end`"], ["[text", "](url)"], ["> quote", ""], ["- item", ""], ["| a | b |\n|---|---|", ""], ["Title", "==="],
];
function longDoc() {
  const sections = 1 + rnd(4);
  const out = [];
  for (let s = 0; s < sections; s++) {
    const [open, close] = pick(longOpeners);
    out.push(open);
    out.push(filler(20 + rnd(150)));
    if (close && chance(0.7)) out.push(close);
    if (chance(0.5)) out.push("");
    out.push(doc(5 + rnd(20)));
  }
  return out.join("\n");
}

// Line starts: every character a block rule can begin with, after every indentation, then a short
// tail, so the port's quick first-character checks are exercised against the real rules.
const leads = [..."-_*#>`~+0123456789<|:=[!\\ \tax.)(", "\u00a0", "\u2028", "\u3000", "1.", "1)", "10.", "```", "~~~", "***", "---", "___", "===", "|-", ":-", "- [ ]", "<!--", "<div>", "</p>", "<?", "<!X", "[a]:"];
const indents = ["", " ", "  ", "   ", "    ", "     ", "\t", " \t", "\u00a0"];
const tails = ["", " ", "x", " x", "  x  ", "-", " - ", "|", " | b |", "=", "\t", "*", ">", "#", ":", "`", "1. x"];
function leadLine() {
  return pick(indents) + pick(leads) + pick(tails) + (chance(0.3) ? " " + inlineLine() : "");
}
function leadDoc(lines) {
  const out = [];
  for (let i = 0; i < lines; i++) out.push(chance(0.15) ? pick(["", " ", "  ", "\t", "   \t"]) : leadLine());
  return out.join("\n") + (chance(0.5) ? "\n" : "");
}

const cases = [];
for (let i = 0; i < 3000; i++) {
  const markdown = doc(1 + rnd(14));
  const c = { name: `fuzz-${i}`, markdown, marked: markdownToHtml(markdown) };
  if (i % 5 === 0) c.html = render(markdown, false);
  cases.push(c);
}
for (let i = 0; i < 150; i++) {
  const markdown = longDoc();
  const c = { name: `long-${i}`, markdown, marked: markdownToHtml(markdown) };
  if (i % 5 === 0) c.html = render(markdown, false);
  cases.push(c);
}
for (let i = 0; i < 1500; i++) {
  const markdown = leadDoc(2 + rnd(12));
  const c = { name: `lead-${i}`, markdown, marked: markdownToHtml(markdown) };
  if (i % 5 === 0) c.html = render(markdown, false);
  cases.push(c);
}
writeFileSync(OUT + "fuzz.json", JSON.stringify({ note: "seeded random documents; html (sanitized, remote images blocked) on every fifth", cases }));
console.log("fuzz fixtures:", cases.length);
