package app.pocketkit.engines.data.formatters

/**
 * Turns the parser's events into values, as the library's composer does with JSON_SCHEMA:
 * scalars resolve to null, booleans, numbers or strings; mappings become plain objects whose keys are
 * `String(key)`; anchors and aliases share the same value.
 */
internal class YamlComposer(private val source: String, private val events: List<YamlEvent>) {
    private var position = 0
    private val documents = ArrayList<JsValue>()
    private val frames = ArrayList<Frame>()
    private val anchors = HashMap<String, Anchor>()
    private var tagHandlers: Map<String, String> = emptyMap()

    private class Anchor(var value: JsValue)

    private class Frame(val kind: Int, val value: JsValue?, val anchor: Anchor?) {
        var docValue: JsValue? = null
        var key: JsValue? = null
        var keyPosition = 0
        var hasKey = false
    }

    private fun fail(reason: String): Nothing = throw YamlException.at(source, position, reason)

    fun compose(): List<JsValue> {
        for (event in events) {
            position = when {
                event.tagStart != -1 -> event.tagStart
                event.anchorStart != -1 -> event.anchorStart
                event.valueStart != -1 -> event.valueStart
                event.type == EV_SEQUENCE || event.type == EV_MAPPING -> event.start
                else -> 0
            }
            when (event.type) {
                EV_DOCUMENT -> {
                    anchors.clear()
                    tagHandlers = event.directives.filterIsInstance<YamlDirective.Tag>().associate { it.handle to it.prefix }
                    frames.add(Frame(EV_DOCUMENT, null, null))
                }
                EV_SCALAR -> {
                    val value = scalarValue(event)
                    if (event.anchorStart != -1) anchors[source.substring(event.anchorStart, event.anchorEnd)] = Anchor(value)
                    add(value)
                }
                EV_SEQUENCE -> {
                    val tag = collectionTag(event, TAG_SEQ)
                    if (tag != TAG_SEQ) fail("unknown sequence tag !<$tag>")
                    val value = JsArray()
                    frames.add(Frame(EV_SEQUENCE, value, registerAnchor(event, value)))
                }
                EV_MAPPING -> {
                    val tag = collectionTag(event, TAG_MAP)
                    if (tag != TAG_MAP) fail("unknown mapping tag !<$tag>")
                    val value = JsObject()
                    frames.add(Frame(EV_MAPPING, value, registerAnchor(event, value)))
                }
                EV_ALIAS -> {
                    val name = source.substring(event.anchorStart, event.anchorEnd)
                    val anchor = anchors[name] ?: fail("unidentified alias \"$name\"")
                    add(anchor.value)
                }
                EV_END -> {
                    val frame = frames.removeAt(frames.size - 1)
                    if (frame.kind == EV_MAPPING && frame.hasKey) {
                        position = frame.keyPosition
                        fail("incomplete mapping pair in event stream")
                    }
                    if (frame.kind == EV_DOCUMENT) {
                        documents.add(frame.docValue ?: JsNull)
                    } else {
                        add(frame.value!!)
                    }
                }
            }
        }
        return documents
    }

    private fun registerAnchor(event: YamlEvent, value: JsValue): Anchor? {
        if (event.anchorStart == -1) return null
        val anchor = Anchor(value)
        anchors[source.substring(event.anchorStart, event.anchorEnd)] = anchor
        return anchor
    }

    private fun collectionTag(event: YamlEvent, default: String): String {
        val raw = if (event.tagStart == -1) "" else source.substring(event.tagStart, event.tagEnd)
        return if (raw == "" || raw == "!") default else resolveTagName(raw)
    }

    /** `em`: expands a tag shorthand with the document's handles. */
    private fun resolveTagName(raw: String): String {
        if (raw.startsWith("!<") && raw.endsWith(">")) return decodeUriComponent(raw.substring(2, raw.length - 1))
        val bang = raw.indexOf('!', 1)
        val handle = if (bang == -1) "!" else raw.substring(0, bang + 1)
        val prefix = tagHandlers[handle] ?: when (handle) {
            "!" -> "!"
            "!!" -> "tag:yaml.org,2002:"
            else -> handle
        }
        return decodeUriComponent(prefix) + decodeUriComponent(raw.substring(handle.length))
    }

