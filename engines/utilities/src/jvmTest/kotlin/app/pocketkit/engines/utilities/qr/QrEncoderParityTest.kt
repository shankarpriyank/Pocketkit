package app.pocketkit.engines.utilities.qr

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The encoder against the site's own makeQr and the bundled qrcode-generator library. */
class QrEncoderParityTest {

    @Test
    fun siteMakeQrMatchesForEveryText() {
        val cases = QrFixtures.cases("site.json")
        assertTrue(cases.size >= 300)
        for ((i, case) in cases.withIndex()) {
            val text = case["text"].str!!
            val level = QrErrorCorrection.valueOf(case["level"].str!!)
            val expect = case["expect"]!!.jsonObject
            val context = "site #$i ${case["label"].str} $level \"${describeText(text)}\""
            when (expect["error"].str) {
                null -> {
                    val m = QrEncoder.encodeText(text, level)
                    assertEquals(expect["version"].int, m.version, "$context: version")
                    assertEquals(expect["mask"].int, m.mask, "$context: mask")
                    assertEquals(expect["bytes"].int, Utf8.byteLength(text), "$context: bytes")
                    assertRows(expect["rows"].strings, m, context)
                }
                "QrTooLongError" -> {
                    val e = assertFailsWith<QrTooLongException>(context) { QrEncoder.encodeText(text, level) }
                    assertEquals(expect["message"].str, e.message, context)
                }
                "URIError" -> assertFailsWith<QrMalformedTextException>(context) { QrEncoder.encodeText(text, level) }
                else -> error("unknown error kind in fixture: $expect")
            }
        }
    }

    @Test
    fun libraryMatchesForSegmentsVersionsAndMasks() {
        val cases = QrFixtures.cases("library.json")
        assertTrue(cases.size >= 200)
        for ((i, case) in cases.withIndex()) {
            val level = QrErrorCorrection.valueOf(case["level"].str!!)
            val version = case["version"].int!!
            val mask = case["mask"].int
            val expect = case["expect"]!!.jsonObject
            val context = "library #$i ${case["label"].str} $level v$version mask $mask"
            val result = runCatching {
                val segments = case["segments"]!!.jsonArray.map { s ->
                    val data = s.jsonObject["data"].str!!
                    when (s.jsonObject["mode"].str) {
                        "Numeric" -> QrSegment.numeric(data)
                        "Alphanumeric" -> QrSegment.alphanumeric(data)
                        "Byte" -> QrSegment.bytes(Utf8.encode(data))
                        else -> error("mode")
                    }
                }
                QrEncoder.encode(segments, level, version, mask)
            }
            val error = expect["error"].str
            if (error == null) {
                val m = result.getOrElse { throw AssertionError("$context: unexpected ${it.message}", it) }
                assertEquals(expect["version"].int, m.version, "$context: version")
                assertEquals(expect["mask"].int, m.mask, "$context: mask")
                assertRows(expect["rows"].strings, m, context)
            } else {
                val e = result.exceptionOrNull() ?: throw AssertionError("$context: expected error $error")
                assertEquals(error, e.message, context)
            }
        }
    }

    @Test
    fun maskIsReportedInTheFormatBits() {
        // A forced mask must also be the one the matrix says it uses.
        for (mask in 0..7) {
            val m = QrEncoder.encode(listOf(QrSegment.bytes(Utf8.encode("format"))), QrErrorCorrection.Q, 0, mask)
            assertEquals(mask, m.mask)
        }
    }
}
