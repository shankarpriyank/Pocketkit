package app.pocketkit.engines.utilities.qr

import kotlin.math.abs

/*
 * A port of the QR encoder the site bundles: Kazuhiko Arase's "qrcode-generator" (MIT licence).
 * For the same segments, level, version and mask it produces the same module matrix, including
 * the library's own mask choice (its penalty score differs from ISO 18004's, so a different
 * encoder could pick another mask and draw a different, equally valid code).
 */

/** Error-correction level. [formatBits] go into the format information; [tableColumn] picks the RS block row. */
enum class QrErrorCorrection(internal val formatBits: Int, internal val tableColumn: Int) {
    L(1, 0),
    M(0, 1),
    Q(3, 2),
    H(2, 3),
}

/** One run of data in a single mode. The site only ever uses one UTF-8 [bytes] segment. */
sealed class QrSegment {
    internal abstract val modeBits: Int
    internal abstract val length: Int
    internal abstract fun write(buffer: BitBuffer)

    private class Numeric(private val digits: String) : QrSegment() {
        override val modeBits = 1
        override val length get() = digits.length
        override fun write(buffer: BitBuffer) {
            var i = 0
            while (i + 2 < digits.length) {
                buffer.put(digits.substring(i, i + 3).toInt(), 10)
                i += 3
            }
            when (digits.length - i) {
                1 -> buffer.put(digits.substring(i, i + 1).toInt(), 4)
                2 -> buffer.put(digits.substring(i, i + 2).toInt(), 7)
            }
        }
    }

    private class Alphanumeric(private val text: String) : QrSegment() {
        override val modeBits = 2
        override val length get() = text.length
        override fun write(buffer: BitBuffer) {
            var i = 0
            while (i + 1 < text.length) {
                buffer.put(45 * alphanumericCode(text[i]) + alphanumericCode(text[i + 1]), 11)
                i += 2
            }
            if (i < text.length) buffer.put(alphanumericCode(text[i]), 6)
        }
    }

    private class Bytes(private val bytes: ByteArray) : QrSegment() {
        override val modeBits = 4
        override val length get() = bytes.size
        override fun write(buffer: BitBuffer) {
            for (b in bytes) buffer.put(b.toInt() and 0xff, 8)
        }
    }

    companion object {
        /** Digits 0–9 only; anything else fails with the library's "illegal char :x". */
        fun numeric(digits: String): QrSegment {
            digits.firstOrNull { it !in '0'..'9' }?.let { throw IllegalArgumentException("illegal char :$it") }
            return Numeric(digits)
        }

        /** 0–9, A–Z, space and $ % * + - . / : only. */
        fun alphanumeric(text: String): QrSegment {
            text.forEach { alphanumericCode(it) }
            return Alphanumeric(text)
        }

        fun bytes(bytes: ByteArray): QrSegment = Bytes(bytes.copyOf())

        private const val ALPHANUMERIC_SYMBOLS = " $%*+-./:"

        private fun alphanumericCode(c: Char): Int = when (c) {
            in '0'..'9' -> c - '0'
            in 'A'..'Z' -> c - 'A' + 10
            else -> ALPHANUMERIC_SYMBOLS.indexOf(c).takeIf { it >= 0 }?.plus(36)
                ?: throw IllegalArgumentException("illegal char :$c")
        }
    }
}

/** A finished code: [size] × [size] modules, row-major. */
class QrMatrix internal constructor(
    val version: Int,
    val mask: Int,
    val level: QrErrorCorrection,
    private val modules: BooleanArray,
) {
    val size: Int = 4 * version + 17

    fun isDark(row: Int, col: Int): Boolean {
        require(row in 0 until size && col in 0 until size) { "$row,$col" }
        return modules[row * size + col]
    }
}

/** The data does not fit: the library's "code length overflow", or the site's message for it. */
class QrTooLongException(message: String) : Exception(message)

/** The text has a lone surrogate, which the site's `encodeURIComponent` refuses (URIError). */
class QrMalformedTextException : Exception("The text contains an unpaired surrogate")

object QrEncoder {
    const val TOO_LONG_MESSAGE = "Too much content for a QR code at this error-correction level. Shorten it or lower the level."

    /**
     * The site's `makeQr(text, level)`: the text as UTF-8 in one byte segment, the smallest
     * version that fits, and the library's best mask.
     */
    fun encodeText(text: String, level: QrErrorCorrection): QrMatrix {
        val bytes = Utf8.encodeOrNull(text) ?: throw QrMalformedTextException()
        return try {
            encode(listOf(QrSegment.bytes(bytes)), level)
        } catch (_: QrTooLongException) {
            throw QrTooLongException(TOO_LONG_MESSAGE)
        }
    }

