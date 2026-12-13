package com.pixelpatcher.core.telephony.ims

import com.pixelpatcher.core.telephony.CarrierConfigValueType
import com.pixelpatcher.core.telephony.parser.CarrierConfigDumpParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarrierConfigEntryMapperTest {

    @Test
    fun infersTypesFromSuffixesAndValues() {
        assertEquals(
            CarrierConfigValueType.BOOLEAN,
            CarrierConfigEntryMapper.inferValueType("carrier_volte_available_bool", null)
        )
        assertEquals(
            CarrierConfigValueType.INT_ARRAY,
            CarrierConfigEntryMapper.inferValueType("carrier_nr_availabilities_int_array", "[1, 2]")
        )
        assertEquals(
            CarrierConfigValueType.INT,
            CarrierConfigEntryMapper.inferValueType("ims.sip_mss_size_int", "1350")
        )
        assertEquals(
            CarrierConfigValueType.STRING,
            CarrierConfigEntryMapper.inferValueType("ims.ims_user_agent_string", "Samsung-S26")
        )
        assertEquals(
            CarrierConfigValueType.BOOLEAN,
            CarrierConfigEntryMapper.inferValueType("custom_flag", "true")
        )
        assertEquals(
            CarrierConfigValueType.INT_ARRAY,
            CarrierConfigEntryMapper.inferValueType("custom_list", "[1, 2, 3]")
        )
    }

    @Test
    fun parsesAndValidatesScalarAndArrayValues() {
        assertEquals(true, CarrierConfigEntryMapper.parseBooleanValue("true").getOrThrow())
        assertEquals(false, CarrierConfigEntryMapper.parseBooleanValue("0").getOrThrow())
        assertTrue(CarrierConfigEntryMapper.parseBooleanValue("maybe").isFailure)

        assertEquals(1350, CarrierConfigEntryMapper.parseIntValue(" 1350 ").getOrThrow())
        assertTrue(CarrierConfigEntryMapper.parseIntValue("13.5").isFailure)

        assertArrayEquals(
            intArrayOf(1, 2),
            CarrierConfigEntryMapper.parseIntArrayValue("[1, 2]").getOrThrow()
        )
        assertArrayEquals(
            intArrayOf(1, 2, 3),
            CarrierConfigEntryMapper.parseIntArrayValue("1,2,3").getOrThrow()
        )
        assertArrayEquals(
            intArrayOf(),
            CarrierConfigEntryMapper.parseIntArrayValue("[]").getOrThrow()
        )
        assertTrue(CarrierConfigEntryMapper.parseIntArrayValue("[1, abc]").isFailure)
        assertEquals("[1, 2]", CarrierConfigEntryMapper.formatIntArray(intArrayOf(1, 2)))
    }

    @Test
    fun mergesSectionsAndSortsOverriddenKeysFirst() {
        val sampleDump = """
            Default Values from CarrierConfigManager :
                carrier_volte_available_bool = false
                carrier_wfc_ims_available_bool = false
                ims.sip_mss_size_int = 1300
                aaa_stock_string = default_val
            mConfigFromDefaultApp :
                carrier_volte_available_bool = false
            mConfigFromCarrierApp : null
            mPersistentOverrideConfigs :
                carrier_volte_available_bool = true
            mOverrideConfigs :
                ims.sip_mss_size_int = 1350
        """.trimIndent()

        val parsed = CarrierConfigDumpParser.parse(sampleDump)
        val entries = CarrierConfigEntryMapper.buildEntriesForSlot(parsed, phoneId = 0)

        assertEquals(4, entries.size)
        // First two must be overridden, alphabetically sorted
        assertEquals("carrier_volte_available_bool", entries[0].key)
        assertTrue(entries[0].isOverridden)
        assertEquals("true", entries[0].value)
        assertEquals("false", entries[0].stockValue)

        assertEquals("ims.sip_mss_size_int", entries[1].key)
        assertTrue(entries[1].isOverridden)
        assertEquals("1350", entries[1].value)
        assertEquals("1300", entries[1].stockValue)

        // Remaining stock entries alphabetically
        assertEquals("aaa_stock_string", entries[2].key)
        assertFalse(entries[2].isOverridden)
        assertEquals("carrier_wfc_ims_available_bool", entries[3].key)
        assertFalse(entries[3].isOverridden)
    }

    @Test
    fun detectsOpaqueBundleValues() {
        assertTrue(CarrierConfigEntryMapper.isOpaqueBundleValue("PersistableBundle[{a=1}]"))
        assertTrue(CarrierConfigEntryMapper.isOpaqueBundleValue("Bundle[mParcelledData]"))
        assertFalse(CarrierConfigEntryMapper.isOpaqueBundleValue("[1, 2]"))
    }

    @Test
    fun unwrapsInvocationTargetExceptionWithNullMessage() {
        val inner = SecurityException("overrideConfig cannot be invoked by shell")
        val wrapped = java.lang.reflect.InvocationTargetException(inner)
        assertEquals(inner, CarrierConfigDelegationBroker.unwrap(wrapped))
        assertEquals(
            "SecurityException: overrideConfig cannot be invoked by shell",
            CarrierConfigDelegationBroker.formatThrowable(wrapped)
        )
    }
}
