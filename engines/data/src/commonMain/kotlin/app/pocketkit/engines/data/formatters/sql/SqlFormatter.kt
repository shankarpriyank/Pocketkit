package app.pocketkit.engines.data.formatters.sql

/** The options the site passes to the library; the rest stay at the library's defaults. */
data class SqlFormatOptions(
    val language: String = "sql",
    val keywordCase: String = "upper",
    val tabWidth: Int = 2,
    val useTabs: Boolean = false,
    val denseOperators: Boolean = false,
    val linesBetweenQueries: Int = 1,
)

/** A SQL problem with the library's wording (first line only, as the site shows it). */
class SqlFormatException(message: String) : Exception(message)

/**
 * `format(sql, options)` of the sql-formatter library the site bundles, with indentStyle "standard",
 * logicalOperatorNewline "before", expressionWidth 50 and identifier, data type and function case preserved.
 */
object SqlFormatter {
    private val dialectCache = HashMap<String, Pair<SqlDialect, SqlTokenizer>>()

    val languages: Set<String> get() = SQL_DIALECT_FACTORIES.keys

    private fun dialect(language: String): Pair<SqlDialect, SqlTokenizer> = dialectCache.getOrPut(language) {
        val factory = SQL_DIALECT_FACTORIES[language] ?: throw SqlFormatException("Unsupported SQL dialect: $language")
        val d = factory()
        d to SqlTokenizer(d)
    }

    fun format(query: String, options: SqlFormatOptions = SqlFormatOptions()): String {
        val (d, tokenizer) = dialect(options.language)
        try {
            val tokens = disambiguate(tokenizer.tokenize(query)) + SqlToken(TokenType.EOF, "«EOF»", "«EOF»", query.length)
            val statements = parseSql(tokens, query)
            val indent = if (options.useTabs) "\t" else " ".repeat(options.tabWidth)
            val text = statements.joinToString("\n".repeat(options.linesBetweenQueries + 1)) { statement ->
                val layout = Layout(Indentation(indent))
                val formatter = ExpressionFormatter(options, d, layout, inline = false, enclosingParenthesis = null)
                val out = formatter.format(statement.children)
                if (statement.hasSemicolon) out.add(WS.NO_NEWLINE, ";")
                out.toString()
            }
            return text.trimEndJs()
        } catch (e: SqlParseError) {
            throw SqlFormatException(e.message!!.substringBefore('\n'))
        }
    }

    private fun String.trimEndJs(): String {
        var end = length
        while (end > 0 && isJsSpace(this[end - 1])) end--
        return substring(0, end)
    }

    // ------------------------------------------------------------ token disambiguation (after the dialect's own pass)

    private fun isComment(t: SqlToken) = t.type == TokenType.BLOCK_COMMENT || t.type == TokenType.LINE_COMMENT

    private fun neighbour(tokens: List<SqlToken>, index: Int, dir: Int): SqlToken? {
        var k = 1
        while (true) {
            val t = tokens.getOrNull(index + k * dir) ?: return null
            if (!isComment(t)) return t
            k++
        }
    }

    private fun isOpenParen(t: SqlToken?) = t != null && t.type == TokenType.OPEN_PAREN && t.text == "("
    private fun isOpenBracket(t: SqlToken?) = t != null && t.type == TokenType.OPEN_PAREN && t.text == "["

    private fun pass(tokens: List<SqlToken>, f: (SqlToken, Int, List<SqlToken>) -> SqlToken): List<SqlToken> = tokens.mapIndexed { i, t -> f(t, i, tokens) }

