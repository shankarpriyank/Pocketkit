package app.pocketkit.engines.data.formatters

import app.pocketkit.engine.JsNumbers

/** A JSON syntax problem with the site's wording. Line and column are 1-based; offset is in UTF-16 units. */
class JsonSyntaxError(val message: String, val offset: Int, val line: Int, val column: Int)

sealed interface JsonParseResult {
    data class Ok(val value: JsValue) : JsonParseResult
    data class Failed(val error: JsonSyntaxError) : JsonParseResult
}

/**
 * The site's `parseJson`: `JSON.parse` (after dropping a leading BOM), and when that fails, a second
 * scan that explains the first problem in plain words. Both passes are iterative, so very deep
 * documents never overflow the stack. Valid documents of any depth parse (as `JSON.parse` allows);
 * the "Nesting is too deep." check only shapes the message for invalid ones, as on the site.
 */
object SiteJson {

    fun parse(text: String, stripBom: Boolean = true): JsonParseResult {
        val first = Scanner(text, depthLimit = Int.MAX_VALUE, stripBom = stripBom)
        return try {
            JsonParseResult.Ok(first.parseDocument())
        } catch (_: ScanFailure) {
            val second = Scanner(text, depthLimit = 10_000, stripBom = stripBom)
            try {
                second.parseDocument()
                // JSON.parse failed but the friendly scan found nothing: the site falls back to line 1, column 1.
                JsonParseResult.Failed(JsonSyntaxError("Invalid JSON", 0, 1, 1))
            } catch (failure: ScanFailure) {
                val (line, column) = lineAndColumn(text, failure.offset)
                JsonParseResult.Failed(JsonSyntaxError(failure.reason, failure.offset, line, column))
            }
        }
    }

    /** The site's `parseJsonLines`: one value per non-blank line, split on `\r?\n`. */
    fun parseLines(text: String): JsonParseResult {
        val values = JsArray()
        var offset = 0
        val lines = splitLines(text)
        for ((index, line) in lines.withIndex()) {
            if (line.jsTrim().isNotEmpty()) {
                when (val result = parse(line)) {
                    is JsonParseResult.Ok -> values.items.add(result.value)
                    is JsonParseResult.Failed -> {
                        val e = result.error
                        return JsonParseResult.Failed(JsonSyntaxError(e.message, offset + e.offset, index + 1, e.column))
                    }
                }
            }
            offset += line.length + 1
        }
        return JsonParseResult.Ok(values)
    }

