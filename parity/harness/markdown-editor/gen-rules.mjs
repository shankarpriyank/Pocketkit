// Writes MarkedRules.kt: marked's final GFM regexes (block, inline and helper rules, read from the
// site's own marked) translated from JavaScript to Java/Kotlin regex syntax. Offline.
// Run: node gen-rules.mjs
import { writeFileSync } from "node:fs";
import { marked } from "./reference.mjs";

const OUT = "/Users/priyank/AndroidStudioProjects/Pocketkit/engines/text/src/commonMain/kotlin/app/pocketkit/engines/text/markdown/MarkedRules.kt";

const WS = "\\t\\n\\x0B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF";
const WORD = "A-Za-z0-9_";
const LT = "\\n\\r\\u2028\\u2029";

/**
 * JavaScript regex source → Java regex source with the same meaning on OpenJDK, Android (ICU) and
 * Kotlin/Native: \s \d \w \b . ^ $ are spelled out the way JavaScript defines them.
 */
export function translate(source, flags) {
  const multiline = flags.includes("m");
  let out = "";
  let i = 0;
  const n = source.length;
  while (i < n) {
    const c = source[i];
    if (c === "\\") {
      const d = source[i + 1];
      i += 2;
      switch (d) {
        case "s": out += `[${WS}]`; break;
        case "S": out += `[^${WS}]`; break;
        case "d": out += "[0-9]"; break;
        case "D": out += "[^0-9]"; break;
        case "w": out += `[${WORD}]`; break;
        case "W": out += `[^${WORD}]`; break;
        case "b": out += `(?:(?<=[${WORD}])(?![${WORD}])|(?<![${WORD}])(?=[${WORD}]))`; break;
        case "B": out += `(?:(?<=[${WORD}])(?=[${WORD}])|(?<![${WORD}])(?![${WORD}]))`; break;
        case "/": out += "/"; break;
        case "u":
          if (source[i] === "{") throw new Error("\\u{} escapes not supported: " + source);
          out += "\\u" + source.slice(i, i + 4); i += 4; break;
        default: out += "\\" + d;
      }
      continue;
    }
    if (c === "[") {
      // Character class.
      let j = i + 1;
      let body = "";
      let negate = false;
      if (source[j] === "^") { negate = true; j++; }
      while (j < n) {
        const ch = source[j];
        if (ch === "\\") {
          const d = source[j + 1];
          j += 2;
          if (d === "s") body += WS;
          else if (d === "S") body += "\u0000NOT_S\u0000";
          else if (d === "d") body += "0-9";
          else if (d === "w") body += WORD;
          else if (d === "D" || d === "W") throw new Error("negated escape in class: " + source);
          else if (d === "b") body += "\\x08";
          else if (d === "/") body += "/";
          else if (d === "u") { body += "\\u" + source.slice(j, j + 4); j += 4; }
          else body += "\\" + d;
          continue;
        }
        if (ch === "]") break;
        if (ch === "[") body += "\\[";
        else if (ch === "&" && source[j + 1] === "&") body += "&\\";
        else body += ch;
        j++;
      }
      if (source[j] !== "]") throw new Error("unterminated class: " + source);
      if (body.includes("\u0000NOT_S\u0000")) {
        if (body === WS + "\u0000NOT_S\u0000" && !negate) out += "[\\s\\S]";
        else throw new Error("\\S inside a class: " + source);
      } else if (body === "") out += negate ? "[\\s\\S]" : "(?!)";
      else out += "[" + (negate ? "^" : "") + body + "]";
      i = j + 1;
      continue;
    }
    if (c === ".") { out += `[^${LT}]`; i++; continue; }
    if (c === "$") { out += multiline ? `(?=[${LT}]|(?![\\s\\S]))` : "(?![\\s\\S])"; i++; continue; }
    if (c === "^") { out += multiline ? `(?<![^${LT}])` : "^"; i++; continue; }
    if (c === "{") {
      const m = /^\{\d+(,\d*)?\}/.exec(source.slice(i));
      if (m) { out += m[0]; i += m[0].length; } else { out += "\\{"; i++; }
      continue;
    }
    if (c === "}") { out += "\\}"; i++; continue; }
    out += c;
    i++;
  }
  return out;
}