    private fun disambiguate(input: List<SqlToken>): List<SqlToken> {
        var tokens = input
        // A reserved word next to "." is an identifier: table.select, x.from
        tokens = pass(tokens) { t, i, all ->
            if (t.type in SqlTokenizer.RESERVED_TYPES) {
                val prev = neighbour(all, i, -1)
                val next = neighbour(all, i, 1)
                if (prev?.type == TokenType.PROPERTY_ACCESS_OPERATOR || next?.type == TokenType.PROPERTY_ACCESS_OPERATOR) {
                    return@pass t.copy(type = TokenType.IDENTIFIER, text = t.raw)
                }
            }
            t
        }
        // A keyword-like word right after AS is an alias.
        tokens = pass(tokens) { t, i, all ->
            if (isAliasable(t)) {
                val prev = neighbour(all, i, -1)
                if (prev != null && prev.type == TokenType.RESERVED_KEYWORD && prev.text == "AS") return@pass t.copy(type = TokenType.IDENTIFIER, text = t.raw)
            }
            t
        }
        // A function name not followed by "(" is an identifier.
        tokens = pass(tokens) { t, i, all ->
            if (t.type == TokenType.RESERVED_FUNCTION_NAME && !isOpenParen(neighbour(all, i, 1))) t.copy(type = TokenType.IDENTIFIER, text = t.raw) else t
        }
        // A data type followed by "(" takes parameters: VARCHAR(20).
        tokens = pass(tokens) { t, i, all ->
            if (t.type == TokenType.RESERVED_DATA_TYPE && isOpenParen(neighbour(all, i, 1))) t.copy(type = TokenType.RESERVED_PARAMETERIZED_DATA_TYPE) else t
        }
        // Subscripts: arr[1] and ARRAY[1, 2].
        tokens = pass(tokens) { t, i, all ->
            if (t.type == TokenType.IDENTIFIER && isOpenBracket(neighbour(all, i, 1))) t.copy(type = TokenType.ARRAY_IDENTIFIER) else t
        }
        tokens = pass(tokens) { t, i, all ->
            if (t.type == TokenType.RESERVED_DATA_TYPE && isOpenBracket(neighbour(all, i, 1))) t.copy(type = TokenType.ARRAY_KEYWORD) else t
        }
        return tokens
    }

    private fun isAliasable(t: SqlToken): Boolean = when (t.type) {
        TokenType.RESERVED_SET_OPERATION, TokenType.RESERVED_JOIN, TokenType.LIMIT, TokenType.BETWEEN, TokenType.CASE, TokenType.END,
        TokenType.WHEN, TokenType.ELSE, TokenType.THEN, TokenType.AND, TokenType.OR, TokenType.XOR,
        -> true
        TokenType.RESERVED_CLAUSE -> t.text == "SET"
        else -> false
    }

    // ------------------------------------------------------------ the site's own minifier (minifySql)

    private val MINIFY_KEYWORDS = (
        "select from where and or not in is null as on join left right inner outer full cross natural using group by order having limit offset " +
            "insert into values update set delete create table view index drop alter add column primary key foreign references unique default " +
            "distinct union all except intersect case when then else end exists between like ilike asc desc with recursive returning " +
            "begin commit rollback transaction if replace temporary temp truncate grant revoke cascade constraint check over partition window " +
            "rows range preceding following unbounded current row fetch first next only top true false any some lateral materialized " +
            "database schema trigger procedure function returns language declare execute exec do loop while for each before after instead of " +
            "int integer bigint smallint decimal numeric real float double precision varchar char text boolean bool date time timestamp interval " +
            "json jsonb uuid serial bigserial blob clob"
        ).split(' ').toSet()

    private class MiniToken(val type: String, val value: String)

    private fun isAsciiDigit(c: Char) = c in '0'..'9'
    private fun isWide(c: Char) = c.code in 0x00C0..0xFFFF

