package com.pixelpatcher.core.telephony.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarrierConfigDumpParserTest {

    @Test
    fun `parses global defaults per-slot stock configs and overrides accurately`() {
        val dump = """
            CarrierConfigLoader: com.android.phone.CarrierConfigLoader@ed7c30
                Default Values from CarrierConfigManager : 
                        carrier_volte_available_bool = false
                        carrier_wfc_ims_available_bool = false
                        carrier_cross_sim_ims_available_bool = false
                        vonr_enabled_bool = false
                        ims.ims_user_agent_string = #MANUFACTURER#_#MODEL#_Android#AV#_#BUILD#
                mConfigFromDefaultApp : 
                        carrier_volte_available_bool = true
                        carrier_cross_sim_ims_available_bool = true
                        carrier_nr_availabilities_int_array = [1, 2]
                mConfigFromCarrierApp : null 
                mPersistentOverrideConfigs : null 
                mOverrideConfigs : null 
                mConfigFromDefaultApp : 
                        carrier_volte_available_bool = false
                        carrier_nr_availabilities_int_array = [1]
                mConfigFromCarrierApp : null 
                mPersistentOverrideConfigs : null 
                mOverrideConfigs : 
                        carrier_volte_available_bool = true
                        carrier_wfc_ims_available_bool = true
                        ims.ims_user_agent_string = Samsung-SM-S948B-IMS-Android16
                mNoSimConfig : 
                        carrier_volte_available_bool = false
            CarrierConfigLoader local log=
                2026-12-08T21:57:27.574762 - Broadcast CARRIER_CONFIG_CHANGED for phone 0, subId=2
        """.trimIndent()

        val parsed = CarrierConfigDumpParser.parse(dump)

        // Slot 0: Natively enabled, zero overrides
        assertTrue(parsed.stockBoolean(0, "carrier_volte_available_bool"))
        assertTrue(parsed.effectiveBoolean(0, "carrier_volte_available_bool"))
        assertFalse(parsed.slots[0]!!.hasActiveOverrides)

        // Slot 1: Blocked in stock, enabled via override
        assertFalse(parsed.stockBoolean(1, "carrier_volte_available_bool"))
        assertTrue(parsed.effectiveBoolean(1, "carrier_volte_available_bool"))
        assertTrue(parsed.effectiveBoolean(1, "carrier_wfc_ims_available_bool"))
        assertTrue(parsed.slots[1]!!.hasActiveOverrides)
        assertEquals("Samsung-SM-S948B-IMS-Android16", parsed.effectiveValue(1, "ims.ims_user_agent_string"))
    }
}
