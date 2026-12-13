package com.pixelpatcher.core.diagnostics.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdnRegistryParserTest {

    @Test
    fun `parses real Pixel 10 Android 17 telephony registry with VoPS and multiple PDNs`() {
        val dump = """
          Phone Id=0
            mServiceState={mVoiceRegState=0(IN_SERVICE), mDataRegState=0(IN_SERVICE), mOperatorAlphaLong=MegaFon, getRilVoiceRadioTechnology=14(LTE), getRilDataRadioTechnology=14(LTE), LteVopsSupportInfo :  mVopsSupport = 2 mEmcBearerSupport = 3 }
            mImsCallDisconnectCause=ImsReasonInfo :: {0 : CODE_UNSPECIFIED, 0, null}
            mPreciseDataConnectionStates={Pair{1 [ApnSetting] Megafon Internet, 1, 25002, internet, , null, , null, null, 0, supl | hipri | default, IP, IP, true, 0}= state: CONNECTED, transport: WWAN, id: 2, netId: 130, network type: LTE, APN Setting: [ApnSetting] Megafon Internet, 1, 25002, internet, , null, , null, null, 0, supl | hipri | default, IP, IP, true, 0, link properties: {InterfaceName: rmnet1 LinkAddresses: [ 192.0.2.10/32 ]}, fail cause: NONE(0x0), network validation status: unsupported, Pair{2 [ApnSetting] Megafon IMS, 3, 25002, ims, , null, , null, null, 0, ims, IPV4V6, IPV4V6, true, 663552}= state: CONNECTED, transport: WWAN, id: 3, netId: 131, network type: LTE, APN Setting: [ApnSetting] Megafon IMS, 3, 25002, ims, , null, , null, null, 0, ims, IPV4V6, IPV4V6, true, 663552, link properties: {InterfaceName: rmnet2 LinkAddresses: [ 2001:db8::4/64 ]}, fail cause: NONE(0x0), network validation status: unsupported}
          Phone Id=1
            mServiceState={mVoiceRegState=1(OUT_OF_SERVICE), mDataRegState=1(OUT_OF_SERVICE), getRilDataRadioTechnology=0(Unknown)}
            mPreciseDataConnectionStates={}
        """.trimIndent()

        val slot0 = PdnRegistryParser.parse(dump, phoneId = 0)
        assertEquals("IN_SERVICE", slot0.voiceRegState)
        assertEquals("LTE", slot0.dataRadioTech)
        assertEquals(true, slot0.vopsSupported)
        assertEquals(2, slot0.pdnConnections.size)
        assertTrue(slot0.isImsPdnConnected)
        assertNotNull(slot0.imsPdn)
        assertEquals("rmnet2", slot0.imsPdn!!.interfaceName)
        assertEquals("NONE", slot0.imsPdn!!.failCause)

        val slot1 = PdnRegistryParser.parse(dump, phoneId = 1)
        assertEquals("OUT_OF_SERVICE", slot1.voiceRegState)
        assertFalse(slot1.isImsPdnConnected)
    }
}