    /**
     * The library's `qrcode(version, level)`, `addData` for each segment, then `make()`.
     * [version] 0 picks the smallest that fits; [mask] null picks the library's best mask.
     */
    fun encode(segments: List<QrSegment>, level: QrErrorCorrection, version: Int = 0, mask: Int? = null): QrMatrix {
        require(version in 0..40) { "type:$version" }
        require(mask == null || mask in 0..7) { "bad maskPattern:$mask" }
        val chosenVersion = if (version >= 1) version else smallestVersion(segments, level)
        val builder = MatrixBuilder(chosenVersion, level, segments)
        val chosenMask = mask ?: builder.bestMask()
        builder.build(test = false, mask = chosenMask)
        return QrMatrix(chosenVersion, chosenMask, level, BooleanArray(builder.modules.size) { builder.modules[it] == DARK })
    }

    /** The library checks versions 1–39 and settles on 40 without checking it (the data step does). */
    private fun smallestVersion(segments: List<QrSegment>, level: QrErrorCorrection): Int {
        var version = 1
        while (version < 40) {
            val buffer = BitBuffer()
            for (segment in segments) writeSegment(buffer, segment, version)
            if (buffer.length <= 8 * QrTables.dataCodewords(version, level)) break
            version++
        }
        return version
    }

    private fun writeSegment(buffer: BitBuffer, segment: QrSegment, version: Int) {
        buffer.put(segment.modeBits, 4)
        buffer.put(segment.length, lengthBits(segment.modeBits, version))
        segment.write(buffer)
    }

    private fun lengthBits(mode: Int, version: Int): Int = when {
        version < 10 -> when (mode) { 1 -> 10; 2 -> 9; else -> 8 }
        version < 27 -> when (mode) { 1 -> 12; 2 -> 11; else -> 16 }
        else -> when (mode) { 1 -> 14; 2 -> 13; else -> 16 }
    }

    /** Data codewords followed by error-correction codewords, interleaved by block. */
    private fun createData(version: Int, level: QrErrorCorrection, segments: List<QrSegment>): IntArray {
        val blocks = QrTables.rsBlocks(version, level)
        val buffer = BitBuffer()
        for (segment in segments) writeSegment(buffer, segment, version)
        val totalBits = 8 * blocks.sumOf { it.dataCount }
        if (buffer.length > totalBits) throw QrTooLongException("code length overflow. (${buffer.length}>$totalBits)")
        if (buffer.length + 4 <= totalBits) buffer.put(0, 4)
        while (buffer.length % 8 != 0) buffer.putBit(false)
        while (buffer.length < totalBits) {
            buffer.put(0xEC, 8)
            if (buffer.length >= totalBits) break
            buffer.put(0x11, 8)
        }
        return interleave(buffer.bytes(), blocks)
    }

    private fun interleave(data: IntArray, blocks: List<QrTables.RsBlock>): IntArray {
        var offset = 0
        val dataBlocks = blocks.map { block ->
            data.copyOfRange(offset, offset + block.dataCount).also { offset += block.dataCount }
        }
        val ecBlocks = blocks.mapIndexed { i, block -> ReedSolomon.remainder(dataBlocks[i], block.totalCount - block.dataCount) }
        val out = IntArray(blocks.sumOf { it.totalCount })
        var index = 0
        for (i in 0 until dataBlocks.maxOf { it.size }) for (b in dataBlocks) if (i < b.size) out[index++] = b[i]
        for (i in 0 until ecBlocks.maxOf { it.size }) for (b in ecBlocks) if (i < b.size) out[index++] = b[i]
        return out
    }

    private const val UNSET: Byte = -1
    private const val LIGHT: Byte = 0
    private const val DARK: Byte = 1

    /** The library's makeImpl and helpers, one matrix at a time. */
    private class MatrixBuilder(val version: Int, val level: QrErrorCorrection, val segments: List<QrSegment>) {
        val size = 4 * version + 17
        var modules = ByteArray(size * size)
        private var dataCache: IntArray? = null

        private fun get(row: Int, col: Int) = modules[row * size + col]
        private fun set(row: Int, col: Int, dark: Boolean) {
            modules[row * size + col] = if (dark) DARK else LIGHT
        }

        fun build(test: Boolean, mask: Int) {
            modules = ByteArray(size * size) { UNSET }
            positionProbe(0, 0)
            positionProbe(size - 7, 0)
            positionProbe(0, size - 7)
            positionAdjust()
            timing()
            typeInfo(test, mask)
            if (version >= 7) typeNumber(test)
            val data = dataCache ?: createData(version, level, segments).also { dataCache = it }
            mapData(data, mask)
        }

