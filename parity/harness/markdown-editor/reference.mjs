// The site's Markdown pipeline, from its own modules (see extract.mjs):
//   html = sanitizeMarkdownHtml(marked.parse(md, { gfm: true, breaks: false, async: false }), { allowRemoteImages })
// DOMPurify needs a DOM: jsdom is loaded from a local project's node_modules (offline, read-only).
import markedModule from "./marked.module.js";
import sanitizeModule from "./sanitize.module.js";
import purifyModule from "./purify.module.js";

const JSDOM_PATH = "/Users/priyank/Projects/LabelMyEmailsWebsite/labelmyemailswebsite/node_modules/jsdom/lib/api.js";
const { JSDOM } = (await import(JSDOM_PATH)).default ?? (await import(JSDOM_PATH));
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
export function render(md, allowRemoteImages = false) {
  return sanitizeMarkdownHtml(markdownToHtml(md), { allowRemoteImages });
}
