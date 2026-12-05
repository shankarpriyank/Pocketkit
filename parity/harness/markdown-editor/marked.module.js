export default (e) => {
    "use strict";
    function t() {
      return {
        async: !1,
        breaks: !1,
        extensions: null,
        gfm: !0,
        hooks: null,
        pedantic: !1,
        renderer: null,
        silent: !1,
        tokenizer: null,
        walkTokens: null,
      };
    }
    var r = t(),
      n = { exec: () => null };
    function s(e) {
      let t = [];
      return (r) => {
        let n = Math.max(0, Math.min(3, r - 1)),
          s = t[n];
        return (s || ((s = e(n)), (t[n] = s)), s);
      };
    }
    function i(e, t = "") {
      let r = "string" == typeof e ? e : e.source,
        n = {
          replace: (e, t) => {
            let s = "string" == typeof t ? t : t.source;
            return ((s = s.replace(a.caret, "$1")), (r = r.replace(e, s)), n);
          },
          getRegex: () => new RegExp(r, t),
        };
      return n;
    }
    var l = ((e = "") => {
        try {
          return !!RegExp("(?<=1)(?<!1)" + e);
        } catch {
          return !1;
        }
      })(),
      a = {
        codeRemoveIndent: /^(?: {0,3}\t| {1,4})/gm,
        outputLinkReplace: /\\([\[\]])/g,
        indentCodeCompensation: /^(\s+)(?:```)/,
        beginningSpace: /^\s+/,
        endingHash: /#$/,
        startingSpaceChar: /^ /,
        endingSpaceChar: / $/,
        endingSpaceTabChar: /[ \t]$/,
        nonSpaceChar: /[^ ]/,
        newLineCharGlobal: /\n/g,
        tabCharGlobal: /\t/g,
        leadingSpaceTab: /^[ \t]+/,
        multipleSpaceGlobal: /\s+/g,
        blankLine: /^[ \t]*$/,
        doubleBlankLine: /\n[ \t]*\n[ \t]*$/,
        blockquoteStart: /^ {0,3}>/,
        blockquoteSetextReplace: /\n {0,3}((?:=+|-+) *)(?=\n|$)/g,
        blockquoteSetextReplace2: /^ {0,3}>[ \t]?/gm,
        listReplaceNesting: /^ {1,4}(?=( {4})*[^ ])/g,
        listIsTask: /^\[[ xX]\] +\S/,
        listReplaceTask: /^\[[ xX]\] +/,
        listTaskCheckbox: /\[[ xX]\]/,
        anyLine: /\n.*\n/,
        hrefBrackets: /^<(.*)>$/,
        tableDelimiter: /[:|]/,
        tableAlignChars: /^\||\| *$/g,
        tableRowBlankLine: /\n[ \t]*$/,
        tableAlignRight: /^ *-+: *$/,
        tableAlignCenter: /^ *:-+: *$/,
        tableAlignLeft: /^ *:-+ *$/,
        startATag: /^<a /i,
        endATag: /^<\/a>/i,
        startPreScriptTag: /^<(pre|code|kbd|script)(\s|>)/i,
        endPreScriptTag: /^<\/(pre|code|kbd|script)(\s|>)/i,
        startAngleBracket: /^</,
        endAngleBracket: />$/,
        pedanticHrefTitle: /^([^'"]*[^\s])\s+(['"])(.*)\2/,
        unicodeAlphaNumeric: /[\p{L}\p{N}]/u,
        numericCharacterReference: /&#(?:(\d{1,7})|[Xx]([A-Fa-f0-9]{1,6}));/g,
        escapeTest: /[&<>"']/,
        escapeReplace: /[&<>"']/g,
        escapeTestNoEncode: /[<>"']|&(?!(#\d{1,7}|#[Xx][a-fA-F0-9]{1,6}|\w+);)/,
        escapeReplaceNoEncode: /[<>"']|&(?!(#\d{1,7}|#[Xx][a-fA-F0-9]{1,6}|\w+);)/g,
        caret: /(^|[^\[])\^/g,
        percentDecode: /%25/g,
        findPipe: /\|/g,
        splitPipe: / \|/,
        slashPipe: /\\\|/g,
        carriageReturn: /\r\n|\r/g,
        spaceLine: /^ +$/gm,
        notSpaceStart: /^\S*/,
        endingNewline: /\n$/,
        listItemRegex: (e) => RegExp(`^( {0,3}${e})((?:[	 ][^\\n]*)?(?:\\n|$))`),
        nextBulletRegex: s((e) => RegExp(`^ {0,${e}}(?:[*+-]|\\d{1,9}[.)])((?:[ 	][^\\n]*)?(?:\\n|$))`)),
        hrRegex: s((e) => RegExp(`^ {0,${e}}((?:-[ 	]*){3,}|(?:_[ 	]*){3,}|(?:\\*[ 	]*){3,})(?:\\n+|$)`)),
        fencesBeginRegex: s((e) => RegExp(`^ {0,${e}}(?:\`\`\`|~~~)`)),
        headingBeginRegex: s((e) => RegExp(`^ {0,${e}}#`)),
        htmlBeginRegex: s((e) =>
          RegExp(`^ {0,${e}}(?:</?(?:${k})(?: +|$|/?>)|<(?:script|pre|style|textarea|!--))`, "i"),
        ),
        blockquoteBeginRegex: s((e) => RegExp(`^ {0,${e}}>`)),
      },
      o = /^ {0,3}((?:-[\t ]*){3,}|(?:_[ \t]*){3,}|(?:\*[ \t]*){3,})(?:\n+|$)/,
      c = / {0,3}(?:[*+-]|\d{1,9}[.)])/,
      u =
        /^(?!bull |blockCode|fences|blockquote|heading|html|table)((?:.|\n(?!\s*?\n|bull |fences|blockquote|heading|hr|html|table))+?)\n {0,3}(=+|-+) *(?:\n+|$)/,
      p = i(u)
        .replace(/bull/g, c)
        .replace(/blockCode/g, /(?: {4}| {0,3}\t)/)
        .replace(/fences/g, / {0,3}(?:`{3,}|~{3,})/)
        .replace(/blockquote/g, / {0,3}>/)
        .replace(/heading/g, / {0,3}#{1,6}(?:\s|$)/)
        .replace(/hr/g, / {0,3}(?:(?:-[\t ]*){3,}|(?:_[ \t]*){3,}|(?:\*[ \t]*){3,})(?:\n+|$)/)
        .replace(/html/g, / {0,3}<[^\n>]+>\n/)
        .replace(/\|table/g, "")
        .getRegex(),
      h = i(u)
        .replace(/bull/g, c)
        .replace(/blockCode/g, /(?: {4}| {0,3}\t)/)
        .replace(/fences/g, / {0,3}(?:`{3,}|~{3,})/)
        .replace(/blockquote/g, / {0,3}>/)
        .replace(/heading/g, / {0,3}#{1,6}(?:\s|$)/)
        .replace(/hr/g, / {0,3}(?:(?:-[\t ]*){3,}|(?:_[ \t]*){3,}|(?:\*[ \t]*){3,})(?:\n+|$)/)
        .replace(/html/g, / {0,3}<[^\n>]+>\n/)
        .replace(/table/g, / {0,3}\|?(?:[:\- ]*\|)+[\:\- ]*\n/)
        .getRegex(),
      d = /^([^\n]+(?:\n(?!hr|heading|lheading|blockquote|fences|list|html|table|[ \t]+\n)[^\n]+)*)/,
      f = /(?!\s*\])(?:\\[\s\S]|[^\[\]\\])+/,
      g = i(
        /^ {0,3}\[(label)\]: *(?:\n[ \t]*)?([^<\s][^\s]*|<.*?>)(?:(?: +(?:\n[ \t]*)?| *\n[ \t]*)(title))? *(?:\n+|$)/,
      )
        .replace("label", f)
        .replace("title", /(?:"(?:\\"?|[^"\\])*"|'[^'\n]*(?:\n[^'\n]+)*\n?'|\([^()]*\))/)
        .getRegex(),
      x = i(/^(bull)([ \t][^\n]*?)?(?:\n|$)/)
        .replace(/bull/g, c)
        .getRegex(),
      k =
        "address|article|aside|base|basefont|blockquote|body|caption|center|col|colgroup|dd|details|dialog|dir|div|dl|dt|fieldset|figcaption|figure|footer|form|frame|frameset|h[1-6]|head|header|hr|html|iframe|legend|li|link|main|menu|menuitem|meta|nav|noframes|ol|optgroup|option|p|param|search|section|summary|table|tbody|td|tfoot|th|thead|title|tr|track|ul",
      m = /<!--(?:-?>|[\s\S]*?(?:-->|$))/,
      b = i(
        "^ {0,3}(?:<(script|pre|style|textarea)[\\s>][\\s\\S]*?(?:</\\1>[^\\n]*\\n*|$)|comment[^\\n]*(\\n+|$)|<\\?[\\s\\S]*?(?:\\?>[^\\n]*\\n*|$)|<![A-Z][\\s\\S]*?(?:>[^\\n]*\\n*|$)|<!\\[CDATA\\[[\\s\\S]*?(?:\\]\\]>[^\\n]*\\n*|$)|</?(tag)(?: +|\\n|/?>)[\\s\\S]*?(?:(?:\\n[ 	]*)+\\n|$)|<(?!script|pre|style|textarea)([a-z][a-z0-9-]*)(?:attribute)*? */?>(?=[ \\t]*(?:\\n|$))[\\s\\S]*?(?:(?:\\n[ 	]*)+\\n|$)|</(?!script|pre|style|textarea)[a-z][a-z0-9-]*\\s*>(?=[ \\t]*(?:\\n|$))[\\s\\S]*?(?:(?:\\n[ 	]*)+\\n|$))",
        "i",
      )
        .replace("comment", m)
        .replace("tag", k)
        .replace("attribute", / +[a-zA-Z:_][\w.:-]*(?: *= *"[^"\n]*"| *= *'[^'\n]*'| *= *[^\s"'=<>`]+)?/)
        .getRegex(),
      w = (e) =>
        i(d)
          .replace("hr", o)
          .replace("heading", " {0,3}#{1,6}(?:\\s|$)")
          .replace("|lheading", "")
          .replace("|table", "")
          .replace("blockquote", " {0,3}>")
          .replace("fences", " {0,3}(?:`{3,}(?=[^`\\n]*(?:\\n|$))|~~~)[^\\n]*(?:\\n|$)")
          .replace("list", e)
          .replace("html", "</?(?:tag)(?: +|\\n|/?>)|<(?:script|pre|style|textarea|!--)")
          .replace("tag", k)
          .getRegex(),
      y = w(/ {0,3}(?:[*+-]|1[.)])[ \t]+[^ \t\n]/),
      v = w(/ {0,3}(?:[*+-]|\d{1,9}[.)])(?:[ \t]|\n|$)/),
      S = {
        blockquote: i(/^( {0,3}> ?(paragraph|[^\n]*)(?:\n|$))+/)
          .replace("paragraph", v)
          .getRegex(),
        code: /^((?: {4}| {0,3}\t)[^\n]+(?:\n(?:[ \t]*(?:\n|$))*)?)+/,
        def: g,
        fences:
          /^ {0,3}(`{3,}(?=[^`\n]*(?:\n|$))|~{3,})([^\n]*)(?:\n|$)(?:|([\s\S]*?)(?:\n|$))(?: {0,3}\1[~`]* *(?=\n|$)|$)/,
        heading: /^ {0,3}(#{1,6})(?=\s|$)(.*)(?:\n+|$)/,
        hr: o,
        html: b,
        lheading: p,
        list: x,
        newline: /^(?:[ \t]*(?:\n|$))+/,
        paragraph: y,
        table: n,
        text: /^[^\n]+/,
      },
      $ = i(
        "^ *([^\\n ].*)\\n {0,3}((?:\\| *)?:?-+:? *(?:\\| *:?-+:? *)*(?:\\| *)?)(?:\\n((?:(?! *\\n|hr|heading|blockquote|code|fences|list|html).*(?:\\n|$))*)\\n*|$)",
      )
        .replace("hr", o)
        .replace("heading", " {0,3}#{1,6}(?:\\s|$)")
        .replace("blockquote", " {0,3}>")
        .replace("code", "(?: {4}| {0,3}	)[^\\n]")
        .replace("fences", " {0,3}(?:`{3,}(?=[^`\\n]*(?:\\n|$))|~~~)[^\\n]*(?:\\n|$)")
        .replace("list", " {0,3}(?:[*+-]|1[.)])[ \\t]")
        .replace("html", "</?(?:tag)(?: +|\\n|/?>)|<(?:script|pre|style|textarea|!--)")
        .replace("tag", k)
        .getRegex(),
      R = {
        ...S,
        lheading: h,
        table: $,
        paragraph: i(d)
          .replace("hr", o)
          .replace("heading", " {0,3}#{1,6}(?:\\s|$)")
          .replace("|lheading", "")
          .replace("table", $)
          .replace("blockquote", " {0,3}>")
          .replace("fences", " {0,3}(?:`{3,}(?=[^`\\n]*(?:\\n|$))|~~~)[^\\n]*(?:\\n|$)")
          .replace("list", " {0,3}(?:[*+-]|1[.)])[ \\t]+[^ \\t\\n]")
          .replace("html", "</?(?:tag)(?: +|\\n|/?>)|<(?:script|pre|style|textarea|!--)")
          .replace("tag", k)
          .getRegex(),
      },
      T = {
        ...S,
        html: i(
          "^ *(?:comment *(?:\\n|\\s*$)|<(tag)[\\s\\S]+?</\\1> *(?:\\n{2,}|\\s*$)|<tag(?:\"[^\"]*\"|'[^']*'|\\s[^'\"/>\\s]*)*?/?> *(?:\\n{2,}|\\s*$))",
        )
          .replace("comment", m)
          .replace(
            /tag/g,
            "(?!(?:a|em|strong|small|s|cite|q|dfn|abbr|data|time|code|var|samp|kbd|sub|sup|i|b|u|mark|ruby|rt|rp|bdi|bdo|span|br|wbr|ins|del|img)\\b)\\w+(?!:|[^\\w\\s@]*@)\\b",
          )
          .getRegex(),
        def: /^ *\[([^\]]+)\]: *<?([^\s>]+)>?(?: +(["(][^\n]+[")]))? *(?:\n+|$)/,
        heading: /^(#{1,6})(.*)(?:\n+|$)/,
        fences: n,
        lheading: /^(.+?)\n {0,3}(=+|-+) *(?:\n+|$)/,
        paragraph: i(d)
          .replace("hr", o)
          .replace(
            "heading",
            ` *#{1,6} *[^
]`,
          )
          .replace("lheading", p)
          .replace("|table", "")
          .replace("blockquote", " {0,3}>")
          .replace("|fences", "")
          .replace("|list", "")
          .replace("|html", "")
          .replace("|tag", "")
          .getRegex(),
      },
      A = /^( {2,}|\\)\n(?!\s*$)[ \t]*/,
      z = /[\p{P}\p{S}]/u,
      C = /[\s\p{P}\p{S}]/u,
      j = /[^\s\p{P}\p{S}]/u,
      _ = i(/^((?![*_])punctSpace)/, "u")
        .replace(/punctSpace/g, C)
        .getRegex(),
      E = /(?!~)[\p{P}\p{S}]/u,
      P = i(/link|precode-code|html/, "g")
        .replace(
          "link",
          /\[(?:[^\[\]`]|(?<a>`+)[^`]+\k<a>(?!`))*?\]\((?:\\[\s\S]|[^\\\(\)]|\((?:\\[\s\S]|[^\\\(\)])*\))*\)/,
        )
        .replace("precode-", l ? "(?<!`)()" : "(^^|[^`])")
        .replace("code", /(?<b>`+)[^`]+\k<b>(?!`)/)
        .replace("html", /<(?! )[^<>]*?>/)
        .getRegex(),
      N = /^(?:\*+(?:((?!\*)punct)|([^\s*]))?)|^_+(?:((?!_)punct)|([^\s_]))?/,
      L = i(N, "u").replace(/punct/g, z).getRegex(),
      D = i(N, "u").replace(/punct/g, E).getRegex(),
      I = i(
        /^(?:\*+(?:((?!\*)(?!openQuote)punct)|([^\s*]))?)|^_+(?:((?!_)(?!openQuote)punct)|([^\s_]))?/,
        "u",
      )
        .replace(/openQuote/g, /[\p{Pi}\p{Ps}"']/u)
        .replace(/punct/g, z)
        .getRegex(),
      M =
        "^[^_*]*?__[^_*]*?\\*[^_*]*?(?=__)|[^*]+(?=[^*])|(?!\\*)punct(\\*+)(?=[\\s]|$)|notPunctSpace(\\*+)(?!\\*)(?=punctSpace|$)|(?!\\*)punctSpace(\\*+)(?=notPunctSpace)|[\\s](\\*+)(?!\\*)(?=punct)|(?!\\*)punct(\\*+)(?!\\*)(?=punct)|notPunctSpace(\\*+)(?=notPunctSpace)",
      B = i(M, "gu")
        .replace(/notPunctSpace/g, j)
        .replace(/punctSpace/g, C)
        .replace(/punct/g, z)
        .getRegex(),
      O = i(M, "gu")
        .replace(/notPunctSpace/g, /(?:[^\s\p{P}\p{S}]|~)/u)
        .replace(/punctSpace/g, /(?!~)[\s\p{P}\p{S}]/u)
        .replace(/punct/g, E)
        .getRegex(),
      F = i(
        "^[^_*]*?__[^_*]*?\\*[^_*]*?(?=__)|[^*]+(?=[^*])|(?!\\*)punct(\\*+)(?=[\\s]|$)|notPunctSpace(\\*+)(?!\\*)(?=punctSpace|$)|(?!\\*)[\\s](\\*+)(?=notPunctSpace)|[\\s](\\*+)(?!\\*)(?=punct)|(?!\\*)punct(\\*+)(?!\\*)(?=punct)|(?:(?!\\*)punct|notPunctSpace)(\\*+)(?!\\*)(?=notPunctSpace)",
        "gu",
      )
        .replace(/notPunctSpace/g, j)
        .replace(/punctSpace/g, C)
        .replace(/punct/g, z)
        .getRegex(),
      q = i(
        "^[^_*]*?\\*\\*[^_*]*?_[^_*]*?(?=\\*\\*)|[^_]+(?=[^_])|(?!_)punct(_+)(?=[\\s]|$)|notPunctSpace(_+)(?!_)(?=punctSpace|$)|(?!_)punctSpace(_+)(?=notPunctSpace)|[\\s](_+)(?!_)(?=punct)|(?!_)punct(_+)(?!_)(?=punct)",
        "gu",
      )
        .replace(/notPunctSpace/g, j)
        .replace(/punctSpace/g, C)
        .replace(/punct/g, z)
        .getRegex(),
      Z = i(
        "^[^_*]*?\\*\\*[^_*]*?_[^_*]*?(?=\\*\\*)|[^_]+(?=[^_])|(?!_)punct(_+)(?=[\\s]|$)|notPunctSpace(_+)(?!_)(?=punctSpace|$)|(?!_)[\\s](_+)(?=notPunctSpace)|[\\s](_+)(?!_)(?=punct)|(?!_)punct(_+)(?!_)(?=punct)|(?:(?!_)punct|notPunctSpace)(_+)(?!_)(?=notPunctSpace)",
        "gu",
      )
        .replace(/notPunctSpace/g, j)
        .replace(/punctSpace/g, C)
        .replace(/punct/g, z)
        .getRegex(),
      H = i(/^~~?(?:((?!~)punct)|[^\s~])/, "u")
        .replace(/punct/g, z)
        .getRegex(),
      U = i(
        "^[^~]+(?=[^~])|(?!~)punct(~~?)(?=[\\s]|$)|notPunctSpace(~~?)(?!~)(?=punctSpace|$)|(?!~)punctSpace(~~?)(?=notPunctSpace)|[\\s](~~?)(?!~)(?=punct)|(?!~)punct(~~?)(?!~)(?=punct)|notPunctSpace(~~?)(?=notPunctSpace)",
        "gu",
      )
        .replace(/notPunctSpace/g, j)
        .replace(/punctSpace/g, C)
        .replace(/punct/g, z)
        .getRegex(),
      Q = i(/\\(punct)/, "gu")
        .replace(/punct/g, z)
        .getRegex(),
      W = i(/^<(scheme:[^\s\x00-\x1f<>]*|email)>/)
        .replace("scheme", /[a-zA-Z][a-zA-Z0-9+.-]{1,31}/)
        .replace(
          "email",
          /[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+(@)[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(?:\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)+(?![-_])/,
        )
        .getRegex(),
      G = i(m).replace("(?:-->|$)", "-->").getRegex(),
      X = i(
        "^comment|^</[a-zA-Z][a-zA-Z0-9-]*\\s*>|^<[a-zA-Z][a-zA-Z0-9-]*(?:attribute)*?\\s*/?>|^<\\?[\\s\\S]*?\\?>|^<![a-zA-Z]+\\s[\\s\\S]*?>|^<!\\[CDATA\\[[\\s\\S]*?\\]\\]>",
      )
        .replace("comment", G)
        .replace("attribute", /\s+[a-zA-Z:_][\w.:-]*(?:\s*=\s*"[^"]*"|\s*=\s*'[^']*'|\s*=\s*[^\s"'=<>`]+)?/)
        .getRegex(),
      K = /\[(?:\\[\s\S]|[^\[\]\\])*\]/,
      V = i(/(?:\[(?:brackets|\\[\s\S]|[^\[\]\\])*\]|\\[\s\S]|`+(?!`)[^`]*?`+(?!`)|``+(?=\])|[^\[\]\\`])*?/)
        .replace("brackets", K)
        .getRegex(),
      Y = i(/^!?\[(label)\]\(\s*(href)(?:(?:[ \t]+(?:\n[ \t]*)?|\n[ \t]*)(title))?\s*\)/)
        .replace("label", V)
        .replace("href", /<(?:\\.|[^\n<>\\])+>|[^ \t\n\x00-\x1f]+|(?=\))/)
        .replace("title", /"(?:\\"?|[^"\\])*"|'(?:\\'?|[^'\\])*'|\((?:\\\)?|[^)\\])*\)/)
        .getRegex(),
      J = i(/^!?\[(label)\]\[(ref)\]/)
        .replace("label", V)
        .replace("ref", f)
        .getRegex(),
      ee = i(/^!?\[(ref)\](?:\[\])?/)
        .replace("ref", f)
        .getRegex(),
      et = /(?!\s*\])(?:\\[\s\S]|[^\[\]\\]){1,999}/,
      er = i(
        /(?:[^\[\]\\`]*(?:\[(?:brackets|\\[\s\S]|[^\[\]\\])*\]|\\[\s\S]|`+(?!`)[^`]*?`+(?!`)|``+(?=\]))){0,999}?[^\[\]\\`]*?/,
      )
        .replace("brackets", K)
        .getRegex(),
      en = i("reflink|nolink(?!\\()", "g")
        .replace(
          "reflink",
          i(/^!?\[(label)\]\[(ref)\]/)
            .replace("label", er)
            .replace("ref", et)
            .getRegex(),
        )
        .replace(
          "nolink",
          i(/^!?\[(ref)\](?:\[\])?/)
            .replace("ref", et)
            .getRegex(),
        )
        .getRegex(),
      es = /[hH][tT][tT][pP][sS]?|[fF][tT][pP]/,
      ei = i(/(?:mailto:email|xmpp:email(?:\/[A-Za-z0-9@.]+)?)/)
        .replace(/email/g, /[A-Za-z0-9._+-]+@[a-zA-Z0-9-_]+(?:\.[a-zA-Z0-9-_]*[a-zA-Z0-9])+(?![\w-])/)
        .getRegex(),
      el = {
        _backpedal: n,
        anyPunctuation: Q,
        autolink: W,
        blockSkip: P,
        br: A,
        code: /^(`+)([^`]|[^`][\s\S]*?[^`])\1(?!`)/,
        del: n,
        delLDelim: n,
        delRDelim: n,
        emStrongLDelim: L,
        emStrongRDelimAst: B,
        emStrongRDelimUnd: q,
        escape: /^\\([!"#$%&'()*+,\-./:;<=>?@\[\]\\^_`{|}~])/,
        link: Y,
        nolink: ee,
        punctuation: _,
        reflink: J,
        reflinkSearch: en,
        tag: X,
        text: /^(`+|[^`])(?:(?= {2,}\n)|[\s\S]*?(?:(?=[\\<!\[`*_]|\b_|$)|[^ ](?= {2,}\n)))/,
        url: n,
      },
      ea = {
        ...el,
        emStrongLDelim: I,
        emStrongRDelimAst: F,
        emStrongRDelimUnd: Z,
        link: i(/^!?\[(label)\]\((.*?)\)/)
          .replace("label", V)
          .getRegex(),
        reflink: i(/^!?\[(label)\]\s*\[([^\]]*)\]/)
          .replace("label", V)
          .getRegex(),
      },
      eo = {
        ...el,
        emStrongRDelimAst: O,
        emStrongLDelim: D,
        delLDelim: H,
        delRDelim: U,
        url: i(/^emailProtocol|^((?:protocol):\/\/|www\.)(?:[a-zA-Z0-9\-]+\.?)+[^\s<]*|^email/)
          .replace("emailProtocol", ei)
          .replace("protocol", es)
          .replace("email", /[A-Za-z0-9._+-]+(@)[a-zA-Z0-9-_]+(?:\.[a-zA-Z0-9-_]*[a-zA-Z0-9])+(?![\w-])/)
          .getRegex(),
        _backpedal: /(?:[^?!.,:;*_'"~()&]+|\([^)]*\)|&(?![a-zA-Z0-9]+;$)|[?!.,:;*_'"~)]+(?!$))+/,
        del: /^(~~?)(?=[^\s~])((?:\\[\s\S]|[^\\])*?(?:\\[\s\S]|[^\s~\\]))\1(?=[^~]|$)/,
        text: i(
          /^(?:[^a-zA-Z0-9](?=emailProtocol)|(`+|~+|[^`~])(?:(?=[`~])|(?= {2,}\n)|(?=[a-zA-Z0-9.!#$%&'*+\/=?_`{\|}~-]+@)|[\s\S]*?(?:(?=[\\<!\[`*~_]|\b_|protocol:\/\/|www\.|$)|[^ ](?= {2,}\n)|[^a-zA-Z0-9](?=emailProtocol)|[^a-zA-Z0-9.!#$%&'*+\/=?_`{\|}~-](?=[a-zA-Z0-9.!#$%&'*+\/=?_`{\|}~-]+@))))/,
        )
          .replace("protocol", es)
          .replace(/emailProtocol/g, /(?:mailto|xmpp):/)
          .getRegex(),
      },
      ec = {
        ...eo,
        br: i(A).replace("{2,}", "*").getRegex(),
        text: i(eo.text)
          .replace("\\b_", "\\b_| {2,}\\n")
          .replace(/\{2,\}/g, "*")
          .getRegex(),
      },
      eu = { normal: S, gfm: R, pedantic: T },
      ep = { normal: el, gfm: eo, breaks: ec, pedantic: ea },
      eh = { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" },
      ed = (e) => eh[e];
    function ef(e, t) {
      if (t) {
        if (a.escapeTest.test(e)) return e.replace(a.escapeReplace, ed);
      } else if (a.escapeTestNoEncode.test(e)) return e.replace(a.escapeReplaceNoEncode, ed);
      return e;
    }
    function eg(e) {
      try {
        e = encodeURI(e).replace(a.percentDecode, "%");
      } catch {
        return null;
      }
      return e;
    }
    function ex(e, t) {
      let r = e
          .replace(a.findPipe, (e, t, r) => {
            let n = !1,
              s = t;
            for (; --s >= 0 && "\\" === r[s];) n = !n;
            return n ? "|" : " |";
          })
          .split(a.splitPipe),
        n = 0;
      if ((r[0].trim() || r.shift(), r.length > 0 && !r.at(-1)?.trim() && r.pop(), t))
        if (r.length > t) r.splice(t);
        else for (; r.length < t;) r.push("");
      for (; n < r.length; n++) r[n] = r[n].trim().replace(a.slashPipe, "|");
      return r;
    }
    function ek(e, t, r) {
      let n = e.length;
      if (0 === n) return "";
      let s = 0;
      for (; s < n;) {
        let i = e.charAt(n - s - 1);
        if (i !== t || r)
          if (i !== t && r) s++;
          else break;
        else s++;
      }
      return e.slice(0, n - s);
    }
    function em(e) {
      let t = e.split(`
`),
        r = t.length - 1;
      for (; r >= 0 && a.blankLine.test(t[r]);) r--;
      return t.length - r <= 2
        ? e
        : t.slice(0, r + 1).join(`
`);
    }
    function eb(e) {
      return e.trim().toLowerCase().toUpperCase().toLowerCase();
    }
    function ew(e, t = 0) {
      let r = t,
        n = "";
      for (let t of e)
        if ("	" === t) {
          let e = 4 - (r % 4);
          ((n += " ".repeat(e)), (r += e));
        } else ((n += t), r++);
      return n;
    }
    function ey(e, t, r, n, s) {
      let i = t.href,
        l = t.title || null,
        a = e[1].replace(s.other.outputLinkReplace, "$1"),
        o = "!" === e[0].charAt(0);
      n.state.inLink = !0;
      let c = n.state.linkEmitted,
        u = n.state.inRawBlock;
      n.state.linkEmitted = !1;
      let p = n.inlineTokens(a),
        h = n.state.linkEmitted;
      if (((n.state.linkEmitted = c), (n.state.inLink = !1), !o)) {
        if (h) {
          n.state.inRawBlock = u;
          return;
        }
        n.state.linkEmitted = !0;
      }
      return { type: o ? "image" : "link", raw: r, href: i, title: l, text: a, tokens: p };
    }
    function ev(e, t, r, n) {
      if (!t.includes("<")) return !1;
      for (let s = 0; s < t.length; s++) {
        if ("\\" === t[s]) {
          s++;
          continue;
        }
        if ("`" === t[s]) {
          let e = n.inline.code.exec(t.slice(s));
          if (e) {
            s += e[0].length - 1;
            continue;
          }
        }
        if ("<" !== t[s]) continue;
        let i = e.slice(r + s),
          l = n.inline.tag.exec(i) || n.inline.autolink.exec(i);
        if (l) {
          if (l[0].length > t.length - s) return !0;
          s += l[0].length - 1;
        }
      }
      return !1;
    }
    var eS = class {
        options;
        rules;
        lexer;
        constructor(e) {
          this.options = e || r;
        }
        space(e) {
          let t = this.rules.block.newline.exec(e);
          if (t && t[0].length > 0) return { type: "space", raw: t[0] };
        }
        code(e) {
          let t = this.rules.block.code.exec(e);
          if (t) {
            let e = this.options.pedantic ? t[0] : em(t[0]),
              r = e.replace(this.rules.other.codeRemoveIndent, "");
            return { type: "code", raw: e, codeBlockStyle: "indented", text: r };
          }
        }
        fences(e) {
          let t = this.rules.block.fences.exec(e);
          if (t) {
            let e = t[0],
              r = (function (e, t, r) {
                let n = e.match(r.other.indentCodeCompensation);
                if (null === n) return t;
                let s = n[1];
                return t
                  .split(
                    `
`,
                  )
                  .map((e) => {
                    let t = e.match(r.other.beginningSpace);
                    if (null === t) return e;
                    let [n] = t;
                    return e.slice(Math.min(n.length, s.length));
                  }).join(`
`);
              })(e, t[3] || "", this.rules);
            return {
              type: "code",
              raw: e,
              lang: t[2] ? t[2].trim().replace(this.rules.inline.anyPunctuation, "$1") : t[2],
              text: r,
            };
          }
        }
        heading(e) {
          let t = this.rules.block.heading.exec(e);
          if (t) {
            let e = t[2].trim();
            if (this.rules.other.endingHash.test(e)) {
              let t = ek(e, "#");
              (this.options.pedantic || !t || this.rules.other.endingSpaceTabChar.test(t)) && (e = t.trim());
            }
            return {
              type: "heading",
              raw: ek(
                t[0],
                `
`,
              ),
              depth: t[1].length,
              text: e,
              tokens: this.lexer.inline(e),
            };
          }
        }
        hr(e) {
          let t = this.rules.block.hr.exec(e);
          if (t)
            return {
              type: "hr",
              raw: ek(
                t[0],
                `
`,
              ),
            };
        }
        blockquote(e) {
          let t = this.rules.block.blockquote.exec(e);
          if (t) {
            let e = ek(
                t[0],
                `
`,
              ).split(`
`),
              r = "",
              n = "",
              s = [];
            for (; e.length > 0;) {
              let t = !1,
                i = [],
                l;
              for (l = 0; l < e.length; l++)
                if (this.rules.other.blockquoteStart.test(e[l])) (i.push(e[l]), (t = !0));
                else if (t) break;
                else i.push(e[l]);
              e = e.slice(l);
              let a = i.join(`
`),
                o = a
                  .replace(
                    this.rules.other.blockquoteSetextReplace,
                    `
    $1`,
                  )
                  .replace(this.rules.other.blockquoteSetextReplace2, "");
              ((r = r
                ? `${r}
${a}`
                : a),
                (n = n
                  ? `${n}
${o}`
                  : o));
              let c = this.lexer.state.top;
              if (
                ((this.lexer.state.top = !0),
                this.lexer.blockTokens(o, s, !0),
                (this.lexer.state.top = c),
                0 === e.length)
              )
                break;
              let u = s.at(-1);
              if (u?.type === "code") break;
              if (u?.type === "blockquote") {
                let t = e.join(`
`),
                  i =
                    u.raw +
                    `
` +
                    t.replace(this.rules.other.blockquoteSetextReplace2, ""),
                  l = this.blockquote(i);
                s[s.length - 1] = l;
                let a = i.substring(l.raw.length).replace(/^\n/, ""),
                  o = a
                    ? a.split(`
`).length
                    : 0,
                  c = o ? e.slice(0, -o) : e;
                (c.length > 0 &&
                  (r = `${r}
${c.join(`
`)}`),
                  (n = n.substring(0, n.length - u.text.length) + l.text));
                break;
              }
              if (u?.type === "list") {
                let t =
                    u.raw +
                    `
` +
                    e.join(`
`),
                  i = this.list(t);
                ((s[s.length - 1] = i),
                  (r = r.substring(0, r.length - u.raw.length) + i.raw),
                  (n = n.substring(0, n.length - u.raw.length) + i.raw),
                  (e = t.substring(s.at(-1).raw.length).split(`
`)));
                continue;
              }
            }
            return { type: "blockquote", raw: r, tokens: s, text: n };
          }
        }
        list(e) {
          let t = this.rules.block.list.exec(e);
          if (t) {
            let r = t[1].trim(),
              n = r.length > 1,
              s = {
                type: "list",
                raw: "",
                ordered: n,
                start: n ? +r.slice(0, -1) : "",
                loose: !1,
                items: [],
              };
            ((r = n ? `\\d{1,9}\\${r.slice(-1)}` : `\\${r}`), this.options.pedantic && (r = n ? r : "[*+-]"));
            let i = this.rules.other.listItemRegex(r),
              l = !1;
            for (; e;) {
              let r = !1,
                n = "",
                a = "";
              if (!(t = i.exec(e)) || this.rules.block.hr.test(e)) break;
              ((n = t[0]), (e = e.substring(n.length)));
              let o = t[2].split(
                  `
`,
                  1,
                )[0],
                c = t[1].length,
                u = this.options.pedantic
                  ? ew(o, c)
                  : o.replace(this.rules.other.leadingSpaceTab, (e) => ew(e, c)),
                p = e.split(
                  `
`,
                  1,
                )[0],
                h = !u.trim(),
                d = 0;
              if (
                (this.options.pedantic
                  ? ((d = 2), (a = u.trimStart()))
                  : h
                    ? (d = c + 1)
                    : ((d = (d = u.search(this.rules.other.nonSpaceChar)) > 4 ? 1 : d),
                      (a = u.slice(d)),
                      (d += c)),
                h &&
                  this.rules.other.blankLine.test(p) &&
                  ((n +=
                    p +
                    `
`),
                  (e = e.substring(p.length + 1)),
                  (r = !0)),
                !r)
              ) {
                let t = this.rules.other.nextBulletRegex(d),
                  r = this.rules.other.hrRegex(d),
                  s = this.rules.other.fencesBeginRegex(d),
                  i = this.rules.other.headingBeginRegex(d),
                  l = this.rules.other.htmlBeginRegex(d),
                  o = this.rules.other.blockquoteBeginRegex(d);
                for (; e;) {
                  let c = e.split(
                      `
`,
                      1,
                    )[0],
                    f;
                  if (
                    ((p = c),
                    (f = this.options.pedantic
                      ? (p = p.replace(this.rules.other.listReplaceNesting, "  "))
                      : p.replace(this.rules.other.leadingSpaceTab, (e) =>
                          e.replace(this.rules.other.tabCharGlobal, "    "),
                        )),
                    s.test(p) || i.test(p) || l.test(p) || o.test(p) || t.test(p) || r.test(p))
                  )
                    break;
                  if (f.search(this.rules.other.nonSpaceChar) >= d || !p.trim())
                    a +=
                      `
` + f.slice(d);
                  else {
                    if (
                      h ||
                      u
                        .replace(this.rules.other.tabCharGlobal, "    ")
                        .search(this.rules.other.nonSpaceChar) >= 4 ||
                      s.test(u) ||
                      i.test(u) ||
                      r.test(u)
                    )
                      break;
                    a +=
                      `
` + p;
                  }
                  ((h = !p.trim()),
                    (n +=
                      c +
                      `
`),
                    (e = e.substring(c.length + 1)),
                    (u = f.slice(d)));
                }
              }
              (s.loose || (l ? (s.loose = !0) : this.rules.other.doubleBlankLine.test(n) && (l = !0)),
                s.items.push({
                  type: "list_item",
                  raw: n,
                  task: !!this.options.gfm && this.rules.other.listIsTask.test(a),
                  loose: !1,
                  text: a,
                  tokens: [],
                }),
                (s.raw += n));
            }
            let a = s.items.at(-1);
            if (!a) return;
            for (let e of ((a.raw = a.raw.trimEnd()),
            (a.text = a.text.trimEnd()),
            (s.raw = s.raw.trimEnd()),
            s.items))
              if (((this.lexer.state.top = !1), (e.tokens = this.lexer.blockTokens(e.text, [])), !s.loose)) {
                let t = e.tokens.filter((e) => "space" === e.type);
                s.loose = t.length > 0 && t.some((e) => this.rules.other.anyLine.test(e.raw));
              }
            for (let e of s.items) {
              let t = e.tokens[0];
              if (e.task && (t?.type === "text" || t?.type === "paragraph")) {
                ((e.text = e.text.replace(this.rules.other.listReplaceTask, "")),
                  (t.raw = t.raw.replace(this.rules.other.listReplaceTask, "")),
                  (t.text = t.text.replace(this.rules.other.listReplaceTask, "")));
                for (let e = this.lexer.inlineQueue.length - 1; e >= 0; e--)
                  if (this.rules.other.listIsTask.test(this.lexer.inlineQueue[e].src)) {
                    this.lexer.inlineQueue[e].src = this.lexer.inlineQueue[e].src.replace(
                      this.rules.other.listReplaceTask,
                      "",
                    );
                    break;
                  }
                let r = this.rules.other.listTaskCheckbox.exec(e.raw);
                if (r) {
                  let t = { type: "checkbox", raw: r[0] + " ", checked: "[ ]" !== r[0] };
                  ((e.checked = t.checked),
                    s.loose
                      ? e.tokens[0] &&
                        ["paragraph", "text"].includes(e.tokens[0].type) &&
                        "tokens" in e.tokens[0] &&
                        e.tokens[0].tokens
                        ? ((e.tokens[0].raw = t.raw + e.tokens[0].raw),
                          (e.tokens[0].text = t.raw + e.tokens[0].text),
                          e.tokens[0].tokens.unshift(t))
                        : e.tokens.unshift({ type: "paragraph", raw: t.raw, text: t.raw, tokens: [t] })
                      : e.tokens.unshift(t));
                }
              } else e.task && (e.task = !1);
            }
            if (s.loose)
              for (let e of s.items)
                for (let t of ((e.loose = !0), e.tokens)) "text" === t.type && (t.type = "paragraph");
            return s;
          }
        }
        html(e) {
          let t = this.rules.block.html.exec(e);
          if (t) {
            let e = em(t[0]);
            return {
              type: "html",
              block: !0,
              raw: e,
              pre: "pre" === t[1] || "script" === t[1] || "style" === t[1],
              text: e,
            };
          }
        }
        def(e) {
          let t = this.rules.block.def.exec(e);
          if (t) {
            let e = eb(t[1]).replace(this.rules.other.multipleSpaceGlobal, " "),
              r = t[2]
                ? t[2]
                    .replace(this.rules.other.hrefBrackets, "$1")
                    .replace(this.rules.inline.anyPunctuation, "$1")
                : "",
              n = t[3]
                ? t[3].substring(1, t[3].length - 1).replace(this.rules.inline.anyPunctuation, "$1")
                : t[3];
            return {
              type: "def",
              tag: e,
              raw: ek(
                t[0],
                `
`,
              ),
              href: r,
              title: n,
            };
          }
        }
        table(e) {
          let t = this.rules.block.table.exec(e);
          if (!t || !this.rules.other.tableDelimiter.test(t[2])) return;
          let r = ex(t[1]),
            n = t[2].replace(this.rules.other.tableAlignChars, "").split("|"),
            s = t[3]?.trim()
              ? t[3].replace(this.rules.other.tableRowBlankLine, "").split(`
`)
              : [],
            i = {
              type: "table",
              raw: ek(
                t[0],
                `
`,
              ),
              header: [],
              align: [],
              rows: [],
            };
          if (r.length === n.length) {
            for (let e of n)
              this.rules.other.tableAlignRight.test(e)
                ? i.align.push("right")
                : this.rules.other.tableAlignCenter.test(e)
                  ? i.align.push("center")
                  : this.rules.other.tableAlignLeft.test(e)
                    ? i.align.push("left")
                    : i.align.push(null);
            for (let e = 0; e < r.length; e++)
              i.header.push({ text: r[e], tokens: this.lexer.inline(r[e]), header: !0, align: i.align[e] });
            for (let e of s)
              i.rows.push(
                ex(e, i.header.length).map((e, t) => ({
                  text: e,
                  tokens: this.lexer.inline(e),
                  header: !1,
                  align: i.align[t],
                })),
              );
            return i;
          }
        }
        lheading(e) {
          let t = this.rules.block.lheading.exec(e);
          if (t) {
            let e = t[1].trim();
            return {
              type: "heading",
              raw: ek(
                t[0],
                `
`,
              ),
              depth: "=" === t[2].charAt(0) ? 1 : 2,
              text: e,
              tokens: this.lexer.inline(e),
            };
          }
        }
        paragraph(e) {
          let t = this.rules.block.paragraph.exec(e);
          if (t) {
            let e =
              t[1].charAt(t[1].length - 1) ===
              `
`
                ? t[1].slice(0, -1)
                : t[1];
            return { type: "paragraph", raw: t[0], text: e, tokens: this.lexer.inline(e) };
          }
        }
        text(e) {
          let t = this.rules.block.text.exec(e);
          if (t) return { type: "text", raw: t[0], text: t[0], tokens: this.lexer.inline(t[0]) };
        }
        escape(e) {
          let t = this.rules.inline.escape.exec(e);
          if (t) return { type: "escape", raw: t[0], text: t[1] };
        }
        tag(e) {
          let t = this.rules.inline.tag.exec(e);
          if (t)
            return (
              !this.lexer.state.inLink && this.rules.other.startATag.test(t[0])
                ? (this.lexer.state.inLink = !0)
                : this.lexer.state.inLink &&
                  this.rules.other.endATag.test(t[0]) &&
                  (this.lexer.state.inLink = !1),
              !this.lexer.state.inRawBlock && this.rules.other.startPreScriptTag.test(t[0])
                ? (this.lexer.state.inRawBlock = !0)
                : this.lexer.state.inRawBlock &&
                  this.rules.other.endPreScriptTag.test(t[0]) &&
                  (this.lexer.state.inRawBlock = !1),
              {
                type: "html",
                raw: t[0],
                inLink: this.lexer.state.inLink,
                inRawBlock: this.lexer.state.inRawBlock,
                block: !1,
                text: t[0],
              }
            );
        }
        link(e) {
          let t = this.rules.inline.link.exec(e);
          if (t) {
            let r = "!" === t[0].charAt(0) ? 2 : 1;
            if (!this.options.pedantic && ev(e, t[1], r, this.rules)) return;
            let n = t[2].trim();
            if (!this.options.pedantic && this.rules.other.startAngleBracket.test(n)) {
              if (!this.rules.other.endAngleBracket.test(n)) return;
              let e = ek(n.slice(0, -1), "\\");
              if ((n.length - e.length) % 2 == 0) return;
            } else {
              let e = (function (e) {
                if (-1 === e.indexOf(")")) return -1;
                let t = 0;
                for (let r = 0; r < e.length; r++)
                  if ("\\" === e[r]) r++;
                  else if ("(" === e[r]) t++;
                  else if (")" === e[r] && --t < 0) return r;
                return t > 0 ? -2 : -1;
              })(t[2]);
              if (-2 === e) return;
              if (e > -1) {
                let r = (0 === t[0].indexOf("!") ? 5 : 4) + t[1].length + e;
                ((t[2] = t[2].substring(0, e)), (t[0] = t[0].substring(0, r).trim()), (t[3] = ""));
              }
            }
            let s = t[2],
              i = "";
            if (this.options.pedantic) {
              let e = this.rules.other.pedanticHrefTitle.exec(s);
              e && ((s = e[1]), (i = e[3]));
            } else i = t[3] ? t[3].slice(1, -1) : "";
            return (
              (s = s.trim()),
              this.rules.other.startAngleBracket.test(s) &&
                (s =
                  this.options.pedantic && !this.rules.other.endAngleBracket.test(n)
                    ? s.slice(1)
                    : s.slice(1, -1)),
              ey(
                t,
                {
                  href: s && s.replace(this.rules.inline.anyPunctuation, "$1"),
                  title: i && i.replace(this.rules.inline.anyPunctuation, "$1"),
                },
                t[0],
                this.lexer,
                this.rules,
              )
            );
          }
        }
        reflink(e, t) {
          let r;
          if ((r = this.rules.inline.reflink.exec(e)) || (r = this.rules.inline.nolink.exec(e))) {
            let n = "!" === r[0].charAt(0) ? 2 : 1;
            if (!this.options.pedantic && ev(e, r[1], n, this.rules)) return;
            let s = t[eb((r[2] || r[1]).replace(this.rules.other.multipleSpaceGlobal, " "))];
            if (!s) {
              let e = r[0].charAt(0);
              return { type: "text", raw: e, text: e };
            }
            return ey(r, s, r[0], this.lexer, this.rules);
          }
        }
        emStrong(e, t, r = "") {
          let n = this.rules.inline.emStrongLDelim.exec(e);
          if (
            !(
              !n ||
              (!n[1] && !n[2] && !n[3] && !n[4]) ||
              (n[4] && r.match(this.rules.other.unicodeAlphaNumeric))
            ) &&
            (!(n[1] || n[3]) || !r || this.rules.inline.punctuation.exec(r))
          ) {
            let s = [...n[0]].length - 1,
              i,
              l,
              a = s,
              o = 0,
              c = n[0][0],
              u = r === c,
              p = "*" === c ? this.rules.inline.emStrongRDelimAst : this.rules.inline.emStrongRDelimUnd;
            for (p.lastIndex = 0, t = t.slice(-1 * e.length + s); null !== (n = p.exec(t));) {
              if (!(i = n[1] || n[2] || n[3] || n[4] || n[5] || n[6])) continue;
              if (((l = [...i].length), n[3] || n[4])) {
                a += l;
                continue;
              }
              if (n[5] || n[6]) {
                if (s % 3 && !((s + l) % 3)) {
                  o += l;
                  continue;
                }
                if (u) break;
              }
              if ((a -= l) > 0) continue;
              l = Math.min(l, l + a + o);
              let t = [...n[0]][0].length,
                r = e.slice(0, s + n.index + t + l);
              if (Math.min(s, l) % 2) {
                let e = r.slice(1, -1);
                return { type: "em", raw: r, text: e, tokens: this.lexer.inlineTokens(e) };
              }
              let c = r.slice(2, -2);
              return { type: "strong", raw: r, text: c, tokens: this.lexer.inlineTokens(c) };
            }
          }
        }
        codespan(e) {
          let t = this.rules.inline.code.exec(e);
          if (t) {
            let e = t[2].replace(this.rules.other.newLineCharGlobal, " "),
              r = this.rules.other.nonSpaceChar.test(e),
              n = this.rules.other.startingSpaceChar.test(e) && this.rules.other.endingSpaceChar.test(e);
            return (r && n && (e = e.substring(1, e.length - 1)), { type: "codespan", raw: t[0], text: e });
          }
        }
        br(e) {
          let t = this.rules.inline.br.exec(e);
          if (t) return { type: "br", raw: t[0] };
        }
        del(e, t, r = "") {
          let n = this.rules.inline.delLDelim.exec(e);
          if (n && (!n[1] || !r || this.rules.inline.punctuation.exec(r))) {
            let r = [...n[0]].length - 1,
              s,
              i,
              l = r,
              a = this.rules.inline.delRDelim;
            for (a.lastIndex = 0, t = t.slice(-1 * e.length + r); null !== (n = a.exec(t));) {
              if (!(s = n[1] || n[2] || n[3] || n[4] || n[5] || n[6]) || (i = [...s].length) !== r) continue;
              if (n[3] || n[4]) {
                l += i;
                continue;
              }
              if ((l -= i) > 0) continue;
              i = Math.min(i, i + l);
              let t = [...n[0]][0].length,
                a = e.slice(0, r + n.index + t + i),
                o = a.slice(r, -r);
              return { type: "del", raw: a, text: o, tokens: this.lexer.inlineTokens(o) };
            }
          }
        }
        autolink(e) {
          let t = this.rules.inline.autolink.exec(e);
          if (t) {
            let e, r;
            return (
              (r = "@" === t[2] ? "mailto:" + (e = t[1]) : (e = t[1])),
              {
                type: "link",
                raw: t[0],
                text: e,
                href: r,
                autolink: !0,
                tokens: [{ type: "text", raw: e, text: e }],
              }
            );
          }
        }
        url(e) {
          let t;
          if ((t = this.rules.inline.url.exec(e))) {
            let e, r;
            if ("@" === t[2]) r = "mailto:" + (e = t[0]);
            else {
              let n;
              do ((n = t[0]), (t[0] = this.rules.inline._backpedal.exec(t[0])?.[0] ?? ""));
              while (n !== t[0]);
              ((e = t[0]), (r = "www." === t[1] ? "http://" + t[0] : t[0]));
            }
            return {
              type: "link",
              raw: t[0],
              text: e,
              href: r,
              autolink: !0,
              tokens: [{ type: "text", raw: e, text: e }],
            };
          }
        }
        inlineText(e) {
          let t = this.rules.inline.text.exec(e);
          if (t) {
            let e = this.lexer.state.inRawBlock;
            return {
              type: "text",
              raw: t[0],
              text: e
                ? t[0]
                : t[0].replace(a.numericCharacterReference, (e, t, r) => {
                    let n = void 0 === t ? Number.parseInt(r, 16) : Number.parseInt(t, 10);
                    return 0 === n || n > 1114111 || (n >= 55296 && n <= 57343)
                      ? "�"
                      : String.fromCodePoint(n);
                  }),
              escaped: e,
            };
          }
        }
      },
      e$ = class e {
        tokens;
        options;
        state;
        inlineQueue;
        tokenizer;
        constructor(e) {
          ((this.tokens = []),
            (this.tokens.links = Object.create(null)),
            (this.options = e || r),
            (this.options.tokenizer = this.options.tokenizer || new eS()),
            (this.tokenizer = this.options.tokenizer),
            (this.tokenizer.options = this.options),
            (this.tokenizer.lexer = this),
            (this.inlineQueue = []),
            (this.state = { inLink: !1, inRawBlock: !1, linkEmitted: !1, top: !0 }));
          let t = { other: a, block: eu.normal, inline: ep.normal };
          (this.options.pedantic
            ? ((t.block = eu.pedantic), (t.inline = ep.pedantic))
            : this.options.gfm &&
              ((t.block = eu.gfm), this.options.breaks ? (t.inline = ep.breaks) : (t.inline = ep.gfm)),
            (this.tokenizer.rules = t));
        }
        static get rules() {
          return { block: eu, inline: ep };
        }
        static lex(t, r) {
          return new e(r).lex(t);
        }
        static lexInline(t, r) {
          return new e(r).inlineTokens(t);
        }
        lex(e) {
          ((e = e.replace(
            a.carriageReturn,
            `
`,
          )),
            this.blockTokens(e, this.tokens));
          for (let e = 0; e < this.inlineQueue.length; e++) {
            let t = this.inlineQueue[e];
            this.inlineTokens(t.src, t.tokens);
          }
          return ((this.inlineQueue = []), this.tokens);
        }
        blockTokens(e, t = [], r = !1) {
          ((this.tokenizer.lexer = this),
            this.options.pedantic && (e = e.replace(a.tabCharGlobal, "    ").replace(a.spaceLine, "")));
          let n = 1 / 0;
          for (; e;) {
            let s;
            if (e.length < n) n = e.length;
            else {
              this.infiniteLoopError(e.charCodeAt(0));
              break;
            }
            if (
              this.options.extensions?.block?.some(
                (r) =>
                  !!(s = r.call({ lexer: this }, e, t)) && ((e = e.substring(s.raw.length)), t.push(s), !0),
              )
            )
              continue;
            if ((s = this.tokenizer.space(e))) {
              e = e.substring(s.raw.length);
              let r = t.at(-1);
              1 === s.raw.length && void 0 !== r
                ? (r.raw += `
`)
                : t.push(s);
              continue;
            }
            if ((s = this.tokenizer.code(e))) {
              e = e.substring(s.raw.length);
              let r = t.at(-1);
              r?.type === "paragraph" || r?.type === "text"
                ? ((r.raw +=
                    (r.raw.endsWith(`
`)
                      ? ""
                      : `
`) + s.raw),
                  (r.text +=
                    `
` + s.text),
                  (this.inlineQueue.at(-1).src = r.text))
                : t.push(s);
              continue;
            }
            if (
              (s = this.tokenizer.fences(e)) ||
              (s = this.tokenizer.heading(e)) ||
              (s = this.tokenizer.hr(e)) ||
              (s = this.tokenizer.blockquote(e)) ||
              (s = this.tokenizer.list(e)) ||
              (s = this.tokenizer.html(e))
            ) {
              ((e = e.substring(s.raw.length)), t.push(s));
              continue;
            }
            if ((s = this.tokenizer.def(e))) {
              e = e.substring(s.raw.length);
              let r = t.at(-1);
              r?.type === "paragraph" || r?.type === "text"
                ? ((r.raw +=
                    (r.raw.endsWith(`
`)
                      ? ""
                      : `
`) + s.raw),
                  (r.text +=
                    `
` + s.raw),
                  (this.inlineQueue.at(-1).src = r.text))
                : this.tokens.links[s.tag] ||
                  ((this.tokens.links[s.tag] = { href: s.href, title: s.title }), t.push(s));
              continue;
            }
            if ((s = this.tokenizer.table(e)) || (s = this.tokenizer.lheading(e))) {
              ((e = e.substring(s.raw.length)), t.push(s));
              continue;
            }
            let i = e;
            if (this.options.extensions?.startBlock) {
              let t = 1 / 0,
                r = e.slice(1),
                n;
              (this.options.extensions.startBlock.forEach((e) => {
                "number" == typeof (n = e.call({ lexer: this }, r)) && n >= 0 && (t = Math.min(t, n));
              }),
                t < 1 / 0 && t >= 0 && (i = e.substring(0, t + 1)));
            }
            if (this.state.top && (s = this.tokenizer.paragraph(i))) {
              let n = t.at(-1);
              (r && n?.type === "paragraph"
                ? ((n.raw +=
                    (n.raw.endsWith(`
`)
                      ? ""
                      : `
`) + s.raw),
                  (n.text +=
                    `
` + s.text),
                  this.inlineQueue.pop(),
                  (this.inlineQueue.at(-1).src = n.text))
                : t.push(s),
                (r = i.length !== e.length),
                (e = e.substring(s.raw.length)));
              continue;
            }
            if ((s = this.tokenizer.text(e))) {
              e = e.substring(s.raw.length);
              let r = t.at(-1);
              r?.type === "text"
                ? ((r.raw +=
                    (r.raw.endsWith(`
`)
                      ? ""
                      : `
`) + s.raw),
                  (r.text +=
                    `
` + s.text),
                  this.inlineQueue.pop(),
                  (this.inlineQueue.at(-1).src = r.text))
                : t.push(s);
              continue;
            }
            if (e) {
              this.infiniteLoopError(e.charCodeAt(0));
              break;
            }
          }
          return ((this.state.top = !0), t);
        }
        inline(e, t = []) {
          return (this.inlineQueue.push({ src: e, tokens: t }), t);
        }
        linkInText(e) {
          if (!e.includes("[")) return !1;
          let t = this.tokenizer.rules.inline.link;
          for (let r of e.matchAll(this.tokenizer.rules.inline.blockSkip))
            if (t.test(r[0]) && "!" !== e.charAt(r.index - 1)) return !0;
          for (let t of e.matchAll(this.tokenizer.rules.inline.reflinkSearch)) {
            let e = t[0],
              r = e.lastIndexOf("[");
            if (
              !("!" === e.charAt(0) || !Object.hasOwn(this.tokens.links, eb(e.slice(r + 1, -1)))) &&
              !(r > 1 && this.linkInText(e.slice(1, r - 1)))
            )
              return !0;
          }
          return !1;
        }
        inlineTokens(e, t = []) {
          this.tokenizer.lexer = this;
          let r = e;
          if (this.tokens.links && e.includes("[")) {
            let e = this.tokenizer.rules.inline.reflinkSearch,
              t = (r) => {
                let n = r.lastIndexOf("[");
                if (!Object.hasOwn(this.tokens.links, eb(r.slice(n + 1, -1)))) return r;
                if (n > 1 && "!" !== r.charAt(0)) {
                  let s = r.slice(1, n - 1);
                  if (this.linkInText(s))
                    return "[" + s.replace(e, t) + "][" + "a".repeat(r.length - n - 2) + "]";
                }
                return "[" + "a".repeat(r.length - 2) + "]";
              };
            r = r.replace(e, t);
          }
          ((r = (r = r.replace(this.tokenizer.rules.inline.anyPunctuation, (e) =>
            "+".repeat(e.length),
          )).replace(this.tokenizer.rules.inline.blockSkip, (e, t, r) => {
            let n = r ? r.length : 0;
            return e.slice(0, n) + "[" + "a".repeat(e.length - n - 2) + "]";
          })),
            (r = this.options.hooks?.emStrongMask?.call({ lexer: this }, r) ?? r));
          let n = !1,
            s = "",
            i = 1 / 0;
          for (; e;) {
            let l;
            if (e.length < i) i = e.length;
            else {
              this.infiniteLoopError(e.charCodeAt(0));
              break;
            }
            if (
              (n || (s = ""),
              (n = !1),
              this.options.extensions?.inline?.some(
                (r) =>
                  !!(l = r.call({ lexer: this }, e, t)) && ((e = e.substring(l.raw.length)), t.push(l), !0),
              ))
            )
              continue;
            if (
              (l = this.tokenizer.escape(e)) ||
              (l = this.tokenizer.tag(e)) ||
              (l = this.tokenizer.link(e))
            ) {
              ((e = e.substring(l.raw.length)), t.push(l));
              continue;
            }
            if ((l = this.tokenizer.reflink(e, this.tokens.links))) {
              e = e.substring(l.raw.length);
              let r = t.at(-1);
              "text" === l.type && r?.type === "text" ? ((r.raw += l.raw), (r.text += l.text)) : t.push(l);
              continue;
            }
            if (
              (l = this.tokenizer.emStrong(e, r, s)) ||
              (l = this.tokenizer.codespan(e)) ||
              (l = this.tokenizer.br(e)) ||
              (l = this.tokenizer.del(e, r, s)) ||
              (l = this.tokenizer.autolink(e)) ||
              (!this.state.inLink && (l = this.tokenizer.url(e)))
            ) {
              ((e = e.substring(l.raw.length)), t.push(l));
              continue;
            }
            let a = e;
            if (this.options.extensions?.startInline) {
              let t = 1 / 0,
                r = e.slice(1),
                n;
              (this.options.extensions.startInline.forEach((e) => {
                "number" == typeof (n = e.call({ lexer: this }, r)) && n >= 0 && (t = Math.min(t, n));
              }),
                t < 1 / 0 && t >= 0 && (a = e.substring(0, t + 1)));
            }
            if ((l = this.tokenizer.inlineText(a))) {
              ((e = e.substring(l.raw.length)), "_" !== l.raw.slice(-1) && (s = l.raw.slice(-1)), (n = !0));
              let r = t.at(-1);
              r?.type === "text" ? ((r.raw += l.raw), (r.text += l.text)) : t.push(l);
              continue;
            }
            if (e) {
              this.infiniteLoopError(e.charCodeAt(0));
              break;
            }
          }
          return t;
        }
        infiniteLoopError(e) {
          let t = "Infinite loop on byte: " + e;
          if (this.options.silent) console.error(t);
          else throw Error(t);
        }
      },
      eR = class {
        options;
        parser;
        constructor(e) {
          this.options = e || r;
        }
        space(e) {
          return "";
        }
        code({ text: e, lang: t, escaped: r }) {
          let n = (t || "").match(a.notSpaceStart)?.[0],
            s = e
              ? e.replace(a.endingNewline, "") +
                `
`
              : "";
          return n
            ? '<pre><code class="language-' +
                ef(n) +
                '">' +
                (r ? s : ef(s, !0)) +
                `</code></pre>
`
            : "<pre><code>" +
                (r ? s : ef(s, !0)) +
                `</code></pre>
`;
        }
        blockquote({ tokens: e }) {
          return `<blockquote>
${this.parser.parse(e)}</blockquote>
`;
        }
        html({ text: e }) {
          return e;
        }
        def(e) {
          return "";
        }
        heading({ tokens: e, depth: t }) {
          return `<h${t}>${this.parser.parseInline(e)}</h${t}>
`;
        }
        hr(e) {
          return `<hr>
`;
        }
        list(e) {
          let t = e.ordered,
            r = e.start,
            n = "";
          for (let t = 0; t < e.items.length; t++) {
            let r = e.items[t];
            n += this.listitem(r);
          }
          let s = t ? "ol" : "ul";
          return (
            "<" +
            s +
            (t && 1 !== r ? ' start="' + r + '"' : "") +
            `>
` +
            n +
            "</" +
            s +
            `>
`
          );
        }
        listitem(e) {
          return `<li>${this.parser.parse(e.tokens)}</li>
`;
        }
        checkbox({ checked: e }) {
          return "<input " + (e ? 'checked="" ' : "") + 'disabled="" type="checkbox"> ';
        }
        paragraph({ tokens: e }) {
          return `<p>${this.parser.parseInline(e)}</p>
`;
        }
        table(e) {
          let t = "",
            r = "";
          for (let t = 0; t < e.header.length; t++) r += this.tablecell(e.header[t]);
          t += this.tablerow({ text: r });
          let n = "";
          for (let t = 0; t < e.rows.length; t++) {
            let s = e.rows[t];
            r = "";
            for (let e = 0; e < s.length; e++) r += this.tablecell(s[e]);
            n += this.tablerow({ text: r });
          }
          return (
            n && (n = `<tbody>${n}</tbody>`),
            `<table>
<thead>
` +
              t +
              `</thead>
` +
              n +
              `</table>
`
          );
        }
        tablerow({ text: e }) {
          return `<tr>
${e}</tr>
`;
        }
        tablecell(e) {
          let t = this.parser.parseInline(e.tokens),
            r = e.header ? "th" : "td";
          return (
            (e.align ? `<${r} align="${e.align}">` : `<${r}>`) +
            t +
            `</${r}>
`
          );
        }
        strong({ tokens: e }) {
          return `<strong>${this.parser.parseInline(e)}</strong>`;
        }
        em({ tokens: e }) {
          return `<em>${this.parser.parseInline(e)}</em>`;
        }
        codespan({ text: e }) {
          return `<code>${ef(e, !0)}</code>`;
        }
        br(e) {
          return "<br>";
        }
        del({ tokens: e }) {
          return `<del>${this.parser.parseInline(e)}</del>`;
        }
        link({ href: e, title: t, text: r, tokens: n, autolink: s }) {
          let i = s ? ef(r, !0) : this.parser.parseInline(n),
            l = eg(e);
          if (null === l) return i;
          let a = '<a href="' + (e = ef(l, s)) + '"';
          return (t && (a += ' title="' + ef(t) + '"'), (a += ">" + i + "</a>"));
        }
        image({ href: e, title: t, text: r, tokens: n }) {
          n && (r = this.parser.parseInline(n, this.parser.textRenderer));
          let s = eg(e);
          if (null === s) return ef(r);
          e = s;
          let i = `<img src="${ef(e)}" alt="${ef(r)}"`;
          return (t && (i += ` title="${ef(t)}"`), (i += ">"));
        }
        text(e) {
          return "tokens" in e && e.tokens
            ? this.parser.parseInline(e.tokens)
            : "escaped" in e && e.escaped
              ? e.text
              : ef(e.text);
        }
      },
      eT = class {
        strong({ text: e }) {
          return e;
        }
        em({ text: e }) {
          return e;
        }
        codespan({ text: e }) {
          return e;
        }
        del({ text: e }) {
          return e;
        }
        html({ text: e }) {
          return e;
        }
        text({ text: e }) {
          return e;
        }
        link({ text: e }) {
          return "" + e;
        }
        image({ text: e }) {
          return "" + e;
        }
        br() {
          return "";
        }
        checkbox({ raw: e }) {
          return e;
        }
      },
      eA = class e {
        options;
        renderer;
        textRenderer;
        constructor(e) {
          ((this.options = e || r),
            (this.options.renderer = this.options.renderer || new eR()),
            (this.renderer = this.options.renderer),
            (this.renderer.options = this.options),
            (this.renderer.parser = this),
            (this.textRenderer = new eT()));
        }
        static parse(t, r) {
          return new e(r).parse(t);
        }
        static parseInline(t, r) {
          return new e(r).parseInline(t);
        }
        parse(e) {
          this.renderer.parser = this;
          let t = "";
          for (let r = 0; r < e.length; r++) {
            let n = e[r];
            if (this.options.extensions?.renderers?.[n.type]) {
              let e = this.options.extensions.renderers[n.type].call({ parser: this }, n);
              if (
                !1 !== e ||
                ![
                  "space",
                  "hr",
                  "heading",
                  "code",
                  "table",
                  "blockquote",
                  "list",
                  "checkbox",
                  "html",
                  "def",
                  "paragraph",
                  "text",
                ].includes(n.type)
              ) {
                t += e || "";
                continue;
              }
            }
            switch (n.type) {
              case "space":
                t += this.renderer.space(n);
                break;
              case "hr":
                t += this.renderer.hr(n);
                break;
              case "heading":
                t += this.renderer.heading(n);
                break;
              case "code":
                t += this.renderer.code(n);
                break;
              case "table":
                t += this.renderer.table(n);
                break;
              case "blockquote":
                t += this.renderer.blockquote(n);
                break;
              case "list":
                t += this.renderer.list(n);
                break;
              case "checkbox":
                t += this.renderer.checkbox(n);
                break;
              case "html":
                t += this.renderer.html(n);
                break;
              case "def":
                t += this.renderer.def(n);
                break;
              case "paragraph":
                t += this.renderer.paragraph(n);
                break;
              case "text":
                t += this.renderer.text(n);
                break;
              default: {
                let e = 'Token with "' + n.type + '" type was not found.';
                if (this.options.silent) return (console.error(e), "");
                throw Error(e);
              }
            }
          }
          return t;
        }
        parseInline(e, t = this.renderer) {
          this.renderer.parser = this;
          let r = "";
          for (let n = 0; n < e.length; n++) {
            let s = e[n];
            if (this.options.extensions?.renderers?.[s.type]) {
              let e = this.options.extensions.renderers[s.type].call({ parser: this }, s);
              if (
                !1 !== e ||
                ![
                  "escape",
                  "html",
                  "link",
                  "image",
                  "checkbox",
                  "strong",
                  "em",
                  "codespan",
                  "br",
                  "del",
                  "text",
                ].includes(s.type)
              ) {
                r += e || "";
                continue;
              }
            }
            switch (s.type) {
              case "escape":
              case "text":
                r += t.text(s);
                break;
              case "html":
                r += t.html(s);
                break;
              case "link":
                r += t.link(s);
                break;
              case "image":
                r += t.image(s);
                break;
              case "checkbox":
                r += t.checkbox(s);
                break;
              case "strong":
                r += t.strong(s);
                break;
              case "em":
                r += t.em(s);
                break;
              case "codespan":
                r += t.codespan(s);
                break;
              case "br":
                r += t.br(s);
                break;
              case "del":
                r += t.del(s);
                break;
              default: {
                let e = 'Token with "' + s.type + '" type was not found.';
                if (this.options.silent) return (console.error(e), "");
                throw Error(e);
              }
            }
          }
          return r;
        }
      },
      ez = class {
        options;
        block;
        constructor(e) {
          this.options = e || r;
        }
        static passThroughHooks = new Set(["preprocess", "postprocess", "processAllTokens", "emStrongMask"]);
        static passThroughHooksRespectAsync = new Set(["preprocess", "postprocess", "processAllTokens"]);
        preprocess(e) {
          return e;
        }
        postprocess(e) {
          return e;
        }
        processAllTokens(e) {
          return e;
        }
        emStrongMask(e) {
          return e;
        }
        provideLexer(e = this.block) {
          return e ? e$.lex : e$.lexInline;
        }
        provideParser(e = this.block) {
          return e ? eA.parse : eA.parseInline;
        }
      },
      eC = class {
        defaults = t();
        options = this.setOptions;
        parse = this.parseMarkdown(!0);
        parseInline = this.parseMarkdown(!1);
        Parser = eA;
        Renderer = eR;
        TextRenderer = eT;
        Lexer = e$;
        Tokenizer = eS;
        Hooks = ez;
        constructor(...e) {
          this.use(...e);
        }
        walkTokens(e, t) {
          let r = [];
          for (let n of e)
            switch (((r = r.concat(t.call(this, n))), n.type)) {
              case "table":
                for (let e of n.header) r = r.concat(this.walkTokens(e.tokens, t));
                for (let e of n.rows) for (let n of e) r = r.concat(this.walkTokens(n.tokens, t));
                break;
              case "list":
                r = r.concat(this.walkTokens(n.items, t));
                break;
              default: {
                let e = n;
                this.defaults.extensions?.childTokens?.[e.type]
                  ? this.defaults.extensions.childTokens[e.type].forEach((n) => {
                      let s = e[n].flat(1 / 0);
                      r = r.concat(this.walkTokens(s, t));
                    })
                  : e.tokens && (r = r.concat(this.walkTokens(e.tokens, t)));
              }
            }
          return r;
        }
        use(...e) {
          let t = this.defaults.extensions || { renderers: {}, childTokens: {} };
          return (
            e.forEach((e) => {
              let r = { ...e };
              if (
                ((r.async = this.defaults.async || r.async || !1),
                e.extensions &&
                  (e.extensions.forEach((e) => {
                    if (!e.name) throw Error("extension name required");
                    if ("renderer" in e) {
                      let r = t.renderers[e.name];
                      r
                        ? (t.renderers[e.name] = function (...t) {
                            let n = e.renderer.apply(this, t);
                            return (!1 === n && (n = r.apply(this, t)), n);
                          })
                        : (t.renderers[e.name] = e.renderer);
                    }
                    if ("tokenizer" in e) {
                      if (!e.level || ("block" !== e.level && "inline" !== e.level))
                        throw Error("extension level must be 'block' or 'inline'");
                      let r = t[e.level];
                      (r ? r.unshift(e.tokenizer) : (t[e.level] = [e.tokenizer]),
                        e.start &&
                          ("block" === e.level
                            ? t.startBlock
                              ? t.startBlock.push(e.start)
                              : (t.startBlock = [e.start])
                            : "inline" === e.level &&
                              (t.startInline ? t.startInline.push(e.start) : (t.startInline = [e.start]))));
                    }
                    "childTokens" in e && e.childTokens && (t.childTokens[e.name] = e.childTokens);
                  }),
                  (r.extensions = t)),
                e.renderer)
              ) {
                let t = this.defaults.renderer || new eR(this.defaults);
                for (let r in e.renderer) {
                  if (!(r in t)) throw Error(`renderer '${r}' does not exist`);
                  if (["options", "parser"].includes(r)) continue;
                  let n = e.renderer[r],
                    s = t[r];
                  t[r] = (...e) => {
                    let r = n.apply(t, e);
                    return (!1 === r && (r = s.apply(t, e)), r || "");
                  };
                }
                r.renderer = t;
              }
              if (e.tokenizer) {
                let t = this.defaults.tokenizer || new eS(this.defaults);
                for (let r in e.tokenizer) {
                  if (!(r in t)) throw Error(`tokenizer '${r}' does not exist`);
                  if (["options", "rules", "lexer"].includes(r)) continue;
                  let n = e.tokenizer[r],
                    s = t[r];
                  t[r] = (...e) => {
                    let r = n.apply(t, e);
                    return (!1 === r && (r = s.apply(t, e)), r);
                  };
                }
                r.tokenizer = t;
              }
              if (e.hooks) {
                let t = this.defaults.hooks || new ez();
                for (let r in e.hooks) {
                  if (!(r in t)) throw Error(`hook '${r}' does not exist`);
                  if (["options", "block"].includes(r)) continue;
                  let n = e.hooks[r],
                    s = t[r];
                  ez.passThroughHooks.has(r)
                    ? (t[r] = (e) => {
                        if (this.defaults.async && ez.passThroughHooksRespectAsync.has(r))
                          return (async () => {
                            let r = await n.call(t, e);
                            return s.call(t, r);
                          })();
                        let i = n.call(t, e);
                        return s.call(t, i);
                      })
                    : (t[r] = (...e) => {
                        if (this.defaults.async)
                          return (async () => {
                            let r = await n.apply(t, e);
                            return (!1 === r && (r = await s.apply(t, e)), r);
                          })();
                        let r = n.apply(t, e);
                        return (!1 === r && (r = s.apply(t, e)), r);
                      });
                }
                r.hooks = t;
              }
              if (e.walkTokens) {
                let t = this.defaults.walkTokens,
                  n = e.walkTokens;
                r.walkTokens = function (e) {
                  let r = [];
                  return (r.push(n.call(this, e)), t && (r = r.concat(t.call(this, e))), r);
                };
              }
              this.defaults = { ...this.defaults, ...r };
            }),
            this
          );
        }
        setOptions(e) {
          return ((this.defaults = { ...this.defaults, ...e }), this);
        }
        lexer(e, t) {
          return e$.lex(e, t ?? this.defaults);
        }
        parser(e, t) {
          return eA.parse(e, t ?? this.defaults);
        }
        parseMarkdown(e) {
          return (t, r) => {
            let n = { ...r },
              s = { ...this.defaults, ...n },
              i = this.onError(!!s.silent, !!s.async);
            if (!0 === this.defaults.async && !1 === n.async)
              return i(
                Error(
                  "marked(): The async option was set to true by an extension. Remove async: false from the parse options object to return a Promise.",
                ),
              );
            if (typeof t > "u" || null === t)
              return i(Error("marked(): input parameter is undefined or null"));
            if ("string" != typeof t)
              return i(
                Error(
                  "marked(): input parameter is of type " +
                    Object.prototype.toString.call(t) +
                    ", string expected",
                ),
              );
            if ((s.hooks && ((s.hooks.options = s), (s.hooks.block = e)), s.async))
              return (async () => {
                let r = s.hooks ? await s.hooks.preprocess(t) : t,
                  n = await (s.hooks ? await s.hooks.provideLexer(e) : e ? e$.lex : e$.lexInline)(r, s),
                  i = s.hooks ? await s.hooks.processAllTokens(n) : n;
                s.walkTokens && (await Promise.all(this.walkTokens(i, s.walkTokens)));
                let l = await (s.hooks ? await s.hooks.provideParser(e) : e ? eA.parse : eA.parseInline)(
                  i,
                  s,
                );
                return s.hooks ? await s.hooks.postprocess(l) : l;
              })().catch(i);
            try {
              s.hooks && (t = s.hooks.preprocess(t));
              let r = (s.hooks ? s.hooks.provideLexer(e) : e ? e$.lex : e$.lexInline)(t, s);
              (s.hooks && (r = s.hooks.processAllTokens(r)),
                s.walkTokens && this.walkTokens(r, s.walkTokens));
              let n = (s.hooks ? s.hooks.provideParser(e) : e ? eA.parse : eA.parseInline)(r, s);
              return (s.hooks && (n = s.hooks.postprocess(n)), n);
            } catch (e) {
              return i(e);
            }
          };
        }
        onError(e, t) {
          return (r) => {
            if (
              ((r.message += `
Please report this to https://github.com/markedjs/marked.`),
              e)
            ) {
              let e = "<p>An error occurred:</p><pre>" + ef(r.message + "", !0) + "</pre>";
              return t ? Promise.resolve(e) : e;
            }
            if (t) return Promise.reject(r);
            throw r;
          };
        }
      },
      ej = new eC();
    function e_(e, t) {
      return ej.parse(e, t);
    }
    function eE(...e) {
      return (ej.use(...e), (e_.defaults = ej.defaults), (r = e_.defaults), e_);
    }
    ((e_.options = e_.setOptions =
      function (e) {
        return (ej.setOptions(e), (e_.defaults = ej.defaults), (r = e_.defaults), e_);
      }),
      (e_.getDefaults = t),
      (e_.defaults = r),
      (e_.use = eE),
      (e_.walkTokens = function (e, t) {
        return ej.walkTokens(e, t);
      }),
      (e_.parseInline = ej.parseInline),
      (e_.Parser = eA),
      (e_.parser = eA.parse),
      (e_.Renderer = eR),
      (e_.TextRenderer = eT),
      (e_.Lexer = e$),
      (e_.lexer = e$.lex),
      (e_.Tokenizer = eS),
      (e_.Hooks = ez),
      (e_.parse = e_));
    var eP = e_.options,
      eN = e_.setOptions,
      eL = e_.walkTokens,
      eD = e_.parseInline,
      eI = eA.parse,
      eM = e$.lex;
    e.s([
      "Hooks",
      0,
      ez,
      "Lexer",
      0,
      e$,
      "Marked",
      0,
      eC,
      "Parser",
      0,
      eA,
      "Renderer",
      0,
      eR,
      "TextRenderer",
      0,
      eT,
      "Tokenizer",
      0,
      eS,
      "defaults",
      () => r,
      "getDefaults",
      0,
      t,
      "lexer",
      0,
      eM,
      "marked",
      0,
      e_,
      "options",
      0,
      eP,
      "parse",
      0,
      e_,
      "parseInline",
      0,
      eD,
      "parser",
      0,
      eI,
      "setOptions",
      0,
      eN,
      "use",
      0,
      eE,
      "walkTokens",
      0,
      eL,
    ]);
  };
