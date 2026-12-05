// Loads modules straight out of the private mirror's prettified chunks (offline, read-only),
// so the reference logic stays byte-for-byte what the site ships.
import fs from "node:fs";
import vm from "node:vm";

export const CHUNKS = "/Users/priyank/Projects/jellykit-local/readable/chunks/";

export function loadModules(files) {
  const factories = new Map();
  const previous = globalThis.TURBOPACK;
  globalThis.TURBOPACK = {
    push(entry) {
      let ids = [];
      for (const item of entry.slice(1)) {
        if (typeof item === "number") ids.push(item);
        else if (typeof item === "function") {
          for (const id of ids) factories.set(id, { fn: item, ids });
          ids = [];
        }
      }
    },
  };
  for (const file of files) vm.runInThisContext(fs.readFileSync(CHUNKS + file, "utf8"), { filename: file });
  globalThis.TURBOPACK = previous;

  const modules = new Map();
  const ran = new Set();
  function moduleRecord(id) {
    if (!modules.has(id)) modules.set(id, { exports: {}, namespace: null });
    return modules.get(id);
  }
  function run(id) {
    const factory = factories.get(id);
    if (!factory) throw new Error(`Module ${id} not found in ${files.join(", ")}`);
    if (ran.has(factory.fn)) return;
    ran.add(factory.fn);
    const primary = factory.ids[0];
    const ctx = {
      i: (dep) => load(dep),
      r: (dep) => load(dep, true),
      s(exportsList, target = primary) {
        const ns = {};
        for (let k = 0; k < exportsList.length; ) {
          const name = exportsList[k];
          const flag = exportsList[k + 1];
          const value = exportsList[k + 2];
          if (typeof flag === "number") {
            if (flag === 0) ns[name] = value;
            else Object.defineProperty(ns, name, { get: value, enumerable: true });
            k += 3;
          } else {
            Object.defineProperty(ns, name, { get: flag, enumerable: true });
            k += 2;
          }
        }
        moduleRecord(target).namespace = ns;
      },
      v(value) {
        moduleRecord(primary).exports = value;
        moduleRecord(primary).namespace = value;
      },
      e: undefined,
    };
    const rec = moduleRecord(primary);
    factory.fn(ctx, rec, rec.exports);
  }
  function load(id, commonjs = false) {
    if (!(modules.has(id) && modules.get(id).namespace)) run(id);
    const rec = moduleRecord(id);
    if (commonjs) return rec.exports;
    if (rec.namespace) return rec.namespace;
    const ex = rec.exports;
    return { default: ex, ...ex };
  }
  return load;
}
