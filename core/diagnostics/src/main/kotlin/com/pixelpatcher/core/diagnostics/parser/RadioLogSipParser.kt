package com.pixelpatcher.core.diagnostics.parser

data class MmTelCapabilitiesSnapshot(
    val voice: Boolean = false,
    val video: Boolean = false,
    val ut: Boolean = false,
    val sms: Boolean = false,
    val volteEnabled: Boolean? = null,
    val vowifiEnabled: Boolean? = null
) {
    val hasAnyActiveVoice: Boolean get() = voice || volteEnabled == true || vowifiEnabled == true
}

data class RadioLogAnalysis(
    val isImsRegistered: Boolean? = null,
    val registrationTech: Int? = null,
    val registrationTechLabel: String? = null,
    val mmTelCapabilities: MmTelCapabilitiesSnapshot? = null,
    val latestSipCode: Int? = null,
    val latestSipReason: String? = null,
    val latestImsReasonCode: Int? = null,
    val latestImsReasonName: String? = null,
    val dataFailCauses: List<String> = emptyList(),
    val hasEpdgOrIpsecError: Boolean = false,
    val pdnEvidenceLines: List<String> = emptyList(),
    val sipEvidenceLines: List<String> = emptyList(),
    val imsStackEvidenceLines: List<String> = emptyList()
)

/**
 * Pure parser for AOSP & Shannon Tensor `logcat -b radio` output (Android 14–17).
 * Extracts live IMS registration state, MmTel capabilities, SIP REGISTER response codes,
 * `ImsReasonInfo` codes, `DataFailCause` errors, and ePDG/IKEv2 Wi-Fi tunnel failures.
 */
object RadioLogSipParser {

    private val isImsRegRegex = Regex("""Phone-(\d+)\s*:\s*isImsRegistered\s*=\s*(true|false)""")
    private val regTechRegex = Regex("""Phone-(\d+)\s*:\s*getImsRegistrationTechnology\s*=\s*(-?\d+)""")
    private val mmTelCapsRegex = Regex(
        """ImsPhoneCallTracker:\s*\[(\d+)\]\s*(?:handleFeatureCapabilityChanged|onCapabilitiesStatusChanged):\s*MmTel Capabilities\s*-\s*\[Voice:\s*(true|false)\s+Video:\s*(true|false)\s+UT:\s*(true|false)\s+SMS:\s*(true|false)"""
    )
    private val imsFlagsRegex = Regex(
        """ImsPhoneCallTracker:\s*\[(\d+)\]\s*handleFeatureCapabilityChanged:\s*isVolteEnabled=(true|false),\s*isVideoCallEnabled=(true|false),\s*isVowifiEnabled=(true|false),\s*isUtEnabled=(true|false)"""
    )

    private val sipStatusLineRegex = Regex("""SIP/2\.0\s+(\d{3})\s+([A-Za-z0-9 _\-/]{2,40})""")
    private val sipCauseRegex = Regex("""(?i)(?:SIP;cause=|sipResponseCode=|sipCode=|statusCode=)(\d{3})\b""")
    private val imsReasonRegex = Regex("""ImsReasonInfo\s*(?:::\s*)?\{(-?\d+)\s*:\s*([A-Z0-9_]+)""")
    private val imsRegEventRegex = Regex("""(?i)\b(?:onRegistered|IMS registration state changed:\s*REGISTERED|onImsMmTelConnected)\b""")
    private val imsDeregEventRegex = Regex("""(?i)\b(?:onDeregistered|IMS registration state changed:\s*UNREGISTERED|onImsMmTelDisconnected)\b""")
    private val regEventTechRegex = Regex("""(?i)\b(?:imsTransportType|registrationTech|accessNetworkType)\s*[:=]\s*(WLAN|IWLAN|WWAN|LTE|NR|0|1|2|3)\b""")

