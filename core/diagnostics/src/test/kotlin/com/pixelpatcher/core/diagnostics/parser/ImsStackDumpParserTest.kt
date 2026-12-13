package com.pixelpatcher.core.diagnostics.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImsStackDumpParserTest {

    @Test
    fun `parses real Pixel 10 Android 17 dumpsys phone for bound ShannonImsService and disconnected slot`() {
        val dump = """
            ImsResolver:
              [ImsServiceController: componentName=ComponentInfo{com.shannon.imsservice/com.shannon.imsservice.ShannonImsService}, boundUser=UserHandle{0}, features=[{s=1, f=MMTEL}, {s=0, f=EMERGENCY_MMTEL}, {s=0, f=MMTEL}], isBinding=false, isBound=true, slotToSubIdMap={0=2, 1=-1}]
              [ImsServiceController: componentName=ComponentInfo{com.shannon.rcsservice/com.shannon.rcsservice.registration.ShannonRcsServiceProxy}, boundUser=UserHandle{0}, features=[{s=0, f=RCS}], isBinding=false, isBound=true, slotToSubIdMap={0=2, 1=-1}]
              CallbackWrapper={subId=2, feature=MMTEL, reason=READY, pkg=com.android.phone}
            MmTelFeatureListeners:
              2026-12-08T21:57:27.720174 - [0, MMTEL] connectionReady 2
              Listener={slotId=1, subId=-1, state=UNAVAILABLE, reason=IMS_SERVICE_DISCONNECTED, hasConfig=true}
        """.trimIndent()

        val slot0 = ImsStackDumpParser.parse(dump, slotIndex = 0, subId = 2)
        assertEquals("com.shannon.imsservice/com.shannon.imsservice.ShannonImsService", slot0.boundServiceComponent)
        assertTrue(slot0.isImsServiceBound)
        assertTrue(slot0.isMmTelReady)
        assertFalse(slot0.isDisconnectedForSlot)

        val slot1 = ImsStackDumpParser.parse(dump, slotIndex = 1, subId = -1)
        assertTrue(slot1.isDisconnectedForSlot)
    }
}