    private fun scalarText(event: YamlEvent): String {
        if (event.valueStart == -1) return ""
        val from = event.valueStart
        val to = event.valueEnd
        if (event.fast) return source.substring(from, to)
        return when (event.style) {
            STYLE_SINGLE -> YamlScalarText.singleQuoted(source, from, to)
            STYLE_DOUBLE -> YamlScalarText.doubleQuoted(source, from, to)
            STYLE_LITERAL -> YamlScalarText.block(source, from, to, event.indent, event.chomping, folded = false)
            STYLE_FOLDED -> YamlScalarText.block(source, from, to, event.indent, event.chomping, folded = true)
            else -> YamlScalarText.plain(source, from, to)
        }
    }

    private fun scalarValue(event: YamlEvent): JsValue {
        val text = scalarText(event)
        val raw = if (event.tagStart == -1) "" else source.substring(event.tagStart, event.tagEnd)
        if (raw != "") {
            if (raw == "!") return JsString(text)
            val tag = resolveTagName(raw)
            val resolved: JsValue? = when (tag) {
                TAG_STR -> JsString(text)
                TAG_NULL -> JsonSchemaResolver.resolveNull(text, explicit = true)
                TAG_BOOL -> JsonSchemaResolver.resolveBool(text)
                TAG_INT -> JsonSchemaResolver.resolveInt(text, explicit = true)
                TAG_FLOAT -> JsonSchemaResolver.resolveFloat(text, explicit = true)
                TAG_MAP, TAG_SEQ -> {
                    if (text != "") fail("cannot resolve a node with !<$tag> explicit tag")
                    return if (tag == TAG_MAP) JsObject() else JsArray()
                }
                else -> fail("unknown scalar tag !<$tag>")
            }
            return resolved ?: fail("cannot resolve a node with !<$tag> explicit tag")
        }
        return if (event.style == STYLE_PLAIN) JsonSchemaResolver.resolvePlain(text) else JsString(text)
    }

    private fun add(value: JsValue) {
        val frame = frames[frames.size - 1]
        when (frame.kind) {
            EV_DOCUMENT -> frame.docValue = value
            EV_SEQUENCE -> (frame.value as JsArray).items.add(value)
            else -> {
                if (frame.hasKey) {
                    val key = frame.key!!
                    frame.key = null
                    frame.hasKey = false
                    position = frame.keyPosition
                    val obj = frame.value as JsObject
                    val isComplex = key is JsArray || key is JsObject
                    if (!isComplex && obj.containsKey(key.jsString())) fail("duplicated mapping key")
                    if (isComplex) fail("object-based map does not support complex keys")
                    obj[key.jsString()] = value
                } else {
                    frame.key = value
                    frame.keyPosition = position
                    frame.hasKey = true
                }
            }
        }
    }
}

/** `decodeURIComponent`, throwing like JavaScript ("URI malformed") on bad escapes. */
internal fun decodeUriComponent(s: String): String {
    if (s.indexOf('%') < 0) return s
    val out = StringBuilder()
    var i = 0
    fun hexByte(at: Int): Int {
        if (at + 2 >= s.length) throw YamlPlainError("URI malformed")
        val h = hexValue(s[at + 1].code)
        val l = hexValue(s[at + 2].code)
        if (s[at] != '%' || h < 0 || l < 0) throw YamlPlainError("URI malformed")
        return h * 16 + l
    }
    while (i < s.length) {
        val c = s[i]
        if (c != '%') {
            out.append(c)
            i++
            continue
        }
        val b0 = hexByte(i)
        i += 3
        if (b0 < 0x80) {
            out.append(b0.toChar())
            continue
        }
        val count = when {
            b0 and 0xE0 == 0xC0 -> 1
            b0 and 0xF0 == 0xE0 -> 2
            b0 and 0xF8 == 0xF0 -> 3
            else -> throw YamlPlainError("URI malformed")
        }
        var cp = b0 and (0x3F shr count)
        repeat(count) {
            if (i >= s.length || s[i] != '%') throw YamlPlainError("URI malformed")
            val b = hexByte(i)
            if (b and 0xC0 != 0x80) throw YamlPlainError("URI malformed")
            cp = (cp shl 6) or (b and 0x3F)
            i += 3
        }
        val min = when (count) {
            1 -> 0x80
            2 -> 0x800
            else -> 0x10000
        }
        if (cp < min || cp > 0x10FFFF || cp in 0xD800..0xDFFF) throw YamlPlainError("URI malformed")
        if (cp >= 0x10000) {
            out.append((((cp - 0x10000) shr 10) + 0xD800).toChar())
            out.append((((cp - 0x10000) and 0x3FF) + 0xDC00).toChar())
        } else {
            out.append(cp.toChar())
        }
    }
    return out.toString()
}
