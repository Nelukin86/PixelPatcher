package com.pixelpatcher.core.diagnostics

import com.pixelpatcher.core.diagnostics.parser.ImsStackAnalysis

data class VerdictInput(
    val carrierLabel: String,
    val mccMnc: String,
    val carrierVolteAvailable: Boolean,
    val carrierWfcAvailable: Boolean,
    val hasValidImsApn: Boolean,
    val imsStack: ImsStackAnalysis,
    val vowifiPhase: TransportPhaseResult,
    val voltePhase: TransportPhaseResult,
    val usedAirplaneCycle: Boolean
)

/**
 * Deterministic 2×2 transport matrix verdict mapper combining Phase A (VoWiFi / IWLAN)
 * and Phase B (VoLTE / WWAN) with base layers (CarrierConfig and IMS Stack).
 *
 * Technical error codes (`sipCode`, `dataFailCause`) are kept strictly in dedicated fields
 * so the UI displays them as clean monospace chips without breaking large headlines.
 */
object VerdictMapper {

    val CARRIER_BLOCKED_FAIL_CAUSES: Set<String> = setOf(
        "SERVICE_OPTION_NOT_SUBSCRIBED",
        "OPERATOR_BARRED",
        "USER_AUTHENTICATION"
    )

    val APN_CONFIG_FAIL_CAUSES: Set<String> = setOf(
        "UNKNOWN_PDP_ADDRESS_TYPE",
        "APN_TYPE_CONFLICT",
        "MISSING_UNKNOWN_APN",
        "PDN_IPV4_CALL_DISALLOWED",
        "PDN_IPV6_CALL_DISALLOWED"
    )

    fun evaluate(
        input: VerdictInput,
        strings: DiagnosticsStrings = DefaultDiagnosticsStrings
    ): DiagnosticVerdict {
        val vowifi = input.vowifiPhase
        val volte = input.voltePhase

        return when {
            // Matrix [PASSED, PASSED]: Full green — both VoWiFi & VoLTE work
            vowifi.status == TransportTestStatus.PASSED && volte.status == TransportTestStatus.PASSED -> {
                DiagnosticVerdict(
                    severity = VerdictSeverity.OK,
                    headline = strings.get(R.string.verdict_matrix_both_ok_headline),
                    explanation = strings.get(R.string.verdict_matrix_both_ok_explanation, input.carrierLabel),
                    recommendedAction = strings.get(R.string.verdict_matrix_both_ok_action),
                    sipCode = volte.sipCode ?: vowifi.sipCode ?: 200,
                    vowifiStatus = TransportTestStatus.PASSED,
                    volteStatus = TransportTestStatus.PASSED
                )
            }

            // Matrix [PASSED, FAILED]: Phone & IMS account work (proved by VoWiFi), cellular LTE VoLTE failed
            vowifi.status == TransportTestStatus.PASSED && volte.status == TransportTestStatus.FAILED -> {
                evaluateVowifiOkVolteFailed(input, strings)
            }

            // Matrix [FAILED, PASSED]: Cellular VoLTE works; issue is Wi-Fi / router / ISP / ePDG
            vowifi.status == TransportTestStatus.FAILED && volte.status == TransportTestStatus.PASSED -> {
                evaluateVowifiFailedVolteOk(input, strings)
            }

            // Matrix [SKIPPED, PASSED]: VoLTE works normally; Wi-Fi was disconnected
            vowifi.status == TransportTestStatus.SKIPPED && volte.status == TransportTestStatus.PASSED -> {
                DiagnosticVerdict(
                    severity = VerdictSeverity.OK,
                    headline = strings.get(R.string.verdict_matrix_vowifi_skip_volte_ok_headline),
                    explanation = strings.get(R.string.verdict_matrix_vowifi_skip_volte_ok_explanation, input.carrierLabel),
                    recommendedAction = strings.get(R.string.verdict_matrix_vowifi_skip_volte_ok_action),
                    sipCode = volte.sipCode ?: 200,
                    vowifiStatus = TransportTestStatus.SKIPPED,
                    volteStatus = TransportTestStatus.PASSED
                )
            }

            // Matrix [FAILED/SKIPPED, FAILED]: Report root cause by earliest failing layer
            else -> evaluateBothFailed(input, strings)
        }
    }

