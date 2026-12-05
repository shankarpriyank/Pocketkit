package app.pocketkit.engines.data.formatters.sql

// A port of the sql-formatter library's tokenizer (the version the site bundles). Every regex the
// library builds is replaced by a small hand-written matcher with the same JavaScript semantics:
// sticky matching, alternation order, greedy/lazy repetition and Unicode-aware identifiers.

internal enum class TokenType {
    QUOTED_IDENTIFIER, IDENTIFIER, STRING, VARIABLE, RESERVED_DATA_TYPE, RESERVED_PARAMETERIZED_DATA_TYPE,
    RESERVED_KEYWORD, RESERVED_FUNCTION_NAME, RESERVED_KEYWORD_PHRASE, RESERVED_DATA_TYPE_PHRASE,
    RESERVED_SET_OPERATION, RESERVED_CLAUSE, RESERVED_SELECT, RESERVED_JOIN, ARRAY_IDENTIFIER, ARRAY_KEYWORD,
    CASE, END, WHEN, ELSE, THEN, LIMIT, BETWEEN, AND, OR, XOR, OPERATOR, COMMA, ASTERISK,
    PROPERTY_ACCESS_OPERATOR, OPEN_PAREN, CLOSE_PAREN, LINE_COMMENT, BLOCK_COMMENT, DISABLE_COMMENT, NUMBER,
    NAMED_PARAMETER, QUOTED_PARAMETER, NUMBERED_PARAMETER, POSITIONAL_PARAMETER, CUSTOM_PARAMETER, DELIMITER, EOF,
}

internal data class SqlToken(
    val type: TokenType,
    val raw: String,
    val text: String,
    val start: Int,
    val key: String? = null,
    val precedingWhitespace: String? = null,
)

internal sealed interface QuoteSpec {
    data class Plain(val quote: String) : QuoteSpec
    data class Prefixed(val quote: String, val prefixes: List<String>, val requirePrefix: Boolean) : QuoteSpec
    data class Pattern(val pattern: SqlPattern) : QuoteSpec
}

internal data class IdentChars(val first: String, val rest: String, val dashes: Boolean, val allowFirstCharNumber: Boolean)

internal data class ParamTypes(
    val named: List<String>,
    val quoted: List<String>,
    val numbered: List<String>,
    val positional: Boolean,
    val custom: List<SqlPattern>,
)

internal enum class SqlPostProcess { NONE, MYSQL, PLSQL, BIGQUERY, SPARK }

internal class SqlDialect(
    val name: String,
    val reservedSelect: List<String>,
    val reservedClauses: List<String>,
    val reservedSetOperations: List<String>,
    val reservedJoins: List<String>,
    val reservedKeywordPhrases: List<String>,
    val reservedDataTypePhrases: List<String>,
    val reservedKeywords: List<String>,
    val reservedDataTypes: List<String>,
    val reservedFunctionNames: List<String>,
    val stringTypes: List<QuoteSpec>,
    val identTypes: List<QuoteSpec>,
    val variableTypes: List<QuoteSpec>,
    val identChars: IdentChars,
    val paramTypes: ParamTypes,
    val operators: List<String>,
    val lineCommentTypes: List<String>,
    val nestedBlockComments: Boolean,
    val extraParens: List<String>,
    val underscoresInNumbers: Boolean,
    val supportsXor: Boolean,
    val operatorKeyword: Boolean,
    val propertyAccessOperators: List<String>,
    val postProcess: SqlPostProcess,
    val alwaysDenseOperators: List<String>,
    val onelineClauses: Set<String>,
)

// ---------------------------------------------------------------- character classes

internal fun isJsSpace(c: Char): Boolean = when (c) {
    '\t', '\n', '\u000B', '\u000C', '\r', ' ', ' ', ' ', ' ', ' ', ' ', ' ', '　', '﻿' -> true
    else -> c in ' '..' '
}

private fun isLineTerminator(c: Char) = c == '\n' || c == '\r' || c == ' ' || c == ' '

/** `\w` (ASCII). */
internal fun isWordChar(c: Char) = c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '_'

private fun codePointAt(s: String, i: Int): Int {
    val c = s[i]
    if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
        return 0x10000 + ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00)
    }
    return c.code
}

private fun charCount(cp: Int) = if (cp >= 0x10000) 2 else 1

/** `\p{Alphabetic}` or `\p{Mark}`. Exact for the BMP; supplementary planes are approximated by block. */
internal fun isAlphabeticOrMark(cp: Int): Boolean {
    if (cp < 0x10000) {
        val c = cp.toChar()
        if (c.isSurrogate()) return false
        return when (c.category) {
            CharCategory.UPPERCASE_LETTER, CharCategory.LOWERCASE_LETTER, CharCategory.TITLECASE_LETTER,
            CharCategory.MODIFIER_LETTER, CharCategory.OTHER_LETTER, CharCategory.LETTER_NUMBER,
            CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK,
            -> true
            else -> cp in 0x24B6..0x24E9 // circled letters are Alphabetic (Other_Alphabetic)
        }
    }
    return cp in 0x10000..0x1D3FF || cp in 0x1D400..0x1D7CB || cp in 0x1E000..0x1EEFF || cp in 0x20000..0x3FFFF
}

