package app.pocketkit.engines.data.formatters

/**
 * A YAML problem with the library's wording. [line] and [column] are 0-based, as in the library's `mark`.
 */
class YamlException(val reason: String, val line: Int, val column: Int) : Exception(reason) {
    companion object {
        /** The library's `throwAt`: counts `\n`, `\r\n` and `\r` as line breaks. */
        fun at(buffer: String, position: Int, reason: String): YamlException {
            var line = 0
            var lineStart = 0
            var i = 0
            while (i < position && i < buffer.length) {
                val c = buffer[i]
                if (c == '\n') {
                    line++
                    lineStart = i + 1
                } else if (c == '\r') {
                    line++
                    if (i + 1 < buffer.length && buffer[i + 1] == '\n') i++
                    lineStart = i + 1
                }
                i++
            }
            return YamlException(reason, line, position - lineStart)
        }
    }
}

/** A failure outside YAML syntax (the library throws a plain Error), for example a malformed `%` escape in a tag. */
class YamlPlainError(message: String) : Exception(message)

/**
 * The `loadAll(text, null, { schema: JSON_SCHEMA })` of the YAML library the site bundles
 * (module 121639: an event parser, then a composer that resolves scalars with the JSON schema).
 * Ported step by step so documents, values and error messages match.
 */
object YamlLoader {

    fun loadAll(source: String): List<JsValue> {
        val events = YamlEventParser(source).parseStream()
        return YamlComposer(source, events).compose()
    }
}

// ---------------------------------------------------------------- events

internal const val EV_DOCUMENT = 1
internal const val EV_SEQUENCE = 2
internal const val EV_MAPPING = 3
internal const val EV_SCALAR = 4
internal const val EV_ALIAS = 5
internal const val EV_END = 6

internal const val STYLE_PLAIN = 1
internal const val STYLE_SINGLE = 2
internal const val STYLE_DOUBLE = 3
internal const val STYLE_LITERAL = 4
internal const val STYLE_FOLDED = 5

internal const val CHOMP_CLIP = 1
internal const val CHOMP_STRIP = 2
internal const val CHOMP_KEEP = 3

internal class YamlEvent(
    val type: Int,
    val start: Int = -1,
    val anchorStart: Int = -1,
    val anchorEnd: Int = -1,
    val tagStart: Int = -1,
    val tagEnd: Int = -1,
    val style: Int = 0,
    val valueStart: Int = -1,
    val valueEnd: Int = -1,
    val chomping: Int = CHOMP_CLIP,
    val indent: Int = -1,
    val fast: Boolean = false,
    val directives: List<YamlDirective> = emptyList(),
) {
    var explicitEnd = false
}

internal sealed interface YamlDirective {
    data class Version(val version: String) : YamlDirective
    data class Tag(val handle: String, val prefix: String) : YamlDirective
}

private class Props {
    var anchorStart = -1
    var anchorEnd = -1
    var tagStart = -1
    var tagEnd = -1
}

private class Snapshot(
    val position: Int,
    val line: Int,
    val lineStart: Int,
    val lineIndent: Int,
    val firstTabInLine: Int,
    val eventsLength: Int,
)

private const val CONTEXT_FLOW_IN = 1
private const val CONTEXT_FLOW_OUT = 2
private const val CONTEXT_BLOCK_IN = 3
private const val CONTEXT_BLOCK_OUT = 4

// ---------------------------------------------------------------- character classes

private fun isEol(c: Int) = c == 10 || c == 13
private fun isWhite(c: Int) = c == 9 || c == 32
private fun isWsOrEol(c: Int) = isWhite(c) || isEol(c)
private fun isWsOrEolOrEof(c: Int) = c == 0 || isWsOrEol(c)
private fun isFlowIndicator(c: Int) = c == 44 || c == 91 || c == 93 || c == 123 || c == 125

/** `/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F-\x84\x86-\x9F￾￿]|lone surrogate/`. */
internal fun hasNonPrintable(s: String, from: Int, to: Int): Boolean {
    var i = from
    while (i < to) {
        val c = s[i].code
        if (c <= 0x08 || c == 0x0B || c == 0x0C || (c in 0x0E..0x1F) || (c in 0x7F..0x84) || (c in 0x86..0x9F) || c == 0xFFFE || c == 0xFFFF) return true
        if (c in 0xD800..0xDBFF) {
            if (i + 1 < to && s[i + 1].code in 0xDC00..0xDFFF) {
                i += 2
                continue
            }
            return true
        }
        if (c in 0xDC00..0xDFFF) return true
        i++
    }
    return false
}

private fun isUriChar(c: Char, verbatim: Boolean): Boolean {
    if (c in '0'..'9' || c in 'A'..'Z' || c in 'a'..'z') return true
    val extra = if (verbatim) "-#;/?:@&=+$,_.!~*'()[]" else "-#;/?:@&=+$.~*'()_"
    return c in extra
}

private fun isHexChar(c: Char) = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'

/** Matches `(?:%[0-9A-Fa-f]{2}|<uri char>)*` over all of [s] from [from]. */
private fun matchesUri(s: String, from: Int, verbatim: Boolean): Boolean {
    var i = from
    while (i < s.length) {
        if (s[i] == '%' && i + 2 < s.length && isHexChar(s[i + 1]) && isHexChar(s[i + 2])) {
            i += 3
        } else if (isUriChar(s[i], verbatim)) {
            i++
        } else {
            return false
        }
    }
    return true
}