    private val knownDataFailCauses = listOf(
        "SERVICE_OPTION_NOT_SUBSCRIBED",
        "UNKNOWN_PDP_ADDRESS_TYPE",
        "APN_TYPE_CONFLICT",
        "MISSING_UNKNOWN_APN",
        "OPERATOR_BARRED",
        "USER_AUTHENTICATION",
        "INSUFFICIENT_RESOURCES",
        "PDN_IPV4_CALL_DISALLOWED",
        "PDN_IPV6_CALL_DISALLOWED",
        "MULTI_CONN_TO_SAME_PDN_NOT_ALLOWED",
        "IWLAN_DPD_FAILURE",
        "IWLAN_IKEV2_AUTH_FAILURE",
        "IWLAN_EPDG_INTERNAL_ADDRESS_FAILURE",
        "IWLAN_DNS_RESOLUTION_NAME_FAILURE",
        "IWLAN_CONGESTION",
        "NO_SUITABLE_CELLS",
        "ACTIVATION_REJECT_GGSN",
        "ACTIVATION_REJECT_UNSPECIFIED",
        "NETWORK_FAILURE"
    )

    private val dataFailCausePattern = Regex(
        """(?i)(?:DataFailCause|failCause|fail cause|cause)\s*[:=]\s*([A-Z][A-Z0-9_]{3,48})(?:\(\d+\))?"""
    )

    private val epdgErrorRegex = Regex(
        """(?i)(?:IwlanDataService|EpdgTunnelManager|IKEv2|IPSec|epdg).*(?:timeout|fail|error|rejected|CODE_EPDG_TUNNEL|IWLAN_)"""
    )

    internal fun allPatterns(): List<String> = listOf(
        isImsRegRegex.pattern,
        regTechRegex.pattern,
        mmTelCapsRegex.pattern,
        imsFlagsRegex.pattern,
        sipStatusLineRegex.pattern,
        sipCauseRegex.pattern,
        imsReasonRegex.pattern,
        imsRegEventRegex.pattern,
        imsDeregEventRegex.pattern,
        regEventTechRegex.pattern,
        dataFailCausePattern.pattern,
        epdgErrorRegex.pattern
    )

