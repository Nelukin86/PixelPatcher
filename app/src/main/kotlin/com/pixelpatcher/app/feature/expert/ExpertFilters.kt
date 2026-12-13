package com.pixelpatcher.app.feature.expert

import com.pixelpatcher.core.diagnostics.PiiRedactor
import com.pixelpatcher.core.telephony.CarrierConfigEntry

enum class CarrierConfigFilter {
    ALL,
    OVERRIDDEN,
    IMS_VOLTE,
    NR_5G,
    VOWIFI_WFC
}

object CarrierConfigFilterEngine {

    fun filter(
        entries: List<CarrierConfigEntry>,
        category: CarrierConfigFilter,
        query: String
    ): List<CarrierConfigEntry> {
        val trimmedQuery = query.trim().lowercase()
        return entries.filter { entry ->
            val keyLower = entry.key.lowercase()
            val matchesCategory = when (category) {
                CarrierConfigFilter.ALL -> true
                CarrierConfigFilter.OVERRIDDEN -> entry.isOverridden
                CarrierConfigFilter.IMS_VOLTE ->
                    keyLower.contains("ims") ||
                        keyLower.contains("volte") ||
                        keyLower.contains("evs") ||
                        keyLower.contains("ut_") ||
                        keyLower.contains("xcap") ||
                        keyLower.contains("vt_") ||
                        keyLower.contains("enhanced_4g")
                CarrierConfigFilter.NR_5G ->
                    keyLower.contains("_nr_") ||
                        keyLower.contains("5g") ||
                        keyLower.contains("vonr") ||
                        keyLower.startsWith("nr.")
                CarrierConfigFilter.VOWIFI_WFC ->
                    keyLower.contains("wfc") ||
                        keyLower.contains("iwlan") ||
                        keyLower.contains("epdg") ||
                        keyLower.contains("wifi") ||
                        keyLower.contains("cross_sim")
            }
            val matchesQuery = trimmedQuery.isEmpty() ||
                keyLower.contains(trimmedQuery) ||
                entry.value.lowercase().contains(trimmedQuery)
            matchesCategory && matchesQuery
        }
    }
}

enum class RadioLogPresetFilter {
    ALL,
    IMS,
    SIP,
    PDN_APN,
    IWLAN_EPDG,
    ERRORS
}

object RadioLogFilter {

    private val imsRegex = Regex("""(?i)\b(ims|mmtel|volte|vonr|shannonims|qti\.ims|imssvc|imsphone|imsresolver)\b""")
    private val sipRegex = Regex("""(?i)(sip[/:\s]|register|imsreasoninfo|p-cscf|cseq|\b200\s+ok\b|\b403\b|\b404\b|\b408\b|\b503\b)""")
    private val pdnRegex = Regex("""(?i)(pdn|apn|datafailcause|datanetwork|setup_data_call|vops|pdp|dc-|ims_pdn)""")
    private val iwlanRegex = Regex("""(?i)(iwlan|epdg|ipsec|ikev2|wfc|vowifi|wifi[_\s-]?calling)""")
    private val errorRegex = Regex("""(?i)(\s[EF]\s|error|fail|reject|denied|exception|timeout|unreachable|\b403\b|\b404\b|\b408\b|\b503\b)""")

    fun filterLines(
        rawLog: String,
        preset: RadioLogPresetFilter,
        query: String,
        redactPii: Boolean = true
    ): List<String> {
        if (rawLog.isBlank()) return emptyList()
        val trimmedQuery = query.trim().lowercase()
        return rawLog.lineSequence()
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }
            .map { line -> if (redactPii) PiiRedactor.redact(line) else line }
            .filter { line ->
                val matchesPreset = when (preset) {
                    RadioLogPresetFilter.ALL -> true
                    RadioLogPresetFilter.IMS -> imsRegex.containsMatchIn(line)
                    RadioLogPresetFilter.SIP -> sipRegex.containsMatchIn(line)
                    RadioLogPresetFilter.PDN_APN -> pdnRegex.containsMatchIn(line)
                    RadioLogPresetFilter.IWLAN_EPDG -> iwlanRegex.containsMatchIn(line)
                    RadioLogPresetFilter.ERRORS -> errorRegex.containsMatchIn(line)
                }
                val matchesQuery = trimmedQuery.isEmpty() || line.lowercase().contains(trimmedQuery)
                matchesPreset && matchesQuery
            }
            .toList()
    }

    fun buildRedactedExport(lines: List<String>): String {
        return lines.joinToString("\n") { PiiRedactor.redact(it) }
    }
}
