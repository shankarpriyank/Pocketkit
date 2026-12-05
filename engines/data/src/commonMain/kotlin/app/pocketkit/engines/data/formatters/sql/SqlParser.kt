package app.pocketkit.engines.data.formatters.sql

// The library's grammar (compiled nearley rules) and nearley's Earley parser, ported rule for rule.

// ---------------------------------------------------------------- AST

internal sealed class AstNode {
    abstract val leadingComments: List<CommentNode>?
    abstract val trailingComments: List<CommentNode>?
    abstract fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?): AstNode
}

/** `addComments(node, { leading, trailing })`: replaces either list when the new one is non-empty. */
@Suppress("UNCHECKED_CAST")
internal fun <T : AstNode> T.withComments(leading: List<CommentNode>? = null, trailing: List<CommentNode>? = null): T {
    val l = if (!leading.isNullOrEmpty()) leading else leadingComments
    val t = if (!trailing.isNullOrEmpty()) trailing else trailingComments
    if (l === leadingComments && t === trailingComments) return this
    return copyComments(l, t) as T
}

internal enum class CommentKind { LINE, BLOCK, DISABLE }

internal data class CommentNode(
    val kind: CommentKind,
    val text: String,
    val precedingWhitespace: String?,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class StatementNode(val children: List<AstNode>, val hasSemicolon: Boolean) : AstNode() {
    override val leadingComments: List<CommentNode>? get() = null
    override val trailingComments: List<CommentNode>? get() = null
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = this
}

internal data class KeywordNode(
    val tokenType: TokenType,
    val text: String,
    val raw: String,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class DataTypeNode(
    val text: String,
    val raw: String,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal enum class ClauseKind { CLAUSE, SET_OPERATION }

internal data class ClauseNode(
    val kind: ClauseKind,
    val nameKw: KeywordNode,
    val children: List<AstNode>,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class LimitClauseNode(
    val limitKw: KeywordNode,
    val count: List<AstNode>,
    val offset: List<AstNode>?,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class AllColumnsAsteriskNode(
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class FunctionCallNode(
    val nameKw: KeywordNode,
    val parenthesis: ParenthesisNode,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class ParameterizedDataTypeNode(
    val dataType: DataTypeNode,
    val parenthesis: ParenthesisNode,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class ArraySubscriptNode(
    val array: AstNode,
    val parenthesis: ParenthesisNode,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class ParenthesisNode(
    val children: List<AstNode>,
    val openParen: String,
    val closeParen: String,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class PropertyAccessNode(
    val obj: AstNode,
    val operator: String,
    val property: AstNode,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class BetweenPredicateNode(
    val betweenKw: KeywordNode,
    val expr1: List<AstNode>,
    val andKw: KeywordNode,
    val expr2: List<AstNode>,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class CaseExpressionNode(
    val caseKw: KeywordNode,
    val endKw: KeywordNode,
    val expr: List<AstNode>,
    val clauses: List<AstNode>,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class CaseWhenNode(
    val whenKw: KeywordNode,
    val thenKw: KeywordNode,
    val condition: List<AstNode>,
    val result: List<AstNode>,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal data class CaseElseNode(
    val elseKw: KeywordNode,
    val result: List<AstNode>,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

internal enum class LeafKind { LITERAL, IDENTIFIER, QUOTED_IDENTIFIER, PARAMETER, OPERATOR, COMMA }

internal data class LeafNode(
    val kind: LeafKind,
    val text: String,
    val key: String? = null,
    override val leadingComments: List<CommentNode>? = null,
    override val trailingComments: List<CommentNode>? = null,
) : AstNode() {
    override fun copyComments(leading: List<CommentNode>?, trailing: List<CommentNode>?) = copy(leadingComments = leading, trailingComments = trailing)
}

/** The grammar's `{ previous, value }` chains; `null` is the empty chain. */
private class Chain(val previous: Chain?, val value: AstNode)

private fun flatten(chain: Chain?): List<AstNode> {
    val out = ArrayList<AstNode>()
    var c = chain
    while (c != null) {
        out.add(c.value)
        c = c.previous
    }
    out.reverse()
    return out
}

// ---------------------------------------------------------------- grammar

private sealed interface Sym
private data class NonTerminal(val name: String) : Sym
private data class TokenSym(val type: TokenType) : Sym
private data class LiteralSym(val text: String) : Sym

private class GrammarRule(val name: String, val symbols: List<Sym>, val postprocess: ((List<Any?>) -> Any?)?)

private fun kw(t: SqlToken) = KeywordNode(t.type, t.text, t.raw)
private fun dt(t: SqlToken) = DataTypeNode(t.text, t.raw)

@Suppress("UNCHECKED_CAST")
private fun comments(x: Any?): List<CommentNode> = x as List<CommentNode>

@Suppress("UNCHECKED_CAST")
private fun nodes(x: Any?): List<AstNode> = x as List<AstNode>

@Suppress("UNCHECKED_CAST")
private fun list(x: Any?): List<Any?> = x as List<Any?>

private fun first(d: List<Any?>): Any? = d[0]
private fun firstOfFirst(d: List<Any?>): Any? = list(d[0])[0]
private fun append(d: List<Any?>): Any? = list(d[0]) + listOf(d[1])

private val GRAMMAR: List<GrammarRule> = buildGrammar()

private fun buildGrammar(): List<GrammarRule> {
    val rules = ArrayList<GrammarRule>()
    fun r(name: String, vararg symbols: Any, post: ((List<Any?>) -> Any?)? = null) {
        val syms = symbols.map {
            when (it) {
                is String -> NonTerminal(it)
                is TokenType -> TokenSym(it)
                is LiteralSym -> it
                else -> error("bad symbol")
            }
        }
        rules.add(GrammarRule(name, syms, post))
    }
    fun lit(s: String) = LiteralSym(s)

    r("main\$ebnf\$1")
    r("main\$ebnf\$1", "main\$ebnf\$1", "statement", post = ::append)
    r("main", "main\$ebnf\$1") { d ->
        val list = list(d[0]).map { it as StatementNode }
        val last = list.lastOrNull()
        if (last != null && !last.hasSemicolon) (if (last.children.isNotEmpty()) list else list.dropLast(1)) else list
    }
    r("statement\$subexpression\$1", TokenType.DELIMITER)
    r("statement\$subexpression\$1", TokenType.EOF)
    r("statement", "expressions_or_clauses", "statement\$subexpression\$1") { d ->
        val token = list(d[1])[0] as SqlToken
        StatementNode(flatten(d[0] as Chain?), token.type == TokenType.DELIMITER)
    }
    r("expressions_or_clauses", "expression_list", post = ::first)
    r("expressions_or_clauses", "expressions_or_clauses", "clause") { d -> Chain(d[0] as Chain?, d[1] as AstNode) }
    r("expression_list") { null }
    r("expression_list", "expression_list", "free_form_sql") { d -> Chain(d[0] as Chain?, d[1] as AstNode) }
    r("clause\$subexpression\$1", "limit_clause")
    r("clause\$subexpression\$1", "select_clause")
    r("clause\$subexpression\$1", "other_clause")
    r("clause\$subexpression\$1", "set_operation")
    r("clause", "clause\$subexpression\$1", post = ::firstOfFirst)
    r("limit_clause\$ebnf\$1\$subexpression\$1\$ebnf\$1", "free_form_sql")
    r("limit_clause\$ebnf\$1\$subexpression\$1\$ebnf\$1", "limit_clause\$ebnf\$1\$subexpression\$1\$ebnf\$1", "free_form_sql", post = ::append)
    r("limit_clause\$ebnf\$1\$subexpression\$1", TokenType.COMMA, "limit_clause\$ebnf\$1\$subexpression\$1\$ebnf\$1")
    r("limit_clause\$ebnf\$1", "limit_clause\$ebnf\$1\$subexpression\$1", post = ::first)
    r("limit_clause\$ebnf\$1") { null }
    r("limit_clause", TokenType.LIMIT, "_", "expression_chain_", "limit_clause\$ebnf\$1") { d ->
        val limitKw = kw(d[0] as SqlToken).withComments(trailing = comments(d[1]))
        val chain = nodes(d[2])
        val extra = d[3]
        if (extra == null) LimitClauseNode(limitKw, count = chain, offset = null) else LimitClauseNode(limitKw, count = nodes(list(extra)[1]), offset = chain)
    }
    r("select_clause\$subexpression\$1", "all_columns_asterisk", "expression_list")
    r("select_clause\$subexpression\$1", "asteriskless_free_form_sql", "expression_list")
    r("select_clause", TokenType.RESERVED_SELECT, "select_clause\$subexpression\$1") { d ->
        val sub = list(d[1])
        ClauseNode(ClauseKind.CLAUSE, kw(d[0] as SqlToken), listOf(sub[0] as AstNode) + flatten(sub[1] as Chain?))
    }
    r("select_clause", TokenType.RESERVED_SELECT) { d -> ClauseNode(ClauseKind.CLAUSE, kw(d[0] as SqlToken), emptyList()) }
    r("all_columns_asterisk", TokenType.ASTERISK) { AllColumnsAsteriskNode() }
    r("other_clause", TokenType.RESERVED_CLAUSE, "expression_list") { d -> ClauseNode(ClauseKind.CLAUSE, kw(d[0] as SqlToken), flatten(d[1] as Chain?)) }
    r("set_operation", TokenType.RESERVED_SET_OPERATION, "expression_list") { d -> ClauseNode(ClauseKind.SET_OPERATION, kw(d[0] as SqlToken), flatten(d[1] as Chain?)) }
    r("expression_chain_\$ebnf\$1", "expression_with_comments_")
    r("expression_chain_\$ebnf\$1", "expression_chain_\$ebnf\$1", "expression_with_comments_", post = ::append)
    r("expression_chain_", "expression_chain_\$ebnf\$1", post = ::first)
    r("expression_chain\$ebnf\$1")
    r("expression_chain\$ebnf\$1", "expression_chain\$ebnf\$1", "_expression_with_comments", post = ::append)
    r("expression_chain", "expression", "expression_chain\$ebnf\$1") { d -> listOf(d[0]) + list(d[1]) }
    r("andless_expression_chain\$ebnf\$1")
    r("andless_expression_chain\$ebnf\$1", "andless_expression_chain\$ebnf\$1", "_andless_expression_with_comments", post = ::append)
    r("andless_expression_chain", "andless_expression", "andless_expression_chain\$ebnf\$1") { d -> listOf(d[0]) + list(d[1]) }
    r("expression_with_comments_", "expression", "_") { d -> (d[0] as AstNode).withComments(trailing = comments(d[1])) }
    r("_expression_with_comments", "_", "expression") { d -> (d[1] as AstNode).withComments(leading = comments(d[0])) }
    r("_andless_expression_with_comments", "_", "andless_expression") { d -> (d[1] as AstNode).withComments(leading = comments(d[0])) }
    r("free_form_sql\$subexpression\$1", "asteriskless_free_form_sql")
    r("free_form_sql\$subexpression\$1", "asterisk")
    r("free_form_sql", "free_form_sql\$subexpression\$1", post = ::firstOfFirst)
    r("asteriskless_free_form_sql\$subexpression\$1", "asteriskless_andless_expression")
    r("asteriskless_free_form_sql\$subexpression\$1", "logic_operator")
    r("asteriskless_free_form_sql\$subexpression\$1", "comma")
    r("asteriskless_free_form_sql\$subexpression\$1", "comment")
    r("asteriskless_free_form_sql\$subexpression\$1", "other_keyword")
    r("asteriskless_free_form_sql", "asteriskless_free_form_sql\$subexpression\$1", post = ::firstOfFirst)
    r("expression\$subexpression\$1", "andless_expression")
    r("expression\$subexpression\$1", "logic_operator")
    r("expression", "expression\$subexpression\$1", post = ::firstOfFirst)
    r("andless_expression\$subexpression\$1", "asteriskless_andless_expression")
    r("andless_expression\$subexpression\$1", "asterisk")
    r("andless_expression", "andless_expression\$subexpression\$1", post = ::firstOfFirst)
    r("asteriskless_andless_expression\$subexpression\$1", "atomic_expression")
    r("asteriskless_andless_expression\$subexpression\$1", "between_predicate")
    r("asteriskless_andless_expression\$subexpression\$1", "case_expression")
    r("asteriskless_andless_expression", "asteriskless_andless_expression\$subexpression\$1", post = ::firstOfFirst)
    for (alt in listOf("array_subscript", "function_call", "property_access", "parenthesis", "curly_braces", "square_brackets", "operator", "identifier", "parameter", "literal", "data_type", "keyword")) {
        r("atomic_expression\$subexpression\$1", alt)
    }
    r("atomic_expression", "atomic_expression\$subexpression\$1", post = ::firstOfFirst)
    r("array_subscript", TokenType.ARRAY_IDENTIFIER, "_", "square_brackets") { d ->
        val t = d[0] as SqlToken
        ArraySubscriptNode(LeafNode(LeafKind.IDENTIFIER, t.text).withComments(trailing = comments(d[1])), d[2] as ParenthesisNode)
    }
    r("array_subscript", TokenType.ARRAY_KEYWORD, "_", "square_brackets") { d ->
        ArraySubscriptNode(kw(d[0] as SqlToken).withComments(trailing = comments(d[1])), d[2] as ParenthesisNode)
    }
    r("function_call", TokenType.RESERVED_FUNCTION_NAME, "_", "parenthesis") { d ->
        FunctionCallNode(kw(d[0] as SqlToken).withComments(trailing = comments(d[1])), d[2] as ParenthesisNode)
    }
    r("parenthesis", lit("("), "expressions_or_clauses", lit(")")) { d -> ParenthesisNode(flatten(d[1] as Chain?), "(", ")") }
    r("curly_braces", lit("{"), "expression_list", lit("}")) { d -> ParenthesisNode(flatten(d[1] as Chain?), "{", "}") }
    r("square_brackets", lit("["), "expression_list", lit("]")) { d -> ParenthesisNode(flatten(d[1] as Chain?), "[", "]") }
    r("property_access\$subexpression\$1", "identifier")
    r("property_access\$subexpression\$1", "array_subscript")
    r("property_access\$subexpression\$1", "all_columns_asterisk")
    r("property_access\$subexpression\$1", "parameter")
    r("property_access", "atomic_expression", "_", TokenType.PROPERTY_ACCESS_OPERATOR, "_", "property_access\$subexpression\$1") { d ->
        PropertyAccessNode(
            (d[0] as AstNode).withComments(trailing = comments(d[1])),
            (d[2] as SqlToken).text,
            (list(d[4])[0] as AstNode).withComments(leading = comments(d[3])),
        )
    }
    r("between_predicate", TokenType.BETWEEN, "_", "andless_expression_chain", "_", TokenType.AND, "_", "andless_expression") { d ->
        var expr1 = nodes(d[2])
        val leading = comments(d[1])
        val trailing = comments(d[3])
        if (leading.isNotEmpty()) expr1 = listOf(expr1[0].withComments(leading = leading)) + expr1.drop(1)
        if (trailing.isNotEmpty()) expr1 = expr1.dropLast(1) + expr1.last().withComments(trailing = trailing)
        BetweenPredicateNode(kw(d[0] as SqlToken), expr1, kw(d[4] as SqlToken), listOf((d[6] as AstNode).withComments(leading = comments(d[5]))))
    }
    r("case_expression\$ebnf\$1", "expression_chain_", post = ::first)
    r("case_expression\$ebnf\$1") { null }
    r("case_expression\$ebnf\$2")
    r("case_expression\$ebnf\$2", "case_expression\$ebnf\$2", "case_clause", post = ::append)
    r("case_expression", TokenType.CASE, "_", "case_expression\$ebnf\$1", "case_expression\$ebnf\$2", TokenType.END) { d ->
        CaseExpressionNode(
            kw(d[0] as SqlToken).withComments(trailing = comments(d[1])),
            kw(d[4] as SqlToken),
            (d[2] as List<*>?)?.let { nodes(it) } ?: emptyList(),
            nodes(d[3]),
        )
    }
    r("case_clause", TokenType.WHEN, "_", "expression_chain_", TokenType.THEN, "_", "expression_chain_") { d ->
        CaseWhenNode(
            kw(d[0] as SqlToken).withComments(trailing = comments(d[1])),
            kw(d[3] as SqlToken).withComments(trailing = comments(d[4])),
            nodes(d[2]),
            nodes(d[5]),
        )
    }
    r("case_clause", TokenType.ELSE, "_", "expression_chain_") { d ->
        CaseElseNode(kw(d[0] as SqlToken).withComments(trailing = comments(d[1])), nodes(d[2]))
    }
    r("comma\$subexpression\$1", TokenType.COMMA)
    r("comma", "comma\$subexpression\$1") { LeafNode(LeafKind.COMMA, ",") }
    r("asterisk\$subexpression\$1", TokenType.ASTERISK)
    r("asterisk", "asterisk\$subexpression\$1") { d -> LeafNode(LeafKind.OPERATOR, (list(d[0])[0] as SqlToken).text) }
    r("operator\$subexpression\$1", TokenType.OPERATOR)
    r("operator", "operator\$subexpression\$1") { d -> LeafNode(LeafKind.OPERATOR, (list(d[0])[0] as SqlToken).text) }
    r("identifier\$subexpression\$1", TokenType.IDENTIFIER)
    r("identifier\$subexpression\$1", TokenType.QUOTED_IDENTIFIER)
    r("identifier\$subexpression\$1", TokenType.VARIABLE)
    r("identifier", "identifier\$subexpression\$1") { d ->
        val t = list(d[0])[0] as SqlToken
        LeafNode(if (t.type == TokenType.IDENTIFIER) LeafKind.IDENTIFIER else LeafKind.QUOTED_IDENTIFIER, t.text)
    }
    for (type in listOf(TokenType.NAMED_PARAMETER, TokenType.QUOTED_PARAMETER, TokenType.NUMBERED_PARAMETER, TokenType.POSITIONAL_PARAMETER, TokenType.CUSTOM_PARAMETER)) {
        r("parameter\$subexpression\$1", type)
    }
    r("parameter", "parameter\$subexpression\$1") { d ->
        val t = list(d[0])[0] as SqlToken
        LeafNode(LeafKind.PARAMETER, t.text, t.key)
    }
    r("literal\$subexpression\$1", TokenType.NUMBER)
    r("literal\$subexpression\$1", TokenType.STRING)
    r("literal", "literal\$subexpression\$1") { d -> LeafNode(LeafKind.LITERAL, (list(d[0])[0] as SqlToken).text) }
    r("keyword\$subexpression\$1", TokenType.RESERVED_KEYWORD)
    r("keyword\$subexpression\$1", TokenType.RESERVED_KEYWORD_PHRASE)
    r("keyword\$subexpression\$1", TokenType.RESERVED_JOIN)
    r("keyword", "keyword\$subexpression\$1") { d -> kw(list(d[0])[0] as SqlToken) }
    r("data_type\$subexpression\$1", TokenType.RESERVED_DATA_TYPE)
    r("data_type\$subexpression\$1", TokenType.RESERVED_DATA_TYPE_PHRASE)
    r("data_type", "data_type\$subexpression\$1") { d -> dt(list(d[0])[0] as SqlToken) }
    r("data_type", TokenType.RESERVED_PARAMETERIZED_DATA_TYPE, "_", "parenthesis") { d ->
        ParameterizedDataTypeNode(dt(d[0] as SqlToken).withComments(trailing = comments(d[1])), d[2] as ParenthesisNode)
    }
    r("logic_operator\$subexpression\$1", TokenType.AND)
    r("logic_operator\$subexpression\$1", TokenType.OR)
    r("logic_operator\$subexpression\$1", TokenType.XOR)
    r("logic_operator", "logic_operator\$subexpression\$1") { d -> kw(list(d[0])[0] as SqlToken) }
    r("other_keyword\$subexpression\$1", TokenType.WHEN)
    r("other_keyword\$subexpression\$1", TokenType.THEN)
    r("other_keyword\$subexpression\$1", TokenType.ELSE)
    r("other_keyword\$subexpression\$1", TokenType.END)
    r("other_keyword", "other_keyword\$subexpression\$1") { d -> kw(list(d[0])[0] as SqlToken) }
    r("_\$ebnf\$1")
    r("_\$ebnf\$1", "_\$ebnf\$1", "comment", post = ::append)
    r("_", "_\$ebnf\$1") { d -> d[0] }
    r("comment", TokenType.LINE_COMMENT) { d -> (d[0] as SqlToken).let { CommentNode(CommentKind.LINE, it.text, it.precedingWhitespace) } }
    r("comment", TokenType.BLOCK_COMMENT) { d -> (d[0] as SqlToken).let { CommentNode(CommentKind.BLOCK, it.text, it.precedingWhitespace) } }
    r("comment", TokenType.DISABLE_COMMENT) { d -> (d[0] as SqlToken).let { CommentNode(CommentKind.DISABLE, it.text, it.precedingWhitespace) } }
    return rules
}

// ---------------------------------------------------------------- nearley

private class State(val rule: GrammarRule, val dot: Int, val reference: Int, val wantedBy: MutableList<State>) {
    val isComplete = dot == rule.symbols.size
    var data: Any? = emptyList<Any?>()
    var left: State? = null
    var rightData: Any? = null

    fun nextState(childData: Any?): State {
        val s = State(rule, dot + 1, reference, wantedBy)
        s.left = this
        s.rightData = childData
        if (s.isComplete) s.data = s.build()
        return s
    }

    private fun build(): List<Any?> {
        val out = ArrayList<Any?>()
        var t: State = this
        do {
            out.add(t.rightData)
            t = t.left!!
        } while (t.left != null)
        out.reverse()
        return out
    }

    fun finish() {
        val post = rule.postprocess
        if (post != null) data = post(data as List<Any?>)
    }
}

private class Column(private val byName: Map<String, List<GrammarRule>>, val index: Int) {
    val states = ArrayList<State>()
    val wants = HashMap<String, MutableList<State>>()
    val scannable = ArrayList<State>()
    val completed = HashMap<String, MutableList<State>>()

    fun process() {
        var w = 0
        while (w < states.size) {
            val state = states[w]
            if (state.isComplete) {
                state.finish()
                val wantedBy = state.wantedBy
                for (i in wantedBy.indices.reversed()) complete(wantedBy[i], state)
                if (state.reference == index) completed.getOrPut(state.rule.name) { ArrayList() }.add(state)
            } else {
                val exp = state.rule.symbols[state.dot]
                if (exp !is NonTerminal) {
                    scannable.add(state)
                } else {
                    val wanted = wants[exp.name]
                    if (wanted != null) {
                        wanted.add(state)
                        completed[exp.name]?.let { done -> for (left in done.toList()) complete(state, left) }
                    } else {
                        wants[exp.name] = arrayListOf(state)
                        predict(exp.name)
                    }
                }
            }
            w++
        }
    }

    fun predict(exp: String) {
        val wanted = wants[exp]!!
        for (rule in byName[exp].orEmpty()) states.add(State(rule, 0, index, wanted))
    }

    private fun complete(left: State, right: State) {
        states.add(left.nextState(right.data))
    }
}

/** Runs the Earley parse over [tokens] (ending with the EOF token) and returns the statements. */
internal fun parseSql(tokens: List<SqlToken>, input: String): List<StatementNode> {
    val byName = GRAMMAR.groupBy { it.name }
    var column = Column(byName, 0)
    column.wants["main"] = ArrayList()
    column.predict("main")
    column.process()
    for (token in tokens) {
        val next = Column(byName, column.index + 1)
        for (i in column.scannable.indices.reversed()) {
            val state = column.scannable[i]
            val matches = when (val sym = state.rule.symbols[state.dot]) {
                is TokenSym -> sym.type == token.type
                is LiteralSym -> sym.text == token.text
                is NonTerminal -> false
            }
            if (matches) next.states.add(state.nextState(token))
        }
        next.process()
        if (next.states.isEmpty()) {
            var line = 1
            var lastBreak = -1
            for (k in 0 until minOf(token.start, input.length)) {
                if (input[k] == '\n') {
                    line++
                    lastBreak = k
                }
            }
            throw SqlParseError("Parse error at token: ${token.text} at line $line column ${token.start - lastBreak}")
        }
        column = next
    }
    val results = column.states.filter { it.rule.name == "main" && it.isComplete && it.reference == 0 }.map { it.data }
    if (results.size == 1) {
        @Suppress("UNCHECKED_CAST")
        return results[0] as List<StatementNode>
    }
    if (results.isEmpty()) throw SqlParseError("Parse error: Invalid SQL")
    throw SqlParseError("Parse error: Ambiguous grammar")
}