/** `\p{Decimal_Number}`. */
internal fun isDecimalNumber(cp: Int): Boolean {
    if (cp < 0x10000) {
        val c = cp.toChar()
        return !c.isSurrogate() && c.category == CharCategory.DECIMAL_DIGIT_NUMBER
    }
    return cp in 0x1D7CE..0x1D7FF || cp in 0x104A0..0x104A9 || cp in 0x11066..0x1106F || cp in 0x1FBF0..0x1FBF9
}

private fun charsEqualIgnoreCase(input: Char, keyword: Char): Boolean {
    if (input == keyword) return true
    if (input.code < 128 && keyword.code < 128) return input.uppercaseChar() == keyword.uppercaseChar()
    if (input.code >= 128 && keyword.code >= 128) return input.lowercaseChar() == keyword.lowercaseChar()
    return false
}

/** `\b` at [at]: one side a word character and the other not. */
private fun isWordBoundary(s: String, at: Int): Boolean {
    val before = at > 0 && isWordChar(s[at - 1])
    val after = at < s.length && isWordChar(s[at])
    return before != after
}

// ---------------------------------------------------------------- custom patterns

/** The handful of custom regexes the 13 dialects use, as matchers returning the end index or -1. */
internal enum class SqlPattern {
    MYSQL_VARIABLE, PLSQL_SUBSTITUTION, BIGQUERY_SYSTEM_VARIABLE, SNOWFLAKE_POSITIONAL, SNOWFLAKE_NAMED, SQLITE_TCL_PARAMETER;

    fun match(s: String, i: Int): Int {
        fun runOf(from: Int, ok: (Char) -> Boolean): Int {
            var j = from
            while (j < s.length && ok(s[j])) j++
            return j
        }
        val ascii = { c: Char -> c in 'A'..'Z' || c in 'a'..'z' }
        val alnum = { c: Char -> ascii(c) || c in '0'..'9' }
        return when (this) {
            // @@?[A-Za-z0-9_.$]+
            MYSQL_VARIABLE -> {
                if (i >= s.length || s[i] != '@') return -1
                var j = i + 1
                if (j < s.length && s[j] == '@') j++
                val end = runOf(j) { alnum(it) || it == '_' || it == '.' || it == '$' }
                if (end > j) end else -1
            }
            // &{1,2}[A-Za-z][A-Za-z0-9_$#]*
            PLSQL_SUBSTITUTION -> {
                if (i >= s.length || s[i] != '&') return -1
                for (amps in listOf(2, 1)) {
                    if (amps == 2 && !(i + 1 < s.length && s[i + 1] == '&')) continue
                    val j = i + amps
                    if (j < s.length && ascii(s[j])) return runOf(j + 1) { alnum(it) || it == '_' || it == '$' || it == '#' }
                }
                -1
            }
            // @@\w+
            BIGQUERY_SYSTEM_VARIABLE -> {
                if (!s.startsWith("@@", i)) return -1
                val end = runOf(i + 2, ::isWordChar)
                if (end > i + 2) end else -1
            }
            // [$][1-9]\d*
            SNOWFLAKE_POSITIONAL -> {
                if (i + 1 >= s.length || s[i] != '$' || s[i + 1] !in '1'..'9') return -1
                runOf(i + 2) { it in '0'..'9' }
            }
            // [$][_a-zA-Z][_a-zA-Z0-9$]*
            SNOWFLAKE_NAMED -> {
                if (i + 1 >= s.length || s[i] != '$' || !(s[i + 1] == '_' || ascii(s[i + 1]))) return -1
                runOf(i + 2) { it == '_' || alnum(it) || it == '$' }
            }
            // \$[a-zA-Z_][a-zA-Z0-9_]*(?:::[a-zA-Z_][a-zA-Z0-9_]*)*(?:\([^)]*\))?
            SQLITE_TCL_PARAMETER -> {
                if (i + 1 >= s.length || s[i] != '$' || !(ascii(s[i + 1]) || s[i + 1] == '_')) return -1
                var j = runOf(i + 2) { alnum(it) || it == '_' }
                while (s.startsWith("::", j) && j + 2 < s.length && (ascii(s[j + 2]) || s[j + 2] == '_')) {
                    j = runOf(j + 3) { alnum(it) || it == '_' }
                }
                if (j < s.length && s[j] == '(') {
                    val close = s.indexOf(')', j + 1)
                    if (close >= 0) j = close + 1
                }
                j
            }
        }
    }
}

// ---------------------------------------------------------------- quote matchers

internal object Quotes {

