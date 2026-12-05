// Reference for xml-formatter (xml-formatter, xml-validator). The site's own code, copied from
// module 913513 in readable/chunks/3pka_se4319fe.js with readable names; logic unchanged.

function lineColumn(e, t) {
  let n = 1,
    a = -1;
  for (let r = 0; r < t && r < e.length; r++) 10 === e.charCodeAt(r) && (n++, (a = r));
  return { line: n, column: t - a };
}

export function tokenize(e) {
  let t = [],
    n = 0,
    a = (t, n) => ({ message: t, ...lineColumn(e, n) });
  for (; n < e.length;) {
    let r;
    if ("<" !== e[n]) {
      let a = e.indexOf("<", n),
        r = a < 0 ? e.length : a;
      (t.push({ t: "text", raw: e.slice(n, r), pos: n }), (n = r));
      continue;
    }
    let l = e.startsWith.bind(e);
    if (l("<!--", n)) {
      if ((r = e.indexOf("-->", n + 4)) < 0) return a("Comment is never closed (missing -->)", n);
      ((r += 3), t.push({ t: "other", raw: e.slice(n, r), pos: n }));
    } else if (l("<![CDATA[", n)) {
      if ((r = e.indexOf("]]>", n)) < 0) return a("CDATA section is never closed (missing ]]>)", n);
      ((r += 3), t.push({ t: "other", raw: e.slice(n, r), pos: n }));
    } else if (l("<?", n)) {
      if ((r = e.indexOf("?>", n)) < 0) return a("Processing instruction is never closed (missing ?>)", n);
      ((r += 2), t.push({ t: "other", raw: e.slice(n, r), pos: n }));
    } else if (l("<!", n)) {
      let l = 0;
      for (r = n + 2; r < e.length; r++)
        if ("[" === e[r]) l++;
        else if ("]" === e[r]) l--;
        else if (">" === e[r] && l <= 0) break;
      if (r >= e.length) return a("Declaration is never closed", n);
      (r++, t.push({ t: "other", raw: e.slice(n, r), pos: n }));
    } else {
      let l = null;
      for (r = n + 1; r < e.length; r++) {
        let t = e[r];
        if (l) t === l && (l = null);
        else if ('"' === t || "'" === t) l = t;
        else if (">" === t) break;
        else if ("<" === t) return a("Unexpected “<” inside a tag", r);
      }
      if (r >= e.length) return a("Tag is never closed (missing >)", n);
      let i = e.slice(n, r + 1);
      if ((r++, "/" === i[1])) {
        let e = i.slice(2, -1).trim();
        if (!/^[A-Za-z_][\w.:-]*$/.test(e)) return a(`Invalid closing tag “${i}”`, n);
        t.push({ t: "close", name: e, raw: i, pos: n });
      } else {
        let e = i.match(/^<([A-Za-z_][\w.:-]*)/);
        if (!e) return a(`Invalid tag “${i.slice(0, 30)}”`, n);
        let r = i.slice(1 + e[1].length, i.endsWith("/>") ? -2 : -1),
          l = /\s+([A-Za-z_][\w.:-]*)\s*=\s*("[^"]*"|'[^']*')|\s*$/y,
          s = 0,
          o = new Set();
        for (; s < r.length;) {
          l.lastIndex = s;
          let t = l.exec(r);
          if (!t || 0 === t[0].length) {
            if (/^\s*$/.test(r.slice(s))) break;
            return a(`Malformed attribute in <${e[1]}>`, n + 1 + e[1].length + s);
          }
          if (t[1]) {
            if (o.has(t[1])) return a(`Duplicate attribute “${t[1]}” in <${e[1]}>`, n);
            o.add(t[1]);
          }
          s = l.lastIndex;
        }
        t.push({ t: "open", name: e[1], raw: i, selfClose: i.endsWith("/>"), pos: n });
      }
    }
    n = r;
  }
  return t;
}

