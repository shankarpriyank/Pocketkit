// Reference functions for the json-studio implementation (json-formatter, json-validator,
// json-viewer, json-schema, json-studio). Copied from the private mirror:
//   readable/chunks/3__88gw0wbmd2.js  (the "json" worker: analyze, format, schema, yaml, csv)
//   readable/chunks/2apw5ft25jzvw.js  (modules 389302 / 724080: parseJson, jsonStats, sortKeysDeep, ...)
//   readable/chunks/0yhev6bh5yfc_.js  (module 175379: formatBytes, formatNumber)
// Logic is unchanged; only names are readable. PapaParse's unparse is reduced to the code path
// jsonToCsv uses ({ fields, data } with delimiter "," and newline "\n").
import { yamlLibrary } from "../yaml-formatter/reference.mjs";

class JsonSyntaxError extends Error {
  offset;
  constructor(message, offset) {
    super(message);
    this.offset = offset;
  }
}

function describe(ch) {
  return void 0 === ch
    ? "end of input"
    : "\n" === ch
      ? "a line break"
      : "'" === ch
        ? "a single quote (JSON strings require double quotes)"
        : `“${ch}”`;
}

export function parseJson(e) {
  try {
    return { ok: !0, value: JSON.parse(65279 === e.charCodeAt(0) ? e.slice(1) : e) };
  } catch (nativeError) {
    try {
      let n, s, a, i, l, o, c, u, d;
      ((n = 0),
        (s = e.length),
        (a = () => {
          for (; n < s;) {
            let t = e.charCodeAt(n);
            if (32 === t || 9 === t || 10 === t || 13 === t) n++;
            else break;
          }
        }),
        (i = (msg, r = n) => {
          throw new JsonSyntaxError(msg, r);
        }),
        (l = (t) => {
          (t > 1e4 && i("Nesting is too deep."), a());
          let ch = e[n];
          return "{" === ch
            ? o(t)
            : "[" === ch
              ? c(t)
              : '"' === ch
                ? u()
                : "-" === ch || (ch >= "0" && ch <= "9")
                  ? d()
                  : e.startsWith("true", n)
                    ? void (n += 4)
                    : e.startsWith("false", n)
                      ? void (n += 5)
                      : e.startsWith("null", n)
                        ? void (n += 4)
                        : void (
                            e.startsWith("undefined", n) && i("“undefined” is not valid JSON. Use null."),
                            (e.startsWith("NaN", n) || e.startsWith("Infinity", n)) &&
                              i("NaN and Infinity are not valid JSON numbers."),
                            "'" === ch && i("Strings must use double quotes, not single quotes."),
                            ("}" === ch || "]" === ch) &&
                              i(`Unexpected ${describe(ch)}: a value was expected (trailing comma?).`),
                            i(`Unexpected ${describe(ch)}: expected a value.`)
                          );
        }),
        (o = (t) => {
          if ((n++, a(), "}" === e[n])) return void n++;
          for (;;) {
            if (
              (a(),
              '"' !== e[n] &&
                ("}" === e[n] && i("Trailing comma before “}” is not allowed in JSON."),
                /[A-Za-z_$]/.test(e[n] ?? "") && i("Object keys must be double-quoted strings."),
                i(`Expected a property name in double quotes, found ${describe(e[n])}.`)),
              u(),
              a(),
              ":" !== e[n] && i(`Expected “:” after property name, found ${describe(e[n])}.`),
              n++,
              l(t + 1),
              a(),
              "," === e[n])
            ) {
              n++;
              continue;
            }
            if ("}" === e[n]) return void n++;
            i(`Expected “,” or “}” after property value, found ${describe(e[n])}.`);
          }
        }),
        (c = (t) => {
          if ((n++, a(), "]" === e[n])) return void n++;
          for (;;) {
            if (
              (a(),
              "]" === e[n] && i("Trailing comma before “]” is not allowed in JSON."),
              l(t + 1),
              a(),
              "," === e[n])
            ) {
              n++;
              continue;
            }
            if ("]" === e[n]) return void n++;
            i(`Expected “,” or “]” after array element, found ${describe(e[n])}.`);
          }
        }),
        (u = () => {
          let start = n;
          for (n++; n < s;) {
            let t = e[n];
            if ('"' === t) return void n++;
            if ("\\" === t) {
              let t = e[n + 1];
              "u" === t
                ? (/^[0-9a-fA-F]{4}$/.test(e.slice(n + 2, n + 6)) ||
                    i("Invalid \\u escape: expected 4 hex digits.", n),
                  (n += 6))
                : void 0 !== t && '"\\/bfnrt'.includes(t)
                  ? (n += 2)
                  : i(`Invalid escape sequence “\\${t ?? ""}”.`, n);
              continue;
            }
            ("\n" === t && i("Unterminated string: strings cannot contain raw line breaks.", n),
              32 > t.charCodeAt(0) && i("Control characters must be escaped inside strings.", n),
              n++);
          }
          i("Unterminated string.", start);
        }),
        (d = () => {
          let t = n;
          if (("-" === e[n] && n++, "0" === e[n]))
            (n++, /\d/.test(e[n] ?? "") && i("Numbers cannot have leading zeros.", t));
          else if (/[1-9]/.test(e[n] ?? "")) for (; /\d/.test(e[n] ?? "");) n++;
          else i("Invalid number.", t);
          if ("." === e[n])
            for (n++, /\d/.test(e[n] ?? "") || i("Expected digits after the decimal point."); /\d/.test(e[n] ?? "");) n++;
          if ("e" === e[n] || "E" === e[n])
            for (("+" === e[++n] || "-" === e[n]) && n++, /\d/.test(e[n] ?? "") || i("Expected digits in exponent."); /\d/.test(e[n] ?? "");)
              n++;
        }),
        65279 === e.charCodeAt(0) && (n = 1),
        a(),
        n >= s && i("The input is empty."),
        l(0),
        a(),
        n < s && i(`Unexpected ${describe(e[n])} after the end of the JSON value.`));
    } catch (r) {
      if (r instanceof JsonSyntaxError)
        return {
          ok: !1,
          error: {
            message: r.message,
            offset: r.offset,
            ...(function (e, t) {
              let r = 1,
                n = -1;
              for (let s = 0; s < t && s < e.length; s++) 10 === e.charCodeAt(s) && (r++, (n = s));
              return { line: r, column: t - n };
            })(e, r.offset),
          },
        };
    }
    return { ok: !1, error: { message: nativeError.message, offset: 0, line: 1, column: 1 } };
  }
}