    private fun evaluateVowifiOkVolteFailed(
        input: VerdictInput,
        strings: DiagnosticsStrings
    ): DiagnosticVerdict {
        val volte = input.voltePhase
        val volteCauses = if (volte.pdnHealthyConnected) emptyList() else volte.dataFailCauses
        val carrierBlockedCause = volteCauses.firstOrNull { it in CARRIER_BLOCKED_FAIL_CAUSES }
        val apnCause = volteCauses.firstOrNull { it in APN_CONFIG_FAIL_CAUSES }
        val sipReject = isSipAuthReject(volte)

        // 1. Explicit carrier rejection on cellular LTE ims PDN / SIP
        if (carrierBlockedCause != null || sipReject) {
            val shownSip = if (sipReject) resolveSipRejectCode(volte) else volte.sipCode
            val codeLabel = carrierBlockedCause ?: "SIP $shownSip"
            return DiagnosticVerdict(
                severity = VerdictSeverity.OPERATOR_BLOCK,
                headline = strings.get(R.string.verdict_matrix_vowifi_ok_volte_blocked_headline),
                explanation = strings.get(
                    R.string.verdict_matrix_vowifi_ok_volte_blocked_explanation,
                    input.carrierLabel,
                    codeLabel
                ),
                recommendedAction = strings.get(
                    R.string.verdict_matrix_vowifi_ok_volte_blocked_action,
                    input.carrierLabel
                ),
                sipCode = shownSip,
                dataFailCause = carrierBlockedCause,
                vowifiStatus = TransportTestStatus.PASSED,
                volteStatus = TransportTestStatus.FAILED
            )
        }

        // 2. APN config mismatch on cellular LTE
        if (apnCause != null || (!input.hasValidImsApn && !volte.pdnConnected)) {
            return DiagnosticVerdict(
                severity = VerdictSeverity.CONFIG_ISSUE,
                headline = strings.get(R.string.verdict_matrix_vowifi_ok_volte_apn_headline),
                explanation = strings.get(R.string.verdict_apn_issue_explanation, input.carrierLabel),
                recommendedAction = strings.get(R.string.verdict_apn_issue_action),
                dataFailCause = apnCause ?: "MISSING_IMS_APN",
                vowifiStatus = TransportTestStatus.PASSED,
                volteStatus = TransportTestStatus.FAILED
            )
        }

        // 3. Cell tower does not advertise VoPS (mVopsSupport=1)
        if (volte.vopsSupported == false) {
            return DiagnosticVerdict(
                severity = VerdictSeverity.TUNNEL_OR_NETWORK_ERROR,
                headline = strings.get(R.string.verdict_matrix_vowifi_ok_volte_novops_headline),
                explanation = strings.get(R.string.verdict_no_vops_explanation, input.carrierLabel),
                recommendedAction = strings.get(R.string.verdict_no_vops_action),
                dataFailCause = "VOPS_UNSUPPORTED",
                vowifiStatus = TransportTestStatus.PASSED,
                volteStatus = TransportTestStatus.FAILED
            )
        }

        // 4. Other cellular LTE PDN fail cause or silent LTE IMS reject while VoWiFi succeeded
        val otherCause = volteCauses.firstOrNull()
        val explanation = if (otherCause != null) {
            strings.get(
                R.string.verdict_matrix_vowifi_ok_volte_blocked_explanation,
                input.carrierLabel,
                otherCause
            )
        } else {
            strings.get(R.string.verdict_matrix_vowifi_ok_volte_generic_explanation, input.carrierLabel)
        }
        val action = if (otherCause != null) {
            strings.get(R.string.verdict_matrix_vowifi_ok_volte_blocked_action, input.carrierLabel)
        } else if (input.usedAirplaneCycle) {
            strings.get(R.string.verdict_matrix_vowifi_ok_volte_generic_action_cycled, input.carrierLabel)
        } else {
            strings.get(R.string.verdict_matrix_vowifi_ok_volte_generic_action_no_cycle, input.carrierLabel)
        }
        return DiagnosticVerdict(
            severity = VerdictSeverity.OPERATOR_BLOCK,
            headline = strings.get(R.string.verdict_matrix_vowifi_ok_volte_blocked_headline),
            explanation = explanation,
            recommendedAction = action,
            sipCode = volte.sipCode,
            dataFailCause = otherCause,
            vowifiStatus = TransportTestStatus.PASSED,
            volteStatus = TransportTestStatus.FAILED
        )
    }

