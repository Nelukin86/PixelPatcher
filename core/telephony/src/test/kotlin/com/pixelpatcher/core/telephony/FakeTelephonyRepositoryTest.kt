package com.pixelpatcher.core.telephony

import com.pixelpatcher.core.privilege.FakePrivilegeBridge
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeTelephonyRepositoryTest {

    @Test
    fun `one-tap patch enables VoLTE VoWiFi 5G creates APN backup and is fully reversible`() = runTest {
        val repo = FakeTelephonyRepository(FakePrivilegeBridge())

        val initialSim = repo.sims.value.first { it.subId == 1 }
        assertFalse(initialSim.isPatched)
        assertFalse(repo.apnAudits.value[1]!!.hasValidImsApn)

        val patched = repo.applyPatch(subId = 1, mode = PatchOperationMode.FULL_ONE_TAP).getOrThrow()
        assertTrue(patched.isPatched)
        assertTrue(patched.features.volte)
        assertTrue(patched.features.vowifi)
        assertTrue(patched.features.evsHdVoice)
        assertTrue(patched.features.persistentSimInfoOptIn)

        val auditAfter = repo.apnAudits.value[1]!!
        assertTrue(auditAfter.isHealthy)
        assertTrue(auditAfter.hasValidImsApn)
        assertTrue(auditAfter.hasValidXcapApn)
        assertTrue(auditAfter.hasBackup)

        val reset = repo.resetSimToStock(subId = 1).getOrThrow()
        assertFalse(reset.isPatched)
        assertFalse(reset.features.volte)
        assertFalse(repo.apnAudits.value[1]!!.hasValidImsApn)
    }

    @Test
    fun `BearerBitmask formats LTE IWLAN NR cleanly`() {
        assertEquals("LTE | IWLAN | NR", BearerBitmask.format(BearerBitmask.LTE_IWLAN_NR))
        assertEquals("UNSPECIFIED", BearerBitmask.format(0))
    }
}
