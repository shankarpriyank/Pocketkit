// Reference copied from the site's case-converter chunk (readable/chunks/3xfotcddrt01j.js, module 719340).
// Logic unchanged; names made readable. The UI converts each line of the input separately.

const SMALL_WORDS = new Set("a an and as at but by for if in nor of on or per the to vs via with".split(" "));
const capitalize = (e) => (e ? e[0].toLocaleUpperCase() + e.slice(1).toLocaleLowerCase() : e);

export const CASES = [
  { id: "lower", label: "lowercase", example: "hello world" },
  { id: "upper", label: "UPPERCASE", example: "HELLO WORLD" },
  { id: "title", label: "Title Case", example: "Hello World" },
  { id: "sentence", label: "Sentence case", example: "Hello world" },
  { id: "camel", label: "camelCase", example: "helloWorld" },
  { id: "pascal", label: "PascalCase", example: "HelloWorld" },
  { id: "snake", label: "snake_case", example: "hello_world" },
  { id: "screamingSnake", label: "SCREAMING_SNAKE", example: "HELLO_WORLD" },
  { id: "kebab", label: "kebab-case", example: "hello-world" },
  { id: "train", label: "Train-Case", example: "Hello-World" },
  { id: "dot", label: "dot.case", example: "hello.world" },
  { id: "path", label: "path/case", example: "hello/world" },
  { id: "alternating", label: "aLtErNaTiNg", example: "hElLo wOrLd" },
  { id: "inverse", label: "iNVERSE", example: "hELLO wORLD" },
];

export function convertLine(e, t) {
  switch (t) {
    case "lower":
      return e.toLocaleLowerCase();
    case "upper":
      return e.toLocaleUpperCase();
    case "title": {
      let t = 0;
      return e.replace(/[\p{L}\p{N}][\p{L}\p{N}'’]*/gu, (e) => {
        let r = 0 == t++,
          a = e.toLocaleLowerCase();
        return !r && SMALL_WORDS.has(a)
          ? a
          : e.length > 1 && e === e.toLocaleUpperCase() && /\p{L}/u.test(e)
            ? e
            : capitalize(e);
      });
    }
    case "sentence":
      return e
        .toLocaleLowerCase()
        .replace(/(^\s*|[.!?]\s+)(\p{L})/gu, (e, t, r) => t + r.toLocaleUpperCase())
        .replace(/\bi\b/g, "I");
    case "alternating": {
      let t = 0;
      return [...e].map((e) => (/\p{L}/u.test(e) ? (t++ % 2 ? e.toLocaleUpperCase() : e.toLocaleLowerCase()) : e)).join("");
    }
    case "inverse":
      return [...e].map((e) => (e === e.toLocaleUpperCase() ? e.toLocaleLowerCase() : e.toLocaleUpperCase())).join("");
  }
  let r = e
    .replace(/([\p{Ll}\p{N}])(\p{Lu})/gu, "$1 $2")
    .replace(/(\p{Lu}+)(\p{Lu}\p{Ll})/gu, "$1 $2")
    .split(/[^\p{L}\p{N}]+/u)
    .filter(Boolean);
  if (!r.length) return e;
  switch (t) {
    case "camel":
      return r.map((e, t) => (t ? capitalize(e) : e.toLocaleLowerCase())).join("");
    case "pascal":
      return r.map(capitalize).join("");
    case "snake":
      return r.map((e) => e.toLocaleLowerCase()).join("_");
    case "screamingSnake":
      return r.map((e) => e.toLocaleUpperCase()).join("_");
    case "kebab":
      return r.map((e) => e.toLocaleLowerCase()).join("-");
    case "train":
      return r.map(capitalize).join("-");
    case "dot":
      return r.map((e) => e.toLocaleLowerCase()).join(".");
    case "path":
      return r.map((e) => e.toLocaleLowerCase()).join("/");
  }
  return e;
}

/** What the site shows for one case: every line converted. */
export function convert(text, caseId) {
  return text.split("\n").map((line) => convertLine(line, caseId)).join("\n");
}