    private fun evaluateVowifiFailedVolteOk(
        input: VerdictInput,
        strings: DiagnosticsStrings
    ): DiagnosticVerdict {
        val vowifi = input.vowifiPhase
        val sipReject = isSipAuthReject(vowifi)
        val isTimeoutOrEpdg = isTimeoutOrEpdg(vowifi)
        val shownSip = when {
            sipReject -> resolveSipRejectCode(vowifi)
            vowifi.sipCode != null -> vowifi.sipCode
            isTimeoutOrEpdg -> 408
            else -> null
        }
        val shownCause = if (vowifi.pdnHealthyConnected) {
            null
        } else {
            vowifi.primaryFailCause ?: if (vowifi.hasEpdgOrIpsecError) "EPDG_TUNNEL_ERROR" else null
        }

        val explanation = if (sipReject && shownSip != null) {
            strings.get(
                R.string.verdict_matrix_vowifi_fail_volte_ok_sip403_explanation,
                input.carrierLabel,
                shownSip
            )
        } else {
            strings.get(R.string.verdict_matrix_vowifi_fail_volte_ok_explanation, input.carrierLabel)
        }

        return DiagnosticVerdict(
            severity = if (sipReject) VerdictSeverity.OPERATOR_BLOCK else VerdictSeverity.TUNNEL_OR_NETWORK_ERROR,
            headline = strings.get(R.string.verdict_matrix_vowifi_fail_volte_ok_headline),
            explanation = explanation,
            recommendedAction = strings.get(R.string.verdict_matrix_vowifi_fail_volte_ok_action),
            sipCode = shownSip,
            dataFailCause = shownCause,
            vowifiStatus = TransportTestStatus.FAILED,
            volteStatus = TransportTestStatus.PASSED
        )
    }

