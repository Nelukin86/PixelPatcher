package com.pixelpatcher.core.diagnostics

import com.pixelpatcher.core.diagnostics.parser.ImsStackAnalysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerdictMapperTest {

    private val healthyStack = ImsStackAnalysis(
        boundServiceComponent = "com.shannon.imsservice/.ShannonImsService",
        isImsServiceBound = true,
        isMmTelReady = true,
        isDisconnectedForSlot = false,
        evidenceLines = emptyList()
    )

    private val unboundStack = ImsStackAnalysis(
        boundServiceComponent = null,
        isImsServiceBound = false,
        isMmTelReady = false,
        isDisconnectedForSlot = true,
        evidenceLines = emptyList()
    )

    @Test
    fun `matrix PASSED and PASSED returns OK verdict with both transport statuses`() {
        val verdict = VerdictMapper.evaluate(
            VerdictInput(
                carrierLabel = "MegaFon",
                mccMnc = "250-02",
                carrierVolteAvailable = true,
                carrierWfcAvailable = true,
                hasValidImsApn = true,
                imsStack = healthyStack,
                vowifiPhase = TransportPhaseResult(
                    status = TransportTestStatus.PASSED,
                    pdnConnected = true,
                    pdnHealthyConnected = true,
                    isRegistered = true,
                    sipCode = 200
                ),
                voltePhase = TransportPhaseResult(
                    status = TransportTestStatus.PASSED,
                    pdnConnected = true,
                    pdnHealthyConnected = true,
                    isRegistered = true,
                    sipCode = 200
                ),
                usedAirplaneCycle = false
            )
        )

        assertEquals(VerdictSeverity.OK, verdict.severity)
        assertEquals(TransportTestStatus.PASSED, verdict.vowifiStatus)
        assertEquals(TransportTestStatus.PASSED, verdict.volteStatus)
        assertEquals(200, verdict.sipCode)
    }

    @Test
    fun `matrix PASSED and FAILED with USER_AUTHENTICATION returns OPERATOR_BLOCK and keeps code in chip`() {
        val verdict = VerdictMapper.evaluate(
            VerdictInput(
                carrierLabel = "MegaFon",
                mccMnc = "250-02",
                carrierVolteAvailable = true,
                carrierWfcAvailable = true,
                hasValidImsApn = true,
                imsStack = healthyStack,
                vowifiPhase = TransportPhaseResult(
                    status = TransportTestStatus.PASSED,
                    pdnConnected = true,
                    pdnHealthyConnected = true,
                    isRegistered = true,
                    sipCode = 200
                ),
                voltePhase = TransportPhaseResult(
                    status = TransportTestStatus.FAILED,
                    pdnConnected = false,
                    pdnHealthyConnected = false,
                    isRegistered = false,
                    dataFailCauses = listOf("USER_AUTHENTICATION"),
                    vopsSupported = true
                ),
                usedAirplaneCycle = true
            )
        )

        assertEquals(VerdictSeverity.OPERATOR_BLOCK, verdict.severity)
        assertEquals(TransportTestStatus.PASSED, verdict.vowifiStatus)
        assertEquals(TransportTestStatus.FAILED, verdict.volteStatus)
        assertEquals("USER_AUTHENTICATION", verdict.dataFailCause)
        assertFalse(
            "Long technical code must not be concatenated into headline",
            verdict.headline.contains("USER_AUTHENTICATION")
        )
        assertTrue(verdict.explanation.contains("USER_AUTHENTICATION"))
        assertTrue(verdict.recommendedAction.contains("reprovisioning", ignoreCase = true))
    }

    @Test
    fun `matrix FAILED and PASSED with SIP 408 and ePDG error returns TUNNEL_OR_NETWORK_ERROR`() {
        val verdict = VerdictMapper.evaluate(
            VerdictInput(
                carrierLabel = "MTS RUS",
                mccMnc = "250-01",
                carrierVolteAvailable = true,
                carrierWfcAvailable = true,
                hasValidImsApn = true,
                imsStack = healthyStack,
                vowifiPhase = TransportPhaseResult(
                    status = TransportTestStatus.FAILED,
                    pdnConnected = false,
                    pdnHealthyConnected = false,
                    isRegistered = false,
                    sipCode = 408,
                    hasEpdgOrIpsecError = true
                ),
                voltePhase = TransportPhaseResult(
                    status = TransportTestStatus.PASSED,
                    pdnConnected = true,
                    pdnHealthyConnected = true,
                    isRegistered = true,
                    sipCode = 200
                ),
                usedAirplaneCycle = false
            )
        )

        assertEquals(VerdictSeverity.TUNNEL_OR_NETWORK_ERROR, verdict.severity)
        assertEquals(TransportTestStatus.FAILED, verdict.vowifiStatus)
        assertEquals(TransportTestStatus.PASSED, verdict.volteStatus)
        assertEquals(408, verdict.sipCode)
        assertEquals("EPDG_TUNNEL_ERROR", verdict.dataFailCause)
    }

    @Test
    fun `matrix SKIPPED and PASSED returns OK and suggests connecting Wi-Fi to also test VoWiFi`() {
        val verdict = VerdictMapper.evaluate(
            VerdictInput(
                carrierLabel = "Beeline",
                mccMnc = "250-99",
                carrierVolteAvailable = true,
                carrierWfcAvailable = true,
                hasValidImsApn = true,
                imsStack = healthyStack,
                vowifiPhase = TransportPhaseResult(status = TransportTestStatus.SKIPPED),
                voltePhase = TransportPhaseResult(
                    status = TransportTestStatus.PASSED,
                    pdnConnected = true,
                    pdnHealthyConnected = true,
                    isRegistered = true,
                    sipCode = 200
                ),
                usedAirplaneCycle = false
            )
        )

        assertEquals(VerdictSeverity.OK, verdict.severity)
        assertEquals(TransportTestStatus.SKIPPED, verdict.vowifiStatus)
        assertEquals(TransportTestStatus.PASSED, verdict.volteStatus)
        assertTrue(verdict.recommendedAction.contains("Wi-Fi", ignoreCase = true))
    }

    @Test
    fun `matrix FAILED and FAILED reports earliest failing layer from CarrierConfig to SIP`() {
        val failedPhase = TransportPhaseResult(status = TransportTestStatus.FAILED)

        // 1. CarrierConfig blocked
        val ccBlocked = VerdictMapper.evaluate(
            VerdictInput(
                carrierLabel = "MegaFon",
                mccMnc = "250-02",
                carrierVolteAvailable = false,
                carrierWfcAvailable = false,
                hasValidImsApn = true,
                imsStack = unboundStack,
                vowifiPhase = failedPhase,
                voltePhase = failedPhase.copy(sipCode = 403),
                usedAirplaneCycle = false
            )
        )
        assertEquals(VerdictSeverity.CONFIG_ISSUE, ccBlocked.severity)
        assertTrue(ccBlocked.headline.contains("regional", ignoreCase = true))

        // 2. IMS Stack unbound
        val stackBroken = VerdictMapper.evaluate(
            VerdictInput(
                carrierLabel = "MegaFon",
                mccMnc = "250-02",
                carrierVolteAvailable = true,
                carrierWfcAvailable = true,
                hasValidImsApn = true,
                imsStack = unboundStack,
                vowifiPhase = failedPhase,
                voltePhase = failedPhase,
                usedAirplaneCycle = false
            )
        )
        assertEquals(VerdictSeverity.CONFIG_ISSUE, stackBroken.severity)
        assertTrue(stackBroken.headline.contains("stack", ignoreCase = true))

        // 3. PDN carrier rejection (SERVICE_OPTION_NOT_SUBSCRIBED)
        val pdnRejected = VerdictMapper.evaluate(
            VerdictInput(
                carrierLabel = "MegaFon",
                mccMnc = "250-02",
                carrierVolteAvailable = true,
                carrierWfcAvailable = true,
                hasValidImsApn = true,
                imsStack = healthyStack,
                vowifiPhase = TransportPhaseResult(status = TransportTestStatus.SKIPPED),
                voltePhase = failedPhase.copy(dataFailCauses = listOf("SERVICE_OPTION_NOT_SUBSCRIBED")),
                usedAirplaneCycle = false
            )
        )
        assertEquals(VerdictSeverity.OPERATOR_BLOCK, pdnRejected.severity)
        assertEquals("SERVICE_OPTION_NOT_SUBSCRIBED", pdnRejected.dataFailCause)

        // 4. SIP 403 Forbidden
        val sip403 = VerdictMapper.evaluate(
            VerdictInput(
                carrierLabel = "MegaFon",
                mccMnc = "250-02",
                carrierVolteAvailable = true,
                carrierWfcAvailable = true,
                hasValidImsApn = true,
                imsStack = healthyStack,
                vowifiPhase = failedPhase,
                voltePhase = failedPhase.copy(pdnConnected = true, sipCode = 403),
                usedAirplaneCycle = false
            )
        )
        assertEquals(VerdictSeverity.OPERATOR_BLOCK, sip403.severity)
        assertEquals(403, sip403.sipCode)
    }
}