export function jsonStats(e) {
  let t = { depth: 0, objects: 0, arrays: 0, keys: 0, uniqueKeys: 0, strings: 0, numbers: 0, booleans: 0, nulls: 0 },
    r = new Set(),
    n = [[e, 1]];
  for (; n.length;) {
    let [e, s] = n.pop();
    if ((s > t.depth && (t.depth = s), Array.isArray(e))) {
      t.arrays++;
      for (let t = e.length - 1; t >= 0; t--) n.push([e[t], s + 1]);
    } else if (e && "object" == typeof e) for (let a in (t.objects++, e)) (t.keys++, r.add(a), n.push([e[a], s + 1]));
    else "string" == typeof e ? t.strings++ : "number" == typeof e ? t.numbers++ : "boolean" == typeof e ? t.booleans++ : t.nulls++;
  }
  return ((t.uniqueKeys = r.size), t);
}

export function parseJsonLines(e) {
  let t = [],
    r = e.split(/\r?\n/),
    s = 0;
  for (let e = 0; e < r.length; e++) {
    let a = r[e];
    if (a.trim()) {
      let r = parseJson(a);
      if (!r.ok) return { ok: !1, error: { ...r.error, line: e + 1, offset: s + r.error.offset } };
      t.push(r.value);
    }
    s += a.length + 1;
  }
  return { ok: !0, value: t };
}

export function sortKeysDeep(t) {
  return Array.isArray(t)
    ? t.map(sortKeysDeep)
    : t && "object" == typeof t
      ? Object.fromEntries(
          Object.keys(t)
            .sort()
            .map((r) => [r, sortKeysDeep(t[r])]),
        )
      : t;
}