    /** `text.split(/\r?\n/)`. */
    internal fun splitLines(text: String): List<String> {
        val out = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            if (text[i] == '\n') {
                val end = if (i > start && text[i - 1] == '\r') i - 1 else i
                out.add(text.substring(start, end))
                start = i + 1
            }
            i++
        }
        out.add(text.substring(start))
        return out
    }

    private class ScanFailure(val reason: String, val offset: Int) : Exception(reason)

    private class Frame(val obj: JsObject?, val arr: JsArray?, val depth: Int) {
        var key: String = ""
    }

    private class Scanner(private val text: String, private val depthLimit: Int, private val stripBom: Boolean) {
        private var pos = 0
        private val len = text.length

        private fun fail(reason: String, at: Int = pos): Nothing = throw ScanFailure(reason, at)

        private fun at(i: Int): Char? = if (i < len) text[i] else null

        private fun describe(c: Char?): String = when (c) {
            null -> "end of input"
            '\n' -> "a line break"
            '\'' -> "a single quote (JSON strings require double quotes)"
            else -> "“$c”"
        }

        private fun skipWhitespace() {
            while (pos < len) {
                val c = text[pos]
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++ else break
            }
        }

        fun parseDocument(): JsValue {
            if (len > 0 && text[0] == '﻿') pos = 1
            skipWhitespace()
            if (pos >= len) fail("The input is empty.")
            val value = parseValueTree()
            skipWhitespace()
            if (pos < len) fail("Unexpected ${describe(at(pos))} after the end of the JSON value.")
            return value
        }

        private fun readKeyAndColon(frame: Frame) {
            skipWhitespace()
            val c = at(pos)
            if (c != '"') {
                if (c == '}') fail("Trailing comma before “}” is not allowed in JSON.")
                if (c != null && (c in 'A'..'Z' || c in 'a'..'z' || c == '_' || c == '$')) {
                    fail("Object keys must be double-quoted strings.")
                }
                fail("Expected a property name in double quotes, found ${describe(c)}.")
            }
            frame.key = parseString()
            skipWhitespace()
            if (at(pos) != ':') fail("Expected “:” after property name, found ${describe(at(pos))}.")
            pos++
        }

        private fun parseValueTree(): JsValue {
            val stack = ArrayList<Frame>()
            var depth = 0
            while (true) {
                // Read one value at `depth`.
                if (depth > depthLimit) fail("Nesting is too deep.")
                skipWhitespace()
                var value: JsValue
                val c = at(pos)
                when {
                    c == '{' -> {
                        pos++
                        skipWhitespace()
                        if (at(pos) == '}') {
                            pos++
                            value = JsObject()
                        } else {
                            val frame = Frame(JsObject(), null, depth)
                            stack.add(frame)
                            readKeyAndColon(frame)
                            depth = frame.depth + 1
                            continue
                        }
                    }
                    c == '[' -> {
                        pos++
                        skipWhitespace()
                        if (at(pos) == ']') {
                            pos++
                            value = JsArray()
                        } else {
                            val frame = Frame(null, JsArray(), depth)
                            stack.add(frame)
                            depth = frame.depth + 1
                            continue
                        }
                    }
                    c == '"' -> value = JsString(parseString())
                    c == '-' || (c != null && c in '0'..'9') -> value = JsNumber(parseNumber())
                    text.startsWith("true", pos) -> {
                        pos += 4
                        value = JsBool(true)
                    }
                    text.startsWith("false", pos) -> {
                        pos += 5
                        value = JsBool(false)
                    }
                    text.startsWith("null", pos) -> {
                        pos += 4
                        value = JsNull
                    }
                    else -> {
                        if (text.startsWith("undefined", pos)) fail("“undefined” is not valid JSON. Use null.")
                        if (text.startsWith("NaN", pos) || text.startsWith("Infinity", pos)) {
                            fail("NaN and Infinity are not valid JSON numbers.")
                        }
                        if (c == '\'') fail("Strings must use double quotes, not single quotes.")
                        if (c == '}' || c == ']') fail("Unexpected ${describe(c)}: a value was expected (trailing comma?).")
                        fail("Unexpected ${describe(c)}: expected a value.")
                    }
                }
                // A value is complete: hand it to its container, closing containers as they end.
                while (true) {
                    val top = stack.lastOrNull() ?: return value
                    if (top.obj != null) {
                        top.obj[top.key] = value
                        skipWhitespace()
                        when (at(pos)) {
                            ',' -> {
                                pos++
                                readKeyAndColon(top)
                                depth = top.depth + 1
                                break
                            }
                            '}' -> {
                                pos++
                                value = top.obj
                                stack.removeAt(stack.size - 1)
                            }
                            else -> fail("Expected “,” or “}” after property value, found ${describe(at(pos))}.")
                        }
                    } else {
                        val arr = top.arr!!
                        arr.items.add(value)
                        skipWhitespace()
                        when (at(pos)) {
                            ',' -> {
                                pos++
                                skipWhitespace()
                                if (at(pos) == ']') fail("Trailing comma before “]” is not allowed in JSON.")
                                depth = top.depth + 1
                                break
                            }
                            ']' -> {
                                pos++
                                value = arr
                                stack.removeAt(stack.size - 1)
                            }
                            else -> fail("Expected “,” or “]” after array element, found ${describe(at(pos))}.")
                        }
                    }
                }
            }
        }

        private fun isHex(c: Char): Boolean = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'

        private fun parseString(): String {
            val start = pos
            pos++
            val sb = StringBuilder()
            var runStart = pos
            while (pos < len) {
                val c = text[pos]
                if (c == '"') {
                    sb.append(text, runStart, pos)
                    pos++
                    return sb.toString()
                }
                if (c == '\\') {
                    sb.append(text, runStart, pos)
                    val next = at(pos + 1)
                    if (next == 'u') {
                        if (pos + 6 > len || !(pos + 2 until pos + 6).all { isHex(text[it]) }) {
                            fail("Invalid \\u escape: expected 4 hex digits.", pos)
                        }
                        sb.append(text.substring(pos + 2, pos + 6).toInt(16).toChar())
                        pos += 6
                    } else if (next != null && next in "\"\\/bfnrt") {
                        sb.append(
                            when (next) {
                                'b' -> '\b'
                                'f' -> '\u000C'
                                'n' -> '\n'
                                'r' -> '\r'
                                't' -> '\t'
                                else -> next
                            },
                        )
                        pos += 2
                    } else {
                        fail("Invalid escape sequence “\\${next ?: ""}”.", pos)
                    }
                    runStart = pos
                    continue
                }
                if (c == '\n') fail("Unterminated string: strings cannot contain raw line breaks.", pos)
                if (c.code < 32) fail("Control characters must be escaped inside strings.", pos)
                pos++
            }
            fail("Unterminated string.", start)
        }

        private fun isDigit(i: Int): Boolean = i < len && text[i] in '0'..'9'

        private fun parseNumber(): Double {
            val start = pos
            if (at(pos) == '-') pos++
            if (at(pos) == '0') {
                pos++
                if (isDigit(pos)) fail("Numbers cannot have leading zeros.", start)
            } else if (at(pos)?.let { it in '1'..'9' } == true) {
                while (isDigit(pos)) pos++
            } else {
                fail("Invalid number.", start)
            }
            if (at(pos) == '.') {
                pos++
                if (!isDigit(pos)) fail("Expected digits after the decimal point.")
                while (isDigit(pos)) pos++
            }
            if (at(pos) == 'e' || at(pos) == 'E') {
                pos++
                if (at(pos) == '+' || at(pos) == '-') pos++
                if (!isDigit(pos)) fail("Expected digits in exponent.")
                while (isDigit(pos)) pos++
            }
            return text.substring(start, pos).toDouble()
        }
    }
}