    private fun tokenizeForMinify(e: String): List<MiniToken> {
        val out = ArrayList<MiniToken>()
        var n = 0
        val s = e.length
        while (n < s) {
            val a = e[n]
            var l = n
            if (isJsSpace(a)) {
                while (l < s && isJsSpace(e[l])) l++
                out.add(MiniToken("ws", e.substring(n, l)))
            } else if (e.startsWith("--", n) || a == '#') {
                while (l < s && e[l] != '\n') l++
                out.add(MiniToken("comment", e.substring(n, l)))
            } else if (e.startsWith("/*", n)) {
                val r = e.indexOf("*/", n + 2)
                l = if (r < 0) s else r + 2
                out.add(MiniToken("comment", e.substring(n, l)))
            } else if (a == '\'' || a == '"' || a == '`') {
                l = n + 1
                while (l < s) {
                    if (e[l] == a) {
                        if (l + 1 < s && e[l + 1] == a) {
                            l += 2
                        } else {
                            l++
                            break
                        }
                    } else if (e[l] == '\\' && a == '\'') {
                        l += 2
                    } else {
                        l++
                    }
                }
                l = minOf(l, s)
                out.add(MiniToken(if (a == '\'') "string" else "ident", e.substring(n, l)))
            } else if (a == '[') {
                val r = e.indexOf(']', n)
                l = if (r < 0) s else r + 1
                out.add(MiniToken("ident", e.substring(n, l)))
            } else if (isAsciiDigit(a) || (a == '.' && n + 1 < s && isAsciiDigit(e[n + 1]))) {
                while (l < s && (isAsciiDigit(e[l]) || e[l] in ".eE_xXabcdefABCDEF")) l++
                out.add(MiniToken("number", e.substring(n, l)))
            } else if (a in 'A'..'Z' || a in 'a'..'z' || a == '_' || isWide(a)) {
                while (l < s && (isWordChar(e[l]) || e[l] == '$' || isWide(e[l]))) l++
                val word = e.substring(n, l)
                var k = l
                while (k < s && e[k] == ' ') k++
                val type = if (word.lowercase() in MINIFY_KEYWORDS) "keyword" else if (k < s && e[k] == '(') "function" else "word"
                out.add(MiniToken(type, word))
            } else if ((a == '$' || a == ':' || a == '@' || a == '?') && n + 1 < s && (isWordChar(e[n + 1]) || e[n + 1] == '?')) {
                l = n + 1
                while (l < s && isWordChar(e[l])) l++
                out.add(MiniToken("param", e.substring(n, l)))
            } else if (a == '?') {
                out.add(MiniToken("param", "?"))
                l = n + 1
            } else {
                l = n + 1
                out.add(MiniToken("punct", a.toString()))
            }
            n = l
        }
        return out
    }

    private fun isTight(c: Char) = c in "(),;=<>+-*/"

    /** The site's `minifySql`: drops comments and keeps a space only between two words. */
    fun minify(query: String): String {
        val tokens = tokenizeForMinify(query).filter { it.type != "comment" }
        val out = StringBuilder()
        for ((i, t) in tokens.withIndex()) {
            if (t.type == "ws") {
                val prev = out.lastOrNull()
                val next = tokens.getOrNull(i + 1)?.value?.firstOrNull()
                if (prev == null || next == null || prev == ' ' || isTight(prev) || isTight(next)) continue
                out.append(' ')
            } else {
                out.append(t.value)
            }
        }
        var start = 0
        var end = out.length
        while (start < end && isJsSpace(out[start])) start++
        while (end > start && isJsSpace(out[end - 1])) end--
        return out.substring(start, end)
    }
}

// ---------------------------------------------------------------- layout

internal enum class WS { SPACE, NO_SPACE, NO_NEWLINE, NEWLINE, MANDATORY_NEWLINE, INDENT, SINGLE_INDENT }

internal class Indentation(val indent: String) {
    private val types = ArrayList<Boolean>() // true = top level, false = block level

    val level: Int get() = types.size

    fun increaseTopLevel() {
        types.add(true)
    }

    fun increaseBlockLevel() {
        types.add(false)
    }

    fun decreaseTopLevel() {
        if (types.isNotEmpty() && types.last()) types.removeAt(types.size - 1)
    }

    fun decreaseBlockLevel() {
        while (types.isNotEmpty()) {
            val top = types.removeAt(types.size - 1)
            if (!top) break
        }
    }
}

internal open class Layout(val indentation: Indentation) {
    protected val items = ArrayList<Any>()

    open fun add(vararg parts: Any) {
        for (p in parts) {
            when (p) {
                WS.SPACE -> items.add(WS.SPACE)
                WS.NO_SPACE -> trimHorizontal()
                WS.NO_NEWLINE -> trimAll()
                WS.NEWLINE -> {
                    trimHorizontal()
                    addNewline(WS.NEWLINE)
                }
                WS.MANDATORY_NEWLINE -> {
                    trimHorizontal()
                    addNewline(WS.MANDATORY_NEWLINE)
                }
                WS.INDENT -> repeat(indentation.level) { items.add(WS.SINGLE_INDENT) }
                WS.SINGLE_INDENT -> items.add(WS.SINGLE_INDENT)
                is String -> {
                    if (p.startsWith("-") && lastItemEndsWith("-")) items.add(WS.SPACE)
                    items.add(p)
                }
            }
        }
    }

