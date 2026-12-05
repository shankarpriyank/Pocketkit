package app.pocketkit.engines.developer

/**
 * The parts of the WHATWG URL Standard the URL encoder needs to fill its "URL parts" and
 * "Query parameters" tables the way `new URL(text)` and `URLSearchParams` do in a browser:
 * the basic URL parser (absolute URLs only, no base, no state override), host parsing (domains,
 * IPv4 in all its spellings, IPv6, opaque hosts), path normalisation and the
 * application/x-www-form-urlencoded parser.
 *
 * Internationalised domain names use a simplified UTS #46 mapping (see [Idna]).
 */
internal class WhatwgUrl private constructor(
    val scheme: String,
    val username: String,
    val host: Host?,
    val port: Int?,
    private val pathSegments: List<String>,
    private val opaquePath: String?,
    val query: String?,
    val fragment: String?,
) {
    /** `url.protocol`. */
    val protocol: String get() = "$scheme:"

    /** `url.hostname`. */
    val hostname: String get() = host?.serialize() ?: ""

    /** `url.port`. */
    val portText: String get() = port?.toString() ?: ""

    /** `url.pathname`. */
    val pathname: String get() = opaquePath ?: pathSegments.joinToString("") { "/$it" }

    /** `url.hash`. */
    val hash: String get() = if (fragment.isNullOrEmpty()) "" else "#$fragment"

    /** `[...url.searchParams.entries()]`. */
    val searchParams: List<Pair<String, String>> get() = parseFormUrlencoded(query ?: "")

    sealed interface Host {
        fun serialize(): String

        data class Domain(val name: String) : Host {
            override fun serialize() = name
        }

        data class Opaque(val text: String) : Host {
            override fun serialize() = text
        }

        data object Empty : Host {
            override fun serialize() = ""
        }

        data class Ipv4(val address: Long) : Host {
            override fun serialize(): String =
                (3 downTo 0).joinToString(".") { ((address shr (it * 8)) and 0xFF).toString() }
        }

        class Ipv6(val pieces: IntArray) : Host {
            override fun serialize(): String = "[" + serializeIpv6(pieces) + "]"
        }
    }

    companion object {
        private val SPECIAL_SCHEMES = mapOf("ftp" to 21, "file" to null, "http" to 80, "https" to 443, "ws" to 80, "wss" to 443)

        /** `new URL(input)`, or null where it would throw. */
        fun parse(input: String): WhatwgUrl? = Parser(input).run()

        // ---- percent-encode sets ----

        private fun inC0ControlSet(c: Int) = c in 0..0x1F || c > 0x7E
        private fun inFragmentSet(c: Int) = inC0ControlSet(c) || c == ' '.code || c == '"'.code || c == '<'.code || c == '>'.code || c == '`'.code
        private fun inQuerySet(c: Int) = inC0ControlSet(c) || c == ' '.code || c == '"'.code || c == '#'.code || c == '<'.code || c == '>'.code
        private fun inSpecialQuerySet(c: Int) = inQuerySet(c) || c == '\''.code
        private fun inPathSet(c: Int) = inQuerySet(c) || c == '?'.code || c == '^'.code || c == '`'.code || c == '{'.code || c == '}'.code
        private fun inUserinfoSet(c: Int) = inPathSet(c) || c == '/'.code || c == ':'.code || c == ';'.code || c == '='.code ||
            c == '@'.code || c in '['.code..'^'.code || c == '|'.code

        private fun percentEncode(sb: StringBuilder, cp: Int, inSet: (Int) -> Boolean) {
            if (!inSet(cp)) {
                sb.appendCodePointJs(cp)
                return
            }
            val bytes = ByteSink(4)
            Utf8.appendCodePoint(bytes, cp)
            for (k in 0 until bytes.size) {
                val b = bytes[k]
                sb.append('%').append(UPPER_HEX[b shr 4]).append(UPPER_HEX[b and 0xF])
            }
        }

        private fun percentEncodeAll(cps: IntArray, inSet: (Int) -> Boolean): String {
            val sb = StringBuilder(cps.size)
            for (cp in cps) percentEncode(sb, cp, inSet)
            return sb.toString()
        }

        /** Percent-decode: `%XX` with two hex digits becomes that byte; everything else is kept. */
        internal fun percentDecode(bytes: ByteArray): ByteArray {
            val out = ByteSink(bytes.size)
            var i = 0
            while (i < bytes.size) {
                val b = bytes[i].toInt() and 0xFF
                if (b == '%'.code && i + 2 < bytes.size) {
                    val hi = hexValue((bytes[i + 1].toInt() and 0xFF).toChar())
                    val lo = hexValue((bytes[i + 2].toInt() and 0xFF).toChar())
                    if (hi >= 0 && lo >= 0) {
                        out.add(hi * 16 + lo)
                        i += 3
                        continue
                    }
                }
                out.add(b)
                i++
            }
            return out.toByteArray()
        }

        /** The application/x-www-form-urlencoded parser, as used by `URLSearchParams`. */
        fun parseFormUrlencoded(input: String): List<Pair<String, String>> {
            if (input.isEmpty()) return emptyList()
            val bytes = Utf8.encode(input)
            val result = mutableListOf<Pair<String, String>>()
            var start = 0
            while (start <= bytes.size) {
                var end = start
                while (end < bytes.size && bytes[end] != '&'.code.toByte()) end++
                if (end > start) {
                    var eq = start
                    while (eq < end && bytes[eq] != '='.code.toByte()) eq++
                    val name = bytes.copyOfRange(start, eq)
                    val value = if (eq < end) bytes.copyOfRange(eq + 1, end) else ByteArray(0)
                    result += decodeFormPart(name) to decodeFormPart(value)
                }
                start = end + 1
            }
            return result
        }

        private fun decodeFormPart(bytes: ByteArray): String {
            for (i in bytes.indices) if (bytes[i] == '+'.code.toByte()) bytes[i] = ' '.code.toByte()
            return Utf8.decodeLossyKeepBom(percentDecode(bytes))
        }

        // ---- hosts ----

        private val FORBIDDEN_HOST = setOf(0x00, 0x09, 0x0A, 0x0D, 0x20, 0x23, 0x2F, 0x3A, 0x3C, 0x3E, 0x3F, 0x40, 0x5B, 0x5C, 0x5D, 0x5E, 0x7C)
        private fun isForbiddenHost(c: Int) = c in FORBIDDEN_HOST
        private fun isForbiddenDomain(c: Int) = isForbiddenHost(c) || c in 0..0x1F || c == 0x25 || c == 0x7F

        /** The host parser. Returns null for failure. */
        private fun parseHost(input: IntArray, isOpaque: Boolean): Host? {
            if (input.isNotEmpty() && input[0] == '['.code) {
                if (input.last() != ']'.code) return null
                val pieces = parseIpv6(input.copyOfRange(1, input.size - 1)) ?: return null
                return Host.Ipv6(pieces)
            }
            if (isOpaque) {
                if (input.any(::isForbiddenHost)) return null
                return Host.Opaque(percentEncodeAll(input, ::inC0ControlSet))
            }
            val text = codePointsToString(input)
            val domain = Utf8.decodeLossyKeepBom(percentDecode(Utf8.encode(text)))
            val ascii = domainToAscii(domain) ?: return null
            if (endsInANumber(ascii)) {
                val address = parseIpv4(ascii) ?: return null
                return Host.Ipv4(address)
            }
            return Host.Domain(ascii)
        }

        private fun domainToAscii(domain: String): String? {
            val plainAscii = domain.all { it.code < 0x80 } &&
                domain.split('.').none { it.length >= 4 && it.substring(0, 4).equals("xn--", ignoreCase = true) }
            val result = if (plainAscii) asciiLowercase(domain) else Idna.toAscii(domain) ?: return null
            if (result.isEmpty()) return null
            var bad = false
            forEachCodePoint(result) { cp, _, _ -> if (isForbiddenDomain(cp)) bad = true }
            return if (bad) null else result
        }

        private fun asciiLowercase(s: String): String = buildString(s.length) {
            for (c in s) append(if (c in 'A'..'Z') c + 32 else c)
        }

        private fun endsInANumber(input: String): Boolean {
            val parts = input.split('.').toMutableList()
            if (parts.last().isEmpty()) {
                if (parts.size == 1) return false
                parts.removeAt(parts.size - 1)
            }
            val last = parts.last()
            if (last.isNotEmpty() && last.all { it in '0'..'9' }) return true
            return parseIpv4Number(last) != null
        }

        /** IPv4 number parser: decimal, `0x` hex or leading-zero octal. Large values saturate (they fail later anyway). */
        private fun parseIpv4Number(part: String): Long? {
            if (part.isEmpty()) return null
            var input = part
            var radix = 10
            if (input.length >= 2 && (input.startsWith("0x") || input.startsWith("0X"))) {
                input = input.substring(2)
                radix = 16
            } else if (input.length >= 2 && input.startsWith("0")) {
                input = input.substring(1)
                radix = 8
            }
            if (input.isEmpty()) return 0
            var value = 0L
            for (c in input) {
                val d = hexValue(c)
                if (d < 0 || d >= radix) return null
                value = value * radix + d
                if (value > 1L shl 40) value = 1L shl 40
            }
            return value
        }

        private fun parseIpv4(input: String): Long? {
            val parts = input.split('.').toMutableList()
            if (parts.last().isEmpty() && parts.size > 1) parts.removeAt(parts.size - 1)
            if (parts.size > 4) return null
            val numbers = parts.map { parseIpv4Number(it) ?: return null }
            for (i in 0 until numbers.size - 1) if (numbers[i] > 255) return null
            var limit = 1L
            repeat(5 - numbers.size) { limit *= 256 }
            if (numbers.last() >= limit) return null
            var ipv4 = numbers.last()
            for (i in 0 until numbers.size - 1) {
                var factor = 1L
                repeat(3 - i) { factor *= 256 }
                ipv4 += numbers[i] * factor
            }
            return ipv4
        }

        private fun parseIpv6(input: IntArray): IntArray? {
            val address = IntArray(8)
            var pieceIndex = 0
            var compress = -1
            var pointer = 0
            fun c(at: Int = pointer): Int = if (at < input.size) input[at] else -1
            fun hex(cp: Int): Int = if (cp in 0..0x7F) hexValue(cp.toChar()) else -1

            if (c() == ':'.code) {
                if (c(pointer + 1) != ':'.code) return null
                pointer += 2
                pieceIndex++
                compress = pieceIndex
            }
            while (c() != -1) {
                if (pieceIndex == 8) return null
                if (c() == ':'.code) {
                    if (compress != -1) return null
                    pointer++
                    pieceIndex++
                    compress = pieceIndex
                    continue
                }
                var value = 0
                var length = 0
                while (length < 4 && hex(c()) >= 0) {
                    value = value * 16 + hex(c())
                    pointer++
                    length++
                }
                if (c() == '.'.code) {
                    if (length == 0) return null
                    pointer -= length
                    if (pieceIndex > 6) return null
                    var numbersSeen = 0
                    while (c() != -1) {
                        var ipv4Piece = -1
                        if (numbersSeen > 0) {
                            if (c() == '.'.code && numbersSeen < 4) pointer++ else return null
                        }
                        if (c() !in '0'.code..'9'.code) return null
                        while (c() in '0'.code..'9'.code) {
                            val number = c() - '0'.code
                            ipv4Piece = when (ipv4Piece) {
                                -1 -> number
                                0 -> return null
                                else -> ipv4Piece * 10 + number
                            }
                            if (ipv4Piece > 255) return null
                            pointer++
                        }
                        address[pieceIndex] = address[pieceIndex] * 0x100 + ipv4Piece
                        numbersSeen++
                        if (numbersSeen == 2 || numbersSeen == 4) pieceIndex++
                    }
                    if (numbersSeen != 4) return null
                    break
                } else if (c() == ':'.code) {
                    pointer++
                    if (c() == -1) return null
                } else if (c() != -1) {
                    return null
                }
                address[pieceIndex] = value
                pieceIndex++
            }
            if (compress != -1) {
                var swaps = pieceIndex - compress
                pieceIndex = 7
                while (pieceIndex != 0 && swaps > 0) {
                    val t = address[pieceIndex]
                    address[pieceIndex] = address[compress + swaps - 1]
                    address[compress + swaps - 1] = t
                    pieceIndex--
                    swaps--
                }
            } else if (pieceIndex != 8) {
                return null
            }
            return address
        }

        private fun serializeIpv6(address: IntArray): String {
            // The first longest run of two or more zero pieces is compressed.
            var compress = -1
            var bestLength = 1
            var i = 0
            while (i < 8) {
                if (address[i] == 0) {
                    var j = i
                    while (j < 8 && address[j] == 0) j++
                    if (j - i > bestLength) {
                        bestLength = j - i
                        compress = i
                    }
                    i = j
                } else {
                    i++
                }
            }
            val sb = StringBuilder()
            var ignore0 = false
            for (p in 0 until 8) {
                if (ignore0 && address[p] == 0) continue
                ignore0 = false
                if (compress == p) {
                    sb.append(if (p == 0) "::" else ":")
                    ignore0 = true
                    continue
                }
                sb.append(address[p].toString(16))
                if (p != 7) sb.append(':')
            }
            return sb.toString()
        }

        private fun codePointsToString(cps: IntArray, from: Int = 0, to: Int = cps.size): String {
            val sb = StringBuilder(to - from)
            for (i in from until to) sb.appendCodePointJs(cps[i])
            return sb.toString()
        }

        private fun isAsciiAlpha(c: Int) = c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code
        private fun isAsciiDigit(c: Int) = c in '0'.code..'9'.code
        private fun isWindowsDriveLetter(s: String) = s.length == 2 && isAsciiAlpha(s[0].code) && (s[1] == ':' || s[1] == '|')
        private fun isNormalizedWindowsDriveLetter(s: String) = s.length == 2 && isAsciiAlpha(s[0].code) && s[1] == ':'
        private fun isSingleDot(s: String) = s == "." || s.equals("%2e", ignoreCase = true)
        private fun isDoubleDot(s: String) = when (s.lowercase()) {
            "..", ".%2e", "%2e.", "%2e%2e" -> true
            else -> false
        }
    }

    private enum class State {
        SchemeStart, Scheme, SpecialAuthoritySlashes, SpecialAuthorityIgnoreSlashes, PathOrAuthority, Authority,
        Host, Port, File, FileSlash, FileHost, PathStart, Path, OpaquePath, Query, Fragment,
    }

    /** The basic URL parser with no base URL and no state override. */
    private class Parser(raw: String) {
        private val input: IntArray = run {
            // A USVString: lone surrogates become U+FFFD.
            val cps = IntSink(raw.length)
            forEachCodePoint(raw) { cp, _, _ -> cps += if (cp in 0xD800..0xDFFF) 0xFFFD else cp }
            // Strip leading and trailing C0 control or space, then remove all ASCII tab or newline.
            var start = 0
            var end = cps.size
            while (start < end && cps[start] in 0..0x20) start++
            while (end > start && cps[end - 1] in 0..0x20) end--
            val kept = IntSink(end - start)
            for (i in start until end) {
                val cp = cps[i]
                if (cp != 0x09 && cp != 0x0A && cp != 0x0D) kept += cp
            }
            kept.toIntArray()
        }

        private var scheme = ""
        private val username = StringBuilder()
        private val password = StringBuilder()
        private var host: Host? = null
        private var port: Int? = null
        private val path = mutableListOf<String>()
        private var opaquePath: StringBuilder? = null
        private var query: StringBuilder? = null
        private var fragment: StringBuilder? = null

        private val special get() = scheme in SPECIAL_SCHEMES

        private val buffer = IntSink(16)
        private fun bufferString() = codePointsToString(buffer.toIntArray())

        fun run(): WhatwgUrl? {
            var state = State.SchemeStart
            var atSignSeen = false
            var insideBrackets = false
            var passwordTokenSeen = false
            var pointer = 0
            val n = input.size
            fun at(i: Int) = if (i in 0 until n) input[i] else EOF
            fun remainingStartsWith(ch: Char) = at(pointer + 1) == ch.code

            while (true) {
                val c = at(pointer)
                when (state) {
                    State.SchemeStart -> {
                        if (isAsciiAlpha(c)) {
                            buffer += lower(c)
                            state = State.Scheme
                        } else {
                            return null // No scheme and no base URL.
                        }
                    }
                    State.Scheme -> {
                        if (isAsciiAlpha(c) || isAsciiDigit(c) || c == '+'.code || c == '-'.code || c == '.'.code) {
                            buffer += lower(c)
                        } else if (c == ':'.code) {
                            scheme = bufferString()
                            buffer.clear()
                            if (scheme == "file") {
                                state = State.File
                            } else if (special) {
                                state = State.SpecialAuthoritySlashes
                            } else if (remainingStartsWith('/')) {
                                state = State.PathOrAuthority
                                pointer++
                            } else {
                                opaquePath = StringBuilder()
                                state = State.OpaquePath
                            }
                        } else {
                            return null // "No scheme state" with no base URL.
                        }
                    }
                    State.SpecialAuthoritySlashes -> {
                        if (c == '/'.code && remainingStartsWith('/')) {
                            state = State.SpecialAuthorityIgnoreSlashes
                            pointer++
                        } else {
                            state = State.SpecialAuthorityIgnoreSlashes
                            pointer--
                        }
                    }
                    State.SpecialAuthorityIgnoreSlashes -> {
                        if (c != '/'.code && c != '\\'.code) {
                            state = State.Authority
                            pointer--
                        }
                    }
                    State.PathOrAuthority -> {
                        if (c == '/'.code) {
                            state = State.Authority
                        } else {
                            state = State.Path
                            pointer--
                        }
                    }
                    State.Authority -> {
                        if (c == '@'.code) {
                            if (atSignSeen) buffer.prepend('%'.code, '4'.code, '0'.code)
                            atSignSeen = true
                            for (cp in buffer) {
                                if (cp == ':'.code && !passwordTokenSeen) {
                                    passwordTokenSeen = true
                                    continue
                                }
                                percentEncode(if (passwordTokenSeen) password else username, cp, ::inUserinfoSet)
                            }
                            buffer.clear()
                        } else if (c == EOF || c == '/'.code || c == '?'.code || c == '#'.code || (special && c == '\\'.code)) {
                            if (atSignSeen && buffer.isEmpty()) return null
                            pointer -= buffer.size + 1
                            buffer.clear()
                            state = State.Host
                        } else {
                            buffer += c
                        }
                    }
                    State.Host -> {
                        if (c == ':'.code && !insideBrackets) {
                            if (buffer.isEmpty()) return null
                            host = parseHost(buffer.toIntArray(), !special) ?: return null
                            buffer.clear()
                            state = State.Port
                        } else if (c == EOF || c == '/'.code || c == '?'.code || c == '#'.code || (special && c == '\\'.code)) {
                            pointer--
                            if (special && buffer.isEmpty()) return null
                            host = if (buffer.isEmpty()) Host.Empty else parseHost(buffer.toIntArray(), !special) ?: return null
                            buffer.clear()
                            state = State.PathStart
                        } else {
                            if (c == '['.code) insideBrackets = true
                            if (c == ']'.code) insideBrackets = false
                            buffer += c
                        }
                    }
                    State.Port -> {
                        if (isAsciiDigit(c)) {
                            buffer += c
                        } else if (c == EOF || c == '/'.code || c == '?'.code || c == '#'.code || (special && c == '\\'.code)) {
                            if (buffer.isNotEmpty()) {
                                var value = 0
                                for (d in buffer) {
                                    value = value * 10 + (d - '0'.code)
                                    if (value > 65535) return null
                                }
                                port = if (SPECIAL_SCHEMES[scheme] == value) null else value
                                buffer.clear()
                            }
                            state = State.PathStart
                            pointer--
                        } else {
                            return null
                        }
                    }
                    State.File -> {
                        scheme = "file"
                        host = Host.Empty
                        if (c == '/'.code || c == '\\'.code) {
                            state = State.FileSlash
                        } else {
                            state = State.Path
                            pointer--
                        }
                    }
                    State.FileSlash -> {
                        if (c == '/'.code || c == '\\'.code) {
                            state = State.FileHost
                        } else {
                            state = State.Path
                            pointer--
                        }
                    }
                    State.FileHost -> {
                        if (c == EOF || c == '/'.code || c == '\\'.code || c == '?'.code || c == '#'.code) {
                            pointer--
                            if (isWindowsDriveLetter(bufferString())) {
                                state = State.Path // The buffer is kept and used by the path state.
                            } else if (buffer.isEmpty()) {
                                host = Host.Empty
                                state = State.PathStart
                            } else {
                                var parsed = parseHost(buffer.toIntArray(), false) ?: return null
                                if (parsed is Host.Domain && parsed.name == "localhost") parsed = Host.Empty
                                host = parsed
                                buffer.clear()
                                state = State.PathStart
                            }
                        } else {
                            buffer += c
                        }
                    }
                    State.PathStart -> {
                        if (special) {
                            state = State.Path
                            if (c != '/'.code && c != '\\'.code) pointer--
                        } else if (c == '?'.code) {
                            query = StringBuilder()
                            state = State.Query
                        } else if (c == '#'.code) {
                            fragment = StringBuilder()
                            state = State.Fragment
                        } else if (c != EOF) {
                            state = State.Path
                            if (c != '/'.code) pointer--
                        }
                    }
                    State.Path -> {
                        val slash = c == '/'.code || (special && c == '\\'.code)
                        if (c == EOF || slash || c == '?'.code || c == '#'.code) {
                            val segment = bufferString()
                            if (isDoubleDot(segment)) {
                                shortenPath()
                                if (!slash) path += ""
                            } else if (isSingleDot(segment) && !slash) {
                                path += ""
                            } else if (!isSingleDot(segment)) {
                                if (scheme == "file" && path.isEmpty() && isWindowsDriveLetter(segment)) {
                                    path += segment.substring(0, 1) + ":"
                                } else {
                                    path += segment
                                }
                            }
                            buffer.clear()
                            if (c == '?'.code) {
                                query = StringBuilder()
                                state = State.Query
                            }
                            if (c == '#'.code) {
                                fragment = StringBuilder()
                                state = State.Fragment
                            }
                        } else {
                            val sb = StringBuilder()
                            percentEncode(sb, c, ::inPathSet)
                            forEachCodePoint(sb.toString()) { cp, _, _ -> buffer += cp }
                        }
                    }
                    State.OpaquePath -> {
                        val out = opaquePath!!
                        if (c == '?'.code) {
                            query = StringBuilder()
                            state = State.Query
                        } else if (c == '#'.code) {
                            fragment = StringBuilder()
                            state = State.Fragment
                        } else if (c == ' '.code) {
                            val next = at(pointer + 1)
                            if (next == '?'.code || next == '#'.code) out.append("%20") else out.append(' ')
                        } else if (c != EOF) {
                            percentEncode(out, c, ::inC0ControlSet)
                        }
                    }
                    State.Query -> {
                        if (c == '#'.code || c == EOF) {
                            val inSet: (Int) -> Boolean = if (special) ::inSpecialQuerySet else ::inQuerySet
                            query!!.append(percentEncodeAll(buffer.toIntArray(), inSet))
                            buffer.clear()
                            if (c == '#'.code) {
                                fragment = StringBuilder()
                                state = State.Fragment
                            }
                        } else {
                            buffer += c
                        }
                    }
                    State.Fragment -> {
                        if (c != EOF) percentEncode(fragment!!, c, ::inFragmentSet)
                    }
                }
                if (pointer >= n) break
                pointer++
            }
            return WhatwgUrl(
                scheme = scheme,
                username = username.toString(),
                host = host,
                port = port,
                pathSegments = path.toList(),
                opaquePath = opaquePath?.toString(),
                query = query?.toString(),
                fragment = fragment?.toString(),
            )
        }

        private fun shortenPath() {
            if (scheme == "file" && path.size == 1 && isNormalizedWindowsDriveLetter(path[0])) return
            if (path.isNotEmpty()) path.removeAt(path.size - 1)
        }

        private fun lower(c: Int) = if (c in 'A'.code..'Z'.code) c + 32 else c

        companion object {
            const val EOF = -1
        }
    }
}