        /** The first mask with the lowest penalty, scored on matrices whose format and version bits are all light. */
        fun bestMask(): Int {
            var minLostPoint = 0.0
            var pattern = 0
            for (i in 0 until 8) {
                build(test = true, mask = i)
                val lostPoint = lostPoint()
                if (i == 0 || minLostPoint > lostPoint) {
                    minLostPoint = lostPoint
                    pattern = i
                }
            }
            return pattern
        }

        private fun positionProbe(row: Int, col: Int) {
            for (r in -1..7) {
                if (row + r <= -1 || size <= row + r) continue
                for (c in -1..7) {
                    if (col + c <= -1 || size <= col + c) continue
                    val dark = (r in 0..6 && (c == 0 || c == 6)) || (c in 0..6 && (r == 0 || r == 6)) || (r in 2..4 && c in 2..4)
                    set(row + r, col + c, dark)
                }
            }
        }

        private fun positionAdjust() {
            val positions = QrTables.patternPositions(version)
            for (row in positions) for (col in positions) {
                if (get(row, col) != UNSET) continue
                for (r in -2..2) for (c in -2..2) {
                    set(row + r, col + c, r == -2 || r == 2 || c == -2 || c == 2 || (r == 0 && c == 0))
                }
            }
        }

        private fun timing() {
            for (r in 8 until size - 8) if (get(r, 6) == UNSET) set(r, 6, r % 2 == 0)
            for (c in 8 until size - 8) if (get(6, c) == UNSET) set(6, c, c % 2 == 0)
        }

        private fun typeNumber(test: Boolean) {
            val bits = Bch.typeNumber(version)
            for (i in 0 until 18) set(i / 3, i % 3 + size - 8 - 3, !test && (bits shr i) and 1 == 1)
            for (i in 0 until 18) set(i % 3 + size - 8 - 3, i / 3, !test && (bits shr i) and 1 == 1)
        }

        private fun typeInfo(test: Boolean, mask: Int) {
            val bits = Bch.typeInfo((level.formatBits shl 3) or mask)
            for (i in 0 until 15) {
                val dark = !test && (bits shr i) and 1 == 1
                when {
                    i < 6 -> set(i, 8, dark)
                    i < 8 -> set(i + 1, 8, dark)
                    else -> set(size - 15 + i, 8, dark)
                }
            }
            for (i in 0 until 15) {
                val dark = !test && (bits shr i) and 1 == 1
                when {
                    i < 8 -> set(8, size - i - 1, dark)
                    i < 9 -> set(8, 15 - i - 1 + 1, dark)
                    else -> set(8, 15 - i - 1, dark)
                }
            }
            set(size - 8, 8, !test)
        }

        private fun mapData(data: IntArray, mask: Int) {
            var inc = -1
            var row = size - 1
            var bitIndex = 7
            var byteIndex = 0
            var col = size - 1
            while (col > 0) {
                if (col == 6) col -= 1
                while (true) {
                    for (c in 0 until 2) {
                        if (get(row, col - c) != UNSET) continue
                        var dark = byteIndex < data.size && (data[byteIndex] ushr bitIndex) and 1 == 1
                        if (maskBit(mask, row, col - c)) dark = !dark
                        set(row, col - c, dark)
                        bitIndex -= 1
                        if (bitIndex == -1) {
                            byteIndex += 1
                            bitIndex = 7
                        }
                    }
                    row += inc
                    if (row < 0 || size <= row) {
                        row -= inc
                        inc = -inc
                        break
                    }
                }
                col -= 2
            }
        }

