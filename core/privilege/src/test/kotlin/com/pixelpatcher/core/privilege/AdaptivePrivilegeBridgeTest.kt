package com.pixelpatcher.core.privilege

import com.pixelpatcher.core.privilege.localadb.LocalAdbPrivilegeBridge
import com.pixelpatcher.core.privilege.localadb.NoOpLocalAdbTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AdaptivePrivilegeBridgeTest {

    @Test
    fun `routes between Shizuku and LocalAdb backends and mirrors active status`() = runTest(UnconfinedTestDispatcher()) {
        val shizukuFake = FakePrivilegeBridge(PrivilegeBackend.SHIZUKU)
        val localAdb = LocalAdbPrivilegeBridge(NoOpLocalAdbTransport())
        val fallbackFake = FakePrivilegeBridge(PrivilegeBackend.FAKE)

        val adaptive = AdaptivePrivilegeBridge(
            shizukuBridge = shizukuFake,
            localAdbBridge = localAdb,
            fakeBridge = fallbackFake,
            initialBackend = PrivilegeBackend.SHIZUKU,
            scope = backgroundScope
        )

        assertEquals(PrivilegeBackend.SHIZUKU, adaptive.activeBackend.value)
        assertTrue(adaptive.connect().isSuccess)
        assertTrue(adaptive.status.value is PrivilegeStatus.Ready)
        assertTrue(adaptive.startShellPermissionDelegation(10234).getOrThrow())

        // Switch to WIRELESS_ADB -> honestly reports Unavailable from NoOpLocalAdbTransport
        val adbResult = adaptive.selectBackend(PrivilegeBackend.WIRELESS_ADB)
        assertTrue(adbResult.isFailure)
        assertEquals(PrivilegeBackend.WIRELESS_ADB, adaptive.activeBackend.value)
        assertTrue(adaptive.status.value is PrivilegeStatus.Unavailable)
        assertTrue(shizukuFake.status.value is PrivilegeStatus.Disconnected)
    }

    @Test
    fun `smoke test runner executes all three probes and applies sanitizer`() = runTest(UnconfinedTestDispatcher()) {
        val bridge = FakePrivilegeBridge(PrivilegeBackend.SHIZUKU)
        val runner = PrivilegeSmokeTestRunner(bridge)

        val report = runner.run(sanitizer = { text -> text.replace("13456789", "[MASKED]") })

        assertTrue(report.allPassed)
        assertEquals(3, report.probes.size)
        assertEquals("getprop ro.build.fingerprint", report.probes[0].commandLabel)
        assertTrue(report.probes[0].preview.contains("[MASKED]"))
        assertEquals("dumpsys isub", report.probes[1].commandLabel)
        assertEquals("dumpsys carrier_config", report.probes[2].commandLabel)

        bridge.disconnect()
        val failedReport = runner.run()
        assertTrue(failedReport.probes.none { it.passed })
    }
}
