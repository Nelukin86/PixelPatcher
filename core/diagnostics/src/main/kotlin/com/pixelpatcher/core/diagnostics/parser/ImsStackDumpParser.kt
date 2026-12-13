package com.pixelpatcher.core.diagnostics.parser

data class ImsStackAnalysis(
    val boundServiceComponent: String?,
    val isImsServiceBound: Boolean,
    val isMmTelReady: Boolean,
    val isDisconnectedForSlot: Boolean,
    val evidenceLines: List<String>
)

/**
 * Pure parser for AOSP `dumpsys phone` (`ImsResolver`, `ImsServiceController`, `MmTelFeatureListeners`).
 * Verified against real Android 14–17 Tensor/Shannon Pixel dumps.
 */
object ImsStackDumpParser {

    private val controllerRegex = Regex(
        """\[ImsServiceController:\s*componentName=ComponentInfo\{([^\}]+)\}.*?isBound=(true|false).*?\]"""
    )
    private val callbackReadyRegex = Regex(
        """CallbackWrapper=\{subId=(\d+),\s*feature=MMTEL,\s*reason=READY"""
    )
    private val connectionReadyRegex = Regex(
        """\[(\d+),\s*MMTEL\]\s*connectionReady\s+(-?\d+)"""
    )
    private val notifyReadyRegex = Regex(
        """\[(\d+)\]\s*notifyFeatureStateChanged,\s*type=MMTEL,\s*state=(READY|UNAVAILABLE|INITIALIZING)"""
    )
    private val disconnectedListenerRegex = Regex(
        """Listener=\{slotId=(\d+),\s*subId=(-?\d+),\s*state=UNAVAILABLE,\s*reason=IMS_SERVICE_DISCONNECTED"""
    )

    internal fun allPatterns(): List<String> = listOf(
        controllerRegex.pattern,
        callbackReadyRegex.pattern,
        connectionReadyRegex.pattern,
        notifyReadyRegex.pattern,
        disconnectedListenerRegex.pattern
    )

    fun parse(dumpsysPhone: String, slotIndex: Int, subId: Int): ImsStackAnalysis {
        if (dumpsysPhone.isBlank()) {
            return ImsStackAnalysis(
                boundServiceComponent = null,
                isImsServiceBound = false,
                isMmTelReady = false,
                isDisconnectedForSlot = false,
                evidenceLines = emptyList()
            )
        }

        var boundComponent: String? = null
        var isBound = false
        var mmTelReady = false
        var disconnectedForSlot = false
        val evidence = mutableListOf<String>()

        for (rawLine in dumpsysPhone.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            // Match MMTEL ImsServiceController (prefer MMTEL controller over RCS controller)
            if (line.contains("ImsServiceController:") && line.contains("MMTEL")) {
                controllerRegex.find(line)?.let { m ->
                    val comp = m.groupValues[1]
                    val bound = m.groupValues[2].equals("true", ignoreCase = true)
                    boundComponent = comp
                    isBound = bound
                    evidence.add("ImsServiceController: $comp (isBound=$bound)")
                }
            }

            // CallbackWrapper={subId=2, feature=MMTEL, reason=READY, ...}
            callbackReadyRegex.find(line)?.let { m ->
                val foundSub = m.groupValues[1].toIntOrNull()
                if (foundSub == subId) {
                    mmTelReady = true
                    evidence.add(line.take(140))
                }
            }

            // [0, MMTEL] connectionReady 2
            connectionReadyRegex.find(line)?.let { m ->
                val foundSlot = m.groupValues[1].toIntOrNull()
                val foundSub = m.groupValues[2].toIntOrNull()
                if (foundSlot == slotIndex && (foundSub == subId || foundSub != -1)) {
                    mmTelReady = true
                    evidence.add(line.take(140))
                }
            }

            // [0] notifyFeatureStateChanged, type=MMTEL, state=READY
            notifyReadyRegex.find(line)?.let { m ->
                val foundSlot = m.groupValues[1].toIntOrNull()
                val state = m.groupValues[2]
                if (foundSlot == slotIndex) {
                    mmTelReady = state == "READY"
                }
            }

            // Listener={slotId=1, subId=-1, state=UNAVAILABLE, reason=IMS_SERVICE_DISCONNECTED...}
            disconnectedListenerRegex.find(line)?.let { m ->
                val foundSlot = m.groupValues[1].toIntOrNull()
                if (foundSlot == slotIndex) {
                    disconnectedForSlot = true
                    evidence.add(line.take(140))
                }
            }
        }

        // Fallback if boundComponent wasn't found via MMTEL line (generic AOSP vendor service)
        if (boundComponent == null) {
            controllerRegex.find(dumpsysPhone)?.let { m ->
                boundComponent = m.groupValues[1]
                isBound = m.groupValues[2].equals("true", ignoreCase = true)
                evidence.add("ImsServiceController: $boundComponent (isBound=$isBound)")
            }
        }

        return ImsStackAnalysis(
            boundServiceComponent = boundComponent,
            isImsServiceBound = isBound,
            isMmTelReady = mmTelReady,
            isDisconnectedForSlot = disconnectedForSlot && !mmTelReady,
            evidenceLines = evidence.distinct().take(6)
        )
    }
}