    private fun lastItemEndsWith(s: String): Boolean = (items.lastOrNull() as? String)?.endsWith(s) == true

    private fun trimHorizontal() {
        while (items.isNotEmpty() && (items.last() == WS.SPACE || items.last() == WS.SINGLE_INDENT)) items.removeAt(items.size - 1)
    }

    private fun trimAll() {
        while (items.isNotEmpty() && (items.last() == WS.SPACE || items.last() == WS.SINGLE_INDENT || items.last() == WS.NEWLINE)) items.removeAt(items.size - 1)
    }

    private fun addNewline(kind: WS) {
        if (items.isEmpty()) return
        when (items.last()) {
            WS.NEWLINE -> {
                items.removeAt(items.size - 1)
                items.add(kind)
            }
            WS.MANDATORY_NEWLINE -> Unit
            else -> items.add(kind)
        }
    }

    val layoutItems: List<Any> get() = items

    fun isAtStartOfLine(): Boolean {
        for (i in items.indices.reversed()) {
            val t = items[i]
            if (t != WS.SINGLE_INDENT) return t == WS.NEWLINE || t == WS.MANDATORY_NEWLINE
        }
        return false
    }

    override fun toString(): String = buildString {
        for (item in items) {
            append(
                when (item) {
                    WS.SPACE -> " "
                    WS.NEWLINE, WS.MANDATORY_NEWLINE -> "\n"
                    WS.SINGLE_INDENT -> indentation.indent
                    else -> item as String
                },
            )
        }
    }
}

internal class InlineLayoutError : Exception()

/** Collects an expression on one line; gives up once it is longer than [expressionWidth] or needs a newline. */
internal class InlineLayout(private val expressionWidth: Int) : Layout(Indentation("")) {
    private var length = 0
    private var trailingSpace = false

    override fun add(vararg parts: Any) {
        for (p in parts) addToLength(p)
        if (length > expressionWidth) throw InlineLayoutError()
        super.add(*parts)
    }

    private fun addToLength(p: Any) {
        when (p) {
            is String -> {
                length += p.length
                trailingSpace = false
            }
            WS.MANDATORY_NEWLINE, WS.NEWLINE -> throw InlineLayoutError()
            WS.INDENT, WS.SINGLE_INDENT, WS.SPACE -> if (!trailingSpace) {
                length++
                trailingSpace = true
            }
            WS.NO_NEWLINE, WS.NO_SPACE -> if (trailingSpace) {
                trailingSpace = false
                length--
            }
        }
    }
}

// ---------------------------------------------------------------- the expression formatter