export function check(e) {
  let t = tokenize(e);
  if (!Array.isArray(t)) return t;
  let n = [],
    a = 0;
  for (let r of t)
    if ("open" !== r.t || r.selfClose) {
      if ("open" === r.t) !n.length && a++;
      else if ("close" === r.t) {
        let t = n.pop();
        if (!t) return { message: `Closing tag </${r.name}> has no matching opening tag`, ...lineColumn(e, r.pos) };
        if (t.name !== r.name) return { message: `Expected </${t.name}> but found </${r.name}>`, ...lineColumn(e, r.pos) };
      } else if ("text" === r.t && !n.length && r.raw.trim()) return { message: "Text outside the root element", ...lineColumn(e, r.pos) };
    } else (!n.length && a++, n.push({ name: r.name, pos: r.pos }));
  if (n.length) {
    let t = n[n.length - 1];
    return { message: `<${t.name}> is never closed`, ...lineColumn(e, t.pos) };
  }
  return 0 === a
    ? { message: "No root element found", line: 1, column: 1 }
    : a > 1
      ? { message: "XML documents must have exactly one root element", line: 1, column: 1 }
      : null;
}

export function minify(e) {
  let t = check(e);
  if (t) throw Object.assign(Error(t.message), t);
  return tokenize(e)
    .filter((e) => !("other" === e.t && e.raw.startsWith("<!--")))
    .map((e) => ("text" === e.t ? (e.raw.trim() ? e.raw.replace(/\s+/g, " ").trim() : "") : e.raw.replace(/\s+/g, " ")))
    .join("");
}

export function format(e, t = "  ") {
  let n = check(e);
  if (n) throw Object.assign(Error(n.message), n);
  let a = tokenize(e),
    r = [],
    l = 0;
  for (let e = 0; e < a.length; e++) {
    let n = a[e],
      i = t.repeat(l);
    if ("text" === n.t) {
      let e = n.raw.trim();
      e && r.push(i + e.replace(/\s+/g, " "));
    } else if ("other" === n.t) r.push(i + n.raw.trim());
    else if ("open" === n.t) {
      let t = a[e + 1],
        s = a[e + 2];
      n.selfClose || t?.t !== "text" || s?.t !== "close" || s.name !== n.name || t.raw.includes("\n")
        ? n.selfClose || t?.t !== "close" || t.name !== n.name
          ? (r.push(i + n.raw.replace(/\s+/g, " ").replace(/\s+(\/?>)$/, "$1")), !n.selfClose && l++)
          : (r.push(`${i}${n.raw}${t.raw}`), (e += 1))
        : (r.push(`${i}${n.raw}${t.raw.trim()}${s.raw}`), (e += 2));
    } else ((l = Math.max(0, l - 1)), r.push(t.repeat(l) + n.raw));
  }
  return r.join("\n");
}

export function stats(e) {
  let t = tokenize(e);
  if (!Array.isArray(t)) return { elements: 0, attributes: 0, depth: 0 };
  let n = 0,
    a = 0,
    r = 0,
    l = 0;
  for (let e of t)
    "open" === e.t ? (n++, (a += (e.raw.match(/\s[\w.:-]+\s*=/g) ?? []).length), e.selfClose || (l = Math.max(l, ++r))) : "close" === e.t && r--;
  return { elements: n, attributes: a, depth: l };
}

// The tool's useMemo: mode "format" | "minify" | "validate", indent "2" | "4" | "tab".
export function runXmlTool(x, d, f) {
  if (!x.trim()) return { out: "", error: null, stats: null };
  let e = check(x);
  return e
    ? { out: "", error: `Line ${e.line}, column ${e.column}: ${e.message}`, message: e.message, line: e.line, column: e.column, stats: null }
    : {
        out: "minify" === d ? minify(x) : "format" === d ? format(x, "tab" === f ? "\t" : " ".repeat(Number(f))) : "✓ Well-formed XML",
        error: null,
        stats: stats(x),
      };
}