    /** Matches one of the library's named quote types at [i]; returns the end or -1. */
    fun matchType(type: String, s: String, i: Int): Int = when (type) {
        "``" -> repeatSimple(s, i, '`')
        "[]" -> brackets(s, i)
        "\"\"-qq" -> repeatSimple(s, i, '"')
        "\"\"-bs" -> backslashQuoted(s, i, '"')
        "\"\"-qq-bs" -> repeat(s, i) { backslashQuoted(s, it, '"') }
        "\"\"-raw" -> raw(s, i, '"', '"')
        "''-qq" -> repeatSimple(s, i, '\'')
        "''-bs" -> backslashQuoted(s, i, '\'')
        "''-qq-bs" -> repeat(s, i) { backslashQuoted(s, it, '\'') }
        "''-raw" -> raw(s, i, '\'', '\'')
        "$$" -> dollarQuoted(s, i)
        "'''..'''" -> tripleQuoted(s, i, "'''")
        "\"\"\"..\"\"\"" -> tripleQuoted(s, i, "\"\"\"")
        "{}" -> raw(s, i, '{', '}')
        "q''" -> oracleQuoted(s, i)
        else -> error("Unknown quote type $type")
    }

    private fun raw(s: String, i: Int, open: Char, close: Char): Int {
        if (i >= s.length || s[i] != open) return -1
        val end = s.indexOf(close, i + 1)
        return if (end < 0) -1 else end + 1
    }

    private fun repeat(s: String, i: Int, one: (Int) -> Int): Int {
        var end = one(i)
        if (end < 0) return -1
        while (true) {
            val next = one(end)
            if (next < 0) return end
            end = next
        }
    }

    private fun repeatSimple(s: String, i: Int, q: Char) = repeat(s, i) { raw(s, it, q, q) }

    /** `"[^"\\]*(?:\\.[^"\\]*)*"`: backslash escapes any character except a line terminator. */
    private fun backslashQuoted(s: String, i: Int, q: Char): Int {
        if (i >= s.length || s[i] != q) return -1
        var j = i + 1
        while (j < s.length) {
            val c = s[j]
            if (c == q) return j + 1
            if (c == '\\') {
                if (j + 1 >= s.length || isLineTerminator(s[j + 1])) return -1
                j += charCount(codePointAt(s, j + 1)) + 1
                continue
            }
            j++
        }
        return -1
    }

    /** `(?:\[[^\]]*\])(?:\][^\]]*\])*`. */
    private fun brackets(s: String, i: Int): Int {
        var end = raw(s, i, '[', ']')
        if (end < 0) return -1
        while (end < s.length && s[end] == ']') {
            val close = s.indexOf(']', end + 1)
            if (close < 0) break
            end = close + 1
        }
        return end
    }

    /** `(?<tag>\$\w*\$)[\s\S]*?\k<tag>`. */
    private fun dollarQuoted(s: String, i: Int): Int {
        if (i >= s.length || s[i] != '$') return -1
        var j = i + 1
        while (j < s.length && isWordChar(s[j])) j++
        if (j >= s.length || s[j] != '$') return -1
        val tag = s.substring(i, j + 1)
        val close = s.indexOf(tag, j + 1)
        return if (close < 0) -1 else close + tag.length
    }

    /** `'''[^\\]*?(?:\\.[^\\]*?)*?'''` (and the `"""` form). */
    private fun tripleQuoted(s: String, i: Int, q: String): Int {
        if (!s.startsWith(q, i)) return -1
        var j = i + 3
        while (j < s.length) {
            if (s.startsWith(q, j)) return j + 3
            if (s[j] == '\\') {
                if (j + 1 >= s.length || isLineTerminator(s[j + 1])) return -1
                j += 1 + charCount(codePointAt(s, j + 1))
                continue
            }
            j++
        }
        return -1
    }

    /** Oracle `q'…'` with a free delimiter or a bracket pair. */
    private fun oracleQuoted(s: String, i: Int): Int {
        if (i + 2 >= s.length || (s[i] != 'q' && s[i] != 'Q') || s[i + 1] != '\'') return -1
        val d = s[i + 2]
        val close = when (d) {
            '<' -> '>'
            '[' -> ']'
            '(' -> ')'
            '{' -> '}'
            else -> if (isJsSpace(d)) return -1 else d
        }
        val terminator = "$close'"
        var j = i + 3
        while (j < s.length) {
            if (s.startsWith(terminator, j)) return j + 2
            if (isLineTerminator(s[j])) return -1
            j++
        }
        return -1
    }

    /** A library prefix (`N`, `U&`, `RB`, `@`…) matched case-insensitively, a space meaning `\s+`. */
    private fun matchPrefix(prefix: String, s: String, i: Int): Int {
        var j = i
        for (p in prefix) {
            if (p == ' ') {
                val start = j
                while (j < s.length && isJsSpace(s[j])) j++
                if (j == start) return -1
            } else {
                if (j >= s.length) return -1
                val c = s[j]
                if (c != p.uppercaseChar() && c != p.lowercaseChar()) return -1
                j++
            }
        }
        return j
    }