/** `/^(?:!|!!|![0-9A-Za-z-]+!)$/`. */
private fun isTagHandle(s: String): Boolean {
    if (s == "!" || s == "!!") return true
    if (s.length < 3 || s[0] != '!' || s[s.length - 1] != '!') return false
    for (i in 1 until s.length - 1) {
        val c = s[i]
        if (!(c in '0'..'9' || c in 'A'..'Z' || c in 'a'..'z' || c == '-')) return false
    }
    return true
}

/** `/^(?:!(?:eN)*|eE(?:eN)*)$/`: the prefix argument of a %TAG directive. */
private fun isTagPrefix(s: String): Boolean {
    if (s.isEmpty()) return false
    if (s[0] == '!') return matchesUri(s, 1, verbatim = true)
    val first = if (s[0] == '%') 3 else 1
    if (s[0] == '%') {
        if (s.length < 3 || !isHexChar(s[1]) || !isHexChar(s[2])) return false
    } else if (!isUriChar(s[0], verbatim = false)) {
        return false
    }
    return matchesUri(s, first, verbatim = true)
}

// ---------------------------------------------------------------- parser

internal class YamlEventParser(private val source: String) {
    private val input = source + "\u0000"
    private val length = source.length
    private var position = 0
    private var line = 0
    private var lineStart = 0
    private var lineIndent = 0
    private var firstTabInLine = -1
    private var depth = 0
    private val maxDepth = 100
    private var directives: MutableList<YamlDirective> = ArrayList()
    private var tagHandlers: MutableMap<String, String> = HashMap()
    private val events = ArrayList<YamlEvent>()

    private fun ch(i: Int): Int = if (i in input.indices) input[i].code else -1

    private fun fail(reason: String): Nothing = throw YamlException.at(source, position, reason)

    private fun snapshot() = Snapshot(position, line, lineStart, lineIndent, firstTabInLine, events.size)

    private fun restore(s: Snapshot) {
        position = s.position
        line = s.line
        lineStart = s.lineStart
        lineIndent = s.lineIndent
        firstTabInLine = s.firstTabInLine
        while (events.size > s.eventsLength) events.removeAt(events.size - 1)
    }

    private fun pushSequenceStart(start: Int, p: Props, style: Int) {
        events.add(YamlEvent(EV_SEQUENCE, start = start, anchorStart = p.anchorStart, anchorEnd = p.anchorEnd, tagStart = p.tagStart, tagEnd = p.tagEnd, style = style))
    }

    private fun pushMappingStart(start: Int, p: Props, style: Int) {
        events.add(YamlEvent(EV_MAPPING, start = start, anchorStart = p.anchorStart, anchorEnd = p.anchorEnd, tagStart = p.tagStart, tagEnd = p.tagEnd, style = style))
    }

    /** `eP`: inserts a flow mapping start where a single-pair mapping began inside a flow sequence. */
    private fun insertMappingStart(at: Snapshot) {
        events.add(at.eventsLength, YamlEvent(EV_MAPPING, start = at.position, style = 2))
    }

    private fun pushScalar(
        valueStart: Int,
        valueEnd: Int,
        p: Props?,
        style: Int,
        chomping: Int = CHOMP_CLIP,
        indent: Int = -1,
        fast: Boolean = false,
    ) {
        events.add(
            YamlEvent(
                EV_SCALAR,
                valueStart = valueStart,
                valueEnd = valueEnd,
                anchorStart = p?.anchorStart ?: -1,
                anchorEnd = p?.anchorEnd ?: -1,
                tagStart = p?.tagStart ?: -1,
                tagEnd = p?.tagEnd ?: -1,
                style = style,
                chomping = chomping,
                indent = indent,
                fast = fast,
            ),
        )
    }

    private fun pushEnd() {
        events.add(YamlEvent(EV_END))
    }

    private fun pushEmptyScalar() = pushScalar(-1, -1, null, STYLE_PLAIN)

    private fun readLineBreak() {
        if (ch(position) == 10) {
            position++
        } else {
            position++
            if (ch(position) == 10) position++
        }
        line++
        lineStart = position
        lineIndent = 0
        firstTabInLine = -1
    }

    /** `eX`: skips spaces, comments (when allowed) and line breaks; returns the number of line breaks. */
    private fun skipSeparationSpace(allowComments: Boolean): Int {
        var breaks = 0
        var c = ch(position)
        var precededBySpace = position == lineStart || isWsOrEol(ch(position - 1))
        while (c != 0) {
            while (isWhite(c)) {
                precededBySpace = true
                if (c == 9 && firstTabInLine == -1) firstTabInLine = position
                c = ch(++position)
            }
            if (allowComments && precededBySpace && c == 35) {
                do {
                    c = ch(++position)
                } while (!isEol(c) && c != 0)
            }
            if (!isEol(c)) break
            readLineBreak()
            breaks++
            precededBySpace = true
            c = ch(position)
            while (c == 32) {
                lineIndent++
                c = ch(++position)
            }
        }
        return breaks
    }

    /** `e0`: a `---` or `...` marker followed by a space, a break or the end. */
    private fun testDocumentSeparator(at: Int = position): Boolean {
        val c = ch(at)
        if ((c == 45 || c == 46) && c == ch(at + 1) && c == ch(at + 2)) {
            val next = ch(at + 3)
            return next == 0 || isWsOrEol(next)
        }
        return false
    }

    private fun skipBom() {
        if (position == lineStart && ch(position) == 0xFEFF) {
            position++
            lineStart = position
        }
    }

