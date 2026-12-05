package app.pocketkit.engines.security

import app.pocketkit.engine.FixedRandomSource
import app.pocketkit.engines.security.PasswordGeneratorFixtures.cases
import app.pocketkit.engines.security.PasswordGeneratorFixtures.bool
import app.pocketkit.engines.security.PasswordGeneratorFixtures.int
import app.pocketkit.engines.security.PasswordGeneratorFixtures.num
import app.pocketkit.engines.security.PasswordGeneratorFixtures.number
import app.pocketkit.engines.security.PasswordGeneratorFixtures.obj
import app.pocketkit.engines.security.PasswordGeneratorFixtures.str
import app.pocketkit.engines.security.PasswordGeneratorFixtures.strings
import app.pocketkit.engines.security.PasswordGeneratorFixtures.toOptionValue
import app.pocketkit.engines.security.PasswordGeneratorFixtures.hexToBytes
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Function-level parity with the site's reference functions (parity/harness/password-generator/reference.mjs). */
class PasswordGeneratorParityTest {

    private fun source(case: kotlinx.serialization.json.JsonObject) = FixedRandomSource(hexToBytes(case.str("stream")))

    /** Runs every case and reports all mismatches at once, so one failure doesn't hide the rest. */
    private fun <T> checkAll(name: String, cases: List<T>, check: (T) -> List<String>) {
        val failures = cases.flatMapIndexed { index, case ->
            try {
                check(case).map { "#$index $it" }
            } catch (e: Throwable) {
                listOf("#$index threw $e")
            }
        }
        if (failures.isNotEmpty()) {
            fail("$name: ${failures.size} mismatches in ${cases.size} cases\n" + failures.take(25).joinToString("\n"))
        }
    }

    private fun MutableList<String>.expect(what: String, expected: Any?, actual: Any?) {
        if (expected != actual) add("$what: expected <$expected> but was <$actual>")
    }

    private fun MutableList<String>.expectMeter(case: kotlinx.serialization.json.JsonObject, bits: Double) {
        val strength = PasswordGenerator.strength(bits)
        expect("label", case.str("label"), strength.label)
        expect("level", case.int("level"), strength.level)
        expect("crackTime", case.str("crackTime"), PasswordGenerator.crackTime(bits))
        expect("detail", case.str("detail"), PasswordGenerator.meterDetail(bits))
    }

    @Test
    fun constantsMatchTheSite() {
        val constants = PasswordGeneratorFixtures.load("constants.json")
        assertEquals(constants.strings("words"), PasswordGenerator.WORDS)
        val charsets = constants.obj("charsets")
        assertEquals(charsets.keys.toList(), PasswordGenerator.CHARSETS.map { it.first })
        assertEquals(charsets.values.map { it.jsonPrimitive.content }, PasswordGenerator.CHARSETS.map { it.second })
        val alphabets = constants.obj("alphabets")
        assertEquals(alphabets.mapValues { it.value.jsonPrimitive.content }, PasswordGenerator.ALPHABETS)
        assertEquals(constants.strings("presetAlphabets"), PasswordGenerator.ALPHABETS.keys.toList())
    }

    @Test
    fun passwords() = checkAll("password.json", cases("password.json")) { case ->
        val o = case.obj("options")
        val options = PasswordOptions(
            length = o.num("length"),
            lower = o.bool("lower"),
            upper = o.bool("upper"),
            digits = o.bool("digits"),
            symbols = o.bool("symbols"),
            avoidAmbiguous = o.bool("avoidAmbiguous"),
        )
        buildList {
            expect("password ($o, ${case.str("style")})", case.str("password"), PasswordGenerator.generatePassword(source(case), options))
            expect("poolSize", case.int("poolSize"), PasswordGenerator.poolSize(options))
            val bits = PasswordGenerator.entropyBits(PasswordGenerator.poolSize(options), options.length)
            expect("entropyBits", case.num("entropyBits"), bits)
            expectMeter(case, bits)
        }
    }

    @Test
    fun passphrases() = checkAll("passphrase.json", cases("passphrase.json")) { case ->
        val o = case.obj("options")
        val options = PassphraseOptions(
            words = o.num("words"),
            separator = o.str("separator"),
            capitalize = o.bool("capitalize"),
            includeNumber = o.bool("includeNumber"),
        )
        buildList {
            expect("passphrase ($o, ${case.str("style")})", case.str("passphrase"), PasswordGenerator.generatePassphrase(source(case), options))
            val bits = PasswordGenerator.passphraseEntropy(options)
            expect("entropyBits", case.num("entropyBits"), bits)
            expectMeter(case, bits)
        }
    }

