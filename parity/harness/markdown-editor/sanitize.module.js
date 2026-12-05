export default (e) => {
    "use strict";
    var t = e.i(957417);
    let r = /^\s*(https?:|\/\/|ftp:|javascript:|vbscript:|data:text\/html)/i;
    e.s([
      "sanitizeMarkdownHtml",
      0,
      function (e, r) {
        return (function (e, { allowRemoteImages: r = !1 } = {}) {
          let n = (0, t.default)();
          return (
            n.addHook("afterSanitizeAttributes", (e) => {
              if ("A" === e.tagName) {
                let t = e.getAttribute("href") ?? "";
                (/^\s*(javascript|vbscript|data):/i.test(t) && e.removeAttribute("href"),
                  e.setAttribute("rel", "noopener noreferrer nofollow"),
                  e.setAttribute("target", "_blank"));
              }
              if ("IMG" === e.tagName) {
                let t = e.getAttribute("src") ?? "",
                  n = /^\s*(data:image\/|blob:)/i.test(t),
                  s = /^\s*(https?:|\/\/)/i.test(t);
                (n ||
                  (r && s) ||
                  (e.setAttribute("data-blocked-src", t),
                  e.removeAttribute("src"),
                  e.setAttribute(
                    "alt",
                    `[${s ? "remote image blocked" : "image not available"}: ${e.getAttribute("alt") || t}]`,
                  )),
                  e.removeAttribute("srcset"));
              }
            }),
            n.sanitize(e, {
              FORBID_TAGS: [
                "style",
                "iframe",
                "form",
                "input",
                "button",
                "textarea",
                "select",
                "object",
                "embed",
              ],
              ADD_TAGS: [],
              ADD_ATTR: ["target"],
              ALLOWED_URI_REGEXP: /^(?:(?:https?|mailto|tel):|#|\/|\.|[^a-z]|[a-z+.-]+(?:[^a-z+.\-:]|$))/i,
            })
          );
        })(
          e.replace(/<input (checked="" )?disabled="" type="checkbox"\s*\/?>/g, (e, t) => (t ? "☑ " : "☐ ")),
          r,
        );
      },
      "sanitizeSvgKeepUse",
      0,
      function (e) {
        let n = (0, t.default)();
        n.addHook("afterSanitizeAttributes", (e) => {
          for (let t of [
            "href",
            "xlink:href",
            "src",
            "srcset",
            "action",
            "formaction",
            "poster",
            "background",
          ]) {
            let n = e.getAttribute(t);
            n && r.test(n) && e.removeAttribute(t);
          }
          let t = e.getAttribute("style");
          if (
            (t && /url\s*\(\s*['"]?\s*(https?:|\/\/)/i.test(t) && e.removeAttribute("style"),
            "use" === e.tagName.toLowerCase())
          ) {
            let t = e.getAttribute("href") ?? e.getAttribute("xlink:href");
            (t && t.startsWith("#")) || e.remove();
          }
        });
        let s = n.sanitize(e, {
          USE_PROFILES: { svg: !0, svgFilters: !0 },
          ADD_TAGS: ["use"],
          FORBID_TAGS: ["script", "foreignObject", "iframe", "embed", "object"],
        });
        return "string" == typeof s ? s : String(s);
      },
    ]);
  };
