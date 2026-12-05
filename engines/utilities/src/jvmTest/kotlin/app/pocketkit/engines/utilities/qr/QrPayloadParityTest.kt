package app.pocketkit.engines.utilities.qr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wi-Fi, contact card and other payloads, and the payload description, against the site. */
class QrPayloadParityTest {

    @Test
    fun payloadsMatch() {
        val cases = QrFixtures.cases("payload.json")
        assertTrue(cases.size >= 50)
        for ((i, case) in cases.withIndex()) {
            val kind = case["kind"].str!!
            val fields = case["fields"]!!.fieldMap()
            val payload = QrPayload.build(kind, fields)
            assertEquals(case["payload"].str, payload, "payload #$i $kind $fields")
            assertEquals(case["describe"].str, QrPayload.describe(payload!!).label, "describe #$i $kind")
        }
    }

    @Test
    fun descriptionsMatch() {
        for ((i, case) in QrFixtures.cases("describe.json").withIndex()) {
            val text = case["text"].str!!
            val description = QrPayload.describe(text)
            assertEquals(case["label"].str, description.label, "describe #$i \"${describeText(text)}\"")
            assertEquals(case["kind"].str, description.kind, "describe kind #$i \"${describeText(text)}\"")
        }
    }

    @Test
    fun unknownKindHasNoPayload() {
        assertNull(QrPayload.build("bogus", emptyMap()))
    }
}