// ---- table / csv (module 724080) ----
export function findRecords(e) {
  if (Array.isArray(e)) return { path: "$", records: e };
  if (e && "object" == typeof e) {
    for (let [t, r] of Object.entries(e)) if (Array.isArray(r) && r.length && "object" == typeof r[0]) return { path: `$.${t}`, records: r };
    return { path: "$", records: [e] };
  }
  return null;
}

export function toTable(e, { flat: t = !0 } = {}) {
  let r = [],
    n = new Set(),
    s = e.map((e) => {
      let s = t
        ? (function flatten(t, r = "", n = {}, s = 0) {
            if (null === t || "object" != typeof t || s > 32) return ((n[r || "value"] = t), n);
            if (Array.isArray(t))
              return (
                t.every((e) => null === e || "object" != typeof e)
                  ? (n[r || "value"] = t.join("; "))
                  : t.forEach((t, a) => flatten(t, r ? `${r}.${a}` : String(a), n, s + 1)),
                n
              );
            let a = Object.entries(t);
            for (let [t, i] of (!a.length && r && (n[r] = ""), a)) flatten(i, r ? `${r}.${t}` : t, n, s + 1);
            return n;
          })(e)
        : e && "object" == typeof e && !Array.isArray(e)
          ? e
          : { value: e };
      for (let e of Object.keys(s)) n.has(e) || (n.add(e), r.push(e));
      return s;
    });
  return { columns: r, rows: s };
}

// PapaParse unparse, the { fields, data } path with quotes=false, header=true, skipEmptyLines=false.
const BAD_DELIMITERS = ["\r", "\n", '"', "﻿"];
function papaUnparse(input, { delimiter, newline }) {
  const quoteChar = '"';
  const escapedQuote = '""';
  const quoteRegex = /"/g;
  const fields = input.fields;
  const data = input.data;
  let out = "";
  const hasHeader = Array.isArray(fields) && 0 < fields.length;
  const safe = (value) => {
    if (null == value) return "";
    const str = value.toString();
    const escaped = str.replace(quoteRegex, escapedQuote);
    const needsQuotes =
      BAD_DELIMITERS.some((d) => escaped.indexOf(d) > -1) ||
      escaped.indexOf(delimiter) > -1 ||
      str.indexOf(quoteChar) > -1 ||
      " " === escaped.charAt(0) ||
      " " === escaped.charAt(escaped.length - 1);
    return needsQuotes ? quoteChar + escaped + quoteChar : escaped;
  };
  if (hasHeader) {
    for (let c = 0; c < fields.length; c++) (0 < c && (out += delimiter), (out += safe(fields[c])));
    0 < data.length && (out += newline);
  }
  for (let u = 0; u < data.length; u++) {
    const width = (hasHeader ? fields : data[u]).length;
    const emptyRow = hasHeader ? 0 === Object.keys(data[u]).length : 0 === data[u].length;
    for (let b = 0; b < width; b++) {
      0 < b && !emptyRow && (out += delimiter);
      out += safe(data[u][b]);
    }
    u < data.length - 1 && (out += newline);
  }
  return out;
}

export function jsonToCsv(e, t = {}) {
  let r = findRecords(e);
  if (!r) throw Error("This JSON value is not an object or array, so it can't be turned into rows.");
  let { columns: n, rows: l } = toTable(r.records, { flat: t.flat ?? !0 });
  return papaUnparse(
    {
      fields: n,
      data: l.map((e) =>
        n.map((t) => {
          var r;
          return null == (r = e[t]) ? "" : "object" == typeof r ? JSON.stringify(r) : String(r);
        }),
      ),
    },
    { delimiter: t.delimiter ?? ",", newline: "\n" },
  );
}