    @Test
    fun randomStrings() = checkAll("random.json", cases("random.json")) { case ->
        val key = case.str("alphabet")
        val alphabet = if (key == "custom") case.str("custom") else PasswordGenerator.ALPHABETS.getValue(key)
        val length = case.num("length")
        buildList {
            expect("value ($key ${case.str("custom")} x$length, ${case.str("style")})", case.str("value"), PasswordGenerator.randomString(source(case), length, alphabet))
            expect("distinct", case.int("distinct"), PasswordGenerator.distinctCount(alphabet))
            val bits = PasswordGenerator.entropyBits(PasswordGenerator.distinctCount(alphabet), length)
            expect("entropyBits", case.num("entropyBits"), bits)
            expectMeter(case, bits)
        }
    }

    @Test
    fun secrets() = checkAll("secret.json", cases("secret.json")) { case ->
        val size = case.int("bytes")
        val bytes = PasswordGenerator.randomBytes(source(case), size)
        buildList {
            expect("hex ($size bytes, ${case.str("style")})", case.str("hex"), PasswordGenerator.toHex(bytes))
            expect("base64", case.str("base64"), PasswordGenerator.toBase64(bytes))
            expect("base64url", case.str("base64url"), PasswordGenerator.toBase64(bytes, urlSafe = true))
            val encodings = case["encodings"]!!
            val expectedEncodings = if (encodings is JsonNull) null else encodings.jsonArray.map { pair ->
                pair.jsonArray.let { it[0].jsonPrimitive.content to it[1].jsonPrimitive.content }
            }
            expect("encodings", expectedEncodings, PasswordGenerator.secretEncodings(bytes))
            val bits = 8.0 * size
            expect("entropyBits", case.num("entropyBits"), bits)
            expectMeter(case, bits)
        }
    }

    @Test
    fun strengthAndCrackTime() = checkAll("strength.json", cases("strength.json")) { case ->
        val bits = case.num("bits")
        buildList {
            expectMeter(case, bits)
            expect("text", case.str("text"), PasswordGenerator.strength(bits).label + " · " + PasswordGenerator.meterDetail(bits))
        }
    }

    @Test
    fun log2MatchesV8() = checkAll("math.json log2", cases("math.json").filter { it.str("fn") == "log2" }) { case ->
        val x = case["x"]!!.jsonPrimitive.number()
        buildList { expect("log2($x)", case["y"]!!.jsonPrimitive.number(), JsMath.log2(x)) }
    }

    @Test
    fun roundMatchesV8() = checkAll("math.json round", cases("math.json").filter { it.str("fn") == "round" }) { case ->
        val x = case.num("x")
        buildList { expect("round($x)", case.num("y"), JsMath.round(x)) }
    }

    /**
     * V8 hands `2 ** bits` to the platform libm, so the site itself differs between platforms in the
     * last bit. The fixture holds macOS values (Apple's libm, the same pow Kotlin/Native calls on iOS);
     * the JVM's pow may be one ulp away. The text that depends on it is checked exactly in strength.json.
     */
    @Test
    fun pow2IsWithinOneUlpOfV8() = checkAll("math.json pow2", cases("math.json").filter { it.str("fn") == "pow2" }) { case ->
        val x = case.num("x")
        val expected = case["y"]!!.jsonPrimitive.number()
        val actual = 2.0.pow(x)
        buildList {
            if (expected != actual && !(expected.isFinite() && kotlin.math.abs(expected - actual) <= Math.ulp(expected))) {
                add("2 ** $x: expected <$expected> but was <$actual>")
            }
        }
    }

    @Test
    fun fixturesCoverEveryStreamStyle() {
        val styles = cases("password.json").map { it.str("style") }.toSet()
        assertTrue(styles.containsAll(listOf("random", "rejecting", "nearlimit", "zeros", "short")), "styles: $styles")
        // The fixtures exercise rejection sampling: at least one stream contains a rejected word.
        assertTrue(cases("password.json").any { it.str("stream").contains("ffffffff") })
        // Every registry tool backed by this implementation has whole-flow cases.
        assertEquals(
            setOf("password-generator", "passphrase-generator", "random-string", "secret-generator", "random-hex", "random-base64", "pin-generator"),
            cases("engine.json").map { it.str("tool") }.toSet(),
        )
    }
}
