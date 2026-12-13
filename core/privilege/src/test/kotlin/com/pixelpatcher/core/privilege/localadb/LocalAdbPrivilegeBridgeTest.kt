package com.pixelpatcher.core.privilege.localadb

import com.pixelpatcher.core.privilege.CommandOutput
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeError
import com.pixelpatcher.core.privilege.PrivilegeStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class LocalAdbPrivilegeBridgeTest {

    @Test
    fun `default NoOp transport honestly reports Unavailable without crashing`() = runTest {
        val bridge = LocalAdbPrivilegeBridge(NoOpLocalAdbTransport())

        val status = bridge.status.value
        assertTrue(status is PrivilegeStatus.Unavailable)
        assertEquals(PrivilegeBackend.WIRELESS_ADB, (status as PrivilegeStatus.Unavailable).backend)

        val connectResult = bridge.connect()
        assertTrue(connectResult.isFailure)
        assertTrue(connectResult.exceptionOrNull() is PrivilegeError.UnsupportedBackend)
    }

    @Test
    fun `rejects non-loopback endpoint configuration`() {
        val bridge = LocalAdbPrivilegeBridge(NoOpLocalAdbTransport())

        val res = bridge.configureLoopbackEndpoint(host = "192.168.1.50", port = 5555)
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is PrivilegeError.NonLoopbackAddressBlocked)
    }

    @Test
    fun `pluggable transport works cleanly over loopback`() = runTest {
        val stubTransport = object : LocalAdbTransport {
            override val isAvailable: Boolean = true
            override val unavailableReason: String = ""
            override suspend fun connect(loopbackAddress: InetAddress, port: Int): Result<Unit> {
                assertTrue(loopbackAddress.isLoopbackAddress)
                return Result.success(Unit)
            }
            override suspend fun executeShell(command: String, timeoutMs: Long): Result<CommandOutput> =
                Result.success(CommandOutput(0, "ok:$command", "", 5L))
            override suspend fun disconnect() = Unit
        }
        val bridge = LocalAdbPrivilegeBridge(stubTransport)
        assertTrue(bridge.configureLoopbackEndpoint("127.0.0.1", 41234).isSuccess)

        val connected = bridge.connect()
        assertTrue(connected.isSuccess)
        assertTrue(connected.getOrThrow() is PrivilegeStatus.Ready)

        val output = bridge.executeShell("getprop ro.build.fingerprint").getOrThrow()
        assertEquals("ok:getprop ro.build.fingerprint", output.stdout)
    }
}