    fun parse(radioLog: String, slotIndex: Int): RadioLogAnalysis {
        if (radioLog.isBlank()) return RadioLogAnalysis()

        var isImsRegistered: Boolean? = null
        var regTech: Int? = null
        var caps: MmTelCapabilitiesSnapshot? = null
        var latestSipCode: Int? = null
        var latestSipReason: String? = null
        var latestImsReasonCode: Int? = null
        var latestImsReasonName: String? = null
        val failCauses = LinkedHashSet<String>()
        var epdgError = false

        val pdnEvidence = mutableListOf<String>()
        val sipEvidence = mutableListOf<String>()
        val stackEvidence = mutableListOf<String>()

        for (rawLine in radioLog.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            isImsRegRegex.find(line)?.let { m ->
                if (m.groupValues[1].toIntOrNull() == slotIndex) {
                    isImsRegistered = m.groupValues[2].equals("true", ignoreCase = true)
                    sipEvidence.add(line.take(180))
                }
            }

            regTechRegex.find(line)?.let { m ->
                if (m.groupValues[1].toIntOrNull() == slotIndex) {
                    regTech = m.groupValues[2].toIntOrNull()
                }
            }

            mmTelCapsRegex.find(line)?.let { m ->
                if (m.groupValues[1].toIntOrNull() == slotIndex) {
                    caps = (caps ?: MmTelCapabilitiesSnapshot()).copy(
                        voice = m.groupValues[2].equals("true", ignoreCase = true),
                        video = m.groupValues[3].equals("true", ignoreCase = true),
                        ut = m.groupValues[4].equals("true", ignoreCase = true),
                        sms = m.groupValues[5].equals("true", ignoreCase = true)
                    )
                    stackEvidence.add(line.take(180))
                }
            }

            imsFlagsRegex.find(line)?.let { m ->
                if (m.groupValues[1].toIntOrNull() == slotIndex) {
                    caps = (caps ?: MmTelCapabilitiesSnapshot()).copy(
                        volteEnabled = m.groupValues[2].equals("true", ignoreCase = true),
                        vowifiEnabled = m.groupValues[4].equals("true", ignoreCase = true),
                        ut = m.groupValues[5].equals("true", ignoreCase = true)
                    )
                    stackEvidence.add(line.take(180))
                }
            }

            if (imsRegEventRegex.containsMatchIn(line)) {
                isImsRegistered = true
                regEventTechRegex.find(line)?.let { tm ->
                    parseTransportTechToken(tm.groupValues[1])?.let { regTech = it }
                }
                sipEvidence.add(line.take(180))
            } else if (imsDeregEventRegex.containsMatchIn(line)) {
                isImsRegistered = false
                sipEvidence.add(line.take(180))
            }

            sipStatusLineRegex.find(line)?.let { m ->
                val code = m.groupValues[1].toIntOrNull()
                if (code != null && code in 100..699) {
                    latestSipCode = code
                    latestSipReason = m.groupValues[2].trim()
                    if (code == 200 && line.contains("REGISTER", ignoreCase = true)) {
                        isImsRegistered = true
                    }
                    sipEvidence.add(line.take(180))
                }
            } ?: sipCauseRegex.find(line)?.let { m ->
                val code = m.groupValues[1].toIntOrNull()
                if (code != null && code in 200..699) {
                    latestSipCode = code
                    sipEvidence.add(line.take(180))
                }
            }

            imsReasonRegex.find(line)?.let { m ->
                val code = m.groupValues[1].toIntOrNull()
                val name = m.groupValues[2]
                if (code != null && code != 0 && name != "CODE_UNSPECIFIED") {
                    latestImsReasonCode = code
                    latestImsReasonName = name
                    if (name.startsWith("CODE_EPDG_TUNNEL")) {
                        epdgError = true
                    }
                    sipEvidence.add(line.take(180))
                }
            }

            // Detect DataFailCause mentions (especially around IMS / PDN / DataNetwork)
            val upper = line.uppercase()
            var matchedFail = false
            for (known in knownDataFailCauses) {
                if (upper.contains(known)) {
                    failCauses.add(known)
                    matchedFail = true
                    if (known.startsWith("IWLAN_")) epdgError = true
                }
            }
            if (!matchedFail) {
                dataFailCausePattern.find(line)?.let { m ->
                    val cause = m.groupValues[1].uppercase()
                    if (cause != "NONE" && cause != "UNKNOWN") {
                        failCauses.add(cause)
                        matchedFail = true
                    }
                }
            }
            if (matchedFail || (upper.contains("APN_TYPE_IMS") || upper.contains("DATANETWORK") && upper.contains("IMS"))) {
                pdnEvidence.add(line.take(180))
            }

            if (epdgErrorRegex.containsMatchIn(line)) {
                epdgError = true
                sipEvidence.add(line.take(180))
            }
        }

        return RadioLogAnalysis(
            isImsRegistered = isImsRegistered,
            registrationTech = regTech,
            registrationTechLabel = formatRegTech(regTech),
            mmTelCapabilities = caps,
            latestSipCode = latestSipCode,
            latestSipReason = latestSipReason,
            latestImsReasonCode = latestImsReasonCode,
            latestImsReasonName = latestImsReasonName,
            dataFailCauses = failCauses.toList(),
            hasEpdgOrIpsecError = epdgError,
            pdnEvidenceLines = pdnEvidence.takeLast(5),
            sipEvidenceLines = sipEvidence.takeLast(6),
            imsStackEvidenceLines = stackEvidence.takeLast(4)
        )
    }

    private fun parseTransportTechToken(raw: String): Int? = when (raw.uppercase()) {
        "WWAN", "LTE", "0" -> 0
        "WLAN", "IWLAN", "1" -> 1
        "2" -> 2
        "NR", "3" -> 3
        else -> null
    }

    fun formatRegTech(tech: Int?): String? = when (tech) {
        0 -> "LTE (WWAN)"
        1 -> "IWLAN (VoWiFi)"
        2 -> "CROSS_SIM (Backup Calling)"
        3 -> "NR (5G VoNR)"
        -1 -> "NONE"
        null -> null
        else -> "TECH_$tech"
    }
}