    private fun evaluateBothFailed(
        input: VerdictInput,
        strings: DiagnosticsStrings
    ): DiagnosticVerdict {
        val vowifi = input.vowifiPhase
        val volte = input.voltePhase

        val volteCauses = if (volte.pdnHealthyConnected) emptyList() else volte.dataFailCauses
        val vowifiCauses = if (vowifi.pdnHealthyConnected) emptyList() else vowifi.dataFailCauses
        val allFailCauses = (volteCauses + vowifiCauses).distinct()
        val primaryFailCause = allFailCauses.firstOrNull()

        // Layer 1: CarrierConfig blocks both VoLTE & VoWiFi
        if (!input.carrierVolteAvailable && !input.carrierWfcAvailable) {
            return DiagnosticVerdict(
                severity = VerdictSeverity.CONFIG_ISSUE,
                headline = strings.get(R.string.verdict_regional_block_headline),
                explanation = strings.get(
                    R.string.verdict_regional_block_explanation,
                    input.carrierLabel,
                    input.mccMnc
                ),
                recommendedAction = strings.get(R.string.verdict_regional_block_action),
                vowifiStatus = vowifi.status,
                volteStatus = volte.status
            )
        }

        // Layer 2: IMS Stack not bound / MMTEL unavailable
        if (!input.imsStack.isImsServiceBound || input.imsStack.isDisconnectedForSlot) {
            return DiagnosticVerdict(
                severity = VerdictSeverity.CONFIG_ISSUE,
                headline = strings.get(R.string.verdict_stack_unready_headline),
                explanation = strings.get(R.string.verdict_stack_unready_explanation),
                recommendedAction = strings.get(R.string.verdict_stack_unready_action),
                vowifiStatus = vowifi.status,
                volteStatus = volte.status
            )
        }

        // Layer 3a: Carrier rejected IMS PDN (USER_AUTHENTICATION / SERVICE_OPTION_NOT_SUBSCRIBED / OPERATOR_BARRED)
        val carrierBlockedCause = allFailCauses.firstOrNull { it in CARRIER_BLOCKED_FAIL_CAUSES }
        if (carrierBlockedCause != null) {
            return DiagnosticVerdict(
                severity = VerdictSeverity.OPERATOR_BLOCK,
                headline = strings.get(R.string.verdict_pdn_rejected_headline),
                explanation = strings.get(
                    R.string.verdict_pdn_rejected_explanation,
                    input.carrierLabel,
                    carrierBlockedCause
                ),
                recommendedAction = strings.get(R.string.verdict_pdn_rejected_action),
                dataFailCause = carrierBlockedCause,
                vowifiStatus = vowifi.status,
                volteStatus = volte.status
            )
        }

        // Layer 3b: APN / PDP configuration issue or missing IMS APN (only when no IMS PDN established)
        val anyPdnConnected = volte.pdnConnected || vowifi.pdnConnected
        val apnCause = allFailCauses.firstOrNull { it in APN_CONFIG_FAIL_CAUSES }
        if (apnCause != null || (!input.hasValidImsApn && !anyPdnConnected)) {
            return DiagnosticVerdict(
                severity = VerdictSeverity.CONFIG_ISSUE,
                headline = strings.get(R.string.verdict_apn_issue_headline),
                explanation = strings.get(R.string.verdict_apn_issue_explanation, input.carrierLabel),
                recommendedAction = strings.get(R.string.verdict_apn_issue_action),
                dataFailCause = apnCause ?: "MISSING_IMS_APN",
                vowifiStatus = vowifi.status,
                volteStatus = volte.status
            )
        }

        // Layer 4a: SIP 403 / 404 carrier rejection
        val sipRejectPhase = when {
            isSipAuthReject(volte) -> volte
            isSipAuthReject(vowifi) -> vowifi
            else -> null
        }
        if (sipRejectPhase != null) {
            val shownCode = resolveSipRejectCode(sipRejectPhase)
            return DiagnosticVerdict(
                severity = VerdictSeverity.OPERATOR_BLOCK,
                headline = strings.get(R.string.verdict_sip_rejected_headline),
                explanation = strings.get(R.string.verdict_sip_rejected_explanation, input.carrierLabel, shownCode),
                recommendedAction = strings.get(R.string.verdict_sip_rejected_action),
                sipCode = shownCode,
                vowifiStatus = vowifi.status,
                volteStatus = volte.status
            )
        }

        // Layer 4b: SIP 408 / 504 timeout or ePDG / IPSec tunnel failure
        val timeoutPhase = when {
            isTimeoutOrEpdg(volte) -> volte
            isTimeoutOrEpdg(vowifi) -> vowifi
            else -> null
        }
        if (timeoutPhase != null) {
            val shownCode = timeoutPhase.sipCode ?: 408
            return DiagnosticVerdict(
                severity = VerdictSeverity.TUNNEL_OR_NETWORK_ERROR,
                headline = strings.get(R.string.verdict_timeout_headline),
                explanation = strings.get(R.string.verdict_timeout_explanation, shownCode),
                recommendedAction = strings.get(R.string.verdict_timeout_action),
                sipCode = shownCode,
                dataFailCause = primaryFailCause,
                vowifiStatus = vowifi.status,
                volteStatus = volte.status
            )
        }

        // Layer 4c: Temporary carrier IMS server 5xx error
        val sip5xx = listOfNotNull(volte.sipCode, vowifi.sipCode).firstOrNull { it in 500..599 }
        if (sip5xx != null) {
            return DiagnosticVerdict(
                severity = VerdictSeverity.TUNNEL_OR_NETWORK_ERROR,
                headline = strings.get(R.string.verdict_server_5xx_headline),
                explanation = strings.get(R.string.verdict_server_5xx_explanation, input.carrierLabel, sip5xx),
                recommendedAction = strings.get(R.string.verdict_server_5xx_action),
                sipCode = sip5xx,
                vowifiStatus = vowifi.status,
                volteStatus = volte.status
            )
        }

        // Layer 4d: Cell tower reports VoPS = unsupported (mVopsSupport=1)
        if (volte.vopsSupported == false) {
            return DiagnosticVerdict(
                severity = VerdictSeverity.TUNNEL_OR_NETWORK_ERROR,
                headline = strings.get(R.string.verdict_no_vops_headline),
                explanation = strings.get(R.string.verdict_no_vops_explanation, input.carrierLabel),
                recommendedAction = strings.get(R.string.verdict_no_vops_action),
                dataFailCause = "VOPS_UNSUPPORTED",
                vowifiStatus = vowifi.status,
                volteStatus = volte.status
            )
        }

        // Fallback: Config & Stack OK, but neither transport registered yet
        val pdnStateLabel = strings.get(
            if (volte.pdnConnected) R.string.verdict_incomplete_pdn_up else R.string.verdict_incomplete_pdn_down
        )
        return DiagnosticVerdict(
            severity = VerdictSeverity.INCOMPLETE,
            headline = strings.get(R.string.verdict_incomplete_headline),
            explanation = strings.get(R.string.verdict_incomplete_explanation, pdnStateLabel),
            recommendedAction = strings.get(
                if (input.usedAirplaneCycle) {
                    R.string.verdict_incomplete_action_cycled
                } else {
                    R.string.verdict_incomplete_action_no_cycle
                }
            ),
            sipCode = volte.sipCode ?: vowifi.sipCode,
            dataFailCause = primaryFailCause,
            vowifiStatus = vowifi.status,
            volteStatus = volte.status
        )
    }

    private fun isSipAuthReject(phase: TransportPhaseResult): Boolean =
        phase.sipCode == 403 ||
            phase.sipCode == 404 ||
            phase.imsReasonCode == 332 ||
            phase.imsReasonCode == 333 ||
            phase.imsReasonName == "CODE_SIP_FORBIDDEN" ||
            phase.imsReasonName == "CODE_SIP_NOT_FOUND"

    private fun resolveSipRejectCode(phase: TransportPhaseResult): Int =
        phase.sipCode
            ?: if (phase.imsReasonCode == 333 || phase.imsReasonName == "CODE_SIP_NOT_FOUND") 404 else 403

    private fun isTimeoutOrEpdg(phase: TransportPhaseResult): Boolean =
        phase.sipCode == 408 ||
            phase.sipCode == 504 ||
            phase.imsReasonCode == 335 ||
            phase.imsReasonName == "CODE_SIP_REQUEST_TIMEOUT" ||
            phase.hasEpdgOrIpsecError
}
