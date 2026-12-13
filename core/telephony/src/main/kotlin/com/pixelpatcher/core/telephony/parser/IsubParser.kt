package com.pixelpatcher.core.telephony.parser

data class ParsedSubscription(
    val subId: Int,
    val slotIndex: Int,
    val isEmbedded: Boolean,
    val carrierId: Int,
    val displayName: String,
    val carrierName: String,
    val mcc: String,
    val mnc: String,
    val countryIso: String,
    val isEnhanced4GModeEnabled: Boolean,
    val isVideoTelephonyEnabled: Boolean,
    val isWifiCallingEnabled: Boolean,
    val isWifiCallingEnabledForRoaming: Boolean,
    val crossSimCallingEnabled: Boolean,
    val isVoImsOptInEnabled: Boolean,
    val rawWifiCallingEnabled: Int = if (isWifiCallingEnabled) 1 else 0,
    val wifiCallingMode: Int = -1
)

/**
 * Pure parser for AOSP `dumpsys isub` output (Android 14–17 SubscriptionManagerService).
 * Extracts strictly the `Active subscriptions:` entries and parses key=value tokens safely
 * even when carrierName / displayName contain spaces.
 */
object IsubParser {

    private val entryStartRegex = Regex("""\[SubscriptionInfo(?:Internal)?:\s*""")
    private val keyTokenRegex = Regex("""(?:^|\s)([a-zA-Z][a-zA-Z0-9_]*)=""")

    fun parseActiveSubscriptions(dumpsysOutput: String): List<ParsedSubscription> {
        if (dumpsysOutput.isBlank()) return emptyList()

        val activeSection = extractActiveSection(dumpsysOutput)
        val bodies = extractBalancedEntryBodies(activeSection)
        if (bodies.isEmpty()) return emptyList()

        return bodies.mapNotNull { body ->
            val fields = parseKeyValues(body)
            val subId = fields["id"]?.toIntOrNull() ?: return@mapNotNull null
            val slotIndex = fields["simSlotIndex"]?.toIntOrNull() ?: -1
            if (slotIndex < 0) return@mapNotNull null

            val mcc = fields["mcc"].orEmpty().trim()
            val mnc = fields["mnc"].orEmpty().trim()
            val rawDisplay = fields["displayName"].orEmpty().trim()
            val rawCarrier = fields["carrierName"].orEmpty().trim()

            ParsedSubscription(
                subId = subId,
                slotIndex = slotIndex,
                isEmbedded = parseFlag(fields["isEmbedded"]),
                carrierId = fields["carrierId"]?.toIntOrNull() ?: -1,
                displayName = rawDisplay.ifEmpty { rawCarrier.ifEmpty { "SIM ${slotIndex + 1}" } },
                carrierName = rawCarrier.ifEmpty { rawDisplay.ifEmpty { "SIM ${slotIndex + 1}" } },
                mcc = mcc,
                mnc = mnc,
                countryIso = fields["countryIso"].orEmpty().trim(),
                isEnhanced4GModeEnabled = parseFlag(fields["isEnhanced4GModeEnabled"]),
                isVideoTelephonyEnabled = parseFlag(fields["isVideoTelephonyEnabled"]),
                isWifiCallingEnabled = parseFlag(fields["isWifiCallingEnabled"]),
                isWifiCallingEnabledForRoaming = parseFlag(fields["isWifiCallingEnabledForRoaming"]),
                crossSimCallingEnabled = parseFlag(fields["crossSimCallingEnabled"]),
                isVoImsOptInEnabled = parseFlag(fields["isVoImsOptInEnabled"]),
                rawWifiCallingEnabled = fields["isWifiCallingEnabled"]?.toIntOrNull()
                    ?: if (parseFlag(fields["isWifiCallingEnabled"])) 1 else -1,
                wifiCallingMode = parseWfcMode(fields["wifiCallingMode"])
            )
        }.sortedBy { it.slotIndex }
    }

    private fun extractBalancedEntryBodies(section: String): List<String> {
        val results = mutableListOf<String>()
        var searchFrom = 0
        while (searchFrom < section.length) {
            val match = entryStartRegex.find(section, searchFrom) ?: break
            val contentStart = match.range.last + 1
            var depth = 1
            var i = contentStart
            while (i < section.length && depth > 0) {
                when (section[i]) {
                    '[' -> depth++
                    ']' -> depth--
                }
                i++
            }
            if (depth == 0) {
                results.add(section.substring(contentStart, i - 1))
                searchFrom = i
            } else {
                break
            }
        }
        return results
    }

    private fun extractActiveSection(dumpsysOutput: String): String {
        val lines = dumpsysOutput.lines()
        val startIdx = lines.indexOfFirst { it.trim().startsWith("Active subscriptions:") }
        if (startIdx < 0) return dumpsysOutput

        val sb = StringBuilder()
        for (i in (startIdx + 1) until lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.startsWith("All subscriptions:") ||
                trimmed.startsWith("SubscriptionInfo") && !trimmed.startsWith("[") ||
                trimmed.startsWith("Default ") ||
                trimmed.startsWith("Local logs:")
            ) {
                break
            }
            sb.appendLine(line)
        }
        return sb.toString()
    }

    internal fun parseKeyValues(body: String): Map<String, String> {
        val matches = keyTokenRegex.findAll(body).toList()
        if (matches.isEmpty()) return emptyMap()

        val result = LinkedHashMap<String, String>(matches.size)
        for (i in matches.indices) {
            val key = matches[i].groupValues[1]
            val valueStart = matches[i].range.last + 1
            val valueEnd = if (i + 1 < matches.size) matches[i + 1].range.first else body.length
            val value = body.substring(valueStart, valueEnd).trim()
            result[key] = value
        }
        return result
    }

    private fun parseFlag(raw: String?): Boolean {
        if (raw == null) return false
        return raw == "1" || raw.equals("true", ignoreCase = true)
    }

    private fun parseWfcMode(raw: String?): Int {
        val token = raw?.trim().orEmpty()
        if (token.isEmpty()) return -1
        token.toIntOrNull()?.let { return it }
        return when (token.uppercase()) {
            "WIFI_ONLY", "WFC_MODE_WIFI_ONLY" -> 0
            "CELLULAR_PREFERRED", "WFC_MODE_CELLULAR_PREFERRED" -> 1
            "WIFI_PREFERRED", "WFC_MODE_WIFI_PREFERRED" -> 2
            else -> -1
        }
    }
}
