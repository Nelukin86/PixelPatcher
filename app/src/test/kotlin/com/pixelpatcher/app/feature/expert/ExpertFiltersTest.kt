package com.pixelpatcher.app.feature.expert

import com.pixelpatcher.core.telephony.CarrierConfigEntry
import com.pixelpatcher.core.telephony.CarrierConfigValueType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpertFiltersTest {

    @Test
    fun filtersCarrierConfigByCategoryAndQuery() {
        val entries = listOf(
            CarrierConfigEntry("carrier_volte_available_bool", "true", "false", true, CarrierConfigValueType.BOOLEAN),
            CarrierConfigEntry("carrier_nr_availabilities_int_array", "[1, 2]", "[1]", true, CarrierConfigValueType.INT_ARRAY),
            CarrierConfigEntry("carrier_wfc_ims_available_bool", "true", "false", false, CarrierConfigValueType.BOOLEAN),
            CarrierConfigEntry("gps.supl_host_string", "supl.google.com", "supl.google.com", false, CarrierConfigValueType.STRING)
        )

        assertEquals(2, CarrierConfigFilterEngine.filter(entries, CarrierConfigFilter.OVERRIDDEN, "").size)
        assertEquals(1, CarrierConfigFilterEngine.filter(entries, CarrierConfigFilter.NR_5G, "").size)
        assertEquals(1, CarrierConfigFilterEngine.filter(entries, CarrierConfigFilter.VOWIFI_WFC, "").size)
        assertEquals(
            listOf("carrier_volte_available_bool"),
            CarrierConfigFilterEngine.filter(entries, CarrierConfigFilter.IMS_VOLTE, "volte").map { it.key }
        )
    }

    @Test
    fun filtersRadioLogByPresetsAndRedactsPii() {
        val rawLog = """
            12-09 21:00:01.100  1234  5678 I ShannonImsService: SIP/2.0 403 Forbidden from 10.42.18.9 imsi=250019998887776
            12-09 21:00:02.200  1234  5678 D DataNetworkController: SetupDataCall apn=ims DataFailCause=SERVICE_OPTION_NOT_SUBSCRIBED
            12-09 21:00:03.300  1234  5678 E IwlanDataService: ePDG IPSec tunnel timeout for +79161234567
            12-09 21:00:04.400  1234  5678 I RILJ: SignalStrength rsrp=-95 imei=358240051111110
            12-09 21:00:05.500  1234  5678 I MmTelFeature: IMS registration state REGISTERED (200 OK)
        """.trimIndent()

        val sipLines = RadioLogFilter.filterLines(rawLog, RadioLogPresetFilter.SIP, "", redactPii = true)
        assertEquals(2, sipLines.size)
        assertFalse(sipLines.first().contains("250019998887776"))
        assertFalse(sipLines.first().contains("10.42.18.9"))
        assertTrue(sipLines.first().contains("403 Forbidden"))

        val pdnLines = RadioLogFilter.filterLines(rawLog, RadioLogPresetFilter.PDN_APN, "", redactPii = true)
        assertEquals(1, pdnLines.size)
        assertTrue(pdnLines.first().contains("SERVICE_OPTION_NOT_SUBSCRIBED"))

        val iwlanLines = RadioLogFilter.filterLines(rawLog, RadioLogPresetFilter.IWLAN_EPDG, "", redactPii = true)
        assertEquals(1, iwlanLines.size)
        assertFalse(iwlanLines.first().contains("+79161234567"))

        val errorLines = RadioLogFilter.filterLines(rawLog, RadioLogPresetFilter.ERRORS, "", redactPii = true)
        assertEquals(3, errorLines.size)

        // Even if screen displayed unredacted lines, buildRedactedExport MUST redact PII
        val unredactedAll = RadioLogFilter.filterLines(rawLog, RadioLogPresetFilter.ALL, "", redactPii = false)
        val exported = RadioLogFilter.buildRedactedExport(unredactedAll)
        assertFalse(exported.contains("358240051111110"))
        assertFalse(exported.contains("250019998887776"))
        assertFalse(exported.contains("+79161234567"))
        assertFalse(exported.contains("10.42.18.9"))
    }
}