/**
 * Domain to ASCII for hosts with non-ASCII letters. Browsers apply the full UTS #46 mapping table
 * with NFC normalisation and Bidi/joiner checks; common Kotlin has neither table nor normaliser, so
 * this maps label dots, full-width ASCII, a few ignorable characters and case (one code point at a
 * time), then Punycode-encodes each non-ASCII label. Everyday names (münchen.de, 例え.テスト,
 * ÉXAMPLE.com) come out exactly as in the browser.
 */
internal object Idna {
    fun toAscii(domain: String): String? {
        val mapped = StringBuilder()
        var failed = false
        forEachCodePoint(domain) { cp, _, _ ->
            when {
                cp == 0x3002 || cp == 0xFF0E || cp == 0xFF61 -> mapped.append('.')
                cp in 0xFF01..0xFF5E -> mapped.append(lowerAscii(cp - 0xFEE0).toChar())
                cp == 0x00AD || cp == 0x200B || cp == 0x2060 || cp == 0xFEFF || cp == 0x034F ||
                    cp in 0x180B..0x180D || cp in 0xFE00..0xFE0F -> Unit // Mapped to nothing.
                cp == 0x200C || cp == 0x200D || cp == 0xFFFD || cp == 0x3000 || cp in 0xD800..0xDFFF -> failed = true
                cp < 0x80 -> mapped.append(lowerAscii(cp).toChar())
                else -> mapped.append(StringBuilder().appendCodePointJs(cp).toString().lowercase())
            }
        }
        if (failed) return null
        val labels = mapped.toString().split('.')
        val out = StringBuilder()
        for ((i, label) in labels.withIndex()) {
            if (i > 0) out.append('.')
            if (label.all { it.code < 0x80 }) out.append(label) else out.append("xn--").append(Punycode.encode(label) ?: return null)
        }
        return out.toString()
    }