    /** `e2`: at the start of a line, does a document boundary begin here? */
    private fun atDocumentBoundary(): Boolean {
        if (position != lineStart) return false
        if (testDocumentSeparator()) return true
        if (ch(position) != 0xFEFF) return false
        val saved = snapshot()
        skipBom()
        skipSeparationSpace(true)
        val c = ch(position)
        val result = position == lineStart && (c == 37 || (c == 45 && testDocumentSeparator()))
        restore(saved)
        return result
    }

    private fun skipToEol() {
        var c = ch(position)
        while (c != 0 && !isEol(c)) c = ch(++position)
    }

    private fun checkPrintable(from: Int, to: Int) {
        if (hasNonPrintable(input, from, to)) fail("the stream contains non-printable characters")
    }

    /** `e4`. */
    private fun skipFlowLineBreak(indent: Int) {
        skipSeparationSpace(false)
        if (lineIndent < indent) fail("deficient indentation")
    }

    /** `e5`. */
    private fun skipFlowSpace(indent: Int) {
        val before = line
        skipSeparationSpace(true)
        if ((line > before && lineIndent < indent) || (firstTabInLine != -1 && lineIndent < indent)) fail("deficient indentation")
    }

    // ------------------------------------------------------------ stream and documents

    fun parseStream(): List<YamlEvent> {
        val nul = source.indexOf('\u0000')
        if (nul != -1) throw YamlException.at(source, nul, "null byte is not allowed in input")
        while (position < length) {
            skipBom()
            skipSeparationSpace(true)
            if (position >= length) break
            val before = position
            readDocument()
            if (position == before) fail("can not read a document")
        }
        return events
    }

    private fun readDirective(): Boolean {
        if (lineIndent > 0 || ch(position) != 37) return false
        position++
        val nameStart = position
        while (ch(position) != 0 && !isWsOrEol(ch(position))) position++
        val name = input.substring(nameStart, position)
        val args = ArrayList<String>()
        if (name.isEmpty()) fail("directive name must not be less than one character in length")
        while (ch(position) != 0 && !isEol(ch(position))) {
            while (isWhite(ch(position))) position++
            if (ch(position) == 35 || isEol(ch(position)) || ch(position) == 0) break
            val argStart = position
            while (ch(position) != 0 && !isWsOrEol(ch(position))) position++
            args.add(input.substring(argStart, position))
        }
        if (isEol(ch(position))) readLineBreak()
        if (name == "YAML") {
            if (directives.any { it is YamlDirective.Version }) fail("duplication of %YAML directive")
            if (args.size != 1) fail("YAML directive accepts exactly one argument")
            val match = Regex("([0-9]+)\\.([0-9]+)").matchEntire(args[0]) ?: fail("ill-formed argument of the YAML directive")
            if (match.groupValues[1].trimStart('0').ifEmpty { "0" } != "1") fail("unacceptable YAML version of the document")
            directives.add(YamlDirective.Version(args[0]))
        } else if (name == "TAG") {
            if (args.size != 2) fail("TAG directive accepts exactly two arguments")
            val (handle, prefix) = args
            if (!isTagHandle(handle)) fail("ill-formed tag handle (first argument) of the TAG directive")
            if (tagHandlers.containsKey(handle)) fail("there is a previously declared suffix for \"$handle\" tag handle")
            if (!isTagPrefix(prefix)) fail("ill-formed tag prefix (second argument) of the TAG directive")
            tagHandlers[handle] = prefix
            directives.add(YamlDirective.Tag(handle, prefix))
        }
        return true
    }

    private fun readDocument() {
        directives = ArrayList()
        tagHandlers = HashMap()
        var hasDirectives = false
        skipSeparationSpace(true)
        while (readDirective()) {
            hasDirectives = true
            skipSeparationSpace(true)
        }
        var explicitStart = false
        var explicitEnd = false
        var startsOnNewLine = true
        if (lineIndent == 0 && ch(position) == 45 && ch(position + 1) == 45 && ch(position + 2) == 45 && isWsOrEolOrEof(ch(position + 3))) {
            explicitStart = true
            val before = line
            position += 3
            skipSeparationSpace(true)
            startsOnNewLine = line > before
        } else if (hasDirectives) {
            fail("directives end mark is expected")
        }
        val documentIndex = events.size
        if (!explicitStart && position == lineStart && ch(position) == 46 && testDocumentSeparator()) {
            position += 3
            skipSeparationSpace(true)
            return
        }
        events.add(YamlEvent(EV_DOCUMENT, start = -1, directives = directives.toList()))
        if (!composeNode(lineIndent - 1, CONTEXT_BLOCK_OUT, false, startsOnNewLine, startsOnNewLine)) pushEmptyScalar()
        skipSeparationSpace(true)
        if (position == lineStart && testDocumentSeparator()) {
            explicitEnd = ch(position) == 46
            if (explicitEnd) {
                val before = line
                position += 3
                skipSeparationSpace(true)
                if (line == before && position < length) fail("end of the stream or a document separator is expected")
            }
        }
        val documentEvent = events.getOrNull(documentIndex)
        if (documentEvent?.type == EV_DOCUMENT) documentEvent.explicitEnd = explicitEnd
        pushEnd()
        if (!explicitEnd && position < length && !atDocumentBoundary()) fail("end of the stream or a document separator is expected")
    }

    // ------------------------------------------------------------ nodes

