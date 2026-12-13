package com.pixelpatcher.core.diagnostics.parser

data class ParsedPdnConnection(
    val apnName: String,
    val apnTypes: Set<String>,
    val state: String,
    val transport: String,
    val networkType: String,
    val interfaceName: String?,
    val failCause: String
) {
    val isIms: Boolean get() = "ims" in apnTypes || apnName.equals("ims", ignoreCase = true)
    val isConnected: Boolean get() = state.equals("CONNECTED", ignoreCase = true)
    val hasNoFailCause: Boolean get() = failCause.isBlank() || failCause.equals("NONE", ignoreCase = true)
    val isHealthyConnected: Boolean get() = isConnected && hasNoFailCause
    val isIwlanTransport: Boolean
        get() = transport.equals("WLAN", ignoreCase = true) ||
            networkType.equals("IWLAN", ignoreCase = true)
    val isWwanTransport: Boolean
        get() = transport.equals("WWAN", ignoreCase = true) && !isIwlanTransport
}

data class ParsedImsReason(
    val code: Int,
    val codeName: String,
    val extraCode: Int,
    val extraMessage: String?
)

data class PdnRegistryAnalysis(
    val phoneId: Int,
    val voiceRegState: String,
    val dataRegState: String,
    val dataRadioTech: String,
    val vopsSupported: Boolean?,
    val pdnConnections: List<ParsedPdnConnection>,
    val imsDisconnectCause: ParsedImsReason?,
    val evidenceLines: List<String>
) {
    val imsPdn: ParsedPdnConnection?
        get() = pdnConnections.firstOrNull { it.isIms && it.isHealthyConnected }
            ?: pdnConnections.firstOrNull { it.isIms && it.isConnected }
            ?: pdnConnections.firstOrNull { it.isIms }

    val isImsPdnConnected: Boolean
        get() = pdnConnections.any { it.isIms && it.isConnected }

    val isImsPdnHealthyConnected: Boolean
        get() = pdnConnections.any { it.isIms && it.isHealthyConnected }

    fun imsPdnForTransport(iwlan: Boolean): ParsedPdnConnection? {
        val matching = pdnConnections.filter {
            it.isIms && if (iwlan) it.isIwlanTransport else it.isWwanTransport
        }
        return matching.firstOrNull { it.isHealthyConnected }
            ?: matching.firstOrNull { it.isConnected }
            ?: matching.firstOrNull()
    }

    fun isImsPdnConnectedFor(iwlan: Boolean): Boolean =
        pdnConnections.any {
            it.isIms && it.isConnected && if (iwlan) it.isIwlanTransport else it.isWwanTransport
        }

    fun isImsPdnHealthyConnectedFor(iwlan: Boolean): Boolean =
        pdnConnections.any {
            it.isIms && it.isHealthyConnected && if (iwlan) it.isIwlanTransport else it.isWwanTransport
        }
}

/**
 * Pure parser for AOSP `dumpsys telephony.registry` per `Phone Id=<slotIndex>`.
 * Extracts ServiceState, VoPS support (`LteVopsSupportInfo : mVopsSupport`), active
 * `mPreciseDataConnectionStates` (including IMS PDN, interface, transport, fail cause),
 * and `mImsCallDisconnectCause`.
 */
object PdnRegistryParser {

    private val phoneHeaderRegex = Regex("""^\s*Phone Id=(\d+)\s*$""")
    private val voiceRegRegex = Regex("""mVoiceRegState=\d+\(([^)]+)\)""")
    private val dataRegRegex = Regex("""mDataRegState=\d+\(([^)]+)\)""")
    private val dataTechRegex = Regex("""getRilDataRadioTechnology=\d+\(([^)]+)\)""")
    private val vopsRegex = Regex("""mVopsSupport\s*=\s*(\d+)""")
    private val imsReasonRegex = Regex("""ImsReasonInfo\s*::\s*\{(-?\d+)\s*:\s*([A-Z0-9_]+),\s*(-?\d+),\s*([^\}]*)\}""")

    private val pdnEntryRegex = Regex(
        """state:\s*([A-Z_]+),\s*transport:\s*([A-Z_]+),.*?network type:\s*([A-Za-z0-9_+]+),\s*APN Setting:\s*\[ApnSetting\]\s*([^,]+),\s*\d+,\s*[^,]*,\s*([^,]*),.*?fail cause:\s*([A-Z0-9_]+)(?:\([^)]*\))?"""
    )
    private val interfaceRegex = Regex("""InterfaceName:\s*([a-zA-Z0-9_.\-]+)""")
    private val apnTypesTokenRegex = Regex("""(?i)\b(ims|xcap|default|supl|mms|hipri|fota|cbs|ia|emergency)\b""")