/**
 * `JSON.stringify(value, null, gap)`: the same escapes, number text and layout as JavaScript.
 * With [sortKeys], non-index keys print in UTF-16 order, which is what the site's
 * `sortKeysDeep` (`Object.keys(o).sort()` then `Object.fromEntries`) produces.
 * Iterative, so any depth prints.
 */
object JsonPrinter {

    fun stringify(value: JsValue, gap: String = "", sortKeys: Boolean = false): String {
        val sb = StringBuilder()
        write(sb, value, gap, sortKeys)
        return sb.toString()
    }

    fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\b' -> sb.append("\\b")
                c == '\u000C' -> sb.append("\\f")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c.code < 0x20 -> sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                c.isHighSurrogate() -> {
                    if (i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                        sb.append(c).append(s[i + 1])
                        i++
                    } else {
                        sb.append("\\u").append(c.code.toString(16))
                    }
                }
                c.isLowSurrogate() -> sb.append("\\u").append(c.code.toString(16))
                else -> sb.append(c)
            }
            i++
        }
        sb.append('"')
    }

    fun quote(s: String): String = StringBuilder().also { quote(it, s) }.toString()

    fun number(x: Double): String = if (x.isNaN() || x.isInfinite()) "null" else JsNumbers.jsToString(x)

    private fun orderedKeys(obj: JsObject, sortKeys: Boolean): List<String> {
        val keys = obj.keys()
        if (!sortKeys) return keys
        val indices = keys.filter(JsObject::isArrayIndex)
        val others = keys.filterNot(JsObject::isArrayIndex).sorted()
        return indices + others
    }

    private class Frame(val container: JsValue, val keys: List<String>?, val size: Int, val indent: String) {
        var index = 0
    }

    private fun write(sb: StringBuilder, root: JsValue, gap: String, sortKeys: Boolean) {
        val stack = ArrayList<Frame>()

        // Writes a value; containers with children are pushed and opened.
        fun open(value: JsValue, indent: String) {
            when (value) {
                JsNull -> sb.append("null")
                is JsBool -> sb.append(if (value.value) "true" else "false")
                is JsNumber -> sb.append(number(value.value))
                is JsString -> quote(sb, value.value)
                is JsArray -> if (value.items.isEmpty()) {
                    sb.append("[]")
                } else {
                    sb.append('[')
                    stack.add(Frame(value, null, value.items.size, indent))
                }
                is JsObject -> if (value.size == 0) {
                    sb.append("{}")
                } else {
                    sb.append('{')
                    val keys = orderedKeys(value, sortKeys)
                    stack.add(Frame(value, keys, keys.size, indent))
                }
            }
        }

        open(root, "")
        while (stack.isNotEmpty()) {
            val frame = stack[stack.size - 1]
            val inner = frame.indent + gap
            if (frame.index == frame.size) {
                stack.removeAt(stack.size - 1)
                if (gap.isNotEmpty()) sb.append('\n').append(frame.indent)
                sb.append(if (frame.keys != null) '}' else ']')
                continue
            }
            if (frame.index > 0) sb.append(',')
            if (gap.isNotEmpty()) sb.append('\n').append(inner)
            val child: JsValue
            if (frame.keys != null) {
                val key = frame.keys[frame.index]
                quote(sb, key)
                sb.append(':')
                if (gap.isNotEmpty()) sb.append(' ')
                child = (frame.container as JsObject)[key]!!
            } else {
                child = (frame.container as JsArray).items[frame.index]
            }
            frame.index++
            open(child, inner)
        }
    }
}