    /** `e8`. */
    private fun readBlockSequence(nodeIndent: Int, p: Props): Boolean {
        if (firstTabInLine != -1 || ch(position) != 45 || !isWsOrEolOrEof(ch(position + 1))) return false
        pushSequenceStart(position, p, 1)
        while (ch(position) == 45 && isWsOrEolOrEof(ch(position + 1))) {
            if (firstTabInLine != -1) {
                position = firstTabInLine
                fail("tab characters must not be used in indentation")
            }
            val entryLine = line
            position++
            val hadBreak = skipSeparationSpace(true) > 0
            if (firstTabInLine != -1 && ch(position) == 45 && isWsOrEolOrEof(ch(position + 1))) fail("bad indentation of a sequence entry")
            if (hadBreak && lineIndent <= nodeIndent) pushEmptyScalar() else composeNode(nodeIndent, CONTEXT_BLOCK_IN, false, true)
            skipSeparationSpace(true)
            if (lineIndent < nodeIndent || position >= length) break
            if (lineIndent > nodeIndent) fail("bad indentation of a sequence entry")
            if (line == entryLine && ch(position) == 45 && isWsOrEolOrEof(ch(position + 1))) fail("bad indentation of a sequence entry")
        }
        pushEnd()
        return true
    }

    /** `e6`. */
    private fun readBlockMapping(nodeIndent: Int, flowIndent: Int, p: Props): Boolean {
        var atExplicitKey = false
        var detected = false
        var started = false
        var allowCompact = false
        if (firstTabInLine != -1) return false
        var c = ch(position)
        while (c != 0) {
            if (!atExplicitKey && firstTabInLine != -1) {
                position = firstTabInLine
                fail("tab characters must not be used in indentation")
            }
            val following = ch(position + 1)
            val entryLine = line
            if ((c == 63 || c == 58) && isWsOrEolOrEof(following)) {
                if (!started) {
                    pushMappingStart(position, p, 1)
                    started = true
                }
                if (c == 63) {
                    if (atExplicitKey) pushEmptyScalar()
                    detected = true
                    atExplicitKey = true
                } else {
                    if (!atExplicitKey) {
                        pushEmptyScalar()
                        detected = true
                    }
                    atExplicitKey = false
                }
                position += 1
                allowCompact = true
            } else {
                if (atExplicitKey) {
                    pushEmptyScalar()
                    atExplicitKey = false
                }
                val keyStart = snapshot()
                if (!composeNode(flowIndent, CONTEXT_FLOW_OUT, false, true)) break
                if (line == entryLine) {
                    c = ch(position)
                    while (isWhite(c)) c = ch(++position)
                    if (c == 58) {
                        c = ch(++position)
                        if (!isWsOrEolOrEof(c)) fail("a whitespace character is expected after the key-value separator within a block mapping")
                        if (!started) {
                            restore(keyStart)
                            pushMappingStart(keyStart.position, p, 1)
                            started = true
                            composeNode(flowIndent, CONTEXT_FLOW_OUT, false, true)
                            c = ch(position)
                            while (isWhite(c)) c = ch(++position)
                            position++
                        }
                        detected = true
                        atExplicitKey = false
                        allowCompact = false
                    } else if (detected) {
                        fail("expected ':' after a mapping key")
                    } else {
                        if (p.anchorStart != -1 || p.tagStart != -1) {
                            restore(keyStart)
                            return false
                        }
                        return true
                    }
                } else if (detected) {
                    fail("can not read a block mapping entry; a multiline key may not be an implicit key")
                } else {
                    if (p.anchorStart != -1 || p.tagStart != -1) {
                        restore(keyStart)
                        return false
                    }
                    return true
                }
            }
            if (composeNode(nodeIndent, CONTEXT_BLOCK_OUT, true, allowCompact)) allowCompact = false
            if (!atExplicitKey && allowCompact) {
                pushEmptyScalar()
                allowCompact = false
            }
            skipSeparationSpace(true)
            c = ch(position)
            if ((line == entryLine || lineIndent > nodeIndent) && c != 0) {
                fail("bad indentation of a mapping entry")
            } else if (lineIndent < nodeIndent) {
                break
            }
        }
        if (!detected) return false
        if (atExplicitKey) pushEmptyScalar()
        if (started) pushEnd()
        return true
    }

    private fun readTagProperty(p: Props, inFlow: Boolean): Boolean {
        if (ch(position) != 33) return false
        if (p.tagStart != -1) fail("duplication of a tag property")
        val start = position
        var verbatim = false
        var named = false
        var handle = "!"
        var c = ch(++position)
        if (c == 60) {
            verbatim = true
            c = ch(++position)
        } else if (c == 33) {
            named = true
            handle = "!!"
            c = ch(++position)
        }
        var nameStart = position
        val tagName: String
        if (verbatim) {
            while (c != 0 && c != 62) c = ch(++position)
            if (c != 62) fail("unexpected end of the stream within a verbatim tag")
            tagName = input.substring(nameStart, position)
            position++
        } else {
            while (c != 0 && !isWsOrEol(c) && !(inFlow && isFlowIndicator(c))) {
                if (c == 33) {
                    if (named) {
                        fail("tag suffix cannot contain exclamation marks")
                    } else {
                        handle = input.substring(nameStart - 1, position + 1)
                        if (!isTagHandle(handle)) fail("named tag handle cannot contain such characters")
                        named = true
                        nameStart = position + 1
                    }
                }
                c = ch(++position)
            }
            tagName = input.substring(nameStart, position)
            if (tagName.any { it == ',' || it == '[' || it == ']' || it == '{' || it == '}' }) fail("tag suffix cannot contain flow indicator characters")
        }
        if (tagName.isNotEmpty()) {
            val ok = if (verbatim) matchesUri(tagName, 0, verbatim = true) else matchesUri(tagName, 0, verbatim = false)
            if (!ok) fail("tag name cannot contain such characters: $tagName")
        }
        if (!verbatim && handle != "!" && handle != "!!" && !tagHandlers.containsKey(handle)) fail("undeclared tag handle \"$handle\"")
        p.tagStart = start
        p.tagEnd = position
        return true
    }