    fun match(spec: QuoteSpec, s: String, i: Int): Int = when (spec) {
        is QuoteSpec.Plain -> matchType(spec.quote, s, i)
        is QuoteSpec.Pattern -> spec.pattern.match(s, i)
        is QuoteSpec.Prefixed -> {
            var result = -1
            for (prefix in spec.prefixes) {
                val after = matchPrefix(prefix, s, i)
                if (after >= 0) {
                    val end = matchType(spec.quote, s, after)
                    if (end >= 0) {
                        result = end
                        break
                    }
                }
            }
            if (result < 0 && !spec.requirePrefix) result = matchType(spec.quote, s, i)
            result
        }
    }

    fun matchAny(specs: List<QuoteSpec>, s: String, i: Int): Int {
        for (spec in specs) {
            val end = match(spec, s, i)
            if (end >= 0) return end
        }
        return -1
    }
}

// ---------------------------------------------------------------- the tokenizer

internal class SqlParseError(message: String) : Exception(message)

private class Rule(
    val type: TokenType,
    val upperText: Boolean = false,
    val key: ((String) -> String)? = null,
    val match: (String, Int) -> Int,
)

/** Keyword lists compiled the way `reservedWord()` does: longest first, `\s+` for spaces, then `(?![rest])\b`. */
private class KeywordMatcher(words: List<String>, private val identChars: IdentChars) {
    private val byFirst: Map<Char, List<String>> = words
        .sortedWith(compareByDescending<String> { it.length })
        .groupBy { it[0].uppercaseChar() }

    fun match(s: String, i: Int): Int {
        if (i >= s.length) return -1
        val candidates = byFirst[s[i].let { if (it.code < 128) it.uppercaseChar() else it }] ?: return -1
        for (word in candidates) {
            val end = matchWord(word, s, i)
            if (end >= 0) return end
        }
        return -1
    }

    private fun matchWord(word: String, s: String, i: Int): Int {
        var j = i
        for (k in word) {
            if (k == ' ') {
                val start = j
                while (j < s.length && isJsSpace(s[j])) j++
                if (j == start) return -1
            } else {
                if (j >= s.length || !charsEqualIgnoreCase(s[j], k)) return -1
                j++
            }
        }
        if (j < s.length && (s[j] in identChars.rest || (identChars.dashes && s[j] == '-'))) return -1
        return if (isWordBoundary(s, j)) j else -1
    }
}

/** `/WORD\b/iuy`. */
private fun wordRule(word: String): (String, Int) -> Int = { s, i ->
    if (i + word.length <= s.length && (word.indices.all { charsEqualIgnoreCase(s[i + it], word[it]) }) && isWordBoundary(s, i + word.length)) {
        i + word.length
    } else {
        -1
    }
}

/** The identifier pattern: `[\p{Alphabetic}\p{Mark}_first][\p{Alphabetic}\p{Mark}\p{Decimal_Number}_rest]*`, optionally with dashes. */
internal fun matchIdentifier(s: String, i: Int, chars: IdentChars): Int {
    fun one(from: Int): Int {
        if (from >= s.length) return -1
        val cp = codePointAt(s, from)
        val firstOk = isAlphabeticOrMark(cp) || cp == '_'.code ||
            (cp < 0x10000 && cp.toChar() in chars.first) || (chars.allowFirstCharNumber && isDecimalNumber(cp))
        if (!firstOk) return -1
        var j = from + charCount(cp)
        while (j < s.length) {
            val c = codePointAt(s, j)
            val ok = isAlphabeticOrMark(c) || c == '_'.code || isDecimalNumber(c) || (c < 0x10000 && c.toChar() in chars.rest)
            if (!ok) break
            j += charCount(c)
        }
        return j
    }
    var end = one(i)
    if (end < 0) return -1
    if (chars.dashes) {
        while (end < s.length && s[end] == '-') {
            val next = one(end + 1)
            if (next < 0) break
            end = next
        }
    }
    return end
}

