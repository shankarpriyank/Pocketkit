// Compares the collation model with Intl.Collator on random strings and prints the mismatch rate.
import { compare } from "./collation-model.mjs";
const full = new Intl.Collator(undefined), base = new Intl.Collator(undefined, { sensitivity: "base" });
const nat = new Intl.Collator(undefined, { numeric: true, sensitivity: "base" });
let seed = 12345;
const rnd = (n) => { seed = (seed * 1103515245 + 12345) & 0x7fffffff; return seed % n; };
const pools = {
  ascii: "abcdefghijklmnopqrstuvwxyz0123456789'’.,:_- ABCXYZ",
  latin: "aàáâãäåæbcçdðeèéêëfghiìíîïjklłmnñoòóôõöøœpqrsßtþuùúûüvwxyýÿzĳŀ0129'’-",
  marks: "aeioụ̧́̀̈̌",
  mixed: "aбвгдеёжзиαβγδεאבגابت١٢٣123日本語中文한국어กขค😀🇺🇸!?#$%&*()[]",
};
for (const [name, pool] of Object.entries(pools)) {
  const chars = [...pool];
  const word = () => Array.from({ length: 1 + rnd(6) }, () => chars[rnd(chars.length)]).join("");
  let bad = [0, 0, 0], n = 20000, ex = [];
  for (let i = 0; i < n; i++) {
    const a = word(), b = word();
    const r = [[full.compare(a, b), compare(a, b)], [base.compare(a, b), compare(a, b, { levels: 1 })], [nat.compare(a, b), compare(a, b, { levels: 1, numeric: true })]];
    r.forEach(([x, y], k) => { if (Math.sign(x) !== Math.sign(y)) { bad[k]++; if (ex.length < 6) ex.push([k, a, b, x, y]); } });
  }
  console.log(name, "full/base/numeric mismatches:", bad.map((b) => (100 * b / n).toFixed(2) + "%").join(" "), JSON.stringify(ex));
}