    private fun readAnchorProperty(p: Props): Boolean {
        if (ch(position) != 38) return false
        if (p.anchorStart != -1) fail("duplication of an anchor property")
        position++
        val start = position
        while (ch(position) != 0 && !isWsOrEol(ch(position)) && !isFlowIndicator(ch(position))) position++
        if (position == start) fail("name of an anchor node must contain at least one character")
        p.anchorStart = start
        p.anchorEnd = position
        return true
    }

    private fun readFlowCollection(indent: Int, p: Props): Boolean {
        val c0 = ch(position)
        val isMapping = c0 == 123
        val start = position
        var readNext = true
        if (c0 != 91 && c0 != 123) return false
        val terminator = if (isMapping) 125 else 93
        if (isMapping) pushMappingStart(start, p, 2) else pushSequenceStart(start, p, 2)
        position++
        while (ch(position) != 0) {
            skipFlowSpace(indent)
            var c = ch(position)
            if (c == terminator) {
                position++
                pushEnd()
                return true
            }
            if (readNext) {
                if (c == 44) fail("expected the node content, but found ','")
            } else {
                fail("missed comma between flow collection entries")
            }
            var isPair = false
            var isExplicitPair = false
            if (c == 63 && isWsOrEol(ch(position + 1))) {
                isPair = true
                isExplicitPair = true
                position += 1
                skipFlowSpace(indent)
            }
            val entryLine = line
            val entryStart = snapshot()
            val hasKey = composeNode(indent, CONTEXT_FLOW_IN, false, true)
            skipFlowSpace(indent)
            c = ch(position)
            if ((isMapping || isExplicitPair || line == entryLine) && c == 58) {
                isPair = true
                position++
                skipFlowSpace(indent)
                if (!isMapping) insertMappingStart(entryStart)
                if (!hasKey) pushEmptyScalar()
                if (!composeNode(indent, CONTEXT_FLOW_IN, false, true)) pushEmptyScalar()
                skipFlowSpace(indent)
                if (!isMapping) pushEnd()
            } else if (isMapping && isPair) {
                if (!hasKey) pushEmptyScalar()
                pushEmptyScalar()
            } else if (isMapping) {
                pushEmptyScalar()
            } else if (isPair) {
                insertMappingStart(entryStart)
                if (!hasKey) pushEmptyScalar()
                pushEmptyScalar()
                pushEnd()
            }
            c = ch(position)
            if (c == 44) {
                readNext = true
                position++
            } else {
                readNext = false
            }
        }
        fail("unexpected end of the stream within a flow collection")
    }

    private fun readBlockScalar(indent: Int, p: Props): Boolean {
        val indicator = ch(position)
        var chomping = CHOMP_CLIP
        var explicitIndent = -1
        var detectedIndent = false
        if (indicator != 124 && indicator != 62) return false
        position++
        while (ch(position) != 0) {
            val c = ch(position)
            val digit = if (c in 48..57) c - 48 else -1
            if (c == 43 || c == 45) {
                if (chomping != CHOMP_CLIP) fail("repeat of a chomping mode identifier")
                chomping = if (c == 43) CHOMP_KEEP else CHOMP_STRIP
                position++
            } else if (digit >= 0) {
                if (digit == 0) fail("bad explicit indentation width of a block scalar; it cannot be less than one")
                if (detectedIndent) fail("repeat of an indentation width identifier")
                explicitIndent = indent + digit - 1
                detectedIndent = true
                position++
            } else {
                break
            }
        }
        var hadSpace = false
        while (isWhite(ch(position))) {
            hadSpace = true
            position++
        }
        if (hadSpace && ch(position) == 35) skipToEol()
        if (isEol(ch(position))) readLineBreak() else if (ch(position) != 0) fail("a line break is expected")
        var textIndent = if (detectedIndent) explicitIndent else -1
        var emptyIndent = 0
        val valueStart = position
        var valueEnd = position
        while (ch(position) != 0) {
            val lineBegin = position
            var spaces = 0
            while (ch(lineBegin + spaces) == 32) spaces++
            val c = ch(lineBegin + spaces)
            if (c == 0) {
                if (textIndent >= 0) {
                    if (spaces > textIndent) valueEnd = lineBegin + spaces
                } else if (spaces > 0) {
                    valueEnd = lineBegin + spaces
                }
                break
            }
            if (atDocumentBoundary()) break
            if (!detectedIndent && textIndent == -1 && isEol(c)) emptyIndent = maxOf(emptyIndent, spaces)
            if (!detectedIndent && textIndent == -1 && !isEol(c)) {
                if (c == 9 && spaces < indent) {
                    position = lineBegin + spaces
                    fail("tab characters must not be used in indentation")
                }
                if (spaces < emptyIndent) {
                    position = lineBegin + spaces
                    fail("bad indentation of a mapping entry")
                }
            }
            if (textIndent == -1 && c != 0 && !isEol(c) && spaces < indent) {
                lineIndent = spaces
                position = lineBegin + spaces
                break
            }
            if (!detectedIndent && c != 0 && !isEol(c) && textIndent == -1) textIndent = spaces
            val minIndent = if (textIndent == -1) indent + 1 else textIndent
            if (c != 0 && !isEol(c) && spaces < minIndent) {
                lineIndent = spaces
                position = lineBegin + spaces
                break
            }
            skipToEol()
            valueEnd = position
            if (isEol(ch(position))) {
                readLineBreak()
                valueEnd = position
            }
        }
        checkPrintable(valueStart, valueEnd)
        pushScalar(valueStart, valueEnd, p, if (indicator == 124) STYLE_LITERAL else STYLE_FOLDED, chomping, textIndent)
        return true
    }

