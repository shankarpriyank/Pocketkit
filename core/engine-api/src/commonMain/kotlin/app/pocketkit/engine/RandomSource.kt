package app.pocketkit.engine

/**
 * Where random generators get their bytes. The shipped app always uses [secureRandomSource];
 * parity tests feed the same fixed byte stream the JavaScript harness used in place of
 * `crypto.getRandomValues`, so outputs match character for character.
 */
fun interface RandomSource {
    /** Fills [bytes] with random bytes, like `crypto.getRandomValues(new Uint8Array(n))`. */
    fun fill(bytes: ByteArray)
}

/** Cryptographically secure randomness from the platform. */
expect fun secureRandomSource(): RandomSource

/** Replays [stream] in order, wrapping around at the end. For tests only. */
class FixedRandomSource(private val stream: ByteArray) : RandomSource {
    private var position = 0

    init {
        require(stream.isNotEmpty())
    }

    override fun fill(bytes: ByteArray) {
        for (i in bytes.indices) {
            bytes[i] = stream[position]
            position = (position + 1) % stream.size
        }
    }
}

/** Fills a typed array the way `crypto.getRandomValues(new Uint32Array(n))` does (little-endian). */
fun RandomSource.nextUInt32s(count: Int): LongArray {
    val bytes = ByteArray(count * 4)
    fill(bytes)
    return LongArray(count) { i ->
        val b0 = bytes[i * 4].toLong() and 0xff
        val b1 = bytes[i * 4 + 1].toLong() and 0xff
        val b2 = bytes[i * 4 + 2].toLong() and 0xff
        val b3 = bytes[i * 4 + 3].toLong() and 0xff
        b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }
}

/** Like `crypto.getRandomValues(new Uint8Array(n))`, as unsigned values 0..255. */
fun RandomSource.nextUInt8s(count: Int): IntArray {
    val bytes = ByteArray(count)
    fill(bytes)
    return IntArray(count) { bytes[it].toInt() and 0xff }
}
