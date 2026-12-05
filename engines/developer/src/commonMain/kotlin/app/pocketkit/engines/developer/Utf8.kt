package app.pocketkit.engines.developer

/**
 * UTF-8 the way browsers do it, identical on JVM and iOS. (Kotlin's own `encodeToByteArray` turns a
 * lone surrogate into `?` on the JVM; browsers write U+FFFD.)
 */
internal object Utf8 {
    private const val REPLACEMENT = 0xFFFD

    /** `new TextEncoder().encode(text)`: lone surrogates become U+FFFD. */
    fun encode(text: String): ByteArray {
        val out = ByteSink(text.length + 16)
        forEachCodePoint(text) { cp, _, _ ->
            appendCodePoint(out, if (cp in 0xD800..0xDFFF) REPLACEMENT else cp)
        }
        return out.toByteArray()
    }

    fun appendCodePoint(out: ByteSink, cp: Int) {
        when {
            cp < 0x80 -> out.add(cp)
            cp < 0x800 -> {
                out.add(0xC0 or (cp shr 6))
                out.add(0x80 or (cp and 0x3F))
            }
            cp < 0x10000 -> {
                out.add(0xE0 or (cp shr 12))
                out.add(0x80 or ((cp shr 6) and 0x3F))
                out.add(0x80 or (cp and 0x3F))
            }
            else -> {
                out.add(0xF0 or (cp shr 18))
                out.add(0x80 or ((cp shr 12) and 0x3F))
                out.add(0x80 or ((cp shr 6) and 0x3F))
                out.add(0x80 or (cp and 0x3F))
            }
        }
    }

    /** `new TextDecoder("utf-8", { fatal: true }).decode(bytes)`, or null where it would throw. Drops one leading BOM. */
    fun decodeStrict(bytes: ByteArray): String? = decode(bytes, fatal = true, stripBom = true)

    /** WHATWG "UTF-8 decode without BOM": bad sequences become U+FFFD, a BOM is kept. Used by URL query parsing. */
    fun decodeLossyKeepBom(bytes: ByteArray): String = decode(bytes, fatal = false, stripBom = false)!!

    /** The WHATWG UTF-8 decoder (Encoding Standard), so replacement characters land where browsers put them. */
    private fun decode(bytes: ByteArray, fatal: Boolean, stripBom: Boolean): String? {
        val sb = StringBuilder(bytes.size)
        var i = 0
        if (stripBom && bytes.size >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xEF && (bytes[1].toInt() and 0xFF) == 0xBB && (bytes[2].toInt() and 0xFF) == 0xBF
        ) {
            i = 3
        }
        var codePoint = 0
        var bytesSeen = 0
        var bytesNeeded = 0
        var lower = 0x80
        var upper = 0xBF
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            if (bytesNeeded == 0) {
                when (b) {
                    in 0x00..0x7F -> sb.append(b.toChar())
                    in 0xC2..0xDF -> {
                        bytesNeeded = 1
                        codePoint = b and 0x1F
                    }
                    in 0xE0..0xEF -> {
                        if (b == 0xE0) lower = 0xA0
                        if (b == 0xED) upper = 0x9F
                        bytesNeeded = 2
                        codePoint = b and 0x0F
                    }
                    in 0xF0..0xF4 -> {
                        if (b == 0xF0) lower = 0x90
                        if (b == 0xF4) upper = 0x8F
                        bytesNeeded = 3
                        codePoint = b and 0x07
                    }
                    else -> {
                        if (fatal) return null
                        sb.append(REPLACEMENT.toChar())
                    }
                }
                i++
                continue
            }
            if (b !in lower..upper) {
                codePoint = 0
                bytesNeeded = 0
                bytesSeen = 0
                lower = 0x80
                upper = 0xBF
                if (fatal) return null
                sb.append(REPLACEMENT.toChar())
                continue // Reprocess this byte.
            }
            lower = 0x80
            upper = 0xBF
            codePoint = (codePoint shl 6) or (b and 0x3F)
            bytesSeen++
            if (bytesSeen == bytesNeeded) {
                sb.appendCodePointJs(codePoint)
                codePoint = 0
                bytesNeeded = 0
                bytesSeen = 0
            }
            i++
        }
        if (bytesNeeded != 0) {
            if (fatal) return null
            sb.append(REPLACEMENT.toChar())
        }
        return sb.toString()
    }
}

/** A growable byte buffer without boxing. */
internal class ByteSink(initialCapacity: Int = 64) {
    private var data = ByteArray(maxOf(initialCapacity, 16))
    var size = 0
        private set

    fun add(b: Int) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = b.toByte()
    }

    operator fun get(index: Int): Int = data[index].toInt() and 0xFF

    fun toByteArray(): ByteArray = data.copyOf(size)
}
