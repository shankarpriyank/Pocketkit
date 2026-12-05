// General_Category for every code point, from Node's Unicode data (the same version the site's
// browser regexes use for \p{L}, \p{N}, \p{Lu}, ...). Writes general.json. Offline.
import { writeFileSync } from "node:fs";
import { allCodePoints, toRanges } from "./probe-lib.mjs";

// Order matches the Kotlin enum GeneralCategory in UnicodeTables.kt. Cn (unassigned) is 0.
export const GC = ["Cn", "Lu", "Ll", "Lt", "Lm", "Lo", "Mn", "Mc", "Me", "Nd", "Nl", "No", "Pc", "Pd", "Ps", "Pe",
  "Pi", "Pf", "Po", "Sm", "Sc", "Sk", "So", "Zs", "Zl", "Zp", "Cc", "Cf", "Cs", "Co"];
const res = GC.map((g) => new RegExp(`^\\p{gc=${g}}$`, "u"));
const values = new Int32Array(0x110000);
for (const cp of allCodePoints()) {
  const x = String.fromCodePoint(cp);
  for (let i = 1; i < GC.length; i++) if (res[i].test(x)) { values[cp] = i; break; }
}
writeFileSync(new URL("./general.json", import.meta.url), JSON.stringify({ unicode: process.versions.unicode, GC, ranges: toRanges(values) }));
console.log("general ranges", toRanges(values).length);
