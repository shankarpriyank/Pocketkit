package app.pocketkit.engines.utilities.qr

/** What a payload is, for the headline: the site's `describePayload`. */
data class PayloadDescription(val kind: String, val label: String)

/**
 * The text the site puts in the code for each type (`qrPayload`), and how it describes a payload.
 * Field keys are the site's: url, text, to, subject, body, phone, message, ssid, password,
 * security, hidden ("true"/"false"), first, last, org, title, email, lat, lng. A missing field
 * (null) is `undefined` on the site; an empty one is "".
 */
object QrPayload {
    val KINDS = listOf("url", "text", "wifi", "email", "phone", "sms", "vcard", "geo")

    /** The payload for [kind], or null for a kind the site doesn't have. */
    fun build(kind: String, fields: Map<String, String?>): String? {
        fun field(key: String): String? = fields[key]
        fun truthy(key: String): String? = field(key)?.takeIf { it.isNotEmpty() }
        return when (kind) {
            "url" -> field("url")?.let(JsText::trim) ?: ""
            "text" -> field("text") ?: ""
            "email" -> {
                val pairs = listOfNotNull(truthy("subject")?.let { "subject" to it }, truthy("body")?.let { "body" to it })
                val query = JsText.formEncodeWithPercent20(pairs)
                "mailto:${field("to") ?: ""}${if (query.isNotEmpty()) "?$query" else ""}"
            }
            "phone" -> "tel:${dialable(field("phone") ?: "")}"
            "sms" -> "SMSTO:${dialable(field("phone") ?: "")}:${field("message") ?: ""}"
            "wifi" -> wifi(
                ssid = field("ssid") ?: "",
                password = field("password") ?: "",
                security = field("security"),
                hidden = field("hidden") == "true",
            )
            "vcard" -> vcard(fields)
            "geo" -> "geo:${field("lat") ?: "0"},${field("lng") ?: "0"}"
            else -> null
        }
    }

    /** `WIFI:T:<security>;S:<ssid>;P:<password>;H:true;;` with `\ ; , : "` escaped; no P for open networks. */
    fun wifi(ssid: String, password: String, security: String?, hidden: Boolean): String = buildString {
        append("WIFI:T:").append(security?.ifEmpty { null } ?: "WPA").append(';')
        append("S:").append(escape(ssid)).append(';')
        if (security != "nopass") append("P:").append(escape(password)).append(';')
        if (hidden) append("H:true;")
        append(';')
    }

    /** A vCard 3.0 the way the site writes it: names, organisation and title escaped; phone, email and URL as typed. */
    private fun vcard(fields: Map<String, String?>): String {
        fun truthy(key: String): String? = fields[key]?.takeIf { it.isNotEmpty() }
        val first = fields["first"]
        val last = fields["last"]
        val lines = mutableListOf(
            "BEGIN:VCARD",
            "VERSION:3.0",
            "N:${escape(last ?: "")};${escape(first ?: "")};;;",
            "FN:${escape(listOfNotNull(first, last).filter { it.isNotEmpty() }.joinToString(" "))}",
        )
        truthy("org")?.let { lines += "ORG:${escape(it)}" }
        truthy("title")?.let { lines += "TITLE:${escape(it)}" }
        truthy("phone")?.let { lines += "TEL;TYPE=CELL:$it" }
        truthy("email")?.let { lines += "EMAIL:$it" }
        truthy("url")?.let { lines += "URL:$it" }
        lines += "END:VCARD"
        return lines.joinToString("\n")
    }

    /** `replace(/([\\;,:"])/g, "\\$1")`. */
    internal fun escape(s: String): String = buildString(s.length) {
        for (c in s) {
            if (c == '\\' || c == ';' || c == ',' || c == ':' || c == '"') append('\\')
            append(c)
        }
    }

    /** `replace(/[^\d+]/g, "")`: ASCII digits and plus signs only. */
    private fun dialable(s: String): String = s.filter { it in '0'..'9' || it == '+' }

    fun describe(payload: String): PayloadDescription {
        val e = payload
        return when {
            JsText.startsWithIgnoreAsciiCase(e, "http://") || JsText.startsWithIgnoreAsciiCase(e, "https://") -> PayloadDescription("url", "Link")
            JsText.startsWithIgnoreAsciiCase(e, "mailto:") -> PayloadDescription("email", "Email")
            JsText.startsWithIgnoreAsciiCase(e, "tel:") -> PayloadDescription("phone", "Phone number")
            JsText.startsWithIgnoreAsciiCase(e, "WIFI:") -> {
                val ssid = wifiSsid(e)
                PayloadDescription("wifi", "Wi-Fi network${if (!ssid.isNullOrEmpty()) " “$ssid”" else ""}")
            }
            JsText.startsWithIgnoreAsciiCase(e, "BEGIN:VCARD") -> PayloadDescription("vcard", "Contact card")
            JsText.startsWithIgnoreAsciiCase(e, "geo:") -> PayloadDescription("geo", "Location")
            JsText.startsWithIgnoreAsciiCase(e, "SMSTO:") -> PayloadDescription("sms", "Text message")
            else -> PayloadDescription("text", "Text")
        }
    }

    /**
     * `e.match(/S:((?:\\.|[^;])*)/)?.[1]?.replace(/\\(.)/g, "$1")`: the text after the first "S:"
     * up to an unescaped ";", then unescaped. `.` does not match line terminators.
     */
    private fun wifiSsid(e: String): String? {
        val start = e.indexOf("S:").takeIf { it >= 0 }?.plus(2) ?: return null
        var end = start
        while (end < e.length) {
            end += when {
                e[end] == '\\' && end + 1 < e.length && !JsText.isLineTerminator(e[end + 1]) -> 2
                e[end] != ';' -> 1
                else -> break
            }
        }
        val raw = e.substring(start, end)
        return buildString {
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '\\' && i + 1 < raw.length && !JsText.isLineTerminator(raw[i + 1])) {
                    append(raw[i + 1])
                    i += 2
                } else {
                    append(raw[i])
                    i++
                }
            }
        }
    }
}
