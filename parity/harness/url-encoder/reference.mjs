// Reference functions for the `url-encoder` implementation (tools: url-encoder, url-decoder).
// Extracted from the private Jellykit mirror. Do not share.
//
//   readable/chunks/3ettuly2hh9vc.js  module 87132   (urlEncode, urlDecode, parseUrl; shared with html-entities)
//                                     module 523032  (view logic: useMemo y, parseUrl j, status, error text)
//
// Names are readable; logic is byte-for-byte. UI code is left out.
// `new URL`, `URLSearchParams`, `encodeURI(Component)` and `decodeURIComponent` are Node's (WHATWG / ECMAScript).

// ---- module 87132 ----

export function parseUrl(e) {
  let t = e.trim();
  try {
    let e = new URL(t);
    return {
      valid: !0,
      parts: [
        { label: "Protocol", value: e.protocol },
        { label: "Host", value: e.hostname },
        { label: "Port", value: e.port },
        { label: "Path", value: decodeURIComponent(e.pathname) },
        { label: "Hash", value: e.hash },
        ...(e.username ? [{ label: "User", value: e.username }] : []),
      ].filter((e) => e.value),
      params: [...e.searchParams.entries()],
    };
  } catch {
    if (/^[?]?[^\s=&]+=[^\s]*/.test(t))
      return { valid: !0, parts: [], params: [...new URLSearchParams(t.replace(/^\?/, "")).entries()] };
    return { valid: !1, parts: [], params: [] };
  }
}

export function urlDecode(e, t) {
  return decodeURIComponent(t ? e.replace(/\+/g, " ") : e);
}

export function urlEncode(e, t) {
  if ("uri" === t) return encodeURI(e);
  let a = encodeURIComponent(e);
  return "form" === t ? a.replace(/%20/g, "+") : a;
}

// ---- module 523032: the result, error, status and the URL tables ----
// g = input, p = direction, f = "Encode as" (component | uri | form), h = "Treat + as space".

export function view(g, p, f, h) {
  let y;
  try {
    y = { out: "encode" === p ? urlEncode(g, f) : urlDecode(g, h), error: null };
  } catch {
    y = { out: "", error: "This text contains a malformed percent-escape (like %E0%A4%A)." };
  }
  const j = parseUrl("decode" === p ? g : y.out);
  const status = y.error ? "Malformed input" : `${"encode" === p ? "Encoded" : "Decoded"} ${g.length} characters`;
  const showTables = j.valid && (j.params.length > 0 || j.parts.length > 0);
  return {
    out: y.out,
    error: y.error,
    status,
    parts: showTables ? j.parts.map((x) => [x.label, x.value]) : [],
    params: showTables ? j.params : [],
  };
}
