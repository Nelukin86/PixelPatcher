package com.pixelpatcher.core.telephony.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsubParserTest {

    @Test
    fun `parses real Pixel 10 Android 17 dumpsys isub and ignores inactive satellite eSIM`() {
        val pixel10Dump = """
            SubscriptionManagerService:
            Active modem count=2
            Logical SIM slot sub id mapping:
              Logical SIM slot 0: subId=2
            defaultSubId=2

            Active subscriptions:
              [SubscriptionInfoInternal: id=2 iccId=897010000[****] simSlotIndex=0 portIndex=0 isEmbedded=0 isRemovableEmbedded=0 carrierId=1016 displayName=MegaFon carrierName=MegaFon isOpportunistic=0 groupUuid= groupOwner= displayNameSource=SIM_SPN iconTint=-15181124 number= dataRoaming=0 mcc=250 mnc=02 countryIso=ru isEnhanced4GModeEnabled=1 isVideoTelephonyEnabled=-1 isWifiCallingEnabled=1 isWifiCallingEnabledForRoaming=1 wifiCallingMode=UNKNOWN crossSimCallingEnabled=0 isVoImsOptInEnabled=1]
              [SubscriptionInfoInternal: id=5 iccId=897010100[****] simSlotIndex=1 portIndex=0 isEmbedded=1 carrierId=1001 displayName=MTS RUS carrierName=MTS RUS mcc=250 mnc=01 countryIso=ru isEnhanced4GModeEnabled=0 isVideoTelephonyEnabled=0 isWifiCallingEnabled=0 isWifiCallingEnabledForRoaming=0 wifiCallingMode=WIFI_PREFERRED crossSimCallingEnabled=1 isVoImsOptInEnabled=0]

            All subscriptions:
              [SubscriptionInfoInternal: id=1 iccId=899019803[****] simSlotIndex=-1 portIndex=-1 isEmbedded=1 carrierId=2597 displayName=Skylo carrierName= mcc=901 mnc=98 countryIso= isEnhanced4GModeEnabled=-1 isVoImsOptInEnabled=0]
              [SubscriptionInfoInternal: id=2 iccId=897010000[****] simSlotIndex=0 isEmbedded=0 carrierId=1016 displayName=MegaFon carrierName=MegaFon mcc=250 mnc=02]
        """.trimIndent()

        val subs = IsubParser.parseActiveSubscriptions(pixel10Dump)

        assertEquals(2, subs.size)
        val sim0 = subs[0]
        assertEquals(2, sim0.subId)
        assertEquals(0, sim0.slotIndex)
        assertFalse(sim0.isEmbedded)
        assertEquals("MegaFon", sim0.carrierName)
        assertEquals("250", sim0.mcc)
        assertEquals("02", sim0.mnc)
        assertTrue(sim0.isEnhanced4GModeEnabled)
        assertTrue(sim0.isWifiCallingEnabled)
        assertEquals(1, sim0.rawWifiCallingEnabled)
        assertEquals(-1, sim0.wifiCallingMode)
        assertTrue(sim0.isVoImsOptInEnabled)

        val sim1 = subs[1]
        assertEquals(5, sim1.subId)
        assertEquals(1, sim1.slotIndex)
        assertTrue(sim1.isEmbedded)
        assertEquals("MTS RUS", sim1.carrierName)
        assertEquals("250", sim1.mcc)
        assertEquals("01", sim1.mnc)
        assertEquals(0, sim1.rawWifiCallingEnabled)
        assertEquals(2, sim1.wifiCallingMode)
        assertTrue(sim1.crossSimCallingEnabled)
        assertFalse(sim1.isVoImsOptInEnabled)
    }
}