    private fun lowerAscii(c: Int) = if (c in 'A'.code..'Z'.code) c + 32 else c
}

/** RFC 3492 Punycode encoder. */
internal object Punycode {
    private const val BASE = 36
    private const val TMIN = 1
    private const val TMAX = 26
    private const val SKEW = 38
    private const val DAMP = 700
    private const val INITIAL_BIAS = 72
    private const val INITIAL_N = 128

    fun encode(label: String): String? {
        val input = IntSink(label.length)
        forEachCodePoint(label) { cp, _, _ -> input += cp }
        val out = StringBuilder()
        for (cp in input) if (cp < 0x80) out.append(cp.toChar())
        val basicCount = out.length
        var handled = basicCount
        if (basicCount > 0) out.append('-')
        var n = INITIAL_N
        var delta = 0L
        var bias = INITIAL_BIAS
        while (handled < input.size) {
            val m = input.minAtLeast(n) ?: return null
            delta += (m - n).toLong() * (handled + 1)
            if (delta > Int.MAX_VALUE) return null
            n = m
            for (cp in input) {
                if (cp < n) delta++
                if (cp == n) {
                    var q = delta
                    var k = BASE
                    while (true) {
                        val t = when {
                            k <= bias -> TMIN
                            k >= bias + TMAX -> TMAX
                            else -> k - bias
                        }
                        if (q < t) break
                        out.append(digit((t + (q - t) % (BASE - t)).toInt()))
                        q = (q - t) / (BASE - t)
                        k += BASE
                    }
                    out.append(digit(q.toInt()))
                    bias = adapt(delta, handled + 1, handled == basicCount)
                    delta = 0
                    handled++
                }
            }
            delta++
            n++
        }
        return out.toString()
    }