    private fun readSingleQuoted(indent: Int, p: Props): Boolean {
        if (ch(position) != 39) return false
        position++
        val start = position
        var fast = true
        while (ch(position) != 0) {
            val c = ch(position)
            if (c == 39) {
                if (ch(position + 1) == 39) {
                    fast = false
                    position += 2
                    continue
                }
                val end = position
                position++
                pushScalar(start, end, p, STYLE_SINGLE, CHOMP_CLIP, -1, fast)
                return true
            }
            if (isEol(c)) {
                fast = false
                skipFlowLineBreak(indent)
            } else if (position == lineStart && testDocumentSeparator()) {
                fail("unexpected end of the document within a single quoted scalar")
            } else if (c != 9 && c < 32) {
                fail("expected valid JSON character")
            } else {
                position++
            }
        }
        fail("unexpected end of the stream within a single quoted scalar")
    }

    private fun readDoubleQuoted(indent: Int, p: Props): Boolean {
        if (ch(position) != 34) return false
        position++
        val start = position
        var fast = true
        while (ch(position) != 0) {
            val c = ch(position)
            if (c == 34) {
                val end = position
                position++
                pushScalar(start, end, p, STYLE_DOUBLE, CHOMP_CLIP, -1, fast)
                return true
            }
            if (c == 92) {
                fast = false
                val e = ch(++position)
                if (isEol(e)) {
                    skipFlowLineBreak(indent)
                } else if (e == 48 || e == 97 || e == 98 || e == 116 || e == 9 || e == 110 || e == 118 || e == 102 || e == 114 ||
                    e == 101 || e == 32 || e == 34 || e == 47 || e == 92 || e == 78 || e == 95 || e == 76 || e == 80
                ) {
                    position++
                } else {
                    var digits = when (e) {
                        120 -> 2
                        117 -> 4
                        85 -> 8
                        else -> 0
                    }
                    if (digits == 0) fail("unknown escape sequence")
                    while (digits-- > 0) {
                        position++
                        if (hexValue(ch(position)) < 0) fail("expected hexadecimal character")
                    }
                    position++
                }
            } else if (isEol(c)) {
                fast = false
                skipFlowLineBreak(indent)
            } else if (position == lineStart && testDocumentSeparator()) {
                fail("unexpected end of the document within a double quoted scalar")
            } else if (c != 9 && c < 32) {
                fail("expected valid JSON character")
            } else {
                position++
            }
        }
        fail("unexpected end of the stream within a double quoted scalar")
    }

    private fun readAlias(p: Props): Boolean {
        if (ch(position) != 42) return false
        if (p.anchorStart != -1 || p.tagStart != -1) fail("alias node should not have any properties")
        position++
        val start = position
        while (ch(position) != 0 && !isWsOrEol(ch(position)) && !isFlowIndicator(ch(position))) position++
        if (position == start) fail("name of an alias node must contain at least one character")
        events.add(YamlEvent(EV_ALIAS, anchorStart = start, anchorEnd = position))
        return true
    }

    private fun canStartPlain(context: Int): Boolean {
        val c = ch(position)
        val inFlow = context == CONTEXT_FLOW_IN
        if (c == 0 || isWsOrEol(c) || c == 35 || c == 38 || c == 42 || c == 33 || c == 124 || c == 62 || c == 39 || c == 34 ||
            c == 37 || c == 64 || c == 96 || (inFlow && isFlowIndicator(c))
        ) return false
        if (c == 63 || c == 45) {
            val next = ch(position + 1)
            if (isWsOrEolOrEof(next) || (inFlow && isFlowIndicator(next))) return false
        }
        return true
    }

    private fun readPlainScalar(indent: Int, context: Int, p: Props): Boolean {
        if (!canStartPlain(context)) return false
        val start = position
        var end = position
        var c = ch(position)
        val inFlow = context == CONTEXT_FLOW_IN
        var multiline = false
        while (c != 0 && !atDocumentBoundary()) {
            if (c == 58) {
                val next = ch(position + 1)
                if (isWsOrEolOrEof(next) || (inFlow && isFlowIndicator(next))) break
            } else if (c == 35) {
                if (isWsOrEol(ch(position - 1))) break
            } else if (inFlow && isFlowIndicator(c)) {
                break
            } else if (isEol(c)) {
                val savedPosition = position
                val savedLine = line
                val savedLineStart = lineStart
                val savedIndent = lineIndent
                skipSeparationSpace(false)
                if (lineIndent >= indent) {
                    multiline = true
                    c = ch(position)
                    continue
                }
                position = savedPosition
                line = savedLine
                lineStart = savedLineStart
                lineIndent = savedIndent
                break
            }
            if (!isWhite(c)) end = position + 1
            c = ch(++position)
        }
        if (end == start) return false
        checkPrintable(start, end)
        pushScalar(start, end, p, STYLE_PLAIN, CHOMP_CLIP, -1, !multiline)
        return true
    }