// ---- schema (worker) ----
const FORMATS = [
  ["date-time", /^\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:?\d{2})?$/],
  ["date", /^\d{4}-\d{2}-\d{2}$/],
  ["email", /^[^\s@]+@[^\s@]+\.[^\s@]+$/],
  ["uri", /^[a-z][a-z0-9+.-]*:\/\/[^\s]+$/i],
  ["uuid", /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i],
  ["ipv4", /^(\d{1,3}\.){3}\d{1,3}$/],
];
function typesOf(e) {
  return void 0 === e.type ? [] : Array.isArray(e.type) ? e.type : [e.type];
}
function mergeSchemas(t, r) {
  let n = typesOf(t),
    s = typesOf(r);
  if (!n.length) return r;
  if (!s.length) return t;
  if (1 === n.length && 1 === s.length && n[0] === s[0]) {
    let i = n[0];
    if ("object" === i) {
      let n = { ...t.properties };
      for (let [t, i] of Object.entries(r.properties ?? {})) n[t] = n[t] ? mergeSchemas(n[t], i) : i;
      return { type: "object", properties: n, required: (t.required ?? []).filter((e) => r.required?.includes(e)) };
    }
    return "array" === i
      ? { type: "array", items: mergeSchemas(t.items ?? {}, r.items ?? {}) }
      : "string" === i
        ? t.format === r.format
          ? t
          : { type: "string" }
        : t;
  }
  let o = new Set([...n, ...s]);
  if ((o.has("integer") && o.has("number") && o.delete("integer"), [t, r].filter((e) => typesOf(e).some((e) => "object" === e || "array" === e)).length))
    return { anyOf: [t, r] };
  let a = [...o];
  return { type: 1 === a.length ? a[0] : a };
}
function inferSchema(t) {
  let r = null === t ? "null" : Array.isArray(t) ? "array" : "number" == typeof t ? (Number.isInteger(t) ? "integer" : "number") : typeof t;
  if ("object" === r) {
    let r = {};
    for (let n of Object.keys(t)) r[n] = inferSchema(t[n]);
    return { type: "object", properties: r, required: Object.keys(t) };
  }
  if ("array" === r) return t.length ? { type: "array", items: t.map(inferSchema).reduce(mergeSchemas) } : { type: "array", items: {} };
  if ("string" === r) {
    let e = FORMATS.find(([, e]) => e.test(t));
    return e ? { type: "string", format: e[0] } : { type: "string" };
  }
  return { type: r };
}

// ---- the worker's methods ----
const parseInput = ({ text: e, lines: t }) => (t ? parseJsonLines(e) : parseJson(e));
export const worker = {
  analyze(e) {
    let t = parseInput(e);
    return t.ok ? { ok: !0, stats: jsonStats(t.value), bytes: new TextEncoder().encode(e.text).length } : { ok: !1, error: t.error };
  },
  format(e) {
    let t = parseInput(e);
    if (!t.ok) return { ok: !1, error: t.error };
    let n = e.sortKeys ? sortKeysDeep(t.value) : t.value;
    return e.lines && Array.isArray(n) && 0 === e.indent
      ? { ok: !0, text: n.map((e) => JSON.stringify(e)).join("\n") + "\n" }
      : { ok: !0, text: 0 === e.indent ? JSON.stringify(n) : JSON.stringify(n, null, e.indent) };
  },
  schema(e) {
    let t = parseInput(e);
    return t.ok
      ? { ok: !0, text: JSON.stringify({ $schema: "https://json-schema.org/draft/2020-12/schema", ...inferSchema(t.value) }, null, 2) }
      : { ok: !1, error: t.error };
  },
  yaml(t) {
    let r = parseInput(t);
    if (!r.ok) return { ok: !1, error: r.error };
    let { dump: n } = yamlLibrary();
    return { ok: !0, text: n(r.value, { lineWidth: 120, noRefs: !0 }) };
  },
  csv(e) {
    let t = parseInput(e);
    return t.ok ? { ok: !0, text: jsonToCsv(t.value, { delimiter: e.delimiter }) } : { ok: !1, error: t.error };
  },
};

// ---- module 175379 ----
const UNITS = ["B", "KB", "MB", "GB", "TB"];
export function formatBytes(e, r = 1) {
  if (!Number.isFinite(e)) return "-";
  if (e < 1024) return `${e} B`;
  let n = 0,
    a = e;
  for (; a >= 1024 && n < UNITS.length - 1;) ((a /= 1024), n++);
  return `${a.toFixed(a >= 100 ? 0 : r)} ${UNITS[n]}`;
}
export function formatNumber(e, t = 2) {
  return Number.isFinite(e) ? e.toLocaleString("en-US", { maximumFractionDigits: t }) : "-";
}