/** The NUMBER rule, trying the regex's alternatives in order with backtracking. */
private fun matchNumber(s: String, i: Int, underscores: Boolean): Int {
    fun isDigit(c: Char) = c in '0'..'9' || (underscores && c == '_')
    fun isHex(c: Char) = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' || (underscores && c == '_')
    fun isBin(c: Char) = c == '0' || c == '1' || (underscores && c == '_')
    fun lookaheadOk(end: Int): Boolean {
        if (end >= s.length) return true
        val cp = codePointAt(s, end)
        return !(cp < 128 && isWordChar(cp.toChar())) && !(cp >= 128 && isAlphabetic(cp))
    }
    fun run(from: Int, ok: (Char) -> Boolean): Int {
        var j = from
        while (j < s.length && ok(s[j])) j++
        return j
    }
    // 0x… and 0b…: greedy; a shorter run would leave a word character next.
    if (s.startsWith("0x", i)) {
        val end = run(i + 2, ::isHex)
        if (end > i + 2 && lookaheadOk(end)) return end
    }
    if (s.startsWith("0b", i)) {
        val end = run(i + 2, ::isBin)
        if (end > i + 2 && lookaheadOk(end)) return end
    }
    val starts = ArrayList<Int>()
    if (i < s.length && s[i] == '-') {
        var j = i + 1
        while (j < s.length && isJsSpace(s[j])) j++
        starts.add(j)
    }
    starts.add(i)
    for (p in starts) {
        for (end in mantissaCandidates(s, p, ::isDigit)) {
            for (e in exponentCandidates(s, end, ::isDigit)) {
                if (lookaheadOk(e)) return e
            }
        }
    }
    return -1
}

/** `\p{Alphabetic}`: letters and letter numbers, plus the combining marks that are Other_Alphabetic. */
private fun isAlphabetic(cp: Int): Boolean = isAlphabeticOrMark(cp) && !isMarkOnly(cp)

/** A combining mark that is not Alphabetic. */
private fun isMarkOnly(cp: Int): Boolean {
    if (cp >= 0x10000) return false
    return when (cp.toChar().category) {
        CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK -> cp != 0x0345 && !isOtherAlphabeticMark(cp)
        else -> false
    }
}

/** A rough Other_Alphabetic test for combining marks (vowel signs of Indic and similar scripts). */
private fun isOtherAlphabeticMark(cp: Int): Boolean = cp in 0x0900..0x0DFF || cp in 0x0F71..0x0F81 || cp in 0x102B..0x1036 || cp in 0x05B0..0x05BD

private fun mantissaCandidates(s: String, p: Int, isDigit: (Char) -> Boolean): Sequence<Int> = sequence {
    var j = p
    while (j < s.length && isDigit(s[j])) j++
    val digitsEnd = j
    // [0-9]*\.[0-9]+ (only the full digit run can be followed by the dot)
    if (digitsEnd < s.length && s[digitsEnd] == '.') {
        var k = digitsEnd + 1
        while (k < s.length && isDigit(s[k])) k++
        for (end in k downTo digitsEnd + 2) yield(end)
    }
    // [0-9]+(?:\.[0-9]*)?
    for (intEnd in digitsEnd downTo p + 1) {
        if (intEnd < s.length && s[intEnd] == '.') {
            var k = intEnd + 1
            while (k < s.length && isDigit(s[k])) k++
            for (end in k downTo intEnd + 1) yield(end)
        }
        yield(intEnd)
    }
}

/** `(?:[eE][-+]?[0-9]+(?:\.[0-9]+)?)?`, greedy alternatives first. */
private fun exponentCandidates(s: String, from: Int, isDigit: (Char) -> Boolean): Sequence<Int> = sequence {
    if (from < s.length && (s[from] == 'e' || s[from] == 'E')) {
        var j = from + 1
        if (j < s.length && (s[j] == '-' || s[j] == '+')) j++
        var k = j
        while (k < s.length && isDigit(s[k])) k++
        for (digitsEnd in k downTo j + 1) {
            if (digitsEnd < s.length && s[digitsEnd] == '.') {
                var m = digitsEnd + 1
                while (m < s.length && isDigit(s[m])) m++
                for (end in m downTo digitsEnd + 2) yield(end)
            }
            yield(digitsEnd)
        }
    }
    yield(from)
}

/** The longest of [ops] that starts at [i] (the library sorts them longest first). */
private fun longestOf(ops: List<String>): (String, Int) -> Int {
    val sorted = ops.distinct().sortedByDescending { it.length }
    return { s, i -> sorted.firstOrNull { s.startsWith(it, i) }?.let { i + it.length } ?: -1 }
}

internal class SqlTokenizer(private val d: SqlDialect) {
    private val rules: List<Rule> = buildRules()

    private fun keywordRule(type: TokenType, words: List<String>): Rule? =
        if (words.isEmpty()) null else KeywordMatcher(words, d.identChars).let { m -> Rule(type, upperText = true) { s, i -> m.match(s, i) } }

