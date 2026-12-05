// Reference functions copied from the site's text-analyzer chunk (readable/chunks/3rqczr99jnvfn.js,
// module 530637) and formatNumber (0yhev6bh5yfc_.js, module 175379). Logic unchanged; names made readable.

const STOP_WORDS = new Set(
  "a an and are as at be but by for from has have he her his i in is it its of on or our she that the their them they this to was we were will with you your not no so if do does did can could would should what which who whom how when where why all any been being into than then there these those up out over just about also only more most other some such very".split(
    " ",
  ),
);

function segmenter(granularity) {
  const S = Intl.Segmenter;
  return S ? new S(undefined, { granularity }) : null;
}

function countGraphemes(text) {
  const s = segmenter("grapheme");
  if (!s) return [...text].length;
  let n = 0;
  for (const _ of s.segment(text)) n++;
  return n;
}

export function analyzeText(text, { wpm = 238, speakWpm = 150 } = {}) {
  const words = (function (e) {
    const s = segmenter("word");
    if (s) {
      const out = [];
      for (const seg of s.segment(e)) seg.isWordLike && out.push(seg.segment);
      return out;
    }
    return e.match(/[\p{L}\p{N}]+(?:['’-][\p{L}\p{N}]+)*/gu) ?? [];
  })(text);
  const counts = new Map();
  let longest = "";
  let letters = 0;
  for (const w of words) {
    const key = w.toLowerCase();
    counts.set(key, (counts.get(key) ?? 0) + 1);
    w.length > longest.length && (longest = w);
    letters += w.length;
  }
  const sentences = (function (e) {
    const t = e.trim();
    if (!t) return 0;
    const s = segmenter("sentence");
    if (s) {
      let n = 0;
      for (const seg of s.segment(t)) /[\p{L}\p{N}]/u.test(seg.segment) && n++;
      return n;
    }
    return t.split(/(?<=[.!?…])\s+/).filter((x) => /[\p{L}\p{N}]/u.test(x)).length;
  })(text);
  const topWords = [...counts.entries()]
    .filter(([w]) => !STOP_WORDS.has(w) && w.length > 1 && !/^\d+$/.test(w))
    .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))
    .slice(0, 12);
  return {
    characters: countGraphemes(text),
    charactersNoSpaces: countGraphemes(text.replace(/\s+/g, "")),
    words: words.length,
    uniqueWords: counts.size,
    sentences,
    paragraphs: text.trim()
      ? text
          .trim()
          .split(/\n\s*\n/)
          .filter((p) => p.trim()).length
      : 0,
    lines: text ? text.split(/\r?\n/).length : 0,
    bytes: new TextEncoder().encode(text).length,
    readingTimeMin: words.length / wpm,
    speakingTimeMin: words.length / speakWpm,
    avgSentenceWords: sentences ? words.length / sentences : 0,
    avgWordLength: words.length ? letters / words.length : 0,
    longestWord: longest,
    topWords,
  };
}

export function formatMinutes(min) {
  if (0 === min) return "0 sec";
  if (min < 1) return `${Math.max(1, Math.round(60 * min))} sec`;
  const whole = Math.floor(min),
    sec = Math.round((min - whole) * 60);
  return sec ? `${whole} min ${sec} sec` : `${whole} min`;
}

export function formatNumber(x, digits = 2) {
  return Number.isFinite(x) ? x.toLocaleString(undefined, { maximumFractionDigits: digits }) : "-";
}
