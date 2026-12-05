// Reference copied from the site's text-cleaner chunk (readable/chunks/0ipl8ealsie49.js, module 393510).
// Logic unchanged; names made readable. crypto.getRandomValues is replaced by a fixed byte stream
// (Uint32 values read little-endian, as crypto fills a Uint32Array) so shuffles are reproducible.

export const OPS = [
  { id: "trimLines", label: "Trim whitespace on each line", group: "Whitespace" },
  { id: "collapseSpaces", label: "Remove extra spaces", group: "Whitespace" },
  { id: "removeEmptyLines", label: "Remove empty lines", group: "Lines" },
  { id: "dedupeLines", label: "Remove duplicate lines", group: "Lines" },
  { id: "dedupeLinesInsensitive", label: "Remove duplicates (ignore case)", group: "Lines" },
  { id: "removeLineNumbers", label: "Remove leading line numbers", group: "Lines" },
  { id: "sortAsc", label: "Sort A → Z", group: "Order" },
  { id: "sortDesc", label: "Sort Z → A", group: "Order" },
  { id: "sortNatural", label: "Sort naturally (2 before 10)", group: "Order" },
  { id: "sortLength", label: "Sort by length", group: "Order" },
  { id: "reverseLines", label: "Reverse line order", group: "Order" },
  { id: "shuffleLines", label: "Shuffle lines", group: "Order" },
  { id: "removeUrls", label: "Remove URLs", group: "Content" },
  { id: "removeEmails", label: "Remove email addresses", group: "Content" },
  { id: "stripHtml", label: "Strip HTML tags", group: "Content" },
  { id: "smartQuotesToStraight", label: "Smart quotes → straight quotes", group: "Content" },
];
const URL_RE = /\b(?:https?:\/\/|www\.)[^\s<>"'`)\]]+[^\s<>"'`)\].,;:!?]/gi;
const EMAIL_RE = /\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b/g;
const natural = new Intl.Collator(undefined, { numeric: true, sensitivity: "base" });
const base = new Intl.Collator(undefined, { sensitivity: "base" });

let randomBytes = new Uint8Array([0]);
let randomPos = 0;
export function setRandomStream(bytes) {
  randomBytes = bytes;
  randomPos = 0;
}
function getRandomValues(u32) {
  for (let i = 0; i < u32.length; i++) {
    let v = 0;
    for (let b = 0; b < 4; b++) {
      v |= randomBytes[randomPos] << (8 * b);
      randomPos = (randomPos + 1) % randomBytes.length;
    }
    u32[i] = v >>> 0;
  }
  return u32;
}

function perLine(fn) {
  return (t) => fn(t.split(/\r?\n/)).join("\n");
}
function unique(lines, key) {
  const seen = new Set();
  return lines.filter((e) => {
    const k = key(e);
    return !seen.has(k) && (seen.add(k), !0);
  });
}
export const OP_FUNCTIONS = {
  trimLines: perLine((e) => e.map((e) => e.trim())),
  collapseSpaces: (e) =>
    e
      .replace(/[^\S\r\n]+/g, " ")
      .replace(/ +$/gm, "")
      .replace(/^ +/gm, (e) => (e.length > 1 ? "" : e)),
  removeEmptyLines: perLine((e) => e.filter((e) => "" !== e.trim())),
  dedupeLines: perLine((e) => unique(e, (e) => e)),
  dedupeLinesInsensitive: perLine((e) => unique(e, (e) => e.toLowerCase().trim())),
  removeLineNumbers: perLine((e) => e.map((e) => e.replace(/^\s*\d+[.):\]]?\s+/, ""))),
  sortAsc: perLine((e) => [...e].sort(base.compare)),
  sortDesc: perLine((e) => [...e].sort((e, t) => base.compare(t, e))),
  sortNatural: perLine((e) => [...e].sort(natural.compare)),
  sortLength: perLine((e) => [...e].sort((e, t) => e.length - t.length || base.compare(e, t))),
  reverseLines: perLine((e) => [...e].reverse()),
  shuffleLines: perLine((e) => {
    let t = [...e],
      r = new Uint32Array(t.length);
    getRandomValues(r);
    for (let e = t.length - 1; e > 0; e--) {
      let n = r[e] % (e + 1);
      [t[e], t[n]] = [t[n], t[e]];
    }
    return t;
  }),
  removeUrls: (e) => e.replace(URL_RE, ""),
  removeEmails: (e) => e.replace(EMAIL_RE, ""),
  stripHtml: (e) =>
    e
      .replace(/<(script|style)[\s\S]*?<\/\1>/gi, "")
      .replace(/<[^>]+>/g, "")
      .replace(/&nbsp;/g, " ")
      .replace(/&amp;/g, "&")
      .replace(/&lt;/g, "<")
      .replace(/&gt;/g, ">")
      .replace(/&quot;/g, '"')
      .replace(/&#39;/g, "'"),
  smartQuotesToStraight: (e) =>
    e
      .replace(/[‘’‚′]/g, "'")
      .replace(/[“”„″]/g, '"')
      .replace(/…/g, "...")
      .replace(/[–—]/g, "-"),
};
export const KINDS = [
  { id: "urls", label: "URLs", re: URL_RE },
  { id: "emails", label: "Emails", re: EMAIL_RE },
  { id: "hashtags", label: "Hashtags", re: /(?<![\w#])#[\p{L}\p{N}_]+/gu },
  { id: "mentions", label: "Mentions", re: /(?<![\w@])@[A-Za-z0-9_](?:[A-Za-z0-9_.]*[A-Za-z0-9_])?(?![\w@.]*\.[A-Za-z]{2,})/g },
  { id: "numbers", label: "Numbers", re: /-?\b\d{1,3}(?:[,\s]\d{3})*(?:\.\d+)?\b|-?\b\d+(?:\.\d+)?\b/g },
  { id: "phones", label: "Phone numbers", re: /\+?\d[\d\s().-]{7,}\d/g },
];

/** Clean mode: the selected operations, in the site's fixed order. */
export function clean(text, selected) {
  let r = text;
  for (const op of OPS) selected.has(op.id) && (r = OP_FUNCTIONS[op.id](r));
  return r;
}

/** Extract mode. */
export function extract(text, kind, uniqueOnly = !0) {
  const re = KINDS.find((e) => e.id === kind).re,
    found = [...text.matchAll(new RegExp(re.source, re.flags))].map((e) => e[0].trim());
  if ("mentions" === kind) {
    const emailDomains = new Set(extract(text, "emails", !1).map((e) => "@" + e.split("@")[1]));
    return (uniqueOnly ? [...new Set(found)] : found).filter((e) => !emailDomains.has(e));
  }
  return uniqueOnly ? [...new Set(found)] : found;
}

/** What the result pane shows. */
export function run(text, { mode = "clean", ops, kind = "urls", unique = !0 } = {}) {
  const selected = new Set(ops ? ops.split(",") : ["trimLines", "removeEmptyLines", "dedupeLines"]);
  return "clean" === mode ? clean(text, selected) : extract(text, kind, unique).join("\n");
}