    private fun buildRules(): List<Rule> {
        val list = ArrayList<Rule>()
        list.add(Rule(TokenType.DISABLE_COMMENT) { s, i -> matchDisableComment(s, i) })
        list.add(Rule(TokenType.BLOCK_COMMENT) { s, i -> if (d.nestedBlockComments) matchNestedComment(s, i) else matchBlockComment(s, i) })
        list.add(Rule(TokenType.LINE_COMMENT) { s, i -> matchLineComment(s, i) })
        list.add(Rule(TokenType.QUOTED_IDENTIFIER) { s, i -> Quotes.matchAny(d.identTypes, s, i) })
        list.add(Rule(TokenType.NUMBER) { s, i -> matchNumber(s, i, d.underscoresInNumbers) })
        keywordRule(TokenType.RESERVED_KEYWORD_PHRASE, d.reservedKeywordPhrases)?.let(list::add)
        keywordRule(TokenType.RESERVED_DATA_TYPE_PHRASE, d.reservedDataTypePhrases)?.let(list::add)
        list.add(Rule(TokenType.CASE, upperText = true, match = wordRule("CASE")))
        list.add(Rule(TokenType.END, upperText = true, match = wordRule("END")))
        list.add(Rule(TokenType.BETWEEN, upperText = true, match = wordRule("BETWEEN")))
        if ("LIMIT" in d.reservedClauses) list.add(Rule(TokenType.LIMIT, upperText = true, match = wordRule("LIMIT")))
        keywordRule(TokenType.RESERVED_CLAUSE, d.reservedClauses)?.let(list::add)
        keywordRule(TokenType.RESERVED_SELECT, d.reservedSelect)?.let(list::add)
        keywordRule(TokenType.RESERVED_SET_OPERATION, d.reservedSetOperations)?.let(list::add)
        list.add(Rule(TokenType.WHEN, upperText = true, match = wordRule("WHEN")))
        list.add(Rule(TokenType.ELSE, upperText = true, match = wordRule("ELSE")))
        list.add(Rule(TokenType.THEN, upperText = true, match = wordRule("THEN")))
        keywordRule(TokenType.RESERVED_JOIN, d.reservedJoins)?.let(list::add)
        list.add(Rule(TokenType.AND, upperText = true, match = wordRule("AND")))
        list.add(Rule(TokenType.OR, upperText = true, match = wordRule("OR")))
        if (d.supportsXor) list.add(Rule(TokenType.XOR, upperText = true, match = wordRule("XOR")))
        if (d.operatorKeyword) list.add(Rule(TokenType.OPERATOR) { s, i -> matchOperatorKeyword(s, i) })
        keywordRule(TokenType.RESERVED_FUNCTION_NAME, d.reservedFunctionNames)?.let(list::add)
        keywordRule(TokenType.RESERVED_DATA_TYPE, d.reservedDataTypes)?.let(list::add)
        keywordRule(TokenType.RESERVED_KEYWORD, d.reservedKeywords)?.let(list::add)
        // parameters
        val p = d.paramTypes
        if (p.named.isNotEmpty()) {
            list.add(Rule(TokenType.NAMED_PARAMETER, key = { it.substring(1) }) { s, i ->
                afterAnyPrefix(p.named, s, i) { after -> matchIdentifier(s, after, d.identChars) }
            })
        }
        if (p.quoted.isNotEmpty()) {
            list.add(Rule(TokenType.QUOTED_PARAMETER, key = ::quotedParamKey) { s, i ->
                afterAnyPrefix(p.quoted, s, i) { after -> Quotes.matchAny(d.identTypes, s, after) }
            })
        }
        if (p.numbered.isNotEmpty()) {
            list.add(Rule(TokenType.NUMBERED_PARAMETER, key = { it.substring(1) }) { s, i ->
                afterAnyPrefix(p.numbered, s, i) { after ->
                    var j = after
                    while (j < s.length && s[j] in '0'..'9') j++
                    if (j > after) j else -1
                }
            })
        }
        if (p.positional) list.add(Rule(TokenType.POSITIONAL_PARAMETER) { s, i -> if (i < s.length && s[i] == '?') i + 1 else -1 })
        for (custom in p.custom) list.add(Rule(TokenType.CUSTOM_PARAMETER, key = { it }) { s, i -> custom.match(s, i) })
        // after parameters
        if (d.variableTypes.isNotEmpty()) list.add(Rule(TokenType.VARIABLE) { s, i -> Quotes.matchAny(d.variableTypes, s, i) })
        list.add(Rule(TokenType.STRING) { s, i -> Quotes.matchAny(d.stringTypes, s, i) })
        list.add(Rule(TokenType.IDENTIFIER) { s, i -> matchIdentifier(s, i, d.identChars) })
        list.add(Rule(TokenType.DELIMITER) { s, i -> if (i < s.length && s[i] == ';') i + 1 else -1 })
        list.add(Rule(TokenType.COMMA) { s, i -> if (i < s.length && s[i] == ',') i + 1 else -1 })
        val opens = listOf("()") + d.extraParens
        list.add(Rule(TokenType.OPEN_PAREN) { s, i -> if (i < s.length && opens.any { it[0] == s[i] }) i + 1 else -1 })
        list.add(Rule(TokenType.CLOSE_PAREN) { s, i -> if (i < s.length && opens.any { it[1] == s[i] }) i + 1 else -1 })
        list.add(Rule(TokenType.OPERATOR, match = longestOf(listOf("+", "-", "/", ">", "<", "=", "<>", "<=", ">=", "!=") + d.operators)))
        list.add(Rule(TokenType.ASTERISK) { s, i -> if (i < s.length && s[i] == '*') i + 1 else -1 })
        list.add(Rule(TokenType.PROPERTY_ACCESS_OPERATOR, match = longestOf(listOf(".") + d.propertyAccessOperators)))
        return list
    }