        /** The library's penalty score (not ISO 18004's): it decides which mask the site draws. */
        private fun lostPoint(): Double {
            val n = size
            val m = modules
            var lostPoint = 0
            for (row in 0 until n) for (col in 0 until n) {
                var sameCount = 0
                val dark = m[row * n + col]
                for (r in -1..1) {
                    if (row + r < 0 || n <= row + r) continue
                    for (c in -1..1) {
                        if (col + c < 0 || n <= col + c) continue
                        if ((r != 0 || c != 0) && dark == m[(row + r) * n + col + c]) sameCount += 1
                    }
                }
                if (sameCount > 5) lostPoint += 3 + sameCount - 5
            }
            for (row in 0 until n - 1) for (col in 0 until n - 1) {
                var count = 0
                if (m[row * n + col] == DARK) count++
                if (m[(row + 1) * n + col] == DARK) count++
                if (m[row * n + col + 1] == DARK) count++
                if (m[(row + 1) * n + col + 1] == DARK) count++
                if (count == 0 || count == 4) lostPoint += 3
            }
            for (row in 0 until n) for (col in 0 until n - 6) {
                val o = row * n + col
                if (m[o] == DARK && m[o + 1] != DARK && m[o + 2] == DARK && m[o + 3] == DARK && m[o + 4] == DARK && m[o + 5] != DARK && m[o + 6] == DARK) lostPoint += 40
            }
            for (col in 0 until n) for (row in 0 until n - 6) {
                val o = row * n + col
                if (m[o] == DARK && m[o + n] != DARK && m[o + 2 * n] == DARK && m[o + 3 * n] == DARK && m[o + 4 * n] == DARK && m[o + 5 * n] != DARK && m[o + 6 * n] == DARK) lostPoint += 40
            }
            var darkCount = 0
            for (v in m) if (v == DARK) darkCount++
            // Same floating-point steps as the library: ties between masks depend on them.
            return lostPoint + 10 * (abs(100.0 * darkCount / n / n - 50) / 5)
        }
    }

    private fun maskBit(mask: Int, i: Int, j: Int): Boolean = when (mask) {
        0 -> (i + j) % 2 == 0
        1 -> i % 2 == 0
        2 -> j % 3 == 0
        3 -> (i + j) % 3 == 0
        4 -> (i / 2 + j / 3) % 2 == 0
        5 -> (i * j) % 2 + (i * j) % 3 == 0
        6 -> ((i * j) % 2 + (i * j) % 3) % 2 == 0
        7 -> ((i * j) % 3 + (i + j) % 2) % 2 == 0
        else -> throw IllegalArgumentException("bad maskPattern:$mask")
    }
}

/** Bits written most significant first, like the library's qrBitBuffer. */
internal class BitBuffer {
    private var buffer = IntArray(32)
    var length = 0
        private set

    fun put(num: Int, bits: Int) {
        for (i in 0 until bits) putBit((num ushr (bits - i - 1)) and 1 == 1)
    }

    fun putBit(bit: Boolean) {
        val index = length / 8
        if (index >= buffer.size) buffer = buffer.copyOf(buffer.size * 2)
        if (bit) buffer[index] = buffer[index] or (0x80 ushr (length % 8))
        length += 1
    }

    fun bytes(): IntArray = buffer.copyOf((length + 7) / 8)
}

/** BCH codes for the format information (with its mask 0x5412) and the version information. */
private object Bch {
    private const val G15 = 0x537
    private const val G18 = 0x1F25
    private const val G15_MASK = 0x5412

    private fun digit(data: Int): Int {
        var d = data
        var digit = 0
        while (d != 0) {
            digit++
            d = d ushr 1
        }
        return digit
    }

    fun typeInfo(data: Int): Int {
        var d = data shl 10
        while (digit(d) - digit(G15) >= 0) d = d xor (G15 shl (digit(d) - digit(G15)))
        return ((data shl 10) or d) xor G15_MASK
    }

    fun typeNumber(data: Int): Int {
        var d = data shl 12
        while (digit(d) - digit(G18) >= 0) d = d xor (G18 shl (digit(d) - digit(G18)))
        return (data shl 12) or d
    }
}

/** Reed–Solomon over GF(256) with x^8 + x^4 + x^3 + x^2 + 1, generator roots α^0 … α^(n-1). */
internal object ReedSolomon {
    private val exp = IntArray(256)
    private val log = IntArray(256)

    init {
        for (i in 0 until 8) exp[i] = 1 shl i
        for (i in 8 until 256) exp[i] = exp[i - 4] xor exp[i - 5] xor exp[i - 6] xor exp[i - 8]
        for (i in 0 until 255) log[exp[i]] = i
    }

    private fun multiply(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else exp[(log[a] + log[b]) % 255]

    /** Coefficients of (x + α^0)(x + α^1)…(x + α^(degree-1)), highest power first. */
    private fun generator(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor multiply(poly[j], exp[i])
            }
            poly = next
        }
        return poly
    }

    /** The remainder of data(x) · x^ecCount divided by the generator: the error-correction codewords. */
    fun remainder(data: IntArray, ecCount: Int): IntArray {
        val gen = generator(ecCount)
        val rem = IntArray(ecCount)
        for (d in data) {
            val factor = d xor rem[0]
            rem.copyInto(rem, 0, 1)
            rem[ecCount - 1] = 0
            if (factor != 0) for (j in 0 until ecCount) rem[j] = rem[j] xor multiply(gen[j + 1], factor)
        }
        return rem
    }
}
