package com.pixelpatcher.core.telephony.preset

import com.pixelpatcher.core.telephony.BearerBitmask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CarrierPresetRepositoryTest {

    @Test
    fun `carriers json asset parses cleanly and matches all Russian operators plus universal fallback`() {
        val candidates = listOf(
            File("src/main/assets/presets/carriers.json"),
            File("core/telephony/src/main/assets/presets/carriers.json")
        )
        val jsonFile = candidates.first { it.exists() }
        val catalog = CarrierPresetRepository.parseCatalog(jsonFile.readText())

        assertTrue(catalog.presets.size >= 6)

        val mts = CarrierPresetRepository.matchPreset(catalog.presets, "250", "01")
        assertEquals("ru_mts", mts.id)
        assertEquals("ims", mts.imsApn)
        assertEquals(BearerBitmask.LTE_IWLAN_NR, mts.bearerBitmask)

        val megafon = CarrierPresetRepository.matchPreset(catalog.presets, "250", "02")
        assertEquals("ru_megafon", megafon.id)
        assertEquals("hos", megafon.xcapApn)

        val beeline = CarrierPresetRepository.matchPreset(catalog.presets, "250", "99")
        assertEquals("ru_beeline", beeline.id)

        val t2 = CarrierPresetRepository.matchPreset(catalog.presets, "250", "20")
        assertEquals("ru_t2", t2.id)

        val yota = CarrierPresetRepository.matchPreset(catalog.presets, "250", "11")
        assertEquals("ru_yota", yota.id)
        assertEquals("hos", yota.xcapApn)

        val unknown = CarrierPresetRepository.matchPreset(catalog.presets, "999", "88")
        assertEquals("universal_3gpp", unknown.id)
    }
}