    private fun digit(d: Int): Char = if (d < 26) 'a' + d else '0' + (d - 26)

    private fun adapt(deltaIn: Long, numPoints: Int, firstTime: Boolean): Int {
        var delta = if (firstTime) deltaIn / DAMP else deltaIn / 2
        delta += delta / numPoints
        var k = 0
        while (delta > ((BASE - TMIN) * TMAX) / 2) {
            delta /= BASE - TMIN
            k += BASE
        }
        return (k + (BASE - TMIN + 1) * delta / (delta + SKEW)).toInt()
    }
}

/** What the URL encoder shows under its output. */
internal data class UrlTables(
    val valid: Boolean,
    val parts: List<Pair<String, String>>,
    val params: List<Pair<String, String>>,
)

/** The site's `parseUrl(text)`. */
internal fun parseUrlTables(text: String): UrlTables {
    val t = text.jsTrim()
    val url = WhatwgUrl.parse(t)
    if (url != null) {
        val path = try {
            JsUri.decodeComponent(url.pathname)
        } catch (e: UriMalformedException) {
            null
        }
        if (path != null) {
            val parts = buildList {
                add("Protocol" to url.protocol)
                add("Host" to url.hostname)
                add("Port" to url.portText)
                add("Path" to path)
                add("Hash" to url.hash)
                if (url.username.isNotEmpty()) add("User" to url.username)
            }.filter { it.second.isNotEmpty() }
            return UrlTables(true, parts, url.searchParams)
        }
    }
    // Not a URL: maybe a bare query string. /^[?]?[^\s=&]+=[^\s]*/ (the leading [?]? adds nothing: ? is in the class).
    val stop = t.indexOfFirst { isJsWhitespace(it) || it == '=' || it == '&' }
    if (stop > 0 && t[stop] == '=') {
        var query = t.removePrefix("?") // The site strips one "?"...
        query = query.removePrefix("?") // ...and URLSearchParams strips another.
        return UrlTables(true, emptyList(), WhatwgUrl.parseFormUrlencoded(query))
    }
    return UrlTables(false, emptyList(), emptyList())
}

/** A growable int buffer without boxing, for code points. */
internal class IntSink(initialCapacity: Int = 16) {
    private var data = IntArray(maxOf(initialCapacity, 16))
    var size = 0
        private set

    operator fun plusAssign(value: Int) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = value
    }

    operator fun get(index: Int): Int = data[index]

    fun isEmpty() = size == 0
    fun isNotEmpty() = size != 0

    fun clear() {
        size = 0
    }

    fun prepend(vararg values: Int) {
        val old = toIntArray()
        clear()
        for (v in values) this += v
        for (v in old) this += v
    }

    fun toIntArray(): IntArray = data.copyOf(size)

    operator fun iterator(): IntIterator = object : IntIterator() {
        private var i = 0
        override fun hasNext() = i < size
        override fun nextInt() = data[i++]
    }

    /** Smallest value that is at least [floor], or null. */
    fun minAtLeast(floor: Int): Int? {
        var best: Int? = null
        for (i in 0 until size) if (data[i] >= floor && (best == null || data[i] < best)) best = data[i]
        return best
    }
}
