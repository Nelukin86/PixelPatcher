package com.pixelpatcher.core.privilege

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakePrivilegeBridgeTest {

    @Test
    fun `selectBackend switches transport and reports ready shell capabilities`() = runTest {
        val bridge = FakePrivilegeBridge()

        val result = bridge.selectBackend(PrivilegeBackend.SHIZUKU)

        assertTrue(result.isSuccess)
        val status = result.getOrThrow() as PrivilegeStatus.Ready
        assertEquals(PrivilegeBackend.SHIZUKU, status.backend)
        assertEquals(2000, status.uid)
        assertTrue(status.capabilities.isFullyOperational)
    }

    @Test
    fun `executeShell fails with BridgeDisconnected after disconnect`() = runTest {
        val bridge = FakePrivilegeBridge()
        bridge.disconnect()

        val result = bridge.executeShell("dumpsys carrier_config")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is PrivilegeError.BridgeDisconnected)
    }
}