internal class ExpressionFormatter(
    private val cfg: SqlFormatOptions,
    private val dialect: SqlDialect,
    private var layout: Layout,
    private val inline: Boolean,
    private val enclosingParenthesis: String?,
) {
    private val expressionWidth = 50

    fun format(nodes: List<AstNode>): Layout {
        for (node in nodes) formatNode(node)
        return layout
    }

    private fun formatNode(node: AstNode) {
        formatComments(node.leadingComments)
        formatWithoutComments(node)
        formatComments(node.trailingComments)
    }

    private fun formatWithoutComments(node: AstNode) {
        when (node) {
            is FunctionCallNode -> {
                withComments(node.nameKw) { layout.add(showRaw(node.nameKw.raw)) }
                formatNode(node.parenthesis)
            }
            is ParameterizedDataTypeNode -> {
                withComments(node.dataType) { layout.add(showRaw(node.dataType.raw)) }
                formatNode(node.parenthesis)
            }
            is ArraySubscriptNode -> {
                val text = when (val a = node.array) {
                    is DataTypeNode -> showRaw(a.raw)
                    is KeywordNode -> showKw(a)
                    is LeafNode -> a.text
                    else -> ""
                }
                withComments(node.array) { layout.add(text) }
                formatNode(node.parenthesis)
            }
            is PropertyAccessNode -> {
                formatNode(node.obj)
                layout.add(WS.NO_SPACE, node.operator)
                formatNode(node.property)
            }
            is ParenthesisNode -> formatParenthesis(node)
            is BetweenPredicateNode -> {
                layout.add(showKw(node.betweenKw), WS.SPACE)
                layout = sub(node.expr1)
                layout.add(WS.NO_SPACE, WS.SPACE, showKw(node.andKw), WS.SPACE)
                layout = sub(node.expr2)
                layout.add(WS.NO_SPACE, WS.SPACE)
            }
            is CaseExpressionNode -> {
                formatNode(node.caseKw)
                layout.indentation.increaseBlockLevel()
                layout = sub(node.expr)
                layout = sub(node.clauses)
                layout.indentation.decreaseBlockLevel()
                layout.add(WS.NEWLINE, WS.INDENT)
                formatNode(node.endKw)
            }
            is CaseWhenNode -> {
                layout.add(WS.NEWLINE, WS.INDENT)
                formatNode(node.whenKw)
                layout = sub(node.condition)
                formatNode(node.thenKw)
                layout = sub(node.result)
            }
            is CaseElseNode -> {
                layout.add(WS.NEWLINE, WS.INDENT)
                formatNode(node.elseKw)
                layout = sub(node.result)
            }
            is ClauseNode -> if (node.kind == ClauseKind.SET_OPERATION) {
                layout.add(WS.NEWLINE, WS.INDENT, showKw(node.nameKw), WS.NEWLINE)
                layout.add(WS.INDENT)
                layout = sub(node.children)
            } else if (node.nameKw.text in dialect.onelineClauses) {
                layout.add(WS.NEWLINE, WS.INDENT, showKw(node.nameKw), WS.SPACE)
                layout = sub(node.children)
            } else {
                layout.add(WS.NEWLINE, WS.INDENT, showKw(node.nameKw), WS.NEWLINE)
                layout.indentation.increaseTopLevel()
                layout.add(WS.INDENT)
                layout = sub(node.children)
                layout.indentation.decreaseTopLevel()
            }
            is LimitClauseNode -> {
                withComments(node.limitKw) { layout.add(WS.NEWLINE, WS.INDENT, showKw(node.limitKw)) }
                layout.indentation.increaseTopLevel()
                layout.add(WS.NEWLINE, WS.INDENT)
                if (node.offset != null) {
                    layout = sub(node.offset)
                    layout.add(WS.NO_SPACE, ",", WS.SPACE)
                }
                layout = sub(node.count)
                layout.indentation.decreaseTopLevel()
            }
            is AllColumnsAsteriskNode -> layout.add("*", WS.SPACE)
            is LeafNode -> when (node.kind) {
                LeafKind.LITERAL, LeafKind.IDENTIFIER, LeafKind.QUOTED_IDENTIFIER, LeafKind.PARAMETER -> layout.add(node.text, WS.SPACE)
                LeafKind.OPERATOR -> formatOperator(node.text)
                LeafKind.COMMA -> if (inline) layout.add(WS.NO_SPACE, ",", WS.SPACE) else layout.add(WS.NO_SPACE, ",", WS.NEWLINE, WS.INDENT)
            }
            is CommentNode -> if (node.kind == CommentKind.LINE) formatLineComment(node) else formatBlockComment(node)
            is DataTypeNode -> layout.add(showRaw(node.raw), WS.SPACE)
            is KeywordNode -> when (node.tokenType) {
                TokenType.RESERVED_JOIN -> layout.add(WS.NEWLINE, WS.INDENT, showKw(node), WS.SPACE)
                TokenType.AND, TokenType.OR, TokenType.XOR -> layout.add(WS.NEWLINE, WS.INDENT, showKw(node), WS.SPACE)
                else -> layout.add(showKw(node), WS.SPACE)
            }
            is StatementNode -> Unit
        }
    }

    private fun formatParenthesis(node: ParenthesisNode) {
        val inlineLayout = formatInline(node.children, node.openParen)
        if (inlineLayout != null) {
            layout.add(node.openParen)
            layout.add(*inlineLayout.layoutItems.toTypedArray())
            layout.add(WS.NO_SPACE, node.closeParen, WS.SPACE)
        } else {
            layout.add(node.openParen, WS.NEWLINE)
            layout.indentation.increaseBlockLevel()
            layout.add(WS.INDENT)
            layout = sub(node.children, node.openParen)
            layout.indentation.decreaseBlockLevel()
            layout.add(WS.NEWLINE, WS.INDENT, node.closeParen, WS.SPACE)
        }
    }

    private fun formatOperator(text: String) {
        when {
            (text == "-" && dialect.identChars.dashes) || isOperatorKeyword(text) -> layout.add(text, WS.SPACE)
            cfg.denseOperators || text in dialect.alwaysDenseOperators || (text == ":" && enclosingParenthesis == "[") -> layout.add(WS.NO_SPACE, text)
            text == ":" -> layout.add(WS.NO_SPACE, text, WS.SPACE)
            else -> layout.add(text, WS.SPACE)
        }
    }

    /** `/^OPERATOR\s*\(/iu`. */
    private fun isOperatorKeyword(text: String): Boolean {
        if (text.length < 8 || !text.substring(0, 8).equals("OPERATOR", ignoreCase = true)) return false
        var i = 8
        while (i < text.length && isJsSpace(text[i])) i++
        return i < text.length && text[i] == '('
    }

    private fun withComments(node: AstNode, body: () -> Unit) {
        formatComments(node.leadingComments)
        body()
        formatComments(node.trailingComments)
    }

    private fun formatComments(comments: List<CommentNode>?) {
        comments?.forEach { if (it.kind == CommentKind.LINE) formatLineComment(it) else formatBlockComment(it) }
    }

    private fun formatLineComment(c: CommentNode) {
        if ((c.precedingWhitespace ?: "").contains('\n')) {
            layout.add(WS.NEWLINE, WS.INDENT, c.text, WS.MANDATORY_NEWLINE, WS.INDENT)
        } else if (layout.layoutItems.isNotEmpty()) {
            layout.add(WS.NO_NEWLINE, WS.SPACE, c.text, WS.MANDATORY_NEWLINE, WS.INDENT)
        } else {
            layout.add(c.text, WS.MANDATORY_NEWLINE, WS.INDENT)
        }
    }

    private fun formatBlockComment(c: CommentNode) {
        if (c.kind == CommentKind.BLOCK && isStandalone(c)) {
            for (line in splitBlockComment(c.text)) layout.add(WS.NEWLINE, WS.INDENT, line)
            layout.add(WS.NEWLINE, WS.INDENT)
        } else {
            layout.add(c.text, WS.SPACE)
        }
    }

    private fun isStandalone(c: CommentNode): Boolean =
        c.text.contains('\n') || (c.precedingWhitespace ?: "").contains('\n') || layout.isAtStartOfLine()

    private fun stripLeadingSpace(s: String): String {
        var i = 0
        while (i < s.length && isJsSpace(s[i])) i++
        return s.substring(i)
    }

    /** Leading whitespace, then a star (the doc-comment line test). */
    private fun startsWithStar(s: String) = stripLeadingSpace(s).startsWith("*")

    private fun isDocComment(text: String): Boolean {
        val lines = text.split("\n")
        return (lines[0] == "/*" || lines[0] == "/**") &&
            lines.subList(1, maxOf(1, lines.size - 1)).all(::startsWithStar) &&
            stripLeadingSpace(lines.last()) == "*/"
    }

    private fun splitBlockComment(text: String): List<String> =
        if (isDocComment(text)) {
            text.split("\n").map { if (startsWithStar(it)) " " + stripLeadingSpace(it) else it }
        } else {
            text.split("\n").map(::stripLeadingSpace)
        }

    private fun sub(nodes: List<AstNode>, paren: String? = enclosingParenthesis): Layout =
        ExpressionFormatter(cfg, dialect, layout, inline, paren).format(nodes)

    private fun formatInline(nodes: List<AstNode>, paren: String?): Layout? = try {
        ExpressionFormatter(cfg, dialect, InlineLayout(expressionWidth), inline = true, enclosingParenthesis = paren).format(nodes)
    } catch (_: InlineLayoutError) {
        null
    }

    private fun showKw(node: KeywordNode): String = when (cfg.keywordCase) {
        "preserve" -> showRaw(node.raw)
        "lower" -> node.text.lowercase()
        else -> node.text
    }

    /** `raw.replace(/\s+/gu, " ")`: preserved case with whitespace collapsed. */
    private fun showRaw(raw: String): String {
        val sb = StringBuilder()
        var inSpace = false
        for (c in raw) {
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
}
