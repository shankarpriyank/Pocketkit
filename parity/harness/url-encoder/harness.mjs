// Writes parity fixtures for the `url-encoder` implementation. Offline: no network.
// Run: node parity/harness/url-encoder/harness.mjs
import { writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { view, parseUrl, urlEncode, urlDecode } from "./reference.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, "..", "..", "fixtures", "url-encoder");
mkdirSync(out, { recursive: true });

const long = (seed, n) => {
  let s = "";
  while (s.length < n) s += seed;
  return s.slice(0, n);
};

const encodeInputs = {
  empty: "",
  siteSample: "café & crème / 100% local?",
  hello: "hello world",
  formish: "a+b=c&d e",
  fullUrl: "https://example.com/a b?q=1&r=2#frag",
  urlWithUnicode: "https://example.com/café/日本?q=crème brûlée&x=😀",
  reserved: "!#$&'()*+,/:;=?@[]",
  unreserved: "-_.!~*'()",
  alnum: "ABCxyz0129",
  percent: "100% sure",
  alreadyEncoded: "a%20b%2Fc",
  unicode: "Grüße aus München",
  cjk: "日本語のテキスト",
  emoji: "😀👍🏽 👨‍👩‍👧‍👦 🇮🇳",
  controls: "\u0000\u0001\u001f\u007f",
  newlines: "line one\nline two\r\n\ttabbed",
  spaces: "   ",
  loneHigh: "abc\ud800def",
  loneLow: "\udc00",
  pairOk: "\ud83d\ude00",
  maxCodePoint: "\u{10FFFF}",
  nbsp: "a\u00a0b",
  quotes: `"quoted" and 'single' <tag> \`tick\` {brace} |pipe| ^caret^ \\back\\`,
  query: "?a=1&b=2",
  mailto: "mailto:someone@example.com?subject=Hello there",
  long: long("Encode me: café & crème / 100% ", 20000),
};

const decodeInputs = {
  empty: "",
  siteSample: "https://example.com/search?q=caf%C3%A9%20%26%20cr%C3%A8me&lang=fr",
  plus: "a+b+c",
  encodedPlus: "a%2Bb",
  space: "hello%20world",
  malformedSite: "%E0%A4%A",
  lonePercent: "%",
  percentEnd: "100%",
  badHex: "%zz",
  halfByte: "%C3",
  badContinuation: "%C3%28",
  overlong: "%C0%80",
  surrogate: "%ED%A0%80",
  tooBig: "%F4%90%80%80",
  fiveByte: "%F8%88%80%80%80",
  ascii: "%41%42%43",
  lowerHex: "%c3%a9t%C3%A9",
  emoji: "%F0%9F%98%80%20%F0%9F%91%8D%F0%9F%8F%BD",
  rawUnicode: "café 日本 😀",
  loneSurrogatePassThrough: "\ud800%41",
  reserved: "%21%23%24%26%27%28%29%2A%2B%2C%2F%3A%3B%3D%3F%40%5B%5D",
  queryOnly: "?a=1&b=2",
  pairs: "a=1&b=2",
  plusQuery: "q=hello+world&x=a%2Bb",
  repeated: "key=val&key=val2&empty=&noval",
  trimmed: "  a=b  ",
  eqFirst: "=b",
  doubleQuestion: "??a=1",
  spacesInside: "a=b c",
  mailto: "mailto:a@b.com?subject=Hi%20there&body=x+y",
  urlWithBadPath: "http://h/%ZZ?a=b",
  urlWithBadPath2: "http://h/%E2%82?x=1",
  urlUserPort: "https://user:pa%20ss@example.com:8443/p%20a/t?q=%C3%A9#h%20x",
  fileUrl: "file:///C:/Users/me/My%20File.txt",
  ipv6: "http://[2001:DB8::1]:8080/x?y=1",
  idn: "http://xn--mnchen-3ya.de/stra%C3%9Fe",
  notUrl: "just some words",
  long: long("caf%C3%A9+%26+cr%C3%A8me%20", 20000),
};

const cases = [];
const add = (name, tool, preset, options, input) => {
  const dir = options.dir ?? preset.dir ?? "encode";
  const r = view(input, dir, options.encodeAs ?? "component", options.plusAsSpace ?? true);
  cases.push({ name, tool, preset, options, input, expect: r });
};

for (const [k, v] of Object.entries(encodeInputs)) {
  add(`encode/${k}`, "url-encoder", { dir: "encode" }, {}, v);
  add(`encode-uri/${k}`, "url-encoder", { dir: "encode" }, { encodeAs: "uri" }, v);
  add(`encode-form/${k}`, "url-encoder", { dir: "encode" }, { encodeAs: "form" }, v);
}
for (const [k, v] of Object.entries(decodeInputs)) {
  add(`decode/${k}`, "url-decoder", { dir: "decode" }, {}, v);
  add(`decode-keep-plus/${k}`, "url-decoder", { dir: "decode" }, { plusAsSpace: false }, v);
}
add("switch/encoder-to-decode", "url-encoder", { dir: "encode" }, { dir: "decode" }, "caf%C3%A9+au+lait");
add("switch/decoder-to-encode", "url-decoder", { dir: "decode" }, { dir: "encode" }, "café au lait");
add("switch/decoder-to-encode-form", "url-decoder", { dir: "decode" }, { dir: "encode", encodeAs: "form" }, "café au lait");
add("switch/encode-option-ignored-on-decode", "url-decoder", { dir: "decode" }, { encodeAs: "form" }, "a+b");
add("default/no-preset", "url-encoder", {}, {}, "café & crème / 100% local?");

writeFileSync(join(out, "text.json"), JSON.stringify({ impl: "url-encoder", cases }, null, 1));

// ---- parseUrl directly, over many URLs (the "URL parts" and "Query parameters" tables) ----
const urls = [
  "http://example.com", "https://example.com/", "HTTPS://EXAMPLE.COM/Path", "http://user:pass@host:8080/p?q=1#h",
  "http://host:80/", "https://host:443", "https://host:80", "http://host:0", "http://host:65535", "http://host:65536",
  "http://host:abc", "http://host:0000000000080/", "http://h:/", "ftp://h:21/x", "ftp://h:22/x", "ws://h:80", "wss://h:443/x",
  "ws://h:443", "http://[::1]/", "http://[2001:db8::1]:8080/", "http://[2001:DB8:0:0:8:800:200C:417A]/",
  "http://[::ffff:192.168.1.1]/", "http://[1:0:0:0:0:0:0:1]/", "http://[1:0:0:2:0:0:0:1]/", "http://[0:0:1:0:0:1:0:0]/",
  "http://[::]/", "http://[1::]/", "http://[::1.2.3.4]/", "http://[1:2:3:4:5:6:7:8]/", "http://[1:2:3:4:5:6:7::]/",
  "http://[1:2:3:4:5:6:7:8:9]/", "http://[::1::]/", "http://[:1]/", "http://[1:]/", "http://[fe80::1%25eth0]/",
  "http://[g::1]/", "http://[::1", "http://[::1.2.3]/", "http://[::1.2.3.256]/", "http://[::01.2.3.4]/",
  "http://[00001::]/", "http://[1:2:3:4:5:6:1.2.3.4]/", "http://[1:2:3:4:5:6:7:1.2.3.4]/",
  "http://192.168.0.1/", "http://0x7f.1/", "http://127.1/", "http://0177.0.0.1/", "http://4294967295/",
  "http://4294967296/", "http://1.2.3.4.5/", "http://1.2.3.4./", "http://1.2.3.4../", "http://1.2.3.256/",
  "http://256.1/", "http://1.65536/", "http://1.16777216/", "http://0x/", "http://09/", "http://a.09/",
  "http://1.2.3.09x/", "http://foo.0x1/", "http://0xffffffff/", "http://0x100000000/", "http://00000000000000000001/",
  "http://0x0000000000000000000a/", "http://example.com./", "http://EXAMPLE.com:8080", "http://ex%41mple.com/",
  "http://ex%20ample.com", "http://%30x7f.1/", "http://h%2Fx/", "http://a..b/", "http://.example/", "http://h%/",
  "http://exa_mple.com/", "http://exa*mple.com/", "http://a<b/", "http://a^b/", "http://a|b/",
  "http://xn--mnchen-3ya.de/", "http://XN--MNCHEN-3YA.DE/", "http://münchen.de/", "http://ÉXAMPLE.com/",
  "http://例え.テスト/", "http://straße.de/", "http://xn--a.com/", "http://xn--/", "http://xn--nxasmq6b.com/",
  "http://a.b.c/../d/./e", "http://h/a/b/../../c", "http://h/a/b/../../../c", "http://h/%2e%2E/x", "http://h/a/%2e/b",
  "http://h/a/.%2E/b", "http://h/a/..", "http://h/a/.", "http://h/path with space", "http://h/ü?ü#ü",
  "http://h/?q=a b&r=ü", "http://h/?a=1&a=2&b", "http://h/?a=%zz&b=%C3%A9", "http://h/?a=%C3", "http://h/?+plus+=+",
  "http://h/?a=b=c&&d=", "http://h/#frag with space", "http://h/#a\"<>`b", "http://h\\path\\x", "http:example.com",
  "http:/example.com", "http:///example.com", "http://////example.com//x", "file:///C:/Users/x.txt", "file:///etc/passwd",
  "file://localhost/etc", "file://LOCALHOST/etc", "file://host/share/a", "file:c:/x", "file:///C|/x", "file:/C|/x",
  "file://C:/x", "file:///C:/../x", "file:///a/../../b", "file://h/C:/x/..", "file:", "file:///",
  "mailto:someone@example.com", "mailto:a@b.com?subject=Hi%20there&body=x", "javascript:alert(1)",
  "urn:isbn:0451450523", "data:text/plain,hello", "tel:+1-555", "foo://bar/baz", "foo://user@bar:99/x?y#z",
  "foo://user:pw@bar:/x", "foo:/path", "foo:path with spaces", "foo:path with spaces ?q", "foo:path #h", "foo:a b",
  "sms:+1?body=a b", "about:blank", "blob:https://x/uuid", "git+ssh://git@github.com/u/r.git", "s3://bucket/key",
  "foo://ex%41mple/", "foo://a b/", "foo://h^x/", "foo://ü.com/", "foo://[::1]/", "foo://[x]/", "foo://h:65536/",
  "foo://h/?'q'", "foo:///x", "foo://", "foo:", "foo:/", "foo:/.//p", "foo://h/a/../b", "foo:/a/../b", "foo:a/../b",
  "foo://h/%zz", "foo:%zz", "a1+-.:x", "1a:x", "+a:x",
  "http://h/%ZZ", "http://h/%E2%82", "http://h/%C3%A9", "http://h/a%2Fb", "http://h/%25", "example.com",
  "?a=1&b=2", "a=1", "??a=1", "???a=1", "a=b c", "=b", "?=b", "&a=b", "a&b=c", "x", "", "  http://h/  ",
  "http://h/\t\nx", "\u0001http://h/\u0002", "http://h/?q=\ud800", "http://h/\ud800", "http://user@h/", "http://:pass@h/",
  "http://us%40er@h/", "http://a@b@h/", "http://a:b:c@h/", "http://@h/", "http://user@/", "http://h/?a=b#c?d",
  "http://h?x", "http://h#x", "http://h?", "http://h#", "http://[::1]:8080", "HTTP://H/%7e", "http://h/~user",
  "http://h/{}|^`", "http://h/\"<>", "http://h/?'quote'", "ws://h/?'q'", "http://h/?\"<>#\"<>",
  "http://us er:pa ss@h/", "http://ü:ö@h/", "http://h:8080:90/", "http:// h/", "http://h /", "http://", "http://?x",
  "http://#x", "http:", "https:x", "a=%zz&b=%C3%A9", "a=%C3&b", "q=hello+world", "name=Jos%C3%A9+Mar%C3%ADa",
  "x=\ud800", "a=1;b=2", "a==", "\u00a0a=b\u00a0",
];

const urlCases = urls.map((input) => ({ input, expect: parseUrl(input) }));
writeFileSync(join(out, "parse-url.json"), JSON.stringify({ cases: urlCases }, null, 1));

// ---- the three functions directly, over a byte-ish grid of single code points ----
const singles = [];
for (let cp = 0; cp < 0x250; cp++) singles.push(String.fromCodePoint(cp));
for (const cp of [0x7ff, 0x800, 0xfff, 0xd7ff, 0xe000, 0xfeff, 0xfffd, 0xffff, 0x10000, 0x1f600, 0x10ffff])
  singles.push(String.fromCodePoint(cp));
const grid = singles.map((s) => {
  const r = { input: s };
  for (const mode of ["component", "uri", "form"]) {
    try {
      r[mode] = urlEncode(s, mode);
    } catch {
      r[mode] = null;
    }
  }
  return r;
});
const escapes = [];
for (let b = 0; b < 256; b++) escapes.push("%" + b.toString(16).padStart(2, "0"));
const decodeGrid = [...escapes, "%C2%80", "%DF%BF", "%E0%A0%80", "%E0%9F%BF", "%EF%BF%BF", "%F0%90%80%80", "%F0%8F%BF%BF",
  "%F4%8F%BF%BF", "%EF%BB%BF", "%e2%82%ac", "%E2%82%AC%", "%E2%82", "%E2%82%41", "%E2%82%ACx", "%2", "%%41", "%4g"]
  .map((s) => {
    let plus, keep;
    try { plus = urlDecode(s, true); } catch { plus = null; }
    try { keep = urlDecode(s, false); } catch { keep = null; }
    return { input: s, plus, keep };
  });
writeFileSync(join(out, "codec.json"), JSON.stringify({ encode: grid, decode: decodeGrid }, null, 1));

console.log(`url-encoder: ${cases.length} text cases, ${urlCases.length} parseUrl cases, ${grid.length + decodeGrid.length} codec cases`);