    /** `(?:p1|p2|…)(?:rest)`: the first prefix whose continuation matches. */
    private inline fun afterAnyPrefix(prefixes: List<String>, s: String, i: Int, rest: (Int) -> Int): Int {
        for (prefix in prefixes) {
            if (s.startsWith(prefix, i)) {
                val end = rest(i + prefix.length)
                if (end >= 0) return end
            }
        }
        return -1
    }

    private fun quotedParamKey(raw: String): String {
        val quoteChar = raw.substring(raw.length - 1)
        val body = raw.substring(2, raw.length - 1)
        return body.replace("\\" + quoteChar, quoteChar)
    }

    private fun matchDisableComment(s: String, i: Int): Int {
        val after = matchMarker(s, i, "sql-formatter-disable")
        if (after < 0) return -1
        var k = after
        while (k < s.length) {
            val end = matchMarker(s, k, "sql-formatter-enable")
            if (end >= 0) return end
            k++
        }
        return s.length
    }

    /** `/\* *name *\*\/`. */
    private fun matchMarker(s: String, i: Int, name: String): Int {
        if (!s.startsWith("/*", i)) return -1
        var j = i + 2
        while (j < s.length && s[j] == ' ') j++
        if (!s.startsWith(name, j)) return -1
        j += name.length
        while (j < s.length && s[j] == ' ') j++
        return if (s.startsWith("*/", j)) j + 2 else -1
    }

    private fun matchBlockComment(s: String, i: Int): Int {
        if (!s.startsWith("/*", i)) return -1
        val end = s.indexOf("*/", i + 2)
        return if (end < 0) -1 else end + 2
    }

    private fun matchNestedComment(s: String, i: Int): Int {
        if (!s.startsWith("/*", i)) return -1
        var depth = 1
        var j = i + 2
        while (depth > 0) {
            when {
                s.startsWith("/*", j) -> {
                    depth++
                    j += 2
                }
                s.startsWith("*/", j) -> {
                    depth--
                    j += 2
                }
                j < s.length -> j += charCount(codePointAt(s, j))
                else -> return -1
            }
        }
        return j
    }

    private fun matchLineComment(s: String, i: Int): Int {
        val prefix = d.lineCommentTypes.firstOrNull { s.startsWith(it, i) } ?: return -1
        var j = i + prefix.length
        while (j < s.length && s[j] != '\n' && s[j] != '\r') {
            if (s[j] == ' ' || s[j] == ' ') return -1
            j++
        }
        return j
    }

    /** `/OPERATOR *\([^)]+\)/iuy`. */
    private fun matchOperatorKeyword(s: String, i: Int): Int {
        if (i + 8 > s.length || !"OPERATOR".indices.all { charsEqualIgnoreCase(s[i + it], "OPERATOR"[it]) }) return -1
        var j = i + 8
        while (j < s.length && s[j] == ' ') j++
        if (j >= s.length || s[j] != '(') return -1
        val close = s.indexOf(')', j + 1)
        return if (close > j + 1) close + 1 else -1
    }

    private fun upperCollapsed(raw: String): String {
        val upper = raw.uppercase()
        val sb = StringBuilder()
        var inSpace = false
        for (c in upper) {
            if (isJsSpace(c)) {
                if (!inSpace) sb.append(' ')
                inSpace = true
            } else {
                sb.append(c)
                inSpace = false
            }
        }
        return sb.toString()
    }

    private fun lineCol(input: String, index: Int): Pair<Int, Int> {
        var line = 1
        var lastBreak = -1
        for (k in 0 until minOf(index, input.length)) {
            if (input[k] == '\n') {
                line++
                lastBreak = k
            }
        }
        return line to (index - lastBreak)
    }

    fun tokenize(input: String): List<SqlToken> {
        val tokens = ArrayList<SqlToken>()
        var index = 0
        while (index < input.length) {
            val wsStart = index
            while (index < input.length && isJsSpace(input[index])) index++
            val whitespace = if (index > wsStart) input.substring(wsStart, index) else null
            if (index >= input.length) break
            var token: SqlToken? = null
            for (rule in rules) {
                val end = rule.match(input, index)
                if (end > index) {
                    val raw = input.substring(index, end)
                    token = SqlToken(
                        type = rule.type,
                        raw = raw,
                        text = if (rule.upperText) upperCollapsed(raw) else raw,
                        start = index,
                        key = rule.key?.invoke(raw),
                        precedingWhitespace = whitespace,
                    )
                    break
                }
            }
            if (token == null) {
                val (line, col) = lineCol(input, index)
                val snippet = input.substring(index, minOf(input.length, index + 10))
                val info = if (d.name == "sql") {
                    "This likely happens because you're using the default \"sql\" dialect.\nIf possible, please select a more specific dialect (like sqlite, postgresql, etc)."
                } else {
                    "SQL dialect used: \"${d.name}\"."
                }
                throw SqlParseError("Parse error: Unexpected \"$snippet\" at line $line column $col.\n$info")
            }
            tokens.add(token)
            index += token.raw.length
        }
        return postProcess(tokens)
    }