    /** `e7`, the library's composeNode. Returns true when it produced a node or properties. */
    private fun composeNode(
        parentIndent: Int,
        nodeContext: Int,
        allowToSeek: Boolean,
        allowCompact: Boolean,
        allowBlockMappingFromProps: Boolean = true,
    ): Boolean {
        if (depth >= maxDepth) fail("nesting exceeded maxDepth ($maxDepth)")
        depth++
        var indentStatus = 1
        var atNewLine = false
        var hasContent = false
        var propsStart: Snapshot? = null
        val p = Props()
        var allowBlockStyles = nodeContext == CONTEXT_BLOCK_OUT || nodeContext == CONTEXT_BLOCK_IN
        var allowBlockCollections = allowBlockStyles
        val blockAllowedHere = allowBlockStyles
        if (allowToSeek && skipSeparationSpace(true) > 0) {
            atNewLine = true
            indentStatus = compareIndent(parentIndent)
        }
        if (indentStatus == 1) {
            while (true) {
                val c = ch(position)
                val before = snapshot()
                if (atNewLine && indentStatus != 1 && (c == 33 || c == 38)) break
                if (atNewLine && blockAllowedHere && (p.tagStart != -1 || p.anchorStart != -1) && (c == 33 || c == 38)) {
                    val probe = snapshot()
                    if (readBlockMapping(position - lineStart, parentIndent + 1, p) && events.getOrNull(probe.eventsLength)?.type == EV_MAPPING) {
                        depth--
                        return true
                    }
                    restore(probe)
                }
                if ((atNewLine && ((c == 33 && p.tagStart != -1) || (c == 38 && p.anchorStart != -1))) ||
                    (!readTagProperty(p, nodeContext == CONTEXT_FLOW_IN) && !readAnchorProperty(p))
                ) break
                if (propsStart == null) propsStart = before
                if (skipSeparationSpace(true) > 0) {
                    atNewLine = true
                    allowBlockCollections = blockAllowedHere
                    indentStatus = compareIndent(parentIndent)
                } else {
                    allowBlockCollections = false
                }
            }
        }
        if (allowBlockCollections) allowBlockCollections = atNewLine || allowCompact
        if (indentStatus == 1 || nodeContext == CONTEXT_BLOCK_OUT) {
            val flowIndent = if (nodeContext == CONTEXT_FLOW_IN || nodeContext == CONTEXT_FLOW_OUT) parentIndent else parentIndent + 1
            val blockIndent = position - lineStart
            if (indentStatus == 1) {
                if ((allowBlockCollections && (readBlockSequence(blockIndent, p) || readBlockMapping(blockIndent, flowIndent, p))) ||
                    readFlowCollection(flowIndent, p)
                ) {
                    hasContent = true
                } else {
                    val c = ch(position)
                    val start = propsStart
                    if (start != null && allowBlockMappingFromProps && blockAllowedHere && !allowBlockCollections && c != 124 && c != 62) {
                        val probe = snapshot()
                        val propsIndent = start.position - start.lineStart
                        restore(start)
                        if (readBlockMapping(propsIndent, flowIndent, Props()) && events.getOrNull(probe.eventsLength)?.type == EV_MAPPING) {
                            hasContent = true
                        } else {
                            restore(probe)
                        }
                    }
                    if (!hasContent &&
                        ((allowBlockStyles && readBlockScalar(flowIndent, p)) ||
                            readSingleQuoted(flowIndent, p) ||
                            readDoubleQuoted(flowIndent, p) ||
                            readAlias(p) ||
                            readPlainScalar(flowIndent, nodeContext, p))
                    ) {
                        hasContent = true
                    }
                }
            } else if (indentStatus == 0) {
                hasContent = allowBlockCollections && readBlockSequence(blockIndent, p)
            }
        }
        allowBlockStyles = allowBlockStyles && !hasContent
        if (!hasContent && (p.anchorStart != -1 || p.tagStart != -1 || allowBlockStyles)) {
            pushScalar(-1, -1, p, STYLE_PLAIN)
            hasContent = true
        }
        depth--
        return hasContent || p.anchorStart != -1 || p.tagStart != -1
    }

    private fun compareIndent(parentIndent: Int): Int = when {
        lineIndent > parentIndent -> 1
        lineIndent == parentIndent -> 0
        else -> -1
    }
}

internal fun hexValue(c: Int): Int {
    if (c in 48..57) return c - 48
    val lower = 32 or c
    return if (lower in 97..102) lower - 97 + 10 else -1
}

// ---------------------------------------------------------------- scalar text

internal object YamlScalarText {

    /** `ep`: skips breaks and blanks, counting the breaks. */
    private fun skipBreaks(s: String, from: Int, to: Int): Pair<Int, Int> {
        var i = from
        var breaks = 0
        while (i < to) {
            val c = s[i]
            if (c == '\n') {
                breaks++
                i++
            } else if (c == '\r') {
                breaks++
                i++
                if (i < s.length && s[i] == '\n') i++
            } else if (c == ' ' || c == '\t') {
                i++
            } else {
                break
            }
        }
        return i to breaks
    }

