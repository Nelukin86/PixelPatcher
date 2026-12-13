package com.pixelpatcher.core.telephony.parser

import com.pixelpatcher.core.telephony.ApnProfile

/**
 * Pure parser for `content query --uri content://telephony/carriers` rows on Android 14–17.
 * Safely splits columns on `, key=` boundaries so commas inside `type=default,supl` are preserved.
 */
object TelephonyCarriersParser {

    private val rowPrefixRegex = Regex("""^Row:\s+\d+\s+""")
    private val columnSplitRegex = Regex(""",\s+(?=[a-zA-Z_][a-zA-Z0-9_]*=)""")

    fun parseRows(output: String, subId: Int): List<ApnProfile> {
        if (output.isBlank() || output.contains("No result found.", ignoreCase = true)) {
            return emptyList()
        }

        val profiles = mutableListOf<ApnProfile>()
        for (rawLine in output.lineSequence()) {
            val line = rawLine.trim()
            if (!line.startsWith("Row:")) continue
            val body = rowPrefixRegex.replaceFirst(line, "")
            val columns = LinkedHashMap<String, String>()

            for (token in columnSplitRegex.split(body)) {
                val eq = token.indexOf('=')
                if (eq <= 0) continue
                val key = token.substring(0, eq).trim()
                val value = token.substring(eq + 1).trim()
                columns[key] = if (value == "NULL") "" else value
            }

            val id = columns["_id"]?.toLongOrNull() ?: continue
            val carrierEnabled = columns["carrier_enabled"]?.toIntOrNull() ?: 1
            if (carrierEnabled == 0) continue

            val rawTypes = columns["type"].orEmpty()
            val types = rawTypes.split(',')
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .toSet()

            val userEditable = (columns["user_editable"]?.toIntOrNull() ?: 1) != 0
            val edited = columns["edited"]?.toIntOrNull() ?: 0
            val protocol = columns["protocol"].orEmpty().ifBlank { "IP" }.uppercase()
            val roamingProtocol = columns["roaming_protocol"].orEmpty().ifBlank { protocol }.uppercase()
            val mtuV4 = columns["mtu_v4"]?.toIntOrNull() ?: columns["mtu"]?.toIntOrNull() ?: 0
            val mtuV6 = columns["mtu_v6"]?.toIntOrNull() ?: 0

            profiles.add(
                ApnProfile(
                    id = id,
                    subId = subId,
                    name = columns["name"].orEmpty().ifBlank { columns["apn"].orEmpty() },
                    apn = columns["apn"].orEmpty(),
                    types = types,
                    protocol = protocol,
                    roamingProtocol = roamingProtocol,
                    bearerBitmask = columns["bearer_bitmask"]?.toIntOrNull() ?: 0,
                    mtuV4 = mtuV4,
                    mtuV6 = mtuV6,
                    userEditable = userEditable,
                    readOnly = !userEditable,
                    isSystemDefault = edited == 0 && !columns["name"].orEmpty().startsWith("PixelPatcher")
                )
            )
        }
        return profiles
    }
}
