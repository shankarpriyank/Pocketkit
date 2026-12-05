// Writes parity fixtures for xml-formatter. Offline: node parity/harness/xml-formatter/harness.mjs
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { runXmlTool } from "./reference.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const outDir = path.resolve(here, "../../fixtures/xml-formatter");
fs.mkdirSync(outDir, { recursive: true });

const SAMPLE =
  '<?xml version="1.0" encoding="UTF-8"?><catalog><book id="bk101" lang="en"><author>Gambardella, Matthew</author><title>XML Developer\'s Guide</title><price currency="USD">44.95</price></book><book id="bk102"><author>Ralls, Kim</author><title>Midnight Rain</title><price currency="USD">5.95</price><!-- on sale --></book></catalog>';

const valid = [
  SAMPLE,
  "<a/>",
  "<a></a>",
  "<a>text</a>",
  "<a>  spaced   text  </a>",
  "<a>line\nbreak</a>",
  "<root>\n  <child attr='1'>x</child>\n  <empty />\n  <self/>\n</root>\n",
  '<root xmlns:x="urn:x"><x:item x:id="1">v</x:item><x:item/></root>',
  "<?xml version=\"1.0\"?>\n<!DOCTYPE note [\n  <!ENTITY writer \"Me\">\n  <!ELEMENT note (#PCDATA)>\n]>\n<note>&writer;</note>",
  "<!DOCTYPE html><html><body><p>Hi</p></body></html>",
  "<a><![CDATA[ <not> a tag & stuff ]]></a>",
  "<a><!-- comment --><b>1</b><!--\n multi\n line\n--></a>",
  "<a><?php echo 1; ?><b/></a>",
  '<a   x = "1"   y=\'2\'\n   z="3"  >t</a>',
  '<a title="has > inside" other=\'and < too\'>v</a>',
  "<a>\n\n\n<b>\n\n</b>\n\n</a>",
  "<a><b><c><d><e>deep</e></d></c></b></a>",
  "<a>mixed <b>bold</b> and <i>italic</i> text</a>",
  "<a>é ü 日本語 😀</a>",
  "<rss version=\"2.0\"><channel><title>Feed</title><item><title>One</title><link>https://x.test/1</link></item></channel></rss>",
  '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9"><url><loc>https://example.com/</loc><lastmod>2026-01-01</lastmod></url></urlset>',
  "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"><path d=\"M0 0 L10 10\"/><g><rect x=\"1\" y=\"1\" width=\"2\" height=\"2\"/></g></svg>",
  "﻿<a/>",
  "  <a>x</a>  ",
  "<a>\t<b>tab</b>\t</a>",
  "<a.b-c_d:e f.g-h_i:j=\"1\"/>",
  "<_x/>",
  "<a></b  >",
  "<a>x</a >",
  "<a b='1' c='2' d='3' e='4'/>",
  "<a><b/>text<c/></a>",
  "<a><b>one</b><b>two</b></a>",
  "<a>\r\n  <b>crlf</b>\r\n</a>",
  "<?pi?><a/><!-- after -->",
  "<a/><?pi trailing?>",
];

const invalid = [
  "<a>",
  "</a>",
  "<a></b>",
  "<a><b></a></b>",
  "<a/><b/>",
  "text only",
  "<a/>text",
  "<!-- no root -->",
  "<a><!-- unclosed </a>",
  "<a><![CDATA[ unclosed </a>",
  "<?xml version='1.0' <a/>",
  "<!DOCTYPE a [ <!ENTITY x 'y'> <a/>",
  "<a <b>",
  "<a",
  "<a b=\"unclosed></a>",
  "<1a/>",
  "< a/>",
  "</ a>",
  "<a></1a>",
  "<a b=1/>",
  "<a b/>",
  "<a b=\"1\" b=\"2\"/>",
  "<a b=\"1\"c=\"2\"/>",
  "<a b = '1' ? />",
  "<a>\n  <b>\n    <c>\n  </b>\n</a>",
  "<a>\n<b></c>\n</a>",
  "",
  "   ",
  "<a>x</a>\n<b>y</b>",
  "x<a/>",
  "<a></a></a>",
  "<a/></a>",
  "<a><b/></a>extra",
  "<!DOCTYPE a>",
  "<a>😀<b></a>",
];

const cases = [];
for (const text of [...valid, ...invalid]) {
  for (const [mode, indents] of [["format", ["2", "4", "tab"]], ["minify", ["2"]], ["validate", ["2"]]]) {
    for (const indent of indents) cases.push({ text, mode, indent, result: runXmlTool(text, mode, indent) });
  }
}
fs.writeFileSync(path.join(outDir, "tool.json"), JSON.stringify(cases, null, 1) + "\n");
console.log(`tool: ${cases.length}`);
