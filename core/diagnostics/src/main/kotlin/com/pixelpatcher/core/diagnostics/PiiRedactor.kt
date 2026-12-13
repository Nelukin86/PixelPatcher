package com.pixelpatcher.core.diagnostics

/**
 * Strictly masks personally identifiable telemetry (IMEI, IMSI, ICCID, phone numbers / MSISDN,
 * IPv4 / IPv6 addresses) before exporting diagnostic reports or displaying shareable summaries.
 */
object PiiRedactor {

    private val labelledIdRegex = Regex(
        pattern = """(?i)\b(imei|imsi|iccid|msisdn|meid|subscriberId)\s*[:=]\s*["']?[\d+]{6,22}["']?"""
    )

    // ICCID (19-20 digits) & IMEI/IMSI (14-16 digits)
    private val longNumericIdRegex = Regex("""(?<!\d)\d{14,20}(?!\d)""")

    // SIP/tel URI numbers e.g. sip:+79161234567@ims... or tel:+79161234567
    private val uriPhoneRegex = Regex("""(?i)(sip:|tel:)\+?\d{7,15}""")

    // International or formatted phone numbers (+7..., +1-555-..., 8 (916) ...)
    private val phoneNumberRegex = Regex("""(?<!\w)\+\d[\d\s\-()]{7,18}\d(?!\w)""")

    // IPv4 addresses (skip localhost 127.0.0.1)
    private val ipv4Regex = Regex(
        """\b(?!127\.0\.0\.1\b)(?:(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\b"""
    )

    // IPv6 addresses (compressed with '::' or 4+ hextets, excluding '::1' and HH:MM:SS timestamps)
    private val ipv6Regex = Regex(
        """(?i)(?<![:\w])(?!::1(?![:\w]))(?:(?:[0-9a-f]{1,4}:){1,7}:(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*)?|(?:[0-9a-f]{1,4}:){3,7}[0-9a-f]{1,4}|::(?:[0-9a-f]{1,4}:){0,6}[0-9a-f]{1,4})(?:%[0-9a-z._-]+)?(?![:\w])"""
    )

    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var text = input
        text = labelledIdRegex.replace(text) { match ->
            val key = match.groupValues[1]
            "$key=[REDACTED]"
        }
        text = uriPhoneRegex.replace(text) { match ->
            "${match.groupValues[1]}[PHONE_REDACTED]"
        }
        text = phoneNumberRegex.replace(text, "[PHONE_REDACTED]")
        text = longNumericIdRegex.replace(text, "[ID_REDACTED]")
        text = ipv4Regex.replace(text, "[IP_REDACTED]")
        text = ipv6Regex.replace(text, "[IPV6_REDACTED]")
        return text
    }
}
