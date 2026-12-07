// Writes parity/fixtures/text-analyzer/dictionary.json: Chinese, Japanese, Thai, Lao, Khmer and
// Burmese text, which ICU (and so Intl.Segmenter, and the site) splits into words with dictionaries.
// For each text: Intl.Segmenter's word segments ([start, isWordLike]) and the site's analyzeText.
// The engines' own rules don't have these dictionaries; on Android the ICU segmenter must match.
// Run: node dictionary.mjs (offline). Node's ICU: see "icu" in the output file.
import { writeFileSync, mkdirSync } from "node:fs";
import { analyzeText } from "./reference.mjs";

const OUT = "/Users/priyank/AndroidStudioProjects/Pocketkit/parity/fixtures/text-analyzer/";
mkdirSync(OUT, { recursive: true });

const texts = [
  // Chinese (simplified and traditional)
  "中文文本测试。这是另一个句子！",
  "我们今天去北京大学参观，然后在天安门广场散步。",
  "人工智能正在改变世界，机器学习是其中的关键技术。",
  "他说：“你好吗？”我回答：“很好，谢谢！”",
  "2024年3月15日，上海的气温是18度。",
  "苹果公司发布了新的iPhone 15，价格是5999元。",
  "臺灣的夜市文化非常有名，很多觀光客都喜歡去。",
  "我們在香港中文大學讀書，學習電腦科學。",
  "春眠不觉晓，处处闻啼鸟。夜来风雨声，花落知多少。",
  "这个问题很难回答，但是我们会尽力解决。",
  "中华人民共和国成立于一九四九年。",
  "请把文件发送到我的电子邮箱。",
  // Japanese
  "日本語のテキストです。カタカナもある。",
  "東京都庁は新宿区にあります。",
  "私はコーヒーが好きです。",
  "スマートフォンでインターネットを使います。",
  "今日は2024年12月5日です。",
  "「こんにちは」と彼女は言った。",
  "ひらがなだけのぶんしょうです",
  "ｶﾀｶﾅ ﾊﾝｶｸ ﾃｷｽﾄ",
  "東京タワーとスカイツリーに行きました。",
  "コンピューターのプログラミングは楽しいです。",
  "吾輩は猫である。名前はまだ無い。",
  "ラーメンとうどんとそばを食べたい！",
  "々〆〇ヶ",
  // Thai and its neighbours
  "ภาษาไทยง่ายนิดเดียว",
  "สวัสดีครับ ยินดีต้อนรับสู่ประเทศไทย",
  "ฉันชอบกินข้าวผัดกุ้งมาก",
  "กรุงเทพมหานครเป็นเมืองหลวงของประเทศไทย 2567",
  "การศึกษาเป็นสิ่งสำคัญสำหรับทุกคน",
  "ສະບາຍດີ ພາສາລາວ",
  "ភាសាខ្មែរ សួស្តី",
  "မြန်မာဘာသာ မင်္ဂလာပါ",
  // Mixed
  "Mixed English and 中文 text.",
  "Pocketkit は便利なアプリです。",
  "我在Google工作，用Python写代码。",
  "café 東京 ภาษา 123",
  "😀中文😀 日本語👍",
  "中文\n\n日本語\n\nไทย",
  "Hello世界！Bonjour le monde。",
  "Email: test@example.com 电话：010-12345678",
  "日本語の文章です。\nこれは二行目です。\n\n新しい段落。",
];
// A longer mixed document.
let long = "";
for (let i = 0; i < 40; i++) long += texts[i % texts.length] + (i % 5 === 4 ? "\n\n" : " ");
texts.push(long);

const segmenter = new Intl.Segmenter(undefined, { granularity: "word" });
const cases = texts.map((text) => ({
  text,
  segments: [...segmenter.segment(text)].map((s) => [s.index, s.isWordLike ? 1 : 0]),
  expected: analyzeText(text),
}));
writeFileSync(OUT + "dictionary.json", JSON.stringify({ note: "Intl.Segmenter word segments and analyzeText for dictionary scripts", icu: process.versions.icu, unicode: process.versions.unicode, locale: new Intl.Segmenter().resolvedOptions().locale, cases }));
console.log("dictionary fixtures:", cases.length, "icu", process.versions.icu, new Intl.Segmenter().resolvedOptions().locale);
