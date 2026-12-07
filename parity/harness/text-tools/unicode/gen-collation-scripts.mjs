// Writes parity/fixtures/text-tools/collation-scripts.json: localeCompare on words in scripts where
// ICU's root order is more than code point order: Thai, Lao, New Tai Lue and Tai Viet put a leading
// vowel after the consonant that follows it; Han characters go in radical-stroke order. Offline.
import { writeFileSync } from "node:fs";

const OUT = "/Users/priyank/AndroidStudioProjects/Pocketkit/parity/fixtures/text-tools/collation-scripts.json";
let seed = 4242;
const rnd = (n) => {
  seed = (seed + 0x6d2b79f5) | 0;
  let t = seed;
  t = Math.imul(t ^ (t >>> 15), t | 1);
  t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
  return ((t ^ (t >>> 14)) >>> 0) % n;
};
const range = (a, b) => Array.from({ length: b - a + 1 }, (_, i) => String.fromCodePoint(a + i));
const alphabets = {
  thai: [...range(0x0e01, 0x0e2e), ...range(0x0e30, 0x0e3a), ...range(0x0e40, 0x0e4e), "1", " "],
  lao: [...range(0x0e81, 0x0eae).filter((c) => /\p{L}/u.test(c)), ...range(0x0eb0, 0x0ebc), ...range(0x0ec0, 0x0ec6), ...range(0x0ec8, 0x0ecd)],
  newTaiLue: [...range(0x1980, 0x19ab), ...range(0x19b0, 0x19c9)],
  taiViet: [...range(0xaa80, 0xaac2)],
  han: [..."的一是不了人我在有他这中大来上国个到说们为子和你地出道也时年得就那要下以生会自着去之过家学对可她里后小么心多天而能好都然没日于起还发成事只作当想看文无开手十用主行方又如前所本见经头面公同三已老从动两长知民样现分将外但身些与高意进把法此实回二理美点月明其种声全工己话儿者向情部正名定女问力机给等几很业最间新什打便位因重被走电四第门相次东政海口使教西再平真听世气信北少关并内加化由却代军产入先山五太水万市眼体别处总才场师书比住员九笑性通目华报立马命张活难神数件安表原车白应路期叫死常提感金何更反合放做系计或司利受光王果亲界及今京务制解各任至清物台象记边共风战干接它许八特觉望直服毛林题建南度统色字请交爱让认算论百吃义科怎元社术结六功指思非流每青管夫连远资队跟带花快条院变联言权往展该领传近留红治决周保达办运武半候七必城父强步完革深区即求品士转量空甚众技轻程告江语英基派满式李息写呢识极令黄德收脸钱党倒未持取设始版双历越史商千片容研像找友孩站广改议形委早房音火际则首单据导影失拿网香似斯专石若兵弟谁校读志飞观争究包组造落视济喜离虽坏兴切希较门"],
};
const collator = new Intl.Collator(undefined);
const base = new Intl.Collator(undefined, { sensitivity: "base" });
const natural = new Intl.Collator(undefined, { numeric: true, sensitivity: "base" });
const pairs = [];
for (const [name, chars] of Object.entries(alphabets)) {
  for (let i = 0; i < 1500; i++) {
    const word = () => Array.from({ length: 1 + rnd(5) }, () => chars[rnd(chars.length)]).join("");
    const a = word(), b = word();
    pairs.push([a, b, Math.sign(collator.compare(a, b)), Math.sign(base.compare(a, b)), Math.sign(natural.compare(a, b)), name]);
  }
}
writeFileSync(OUT, JSON.stringify({ icu: process.versions.icu, note: "[a, b, localeCompare, base, numeric+base, script]", pairs }));
console.log("pairs:", pairs.length);
