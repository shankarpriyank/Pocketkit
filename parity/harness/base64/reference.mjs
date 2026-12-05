// Reference functions for the `base64` implementation (tools: base64, base64-decode, image-to-base64).
// Extracted from the private Jellykit mirror. Do not share.
//
//   readable/chunks/2ayk5yydnm9vv.js  module 747614  (bytesToBase64, toUrlSafe, Base64Error,
//                                                     base64ToBytes, dataUrlMime, decodeToText, encodeText)
//                                     module 904902  (text tab view logic: useMemo N, status, binary notice)
//   readable/chunks/0yhev6bh5yfc_.js  module 175379  (formatBytes)
//   readable/chunks/00h1mn2w51i33.js  module 57433   (sniffSignature)
//
// Names are readable; logic is byte-for-byte. UI code is left out.

// ---- module 747614 ----

export function bytesToBase64(e) {
  let t = "";
  for (let a = 0; a < e.length; a += 32768) t += String.fromCharCode.apply(null, e.subarray(a, a + 32768));
  return btoa(t);
}

export function toUrlSafe(e, t = !1) {
  let n = e.replace(/\+/g, "-").replace(/\//g, "_");
  return t ? n : n.replace(/=+$/, "");
}

export class Base64Error extends Error {}

export function base64ToBytes(e) {
  let t = e.trim(),
    a = t.match(/^data:([^;,]*)(;[^,]*)?,/);
  if (
    (a && (t = t.slice(a[0].length)),
    (t = t.replace(/\s+/g, "").replace(/-/g, "+").replace(/_/g, "/")),
    /[^A-Za-z0-9+/=]/.test(t))
  ) {
    let e = t.match(/[^A-Za-z0-9+/=]/)[0];
    throw new Base64Error(
      `Invalid character “${e}”. Base64 may only contain A–Z, a–z, 0–9, +, / (or - and _ for URL-safe) and = padding.`,
    );
  }
  let r = t.replace(/=+$/, "");
  if (r.includes("=")) throw new Base64Error("Padding (=) can only appear at the end.");
  if (r.length % 4 == 1) throw new Base64Error("The input length is not valid Base64, it may be truncated.");
  let l = atob(r + "=".repeat((4 - (r.length % 4)) % 4)),
    i = new Uint8Array(l.length);
  for (let e = 0; e < l.length; e++) i[e] = l.charCodeAt(e);
  return i;
}

export function dataUrlMime(e) {
  let t = e.trim().match(/^data:([^;,]+)/);
  return t ? t[1] : null;
}

export function decodeToText(e) {
  let t = base64ToBytes(e);
  try {
    return { text: new TextDecoder("utf-8", { fatal: !0 }).decode(t), validUtf8: !0, bytes: t };
  } catch {
    return { text: new TextDecoder("utf-8").decode(t), validUtf8: !1, bytes: t };
  }
}

export function encodeText(e, n = !1) {
  let r = bytesToBase64(new TextEncoder().encode(e));
  return n ? toUrlSafe(r) : r;
}

// ---- module 175379 ----

const BYTE_UNITS = ["B", "KB", "MB", "GB", "TB"];
export function formatBytes(e, r = 1) {
  if (!Number.isFinite(e)) return "-";
  if (e < 1024) return `${e} B`;
  let n = 0,
    a = e;
  for (; a >= 1024 && n < BYTE_UNITS.length - 1; ) ((a /= 1024), n++);
  return `${a.toFixed(a >= 100 ? 0 : r)} ${BYTE_UNITS[n]}`;
}

// ---- module 57433 ----

function startsWithBytes(e, r, n = 0) {
  if (e.length < n + r.length) return !1;
  for (let t = 0; t < r.length; t++) if (e[n + t] !== r[t]) return !1;
  return !0;
}
function latin1Slice(e, t, r) {
  let n = "";
  for (let i = t; i < Math.min(r, e.length); i++) n += String.fromCharCode(e[i]);
  return n;
}
export function sniffSignature(e) {
  const t = startsWithBytes,
    r = latin1Slice;
  if (t(e, [137, 80, 78, 71, 13, 10, 26, 10])) return { kind: "image", mime: "image/png", format: "PNG" };
  if (t(e, [255, 216, 255])) return { kind: "image", mime: "image/jpeg", format: "JPEG" };
  if ("GIF87a" === r(e, 0, 6) || "GIF89a" === r(e, 0, 6)) return { kind: "image", mime: "image/gif", format: "GIF" };
  if ("RIFF" === r(e, 0, 4) && "WEBP" === r(e, 8, 12)) return { kind: "image", mime: "image/webp", format: "WebP" };
  if ("ftyp" === r(e, 4, 8)) {
    let t = r(e, 8, 12);
    if ("avif" === t || "avis" === t) return { kind: "image", mime: "image/avif", format: "AVIF" };
    if (["heic", "heix", "mif1", "msf1", "hevc"].includes(t)) return { kind: "image", mime: "image/heic", format: "HEIC" };
  }
  if (t(e, [66, 77])) return { kind: "image", mime: "image/bmp", format: "BMP" };
  if (t(e, [73, 73, 42, 0]) || t(e, [77, 77, 0, 42])) return { kind: "image", mime: "image/tiff", format: "TIFF" };
  if (t(e, [0, 0, 1, 0])) return { kind: "image", mime: "image/x-icon", format: "ICO" };
  if ("%PDF-" === r(e, 0, 5)) {
    let t = r(e, 5, 8).replace(/[^\d.]/g, "");
    return { kind: "pdf", mime: "application/pdf", format: t ? `PDF ${t}` : "PDF" };
  }
  if (t(e, [0, 1, 0, 0]) || "true" === r(e, 0, 4)) return { kind: "font", mime: "font/ttf", format: "TrueType" };
  if ("OTTO" === r(e, 0, 4)) return { kind: "font", mime: "font/otf", format: "OpenType" };
  if ("wOFF" === r(e, 0, 4)) return { kind: "font", mime: "font/woff", format: "WOFF" };
  if ("wOF2" === r(e, 0, 4)) return { kind: "font", mime: "font/woff2", format: "WOFF2" };
  if (t(e, [80, 75, 3, 4]) || t(e, [80, 75, 5, 6])) return { kind: "zip", mime: "application/zip", format: "ZIP" };
  if ("ID3" === r(e, 0, 3) || (255 === e[0] && (224 & e[1]) == 224 && (6 & e[1]) != 0))
    return { kind: "audio", mime: "audio/mpeg", format: "MP3" };
  if ("RIFF" === r(e, 0, 4) && "WAVE" === r(e, 8, 12)) return { kind: "audio", mime: "audio/wav", format: "WAV" };
  if ("fLaC" === r(e, 0, 4)) return { kind: "audio", mime: "audio/flac", format: "FLAC" };
  if ("OggS" === r(e, 0, 4)) return { kind: "audio", mime: "audio/ogg", format: "Ogg" };
  if ("ftyp" === r(e, 4, 8)) {
    let t = r(e, 8, 12);
    return /^(M4A |M4B )/.test(t)
      ? { kind: "audio", mime: "audio/mp4", format: "M4A" }
      : /^qt  /.test(t)
        ? { kind: "video", mime: "video/quicktime", format: "QuickTime" }
        : { kind: "video", mime: "video/mp4", format: "MP4" };
  }
  return t(e, [26, 69, 223, 163])
    ? { kind: "video", mime: "video/webm", format: "WebM / Matroska" }
    : "RIFF" === r(e, 0, 4) && "AVI" === r(e, 8, 11)
      ? { kind: "video", mime: "video/x-msvideo", format: "AVI" }
      : null;
}

// ---- module 904902, text tab (function y): the result, status and binary notice ----
// d = input text, b = direction, j = URL-safe switch.

export function textTab(d, b, j) {
  let N;
  if (!d) N = { text: "", error: null, binary: null };
  else
    try {
      if ("encode" === b) N = { text: encodeText(d, j), error: null, binary: null };
      else {
        let e = decodeToText(d);
        N = { text: e.validUtf8 ? e.text : "", error: null, binary: e.validUtf8 ? null : e.bytes };
      }
    } catch (e) {
      N = { text: "", error: e instanceof Base64Error ? e.message : "This is not valid Base64.", binary: null };
    }
  const status = N.error
    ? N.error
    : N.binary
      ? `Decoded ${formatBytes(N.binary.length)} of binary data`
      : d
        ? `${"encode" === b ? "Encoded" : "Decoded"} locally`
        : "Type or paste text";
  const mime = N.binary ? (sniffSignature(N.binary)?.mime ?? dataUrlMime(d) ?? "application/octet-stream") : null;
  const binaryNotice = N.binary
    ? `The decoded data is binary (${mime}, ${formatBytes(N.binary.length)}), not UTF-8 text.`
    : null;
  return { text: N.text, error: N.error, status, mime, binaryNotice };
}
