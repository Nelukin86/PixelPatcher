package com.pixelpatcher.core.diagnostics.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioLogSipParserTest {

    @Test
    fun `parses real Pixel 10 ImsPhoneCallTracker and Phone-0 registration lines`() {
        val log = """
            12-09 21:33:47.169  2687  2687 D Phone-0 : isImsRegistered =false
            12-09 21:33:47.298  2687  2687 D ImsPhoneCallTracker: [0] handleFeatureCapabilityChanged: MmTel Capabilities - [Voice: true Video: false UT: true SMS: true CALL_COMPOSER: false]
            12-09 21:33:47.303  2687  2687 D ImsPhoneCallTracker: [0] handleFeatureCapabilityChanged: isVolteEnabled=true, isVideoCallEnabled=false, isVowifiEnabled=false, isUtEnabled=true
            12-09 21:33:47.304  2687  2687 D Phone-0 : isImsRegistered =true
            12-09 21:33:47.305  2687  2687 D Phone-0 : getImsRegistrationTechnology =0
            12-09 21:33:47.310  2687  2687 I ShannonIms: SIP/2.0 200 OK (REGISTER ims.mnc002.mcc250.3gppnetwork.org)
        """.trimIndent()

        val parsed = RadioLogSipParser.parse(log, slotIndex = 0)
        assertEquals(true, parsed.isImsRegistered)
        assertEquals(0, parsed.registrationTech)
        assertEquals("LTE (WWAN)", parsed.registrationTechLabel)
        assertEquals(200, parsed.latestSipCode)
        val caps = parsed.mmTelCapabilities!!
        assertTrue(caps.voice)
        assertTrue(caps.ut)
        assertFalse(parsed.hasEpdgOrIpsecError)
    }

    @Test
    fun `extracts SIP 403 ImsReasonInfo DataFailCause and ePDG tunnel errors`() {
        val log = """
            12-09 21:40:01.011  2687  2687 W DataNetwork: setupDataCall failed failCause=SERVICE_OPTION_NOT_SUBSCRIBED(33)
            12-09 21:40:02.100  2687  2687 E ShannonIms: SIP/2.0 403 Forbidden (Reason: SIP;cause=403;text="Forbidden")
            12-09 21:40:02.105  2687  2687 W ImsPhone: onDeregistered ImsReasonInfo :: {332 : CODE_SIP_FORBIDDEN, 403, Forbidden}
            12-09 21:40:05.500  2687  2687 E IwlanDataService: EpdgTunnelManager IKEv2 timeout failCause=IWLAN_DPD_FAILURE
        """.trimIndent()

        val parsed = RadioLogSipParser.parse(log, slotIndex = 0)
        assertEquals(false, parsed.isImsRegistered)
        assertEquals(403, parsed.latestSipCode)
        assertEquals(332, parsed.latestImsReasonCode)
        assertEquals("CODE_SIP_FORBIDDEN", parsed.latestImsReasonName)
        assertTrue("SERVICE_OPTION_NOT_SUBSCRIBED" in parsed.dataFailCauses)
        assertTrue("IWLAN_DPD_FAILURE" in parsed.dataFailCauses)
        assertTrue(parsed.hasEpdgOrIpsecError)
    }
}
