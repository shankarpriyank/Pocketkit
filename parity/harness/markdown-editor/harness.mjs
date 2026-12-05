// Writes parity/fixtures/markdown-editor/render.json: for each Markdown sample, marked's HTML and the
// site's final sanitized HTML (remote images blocked, and allowed). Run: node harness.mjs (offline).
import { writeFileSync, mkdirSync } from "node:fs";
import { markdownToHtml, render } from "./reference.mjs";

const OUT = "/Users/priyank/AndroidStudioProjects/Pocketkit/parity/fixtures/markdown-editor/";
mkdirSync(OUT, { recursive: true });

const siteSample = `# Markdown Editor

Write on the left, see the **sanitized preview** on the right. Everything stays in this browser, drafts autosave locally.

## Features

- GitHub-flavored Markdown: tables, task lists, ~~strikethrough~~
- Code blocks with \`inline code\`
- Export as \`.md\` or a standalone \`.html\` file

| Tool | Runs |
| ---- | ---- |
| Preview | Locally |
| Export | Locally |

- [x] Write
- [ ] Ship

> Remote images are blocked by default so previewing never contacts other servers.

\`\`\`js
const local = true;
\`\`\`
`;

const samples = {
  empty: "",
  blank: "   \n\n",
  siteSample,
  headings: "# H1\n## H2 ##\n### H3 with `code` and *em*\n#### H4\n##### H5\n###### H6\n####### not a heading\n#hashtag\n\nSetext 1\n===\n\nSetext 2\n---\n",
  emphasis: "*em* _em_ **strong** __strong__ ***both*** ___both___ **_mixed_** *__mixed__*\nintra*word*em intra_word_no snake_case_name\n**unclosed and *nested **deep** text*\n* not a list because no space?*\n",
  emphasisEdge: "*foo**bar**baz*\n**foo*bar*baz**\n*(*foo*)*\n_foo_bar_baz_\n**foo \"*bar*\" foo**\n*foo *bar**\n__foo, __bar__, baz__\n",
  code: "Inline `code` and ``code with ` tick`` and ` spaced `.\n\n    indented code\n    line 2\n\n\n    after blank\n\n```\nplain fence\n```\n\n```python title=\"x\"\ndef f():\n    return 1 < 2 & 3\n```\n\n~~~\ntilde fence\n~~~\n\n   ```js\n   indented fence\n     keeps relative\n   ```\n\n```\nunclosed fence\n",
  blockquote: "> quote line 1\nlazy continuation\n> > nested\n> back\n\n> - list in quote\n> - item 2\n\n> # heading in quote\n> ```\n> code in quote\n> ```\n",
  lists: "- a\n- b\n  - nested b1\n  - nested b2\n- c\n\n1. one\n2. two\n3. three\n\n5) five\n6) six\n\n* loose 1\n\n* loose 2\n\n+ plus\n+ list\n\n- item with\n\n  paragraph inside\n\n- [x] done task\n- [ ] open task\n- [X] upper X\n\n10. ten\n11. eleven\n",
  listEdge: "1. a\n1. b\n\n- \n  empty first line item\n- next\n\n-  two spaces\n-\ttab item\n\n2. starts at two\n\n- a\n    - four-space nested\n\n* [ ] task loose\n\n* [x] task loose 2\n\n- item\n***\n- after hr\n",
  tables: "| Left | Center | Right | None |\n|:-----|:------:|------:|------|\n| a | **b** | `c` | d \\| e |\n| 1 | 2 | 3 |\n\nNo leading pipe | here\n--- | ---\nx | y\n\n| single |\n|---|\n| row |\n\n| bad | table |\n|---|\n| x | y |\n",
  links: "[inline](https://example.com) [titled](https://example.com \"Title & more\") [rel](/path/to?a=1&b=2)\n[ref link][ref] [collapsed][] [shortcut]\n<https://autolink.com/x?y=1> <mailto:me@example.com> <me@example.com>\nhttps://gfm.autolink.com/path. www.example.org, and me@mail.example.co.uk!\n[empty]() [spaces](<url with spaces>) [parens](https://e.com/a_(b)_c)\n[nested [brackets]](https://e.com) [js](javascript:alert(1)) [data](data:text/html,x)\n\n[ref]: https://example.com/ref \"Ref Title\"\n[collapsed]: /collapsed\n[shortcut]: <https://short.cut>\n",
  images: "![alt text](https://example.com/img.png \"Img title\")\n![local](./img.png) ![data](data:image/png;base64,iVBORw0KGgo=) ![blob](blob:https://x/y)\n![**bold** alt](https://e.com/b.png) [![linked image](https://e.com/i.png)](https://e.com)\n![ref image][img]\n\n[img]: https://e.com/ref.png\n",
  html: "<div class=\"note\">\n*not markdown inside*\n</div>\n\n<details><summary>More</summary>\n\nHidden **text**\n\n</details>\n\nInline <kbd>Ctrl</kbd>+<kbd>C</kbd>, <sup>sup</sup>, <span style=\"color:red\" onclick=\"x()\">span</span>.\n\n<script>alert('x')</script>\n\n<!-- comment -->\n\n<iframe src=\"https://e.com\"></iframe>\n\n<img src=\"https://e.com/x.png\" onerror=\"alert(1)\" alt=\"raw\">\n\n<form><input type=\"text\"><button>Go</button></form>\n",
  breaks: "line with two spaces  \nnext line\nline with backslash\\\nnext\nsoft\nbreak\n",
  hr: "---\n***\n___\n- - -\n* * *\n",
  entities: "&copy; &amp; &lt;tag&gt; &#169; &#x1F600; &#0; &unknown; AT&T 5 > 3 < 4 \"quotes\" 'apos'\n",
  escapes: "\\*not em\\* \\_ \\# \\[not link\\](x) \\` \\\\ \\< \\> \\| \\~\\~not del\\~\\~ \\a\n",
  strikethrough: "~~deleted~~ ~single~ ~~~triple~~~ ~~ spaced ~~ a~~b~~c\n",
  unicode: "# Ünïcödé — “quotes” ‘single’ …\n\nEmoji 😀 👍🏽 👨‍👩‍👧 🇺🇸 and CJK 中文 日本語 한국어. RTL עברית العربية.\n\n- ✅ done\n- ❌ not\n\n**粗体** *斜体* `代码`\n",
  crlf: "# Title\r\n\r\nParagraph one\r\nstill one\r\n\r\n- a\r\n- b\r\n",
  mixed: "Text with <b>bold html</b> and **md** in a [link with `code`](https://e.com \"t\").\n\n1. First\n   ```sh\n   echo hi\n   ```\n2. Second with > quote\n\n> Quote with [link](https://q.com) and ![img](https://q.com/i.png)\n",
};
samples.noTrailingNewline = "- a\n  - b\n    - c\n      1. d";
samples.tableAtEnd = "| a | b |\n|---|---|\n| 1 | 2 |";
samples.codeAtEnd = "text\n\n    code at end";
samples.quoteAtEnd = "> quote\n>> nested at end";
samples.setextAtEnd = "Title\n---";
samples.deepNesting = Array.from({ length: 20 }, (_, i) => "  ".repeat(i) + "- level " + i).join("\n") + "\n\n" + ">".repeat(15) + " deep quote";
samples.lineSeparators = "para with \u2028 line separator\nand \u2029 para separator\n\nSetext \u2028 x\n===\n";
samples.tabsAndSpaces = "\tTab-indented code\n\n-\tTab list\n  \tnested tab\n\n1.\tOrdered tab\n";
let long = "";
for (let i = 0; i < 60; i++) long += `## Section ${i}\n\nParagraph ${i} with **bold**, *em*, \`code\`, a [link](https://e.com/${i}) and text that goes on for a while to make it long enough.\n\n- item ${i}a\n- item ${i}b\n\n`;
samples.long = long;
samples.longParagraph = Array.from({ length: 400 }, (_, i) => `word${i}`).join(" ") + "\n";

const cases = Object.entries(samples).map(([name, md]) => ({
  name,
  markdown: md,
  marked: markdownToHtml(md),
  html: render(md, false),
  htmlRemote: render(md, true),
}));
writeFileSync(OUT + "render.json", JSON.stringify({ cases }));
console.log("markdown fixtures:", cases.length);
