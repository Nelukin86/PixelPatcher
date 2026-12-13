package com.pixelpatcher.core.telephony.apn

import com.pixelpatcher.core.privilege.CommandOutput
import com.pixelpatcher.core.privilege.FakePrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.telephony.ApnProfile
import com.pixelpatcher.core.telephony.BearerBitmask
import com.pixelpatcher.core.telephony.ImsFeatureConfig
import com.pixelpatcher.core.telephony.SipUserAgentProfile
import com.pixelpatcher.core.telephony.ims.CarrierConfigBundleBuilder
import com.pixelpatcher.core.telephony.preset.CarrierPreset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApnBackupAndTunerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `backup store persists JSON and preserves original stock snapshot via saveIfAbsent`() {
        val store = ApnBackupStore(tempFolder.newFolder("apn_backups"))
        val stock = listOf(
            ApnProfile(id = 1L, subId = 2, name = "MTS Internet", apn = "internet.mts.ru", types = setOf("default"))
        )
        val modified = listOf(
            ApnProfile(id = 1L, subId = 2, name = "MTS Internet", apn = "modified", types = setOf("default"))
        )

        store.saveIfAbsent(2, "250-01", stock)
        store.saveIfAbsent(2, "250-01", modified)

        val loaded = store.load(2, "250-01")
        assertNotNull(loaded)
        assertEquals("internet.mts.ru", loaded!!.entries.first().apn)
    }

    @Test
    fun `repairApns creates backup inserts missing ims and xcap APNs and restore only deletes PixelPatcher rows`() = runTest {
        val executedCommands = mutableListOf<String>()
        val baseFake = FakePrivilegeBridge(PrivilegeBackend.SHIZUKU)
        val recordingBridge = object : PrivilegeBridge by baseFake {
            override suspend fun executeShell(command: String, timeoutMs: Long): Result<CommandOutput> {
                executedCommands.add(command)
                val stdout = if (command.startsWith("content query")) {
                    "Row: 0 _id=10, name=MTS Internet, apn=internet.mts.ru, type=default,supl, protocol=IP, roaming_protocol=IP, bearer_bitmask=0, mtu_v4=0, mtu_v6=0, user_editable=0, edited=0, numeric=25001, carrier_enabled=1"
                } else ""
                return Result.success(CommandOutput(0, stdout, "", 5L))
            }
        }

        val store = ApnBackupStore(tempFolder.newFolder("tuner_backups"))
        val engine = ApnTunerEngine(recordingBridge, store)
        val preset = CarrierPreset(id = "ru_mts", name = "MTS", mcc = "250", mnc = "01", imsApn = "ims", xcapApn = "xcap")

        val repairResult = engine.repairApns(subId = 1, mcc = "250", mnc = "01", preset = preset)
        assertTrue(repairResult.isSuccess)
        assertTrue(store.hasBackup(1, "250-01"))

        assertTrue(executedCommands.any { it.startsWith("content insert") && it.contains("type:s:'ims'") && it.contains("bearer_bitmask:i:663552") && it.contains("mtu_v4:i:1420") })
        assertTrue(executedCommands.any { it.startsWith("content insert") && it.contains("type:s:'xcap'") })
        assertTrue(executedCommands.any { it.startsWith("content update") && it.contains("_id=10") && it.contains("protocol:s:'IPV4V6'") })

        executedCommands.clear()
        val restoreResult = engine.restoreBackup(subId = 1, mcc = "250", mnc = "01")
        assertTrue(restoreResult.isSuccess)
        // Must ONLY delete PixelPatcher-created rows, never system APNs
        assertTrue(executedCommands.any { it.startsWith("content delete") && it.contains("name LIKE 'PixelPatcher%'") })
        assertTrue(executedCommands.any { it.startsWith("content update") && it.contains("_id=10") && it.contains("protocol:s:'IP'") })
    }

    @Test
    fun `CarrierConfigBundleBuilder produces accurate keys for Shannon S26 UA and EVS`() {
        val features = ImsFeatureConfig(
            volte = true,
            vowifi = true,
            vowifiRoaming = true,
            vonr = true,
            nr5gSaNsa = true,
            utXcap = true,
            crossSimBackupCalling = true,
            evsHdVoice = true,
            vowifiMssSize = 1350
        )

        val stockMap = CarrierConfigBundleBuilder.buildKeyMap(features, SipUserAgentProfile.STOCK_PIXEL)
        assertEquals("true", stockMap["carrier_volte_available_bool"])
        assertEquals("true", stockMap["carrier_wfc_ims_available_bool"])
        assertEquals("true", stockMap["carrier_cross_sim_ims_available_bool"])
        assertEquals("[1, 2]", stockMap["carrier_nr_availabilities_int_array"])
        assertEquals("1350", stockMap["ims.sip_mss_size_int"])
        assertEquals("[127]", stockMap["imsvoice.evs_payload_type_int_array"])
        assertFalse(stockMap.containsKey("ims.ims_user_agent_string"))

        val s26Map = CarrierConfigBundleBuilder.buildKeyMap(features, SipUserAgentProfile.SHANNON_SAMSUNG_S26)
        assertEquals(CarrierConfigBundleBuilder.SHANNON_S26_SIP_UA, s26Map["ims.ims_user_agent_string"])
    }
}
