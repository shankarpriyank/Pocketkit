package app.pocketkit.engines.security

import app.pocketkit.engine.JsNumbers
import app.pocketkit.engine.RandomSource
import app.pocketkit.engine.nextUInt32s
import kotlin.math.floor
import kotlin.math.pow

/** Options of the "Password" mode, with the site's keys. [length] is not yet clamped. */
internal data class PasswordOptions(
    val length: Double,
    val lower: Boolean,
    val upper: Boolean,
    val digits: Boolean,
    val symbols: Boolean,
    val avoidAmbiguous: Boolean,
)

/** Options of the "Passphrase" mode, with the site's keys. [words] is not yet clamped. */
internal data class PassphraseOptions(
    val words: Double,
    val separator: String,
    val capitalize: Boolean,
    val includeNumber: Boolean,
)

/** The strength meter: the site's label and how many of its five segments are filled, minus one. */
internal data class Strength(val label: String, val level: Int)

/**
 * The site's generators and strength estimate, ported from Jellykit's password-generator chunk.
 * Every draw goes through [randomInt], which consumes the [RandomSource] exactly the way the site
 * consumes `crypto.getRandomValues`, so a fixed byte stream gives the site's output.
 */
internal object PasswordGenerator {

    val WORDS: List<String> = PASSPHRASE_WORDS

    /** Character classes in the order the site draws them (its object key order). */
    val CHARSETS: List<Pair<String, String>> = listOf(
        "lower" to "abcdefghijklmnopqrstuvwxyz",
        "upper" to "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
        "digits" to "0123456789",
        "symbols" to "!@#$%^&*()-_=+[]{};:,.<>/?~",
    )

    /** Removed by "Skip look-alikes". */
    private const val LOOK_ALIKES = "Il1O0o"

    /** Alphabets of the "Random string" mode. A preset may pick any of these; "custom" only the person can. */
    val ALPHABETS: Map<String, String> = linkedMapOf(
        "alnum" to "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789",
        "lower" to "abcdefghijklmnopqrstuvwxyz0123456789",
        "hex" to "0123456789abcdef",
        "digits" to "0123456789",
        "base58" to "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz",
    )

    private const val TWO_POW_32 = 0x100000000L

    /** An unbiased integer in `0 until max`: one 32-bit draw at a time, rejecting the uneven tail. */
    fun randomInt(random: RandomSource, max: Int): Int {
        require(max > 0) { "max out of range" }
        val limit = (TWO_POW_32 / max) * max
        while (true) {
            val value = random.nextUInt32s(1)[0]
            if (value < limit) return (value % max).toInt()
        }
    }

    /** The classes switched on, each without look-alikes when asked. */
    private fun characterSets(options: PasswordOptions): List<String> {
        val enabled = mapOf(
            "lower" to options.lower,
            "upper" to options.upper,
            "digits" to options.digits,
            "symbols" to options.symbols,
        )
        return CHARSETS.filter { (key, _) -> enabled.getValue(key) }.map { (_, chars) ->
            if (options.avoidAmbiguous) chars.filterNot { it in LOOK_ALIKES } else chars
        }
    }

    /**
     * One character from each class, the rest from all of them, then a Fisher–Yates shuffle.
     * The length is clamped to at least one character per class and at most 256. Empty when no class is on.
     */
    fun generatePassword(random: RandomSource, options: PasswordOptions): String {
        val sets = characterSets(options)
        if (sets.isEmpty()) return ""
        val pool = sets.joinToString("")
        // Math.max(sets, Math.min(256, Math.floor(length))); NaN stays NaN and stops the fill loop, as in JS.
        val target = maxOf(sets.size.toDouble(), minOf(256.0, floor(options.length)))
        val chars = sets.map { it[randomInt(random, it.length)] }.toMutableList()
        while (chars.size < target) chars += pool[randomInt(random, pool.length)]
        for (i in chars.size - 1 downTo 1) {
            val j = randomInt(random, i + 1)
            val swap = chars[i]
            chars[i] = chars[j]
            chars[j] = swap
        }
        return chars.joinToString("")
    }

    fun poolSize(options: PasswordOptions): Int = characterSets(options).sumOf { it.length }

    /** Between 2 and 20 words from [WORDS]; optionally one digit appended to one random word. */
    fun generatePassphrase(random: RandomSource, options: PassphraseOptions): String {
        val count = arrayLength(maxOf(2.0, minOf(20.0, options.words)))
        val words = MutableList(count) {
            val word = WORDS[randomInt(random, WORDS.size)]
            if (options.capitalize) word.replaceFirstChar { it.uppercaseChar() } else word
        }
        if (options.includeNumber) {
            // `words[t(words.length)] += String(t(10))`: JS picks the word before the digit.
            val index = randomInt(random, words.size)
            words[index] += randomInt(random, 10).toString()
        }
        return words.joinToString(options.separator)
    }

    fun passphraseEntropy(options: PassphraseOptions): Double {
        val words = maxOf(2.0, minOf(20.0, options.words))
        return words * JsMath.log2(WORDS.size.toDouble()) + if (options.includeNumber) JsMath.log2(10 * words) else 0.0
    }

