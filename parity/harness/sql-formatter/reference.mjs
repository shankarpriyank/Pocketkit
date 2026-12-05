// Reference for sql-formatter (sql-formatter, sql-minifier).
// Format mode: the site bundles the "sql-formatter" library (v15 line: nearley grammar, 20 dialects),
// module 774290 in readable/chunks/02gq94wr9evsl.js, loaded unchanged through turbopack-shim.mjs.
// Minify mode: the site's own tokenizeSql/minifySql, copied from module 613482
// (readable/chunks/1tk-z30tc7kzh.js) with readable names.
import { loadModules } from "./turbopack-shim.mjs";

let lib = null;
export function sqlLibrary() {
  if (!lib) {
    const load = loadModules(["02gq94wr9evsl.js"]);
    lib = { format: load(774290).format, dialects: load(198763) };
  }
  return lib;
}

const KEYWORDS = new Set(
  `select from where and or not in is null as on join left right inner outer full cross natural using group by order having limit offset
  insert into values update set delete create table view index drop alter add column primary key foreign references unique default
  distinct union all except intersect case when then else end exists between like ilike asc desc with recursive returning
  begin commit rollback transaction if replace temporary temp truncate grant revoke cascade constraint check over partition window
  rows range preceding following unbounded current row fetch first next only top true false any some lateral materialized
  database schema trigger procedure function returns language declare execute exec do loop while for each before after instead of
  int integer bigint smallint decimal numeric real float double precision varchar char text boolean bool date time timestamp interval
  json jsonb uuid serial bigserial blob clob`
    .split(/\s+/)
    .filter(Boolean),
);

export function tokenizeSql(e) {
  let t = [],
    n = 0,
    s = e.length;
  for (; n < s;) {
    let a = e[n],
      i = e.slice(n, n + 2),
      l = n;
    if (/\s/.test(a)) {
      for (; l < s && /\s/.test(e[l]);) l++;
      t.push({ type: "ws", value: e.slice(n, l) });
    } else if ("--" === i || "#" === a) {
      for (; l < s && "\n" !== e[l];) l++;
      t.push({ type: "comment", value: e.slice(n, l) });
    } else if ("/*" === i) {
      let r = e.indexOf("*/", n + 2);
      ((l = r < 0 ? s : r + 2), t.push({ type: "comment", value: e.slice(n, l) }));
    } else if ("'" === a || '"' === a || "`" === a) {
      for (l = n + 1; l < s;)
        if (e[l] === a)
          if (e[l + 1] === a) l += 2;
          else {
            l++;
            break;
          }
        else "\\" === e[l] && "'" === a ? (l += 2) : l++;
      t.push({ type: "'" === a ? "string" : "ident", value: e.slice(n, l) });
    } else if ("[" === a) {
      let r = e.indexOf("]", n);
      ((l = r < 0 ? s : r + 1), t.push({ type: "ident", value: e.slice(n, l) }));
    } else if (/\d/.test(a) || ("." === a && /\d/.test(e[n + 1] ?? ""))) {
      for (; l < s && /[\d.eE_xXa-fA-F]/.test(e[l]);) l++;
      t.push({ type: "number", value: e.slice(n, l) });
    } else if (/[A-Za-z_À-￿]/.test(a)) {
      for (; l < s && /[\w$À-￿]/.test(e[l]);) l++;
      let a = e.slice(n, l),
        i = l;
      for (; i < s && " " === e[i];) i++;
      let o = KEYWORDS.has(a.toLowerCase()) ? "keyword" : "(" === e[i] ? "function" : "word";
      t.push({ type: o, value: a });
    } else if (("$" === a || ":" === a || "@" === a || "?" === a) && /[\w?]/.test(e[n + 1] ?? "")) {
      for (l = n + 1; l < s && /\w/.test(e[l]);) l++;
      t.push({ type: "param", value: e.slice(n, l) });
    } else "?" === a ? (t.push({ type: "param", value: "?" }), (l = n + 1)) : ((l = n + 1), t.push({ type: "punct", value: a }));
    n = l;
  }
  return t;
}

export function minifySql(e) {
  let t = tokenizeSql(e).filter((e) => "comment" !== e.type),
    r = "";
  for (let e = 0; e < t.length; e++) {
    let n = t[e];
    if ("ws" === n.type) {
      let n = r[r.length - 1],
        s = t[e + 1]?.value[0];
      if (!n || !s || " " === n || /[(),;=<>+\-*/]/.test(n) || /[(),;=<>+\-*/]/.test(s)) continue;
      r += " ";
    } else r += n.value;
  }
  return r.trim();
}

// The tool's async step (module 930914 in readable/chunks/23shekg8_q601.js).
export function runSqlTool(text, { mode, language, keywordCase, tabWidth, useTabs, denseOperators }) {
  if (!text.trim()) return { out: "", error: null };
  try {
    if ("minify" === mode) return { out: minifySql(text), error: null };
    const out = sqlLibrary().format(text, { language, keywordCase, tabWidth, useTabs, denseOperators, linesBetweenQueries: 1 });
    return { out, error: null };
  } catch (e) {
    return { out: "", error: String(e.message).split("\n")[0] };
  }
}
