// The site's Markdown pipeline, from its own modules (see extract.mjs):
//   html = sanitizeMarkdownHtml(marked.parse(md, { gfm: true, breaks: false, async: false }), { allowRemoteImages })
// DOMPurify needs a DOM: jsdom is loaded from a local project's node_modules (offline, read-only).
import markedModule from "./marked.module.js";
import sanitizeModule from "./sanitize.module.js";
import purifyModule from "./purify.module.js";

const JSDOM_PATH = "/Users/priyank/Projects/LabelMyEmailsWebsite/labelmyemailswebsite/node_modules/jsdom/lib/api.js";
const { JSDOM } = (await import(JSDOM_PATH)).default ?? (await import(JSDOM_PATH));
// jsdom 16.7's parser adapter foster-parents text with `parentNode._append(text, table)`, but `_append`
// takes one argument, so the text lands at the end instead of before the table ("<table>foo</table>"
// gives "<table></table>foo"; the HTML standard and browsers give "foo<table></table>"). Later jsdom
// releases fixed this; here `_append` honours the reference node.
const NODE_IMPL_PATH = JSDOM_PATH.replace(/api\.js$/, "jsdom/living/nodes/Node-impl.js");
const NodeImpl = ((await import(NODE_IMPL_PATH)).default ?? (await import(NODE_IMPL_PATH))).implementation;
const append = NodeImpl.prototype._append;
NodeImpl.prototype._append = function (node, reference) {
  return reference ? this._preInsert(node, reference) : append.call(this, node);
};

const dom = new JSDOM("<!doctype html><html><body></body></html>");
globalThis.window = dom.window;

function load(fn, imports = {}) {
  const exports = {};
  const e = {
    s(arr) {
      for (let i = 0; i < arr.length; ) {
        const name = arr[i];
        if (arr[i + 1] === 0) { exports[name] = arr[i + 2]; i += 3; }
        else { Object.defineProperty(exports, name, { get: arr[i + 1], enumerable: true }); i += 2; }
      }
    },
    i(id) {
      if (!(id in imports)) throw new Error("missing import " + id);
      return imports[id];
    },
  };
  fn(e);
  return exports;
}
const purify = load(purifyModule);
const sanitize = load(sanitizeModule, { 957417: purify });
export const marked = load(markedModule).marked;
export const { sanitizeMarkdownHtml } = sanitize;

export function markdownToHtml(md) {
  return marked.parse(md, { gfm: !0, breaks: !1, async: !1 });
}
// DOMPurify's mXSS check tests with one shared /g regex, so its lastIndex carries over from one
// sanitize call to the next. Sanitizing "<p>x</p>" (a failing test) puts it back to 0, so each
// fixture is what a freshly loaded page would show, whatever was rendered before it.
export function render(md, allowRemoteImages = false) {
  sanitizeMarkdownHtml("<p>x</p>", {});
  return sanitizeMarkdownHtml(markdownToHtml(md), { allowRemoteImages });
}
