// Reference functions for the `html-entities` implementation (tools: html-entities, html-decode).
// Extracted from the private Jellykit mirror. Do not share.
//
//   readable/chunks/03cn60hs-1xpy.js  module 87132   (htmlEncode, htmlDecode; shared with url-encoder)
//                                     module 465005  (view logic: options, status)
//
// Names are readable; logic is byte-for-byte (including the site's `mdash: "-"`). UI code is left out.

const ESCAPES = { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" };
export const NAMED = {
  amp: "&",
  lt: "<",
  gt: ">",
  quot: '"',
  apos: "'",
  nbsp: " ",
  copy: "©",
  reg: "®",
  trade: "™",
  hellip: "…",
  mdash: "-",
  ndash: "–",
  lsquo: "‘",
  rsquo: "’",
  ldquo: "“",
  rdquo: "”",
  laquo: "«",
  raquo: "»",
  bull: "•",
  middot: "·",
  deg: "°",
  euro: "€",
  pound: "£",
  yen: "¥",
  cent: "¢",
  sect: "§",
  para: "¶",
  times: "×",
  divide: "÷",
  plusmn: "±",
  frac12: "½",
  frac14: "¼",
  frac34: "¾",
  hearts: "♥",
  rarr: "→",
  larr: "←",
  uarr: "↑",
  darr: "↓",
  iexcl: "¡",
  iquest: "¿",
  eacute: "é",
  egrave: "è",
  aacute: "á",
  agrave: "à",
  ntilde: "ñ",
  uuml: "ü",
  ouml: "ö",
  auml: "ä",
  ccedil: "ç",
  szlig: "ß",
};

export function htmlDecode(e) {
  const n = NAMED;
  return e.replace(/&(#x[0-9a-f]+|#\d+|[a-z][a-z0-9]*);/gi, (e, t) => {
    if ("#" === t[0]) {
      let n = "x" === t[1] || "X" === t[1] ? parseInt(t.slice(2), 16) : parseInt(t.slice(1), 10);
      return n > 0 && n <= 1114111 ? String.fromCodePoint(n) : e;
    }
    return n[t] ?? n[t.toLowerCase()] ?? e;
  });
}

export function htmlEncode(e, n) {
  const t = ESCAPES;
  let a = "";
  for (let r of e)
    "&" === r || "<" === r || ">" === r || (('"' === r || "'" === r) && n.quotes)
      ? (a += t[r])
      : n.nonAscii && r.codePointAt(0) > 126
        ? (a += `&#x${r.codePointAt(0).toString(16).toUpperCase()};`)
        : (a += r);
  return a;
}

// ---- module 465005: u = direction, m = "Encode non-ASCII", h = "Escape quotes" ----
export function view(p, u, m, h) {
  const out = "encode" === u ? htmlEncode(p, { nonAscii: m, quotes: h }) : htmlDecode(p);
  const status =
    "encode" === u ? "Escaped: safe to place inside HTML" : "Entities decoded as plain text (nothing is rendered)";
  return { out, status };
}