    /** `ef`: one break folds to a space; more keep all but one. */
    private fun foldBreaks(breaks: Int): String = if (breaks == 1) " " else "\n".repeat(breaks - 1)

    fun plain(s: String, from: Int, to: Int): String {
        val out = StringBuilder()
        var i = from
        var segment = from
        var lastNonBlank = from
        while (i < to) {
            val c = s[i]
            if (c == '\n' || c == '\r') {
                out.append(s, segment, lastNonBlank)
                val (next, breaks) = skipBreaks(s, i, to)
                out.append(foldBreaks(breaks))
                i = next
                segment = next
                lastNonBlank = next
            } else {
                i++
                if (c != ' ' && c != '\t') lastNonBlank = i
            }
        }
        out.append(s, segment, lastNonBlank)
        return out.toString()
    }

    fun singleQuoted(s: String, from: Int, to: Int): String {
        val out = StringBuilder()
        var i = from
        var segment = from
        var lastNonBlank = from
        while (i < to) {
            val c = s[i]
            if (c == '\'') {
                out.append(s, segment, i).append('\'')
                i += 2
                segment = i
                lastNonBlank = i
            } else if (c == '\n' || c == '\r') {
                out.append(s, segment, lastNonBlank)
                val (next, breaks) = skipBreaks(s, i, to)
                out.append(foldBreaks(breaks))
                i = next
                segment = next
                lastNonBlank = next
            } else {
                i++
                if (c != ' ' && c != '\t') lastNonBlank = i
            }
        }
        out.append(s, segment, to)
        return out.toString()
    }

    private fun simpleEscape(c: Int): String? = when (c) {
        48 -> "\u0000"
        97 -> "\u0007"
        98 -> "\b"
        116, 9 -> "\t"
        110 -> "\n"
        118 -> "\u000B"
        102 -> "\u000C"
        114 -> "\r"
        101 -> "\u001B"
        32 -> " "
        34 -> "\""
        47 -> "/"
        92 -> "\\"
        78 -> "\u0085"
        95 -> " "
        76 -> " "
        80 -> " "
        else -> null
    }

    fun doubleQuoted(s: String, from: Int, to: Int): String {
        val out = StringBuilder()
        var i = from
        var segment = from
        var lastNonBlank = from
        while (i < to) {
            val c = s[i].code
            if (c == 92) {
                out.append(s, segment, i)
                i++
                val e = if (i < s.length) s[i].code else -1
                if (e == 10 || e == 13) {
                    i = skipBreaks(s, i, to).first
                } else {
                    val simple = simpleEscape(e)
                    if (e in 0..255 && simple != null) {
                        out.append(simple)
                        i++
                    } else {
                        var digits = when (e) {
                            120 -> 2
                            117 -> 4
                            else -> 8
                        }
                        var value = 0
                        while (digits > 0) {
                            i++
                            val h = s[i].code
                            value = (value shl 4) + (if (h in 48..57) h - 48 else (32 or h) - 97 + 10)
                            digits--
                        }
                        if (value <= 0xFFFF) {
                            out.append(value.toChar())
                        } else {
                            out.append((((value - 0x10000) shr 10) + 0xD800).toChar())
                            out.append((((value - 0x10000) and 1023) + 0xDC00).toChar())
                        }
                        i++
                    }
                }
                segment = i
                lastNonBlank = i
            } else if (c == 10 || c == 13) {
                out.append(s, segment, lastNonBlank)
                val (next, breaks) = skipBreaks(s, i, to)
                out.append(foldBreaks(breaks))
                i = next
                segment = next
                lastNonBlank = next
            } else {
                i++
                if (c != 32 && c != 9) lastNonBlank = i
            }
        }
        out.append(s, segment, to)
        return out.toString()
    }

    /** `ed`: literal (folded = false) and folded block scalar content. */
    fun block(source: String, from: Int, to: Int, indent: Int, chomping: Int, folded: Boolean): String {
        val strip = if (indent < 0) 0 else indent
        val text = source.substring(from, to).replace("\r\n", "\n").replace('\r', '\n')
        val lines = if (text.isEmpty()) emptyList() else (if (text.endsWith("\n")) text.dropLast(1) else text).split("\n")
        val out = StringBuilder()
        var hasContent = false
        var emptyLines = 0
        var moreIndented = false
        for (lineText in lines) {
            var spaces = 0
            while (spaces < strip && spaces < lineText.length && lineText[spaces] == ' ') spaces++
            if (indent < 0 || spaces >= lineText.length) {
                emptyLines++
                continue
            }
            val content = if (strip < lineText.length) lineText.substring(strip) else ""
            val first = content.firstOrNull()?.code ?: -1
            if (folded) {
                if (first == 32 || first == 9) {
                    moreIndented = true
                    out.append("\n".repeat(if (hasContent) 1 + emptyLines else emptyLines))
                } else if (moreIndented) {
                    moreIndented = false
                    out.append("\n".repeat(emptyLines + 1))
                } else if (emptyLines == 0) {
                    if (hasContent) out.append(' ')
                } else {
                    out.append("\n".repeat(emptyLines))
                }
            } else {
                out.append("\n".repeat(if (hasContent) 1 + emptyLines else emptyLines))
            }
            out.append(content)
            hasContent = true
            emptyLines = 0
        }
        if (chomping == CHOMP_KEEP) {
            out.append("\n".repeat(if (hasContent) 1 + emptyLines else emptyLines))
        } else if (chomping != CHOMP_STRIP && hasContent) {
            out.append('\n')
        }
        return out.toString()
    }
}