const lexer = new marked.Lexer({ gfm: true, breaks: false });
const rules = lexer.tokenizer.rules;
const kt = (s) => '"' + s.replace(/\\/g, "\\\\").replace(/"/g, '\\"').replace(/\$/g, "\\$").replace(/\n/g, "\\n").replace(/\t/g, "\\t") + '"';

// Java's regex engine (and Android's, and Kotlin/Native's) recurses once per iteration of a repeated
// group, so a group repeated once per character overflows the stack on long text. Where a repeated
// group alternates between a single negated class and constructs that start with other characters,
// the class becomes a possessive run ([^…]++): same matches, one iteration per run instead of per
// character. (For reference labels this also lifts marked's 999-character cap.)
const HARDEN = [
  ["|[^\\[\\]\\\\])*", "|[^\\[\\]\\\\]++)*"],
  ["|[^\\[\\]\\\\`])*?", "|[^\\[\\]\\\\`]++)*?"],
  ["|[^\\[\\]\\\\])+", "|[^\\[\\]\\\\]++)+"],
  ["|[^\\[\\]\\\\]){1,999}", "|[^\\[\\]\\\\]++){1,999}"],
  ["(?:[^\\[\\]`]|(?<a>", "(?:[^\\[\\]`]++|(?<a>"],
  ["|[^\\\\\\(\\)]|", "|[^\\\\\\(\\)]++|"],
  ["|[^\\\\\\(\\)])*", "|[^\\\\\\(\\)]++)*"],
  ["|[^\\n<>\\\\])+>", "|[^\\n<>\\\\]++)+>"],
  ['|[^"\\\\])*"', '|[^"\\\\]++)*"'],
  ["|[^'\\\\])*'", "|[^'\\\\]++)*'"],
  ["|[^)\\\\])*\\)", "|[^)\\\\]++)*\\)"],
];
const hardenUsed = new Set();
function harden(source) {
  let out = source;
  for (const [from, to] of HARDEN) if (out.includes(from)) { out = out.split(from).join(to); hardenUsed.add(from); }
  return out;
}

// Block rules the port scans by hand (see the "part" rules) are not emitted.
const SCANNED = new Set(["block.code", "block.blockquote", "block.lheading", "block.newline", "block.paragraph", "block.table"]);

function emit(group, obj) {
  const lines = [];
  for (const [name, re] of Object.entries(obj)) {
    if (!(re instanceof RegExp)) continue;
    if (SCANNED.has(group + "." + name)) continue;
    if (re.source === "(?:)") continue;
    const opts = re.flags.includes("i") ? ", setOf(RegexOption.IGNORE_CASE)" : "";
    lines.push(`    /** marked \`${group}.${name}\` (flags \`${re.flags || "none"}\`). */`);
    const bare = name.replace(/^_/, "");
    lines.push(`    val ${group}${bare[0].toUpperCase()}${bare.slice(1)}: Regex by lazy { Regex(${kt(translate(harden(re.source), re.flags))}${opts}) }`);
  }
  return lines.join("\n");
}

// The paragraph and setext-heading rules repeat a group once per character or line, which makes the
// Java regex engine recurse that deep; the port scans those two by hand with their stop patterns.
function splitParts() {
  const para = rules.block.paragraph.source;
  const pPrefix = "^([^\\n]+(?:\\n(?!", pSuffix = ")[^\\n]+)*)";
  if (!para.startsWith(pPrefix) || !para.endsWith(pSuffix)) throw new Error("paragraph shape changed");
  const lh = rules.block.lheading.source;
  const mid = ")((?:.|\\n(?!", lSuffix = "))+?)\\n {0,3}(=+|-+) *(?:\\n+|$)";
  if (!lh.startsWith("^(?!") || lh.indexOf(mid) < 0 || !lh.endsWith(lSuffix)) throw new Error("lheading shape changed");
  const start = lh.slice(4, lh.indexOf(mid));
  const stop = lh.slice(lh.indexOf(mid) + mid.length, -lSuffix.length);
  const table = rules.block.table.source;
  const rowsAt = table.indexOf("(?:\\n((?:(?!");
  const rowsEnd = ").*(?:\\n|$))*)\\n*|$)";
  if (rowsAt < 0 || !table.endsWith(rowsEnd)) throw new Error("table shape changed");
  const tableTail = table.slice(rowsAt);
  let paraStop = para.slice(pPrefix.length, -pSuffix.length);
  // Inside the paragraph's lookahead a table's rows don't matter, only that a newline or the end follows.
  if (!paraStop.includes(tableTail)) throw new Error("paragraph stop lost its table");
  paraStop = paraStop.split(tableTail).join("(?:\\n|$)");
  const bq = rules.block.blockquote.source;
  const bPrefix = "^( {0,3}> ?(([^\\n]+(?:\\n(?!", bSuffix = ")[^\\n]+)*)|[^\\n]*)(?:\\n|$))+";
  if (!bq.startsWith(bPrefix) || !bq.endsWith(bSuffix)) throw new Error("blockquote shape changed");
  return {
    blockquoteStop: new RegExp("(?:" + bq.slice(bPrefix.length, -bSuffix.length) + ")"),
    tableHead: new RegExp(table.slice(1, rowsAt)),
    tableRowStop: new RegExp("(?:" + table.slice(rowsAt + "(?:\\n((?:(?!".length, -rowsEnd.length) + ")"),
    paragraphStop: new RegExp("(?:" + paraStop + ")"),
    lheadingStart: new RegExp("(?:" + start + ")"),
    lheadingStop: new RegExp("(?:" + stop + ")"),
    lheadingUnderline: new RegExp("\\n {0,3}(=+|-+) *(?:\\n+|$)"),
  };
}

// Fenced code and HTML blocks can run to the end of the document. The port matches only their first
// line with these parts and finds where they end by scanning (each shape is checked here), so no regex
// ever reads the rest of the document.
function splitTopAlternatives(src) {
  const parts = [];
  let depth = 0, cls = false, cur = "";
  for (let i = 0; i < src.length; i++) {
    const c = src[i];
    if (c === "\\") { cur += c + src[i + 1]; i++; continue; }
    if (cls) { if (c === "]") cls = false; cur += c; continue; }
    if (c === "[") { cls = true; cur += c; continue; }
    if (c === "(") depth++;
    if (c === ")") depth--;
    if (c === "|" && depth === 0) { parts.push(cur); cur = ""; continue; }
    cur += c;
  }
  parts.push(cur);
  return parts;
}
function blockStartParts() {
  const f = rules.block.fences.source;
  const fTail = "(?:|([\\s\\S]*?)(?:\\n|$))(?: {0,3}\\1[~`]* *(?=\\n|$)|$)";
  if (!f.endsWith(fTail)) throw new Error("fences shape changed");
  const h = rules.block.html.source;
  const hPrefix = "^ {0,3}(?:";
  if (!h.startsWith(hPrefix) || !h.endsWith(")")) throw new Error("html shape changed");
  const alts = splitTopAlternatives(h.slice(hPrefix.length, -1));
  const blank = "[\\s\\S]*?(?:(?:\\n[ \t]*)+\\n|$)";
  const tails = [
    "[\\s\\S]*?(?:<\\/\\1>[^\\n]*\\n*|$)",
    "(?:-?>|[\\s\\S]*?(?:-->|$))[^\\n]*(\\n+|$)",
    "[\\s\\S]*?(?:\\?>[^\\n]*\\n*|$)",
    "[\\s\\S]*?(?:>[^\\n]*\\n*|$)",
    "[\\s\\S]*?(?:\\]\\]>[^\\n]*\\n*|$)",
    blank, blank, blank,
  ];
  if (alts.length !== tails.length) throw new Error("html alternatives changed: " + alts.length);
  const out = { fenceOpen: new RegExp(f.slice(0, -fTail.length)) };
  alts.forEach((alt, i) => {
    if (!alt.endsWith(tails[i])) throw new Error("html alternative " + (i + 1) + " shape changed: " + alt);
    out["htmlStart" + (i + 1)] = new RegExp(alt.slice(0, -tails[i].length), "i");
  });
  return out;
}

// Rules that are "never matches" placeholders in GFM mode are skipped (n = { exec: () => null }).
const file = `// GENERATED by parity/harness/markdown-editor/gen-rules.mjs from the site's marked (GFM rules).
// JavaScript regexes translated to Java syntax (\\s, \\d, \\w, \\b, ., ^, $ spelled out as JavaScript defines them).
// Do not edit by hand.
package app.pocketkit.engines.text.markdown

@Suppress("RegExpRedundantEscape", "RegExpDuplicateCharacterInClass")
internal object MarkedRules {
${emit("block", rules.block)}

    // Parts of block.paragraph and block.lheading, matched at a given index (Regex.matchAt).
${emit("part", splitParts())}

    // The first line of a fenced code block, and the start of each kind of HTML block (in order).
${emit("part", blockStartParts())}

${emit("inline", rules.inline)}

${emit("other", rules.other)}
}
`;
for (const [from] of HARDEN) if (!hardenUsed.has(from)) throw new Error("hardening rule unused: " + from);
writeFileSync(OUT, file);
console.log("wrote", OUT, file.length);