    internal fun allPatterns(): List<String> = listOf(
        phoneHeaderRegex.pattern,
        voiceRegRegex.pattern,
        dataRegRegex.pattern,
        dataTechRegex.pattern,
        vopsRegex.pattern,
        imsReasonRegex.pattern,
        pdnEntryRegex.pattern,
        interfaceRegex.pattern,
        apnTypesTokenRegex.pattern
    )

    fun parse(dumpsysRegistry: String, phoneId: Int): PdnRegistryAnalysis {
        if (dumpsysRegistry.isBlank()) {
            return PdnRegistryAnalysis(
                phoneId = phoneId,
                voiceRegState = "UNKNOWN",
                dataRegState = "UNKNOWN",
                dataRadioTech = "UNKNOWN",
                vopsSupported = null,
                pdnConnections = emptyList(),
                imsDisconnectCause = null,
                evidenceLines = emptyList()
            )
        }

        val block = extractPhoneBlock(dumpsysRegistry, phoneId)
        val evidence = mutableListOf<String>()

        val voiceReg = voiceRegRegex.find(block)?.groupValues?.get(1) ?: "UNKNOWN"
        val dataReg = dataRegRegex.find(block)?.groupValues?.get(1) ?: "UNKNOWN"
        val dataTech = dataTechRegex.find(block)?.groupValues?.get(1) ?: "UNKNOWN"
        val vopsCode = vopsRegex.find(block)?.groupValues?.get(1)?.toIntOrNull()
        val vopsSupported = when (vopsCode) {
            2 -> true
            1 -> false
            else -> null
        }

        evidence.add("ServiceState: voice=$voiceReg, data=$dataReg ($dataTech), VoPS=${vopsSupported ?: "unknown"}")

        val imsReason = imsReasonRegex.find(block)?.let { m ->
            val code = m.groupValues[1].toIntOrNull() ?: 0
            val name = m.groupValues[2]
            val extraCode = m.groupValues[3].toIntOrNull() ?: 0
            val msg = m.groupValues[4].trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            if (code != 0 || name != "CODE_UNSPECIFIED") {
                evidence.add("ImsReasonInfo: $code ($name), extra=$extraCode")
            }
            ParsedImsReason(code, name, extraCode, msg)
        }

        val pdnList = mutableListOf<ParsedPdnConnection>()
        val pdnLine = block.lineSequence()
            .firstOrNull { it.trim().startsWith("mPreciseDataConnectionStates=") }
            .orEmpty()

        if (pdnLine.isNotBlank() && !pdnLine.endsWith("{}")) {
            val chunks = pdnLine.split("Pair{").drop(1)
            for (chunk in chunks) {
                val match = pdnEntryRegex.find(chunk)
                if (match != null) {
                    val state = match.groupValues[1]
                    val transport = match.groupValues[2]
                    val netType = match.groupValues[3]
                    val apn = match.groupValues[5].trim()
                    val failCause = match.groupValues[6].trim()
                    val iface = interfaceRegex.find(chunk)?.groupValues?.get(1)

                    // Extract APN types from the ApnSetting segment before link properties
                    val apnSegment = chunk.substringBefore("link properties:")
                    val types = apnTypesTokenRegex.findAll(apnSegment)
                        .map { it.groupValues[1].lowercase() }
                        .toSet()

                    val conn = ParsedPdnConnection(
                        apnName = apn,
                        apnTypes = types,
                        state = state,
                        transport = transport,
                        networkType = netType,
                        interfaceName = iface,
                        failCause = failCause
                    )
                    pdnList.add(conn)
                    evidence.add(
                        "PDN[$apn/${types.joinToString(",")}]: $state via $transport/$netType " +
                            "(iface=${iface ?: "none"}, fail=$failCause)"
                    )
                }
            }
        }

        return PdnRegistryAnalysis(
            phoneId = phoneId,
            voiceRegState = voiceReg,
            dataRegState = dataReg,
            dataRadioTech = dataTech,
            vopsSupported = vopsSupported,
            pdnConnections = pdnList,
            imsDisconnectCause = imsReason,
            evidenceLines = evidence.take(8)
        )
    }

    private fun extractPhoneBlock(dumpsysRegistry: String, phoneId: Int): String {
        val lines = dumpsysRegistry.lines()
        var startIdx = -1
        var endIdx = lines.size

        for (i in lines.indices) {
            val match = phoneHeaderRegex.matchEntire(lines[i])
            if (match != null) {
                val id = match.groupValues[1].toIntOrNull()
                if (id == phoneId && startIdx == -1) {
                    startIdx = i
                } else if (startIdx != -1) {
                    endIdx = i
                    break
                }
            }
        }
        return if (startIdx != -1) {
            lines.subList(startIdx, endIdx).joinToString("\n")
        } else {
            dumpsysRegistry
        }
    }
}
