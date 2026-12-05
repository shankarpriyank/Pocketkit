// Reference for the yaml-formatter implementation (yaml-formatter, yaml-json).
// The YAML library the site bundles is module 121639 in readable/chunks/0alyc-8oz0sdh.js
// (a js-yaml 5-style rewrite: event parser + composer + presenter; exports JSON_SCHEMA, dump, loadAll).
// It is loaded unchanged from the private mirror through turbopack-shim.mjs.
// The tool logic below is copied from module 921377 in readable/chunks/2zz_z4fhl_vvv.js.
import { loadModules } from "./turbopack-shim.mjs";

let cached = null;
export function yamlLibrary() {
  if (!cached) cached = loadModules(["0alyc-8oz0sdh.js"])(121639);
  return cached;
}

// The useMemo body of the tool: mode "format" | "to-json" | "from-json", indent "2" | "4", sortKeys.
export function runYamlTool(f, d, x, b) {
  const a = yamlLibrary();
  if (!f.trim()) return { out: "", error: null, docs: 0 };
  try {
    if ("from-json" === d) {
      let e = JSON.parse(f);
      return { out: a.dump(e, { indent: Number(x), sortKeys: b, lineWidth: 100, noRefs: !0 }), error: null, docs: 1 };
    }
    let e = a.loadAll(f, null, { schema: a.JSON_SCHEMA });
    if ("to-json" === d) {
      let t = 1 === e.length ? e[0] : e;
      return { out: JSON.stringify(t, null, Number(x)), error: null, docs: e.length };
    }
    return {
      out: e.map((e) => a.dump(e, { indent: Number(x), sortKeys: b, lineWidth: 100, noRefs: !0 })).join("---\n"),
      error: null,
      docs: e.length,
    };
  } catch (e) {
    if (e.mark)
      return {
        out: "",
        error: `Line ${e.mark.line + 1}, column ${e.mark.column + 1}: ${e.reason ?? e.message}`,
        // Extra fields for the parity fixtures (the site only shows `error`).
        reason: e.reason ?? e.message,
        line: e.mark.line + 1,
        column: e.mark.column + 1,
        docs: 0,
      };
    return { out: "", error: e.message.replace(/^JSON\.parse: /, ""), native: true, docs: 0 };
  }
}
