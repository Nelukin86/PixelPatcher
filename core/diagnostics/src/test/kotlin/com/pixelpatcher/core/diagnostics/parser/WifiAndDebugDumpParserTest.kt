package com.pixelpatcher.core.diagnostics.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiAndDebugDumpParserTest {

    @Test
    fun `WifiConnectionParser detects connected Wi-Fi on Android 17 Pixel 10 dumpsys connectivity`() {
        val pixel10Connectivity = """
            NetworkAgentInfo{network{104} handle{446676598797} ni{WIFI CONNECTED extra: } lp{InterfaceName: wlan0} nc{[ Transports: WIFI Capabilities: INTERNET&VALIDATED ]}}
        """.trimIndent()
        assertTrue(WifiConnectionParser.isWifiConnected(connectivityDump = pixel10Connectivity))
    }

    @Test
    fun `WifiConnectionParser detects disconnected Wi-Fi when only cellular is active`() {
        val cellularOnly = """
            NetworkAgentInfo{network{105} handle{450971566093} ni{MOBILE[LTE] CONNECTED extra: internet} lp{InterfaceName: rmnet1} nc{[ Transports: CELLULAR Capabilities: INTERNET&VALIDATED ]}}
        """.trimIndent()
        assertFalse(WifiConnectionParser.isWifiConnected(connectivityDump = cellularOnly, wifiDump = "Wi-Fi is disabled"))
    }

    @Test
    fun `WifiConnectionParser falls back to dumpsys wifi L3ConnectedState`() {
        val wifiDump = """
            Wi-Fi is enabled
            curState=L3ConnectedState
            IsPrimary: 1
            Supplicant state: COMPLETED
        """.trimIndent()
        assertTrue(WifiConnectionParser.isWifiConnected(connectivityDump = "", wifiDump = wifiDump))
    }

    @Test
    fun `TelephonyDebugDumpParser parses per-slot live IMS registration and transport`() {
        val dump = """
              mPhoneId=0
                mMmTelCapabilities=MmTel Capabilities - [Voice: true Video: false UT: true SMS: true CALL_COMPOSER: false]
                mImsMmTelRegistrationState = 2
                2026-12-13T07:22:09.057058 - handleImsRegistered: onImsMmTelConnected imsTransportType=WLAN
              mPhoneId=1
                mMmTelCapabilities=MmTel Capabilities - [Voice: false Video: false UT: false SMS: false]
                mImsMmTelRegistrationState = 0
        """.trimIndent()

        val slot0 = TelephonyDebugDumpParser.parse(dump, slotIndex = 0)
        assertNotNull(slot0)
        assertTrue(slot0!!.isRegistered)
        assertTrue(slot0.isRegisteredFor(iwlan = true))
        assertFalse(slot0.isRegisteredFor(iwlan = false))
        assertEquals(true, slot0.voiceCapable)
        assertEquals("WLAN", slot0.lastTransportType)

        val slot1 = TelephonyDebugDumpParser.parse(dump, slotIndex = 1)
        assertNotNull(slot1)
        assertFalse(slot1!!.isRegistered)
        assertEquals(false, slot1.voiceCapable)
    }
}