    // ------------------------------------------------------------ dialect post-processing

    private fun isReserved(t: TokenType) = t in RESERVED_TYPES

    private fun postProcess(tokens: List<SqlToken>): List<SqlToken> = when (d.postProcess) {
        SqlPostProcess.NONE -> tokens
        SqlPostProcess.MYSQL -> tokens.mapIndexed { i, t ->
            val next = tokens.getOrNull(i + 1)
            if (t.type == TokenType.RESERVED_CLAUSE && t.text == "SET" && next?.text == "(") {
                t.copy(type = TokenType.RESERVED_FUNCTION_NAME)
            } else {
                val prev = tokens.getOrNull(i - 1)
                if (t.type == TokenType.RESERVED_CLAUSE && t.text == "VALUES" && prev?.text == "=") t.copy(type = TokenType.RESERVED_FUNCTION_NAME) else t
            }
        }
        SqlPostProcess.PLSQL -> {
            var prev: SqlToken? = null
            tokens.map { t ->
                if (t.type == TokenType.RESERVED_CLAUSE && t.text == "SET" && prev?.let { it.type == TokenType.RESERVED_KEYWORD && it.text == "BY" } == true) {
                    t.copy(type = TokenType.RESERVED_KEYWORD)
                } else {
                    if (isReserved(t.type)) prev = t
                    t
                }
            }
        }
        SqlPostProcess.BIGQUERY -> {
            val combined = ArrayList<SqlToken>()
            var a = 0
            while (a < tokens.size) {
                val t = tokens[a]
                val isGeneric = (t.type == TokenType.RESERVED_DATA_TYPE && (t.text == "ARRAY" || t.text == "STRUCT")) && tokens.getOrNull(a + 1)?.text == "<"
                if (isGeneric) {
                    var depth = 0
                    var close = tokens.size - 1
                    for (k in a + 1 until tokens.size) {
                        val text = tokens[k].text
                        if (text == "<") depth++ else if (text == ">") depth-- else if (text == ">>") depth -= 2
                        if (depth == 0) {
                            close = k
                            break
                        }
                    }
                    val part = tokens.subList(a, close + 1)
                    fun piece(x: SqlToken, v: String) = if (x.type == TokenType.IDENTIFIER || x.type == TokenType.COMMA) "$v " else v
                    combined.add(
                        SqlToken(
                            type = TokenType.IDENTIFIER,
                            raw = part.joinToString("") { piece(it, it.raw) },
                            text = part.joinToString("") { piece(it, it.text) },
                            start = t.start,
                        ),
                    )
                    a = close
                } else {
                    combined.add(t)
                }
                a++
            }
            var prev: SqlToken? = null
            combined.map { t ->
                val out = if (t.text == "OFFSET" && prev?.text == "[") t.copy(type = TokenType.RESERVED_FUNCTION_NAME) else t
                prev = t
                out
            }
        }
        SqlPostProcess.SPARK -> tokens.mapIndexed { i, t ->
            val prev = tokens.getOrNull(i - 1)
            val next = tokens.getOrNull(i + 1)
            if (t.type == TokenType.RESERVED_CLAUSE && t.text == "WINDOW" && next?.type == TokenType.OPEN_PAREN) {
                t.copy(type = TokenType.RESERVED_FUNCTION_NAME)
            } else if (t.text == "ITEMS" && t.type == TokenType.RESERVED_KEYWORD && (prev?.text != "COLLECTION" || next?.text != "TERMINATED")) {
                t.copy(type = TokenType.IDENTIFIER, text = t.raw)
            } else {
                t
            }
        }
    }

    companion object {
        val RESERVED_TYPES = setOf(
            TokenType.RESERVED_DATA_TYPE, TokenType.RESERVED_KEYWORD, TokenType.RESERVED_FUNCTION_NAME, TokenType.RESERVED_KEYWORD_PHRASE,
            TokenType.RESERVED_DATA_TYPE_PHRASE, TokenType.RESERVED_CLAUSE, TokenType.RESERVED_SELECT, TokenType.RESERVED_SET_OPERATION,
            TokenType.RESERVED_JOIN, TokenType.ARRAY_KEYWORD, TokenType.CASE, TokenType.END, TokenType.WHEN, TokenType.ELSE, TokenType.THEN,
            TokenType.LIMIT, TokenType.BETWEEN, TokenType.AND, TokenType.OR, TokenType.XOR,
        )
    }
}
