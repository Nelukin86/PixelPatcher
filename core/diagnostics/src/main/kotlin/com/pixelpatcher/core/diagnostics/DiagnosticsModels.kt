package com.pixelpatcher.core.diagnostics

enum class DiagnosticStageId {
    CARRIER_CONFIG,
    IMS_STACK,
    PHASE_A_VOWIFI,
    PHASE_B_VOLTE
}

enum class LiveTestPhase {
    CARRIER_CONFIG,
    IMS_STACK,
    PHASE_A_VOWIFI,
    PHASE_B_VOLTE,
    RESTORING_SETTINGS
}

enum class StageStatus {
    PENDING,
    RUNNING,
    PASSED,
    WARNING,
    FAILED,
    SKIPPED
}

enum class TransportTestStatus {
    PASSED,
    FAILED,
    SKIPPED
}

data class TransportPhaseResult(
    val status: TransportTestStatus,
    val pdnConnected: Boolean = false,
    val pdnHealthyConnected: Boolean = false,
    val isRegistered: Boolean = false,
    val sipCode: Int? = null,
    val sipReason: String? = null,
    val imsReasonCode: Int? = null,
    val imsReasonName: String? = null,
    val dataFailCauses: List<String> = emptyList(),
    val hasEpdgOrIpsecError: Boolean = false,
    val vopsSupported: Boolean? = null
) {
    val primaryFailCause: String? get() = dataFailCauses.firstOrNull()
}

data class DiagnosticStageResult(
    val id: DiagnosticStageId,
    val status: StageStatus,
    val summary: String,
    val details: List<String> = emptyList(),
    val rawSnippet: String? = null
)

enum class VerdictSeverity {
    OK,
    OPERATOR_BLOCK,
    CONFIG_ISSUE,
    TUNNEL_OR_NETWORK_ERROR,
    INCOMPLETE
}

data class DiagnosticVerdict(
    val severity: VerdictSeverity,
    val headline: String,
    val explanation: String,
    val recommendedAction: String,
    val sipCode: Int? = null,
    val dataFailCause: String? = null,
    val vowifiStatus: TransportTestStatus? = null,
    val volteStatus: TransportTestStatus? = null
)

enum class LiveTestScenario {
    AUTO_FROM_CURRENT_STATE,
    SIMULATE_SIP_200_OK,
    SIMULATE_SIP_403_FORBIDDEN,
    SIMULATE_APN_NOT_SUBSCRIBED,
    SIMULATE_SIP_408_EPDG_TIMEOUT
}

data class LiveTestReport(
    val timestampMs: Long,
    val subId: Int,
    val carrierLabel: String,
    val mccMnc: String,
    val usedAirplaneModeCycle: Boolean,
    val stages: List<DiagnosticStageResult>,
    val verdict: DiagnosticVerdict,
    val redactedExportText: String,
    val vowifiPhase: TransportPhaseResult? = null,
    val voltePhase: TransportPhaseResult? = null
)

data class LiveTestProgress(
    val currentStage: DiagnosticStageId?,
    val completedFraction: Float,
    val stages: List<DiagnosticStageResult>,
    val activePhase: LiveTestPhase? = null,
    val finalReport: LiveTestReport? = null
)
