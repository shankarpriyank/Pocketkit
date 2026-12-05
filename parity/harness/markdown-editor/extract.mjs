// Copies the site's own modules out of the local mirror (read-only) into this folder:
//   marked.module.js   - marked (module 519097 of readable/chunks/06h7zdt8dl9do.js)
//   sanitize.module.js - sanitizeMarkdownHtml (module 200743, same chunk)
//   purify.module.js   - DOMPurify (module 957417 of readable/chunks/1msl_ao3j7cb-.js)
// Run once: node extract.mjs. Offline.
import { readFileSync, writeFileSync } from "node:fs";
import vm from "node:vm";

const CHUNKS = `${process.env.HOME}/Projects/jellykit-local/readable/chunks/`;
function modules(file) {
  const ctx = { globalThis: {}, document: undefined };
  ctx.globalThis.TURBOPACK = [];
  vm.runInNewContext(readFileSync(CHUNKS + file, "utf8").replace("(globalThis.TURBOPACK || (globalThis.TURBOPACK = []))", "globalThis.TURBOPACK"), ctx);
  const arr = ctx.globalThis.TURBOPACK[0];
  const out = new Map();
  let ids = [];
  for (const item of arr.slice(1)) {
    if (typeof item === "number") ids.push(item);
    else if (typeof item === "function") { for (const id of ids) out.set(id, item.toString()); ids = []; }
  }
  return out;
}
const a = modules("06h7zdt8dl9do.js");
const b = modules("1msl_ao3j7cb-.js");
writeFileSync(new URL("./marked.module.js", import.meta.url), "export default " + a.get(519097) + ";\n");
writeFileSync(new URL("./sanitize.module.js", import.meta.url), "export default " + a.get(200743) + ";\n");
writeFileSync(new URL("./purify.module.js", import.meta.url), "export default " + b.get(957417) + ";\n");
console.log("extracted", [519097, 200743].map((id) => a.get(id)?.length), b.get(957417)?.length);