    /**
     * [length] (1 to 4096) characters picked from [alphabet] after removing repeated characters.
     * Like the site, repeats are found per code point but characters are picked per UTF-16 unit,
     * so an alphabet with emoji can give half of a surrogate pair. Empty for an empty alphabet.
     */
    fun randomString(random: RandomSource, length: Double, alphabet: String): String {
        val chars = distinctCodePoints(alphabet).joinToString("")
        if (chars.isEmpty()) return ""
        val count = arrayLength(maxOf(1.0, minOf(4096.0, length)))
        return buildString(count) {
            repeat(count) { append(chars[randomInt(random, chars.length)]) }
        }
    }

    /** `new Set(alphabet).size`: distinct code points. */
    fun distinctCount(alphabet: String): Int = distinctCodePoints(alphabet).size

    /** The string's code points in first-seen order, like `[...new Set(string)]`. Lone surrogates count as their own. */
    private fun distinctCodePoints(text: String): Set<String> {
        val seen = LinkedHashSet<String>()
        var i = 0
        while (i < text.length) {
            val pair = text[i].isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()
            val end = if (pair) i + 2 else i + 1
            seen += text.substring(i, end)
            i = end
        }
        return seen
    }

    fun randomBytes(random: RandomSource, count: Int): ByteArray = ByteArray(count).also { random.fill(it) }

    fun toHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (byte in bytes) {
            val v = byte.toInt() and 0xff
            append(HEX[v shr 4])
            append(HEX[v and 0xf])
        }
    }

    /** `btoa` over the bytes; the URL-safe form swaps `+/` for `-_` and drops the `=` padding. */
    fun toBase64(bytes: ByteArray, urlSafe: Boolean = false): String {
        val out = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xff
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xff else 0
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xff else 0
            val n = (b0 shl 16) or (b1 shl 8) or b2
            out.append(BASE64[(n shr 18) and 63])
            out.append(BASE64[(n shr 12) and 63])
            out.append(if (i + 1 < bytes.size) BASE64[(n shr 6) and 63] else '=')
            out.append(if (i + 2 < bytes.size) BASE64[n and 63] else '=')
            i += 3
        }
        val standard = out.toString()
        return if (urlSafe) standard.replace('+', '-').replace('/', '_').trimEnd('=') else standard
    }

    /** "Same key, other encodings" for the first secret key, or null when there is no key (the site shows none). */
    fun secretEncodings(key: ByteArray): List<Pair<String, String>>? {
        if (key.isEmpty()) return null
        return listOf(
            "Hex" to toHex(key),
            "Base64" to toBase64(key),
            "Base64URL" to toBase64(key, urlSafe = true),
        )
    }

    /** `length × log2(pool)`, or 0 when the pool has fewer than two characters. Uses the unclamped length, like the site. */
    fun entropyBits(pool: Int, length: Double): Double = if (pool > 1) length * JsMath.log2(pool.toDouble()) else 0.0

    fun strength(bits: Double): Strength = when {
        bits < 40 -> Strength("Weak", 0)
        bits < 60 -> Strength("Fair", 1)
        bits < 80 -> Strength("Strong", 2)
        bits < 128 -> Strength("Very strong", 3)
        else -> Strength("Excellent", 4)
    }

    private const val YEAR = 31_557_600.0 // 0x1e187e0, a Julian year in seconds

    private val CRACK_UNITS: List<Pair<Double, String>> = listOf(
        YEAR * 1e9 to "billion years",
        YEAR * 1e6 to "million years",
        31_557_600_000.0 to "thousand years",
        YEAR to "years",
        86_400.0 to "days",
        3_600.0 to "hours",
        60.0 to "minutes",
    )

    /** Average time to find the secret by trying half of all `2^bits` guesses at ten billion a second. */
    fun crackTime(bits: Double): String {
        // V8 computes `2 ** bits` with the platform's libm pow, and so does kotlin.math.pow.
        val seconds = 2.0.pow(bits) / 2 / 1e10
        if (seconds > YEAR * 1e12) return "far longer than the age of the universe"
        for ((unitSeconds, unit) in CRACK_UNITS) {
            if (seconds >= unitSeconds) return "${JsNumbers.jsToLocaleString(JsMath.round(seconds / unitSeconds))} $unit"
        }
        return if (seconds < 1) "instantly" else "${JsNumbers.jsToString(JsMath.round(seconds))} seconds"
    }

    /** The meter's sentence after the label, word for word: "129 bits of entropy · ~… to brute-force offline". */
    fun meterDetail(bits: Double): String =
        "${JsNumbers.jsToString(JsMath.round(bits))} bits of entropy · ~${crackTime(bits)} to brute-force offline"

    /** `Array.from({ length })`: ToLength, so fractions are dropped and NaN gives 0. */
    private fun arrayLength(length: Double): Int = when {
        length.isNaN() || length <= 0 -> 0
        else -> minOf(floor(length), Int.MAX_VALUE.toDouble()).toInt()
    }

    private const val HEX = "0123456789abcdef"
    private const val BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
}
