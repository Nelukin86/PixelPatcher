package com.pixelpatcher.core.privilege.localadb

import com.pixelpatcher.core.privilege.PrivilegeError
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LoopbackAddressGuardTest {

    @Test
    fun `allows IPv4 IPv6 and localhost loopback addresses`() {
        assertTrue(LoopbackAddressGuard.requireLoopback("127.0.0.1").isLoopbackAddress)
        assertTrue(LoopbackAddressGuard.requireLoopback("::1").isLoopbackAddress)
        assertTrue(LoopbackAddressGuard.requireLoopback("[::1]").isLoopbackAddress)
        assertTrue(LoopbackAddressGuard.requireLoopback("localhost").isLoopbackAddress)
    }

    @Test
    fun `blocks external IPs LAN hosts and domains`() {
        val forbidden = listOf("", "  ", "8.8.8.8", "192.168.1.5", "10.0.0.1", "example.com", "2001:db8::1")
        forbidden.forEach { host ->
            try {
                LoopbackAddressGuard.requireLoopback(host)
                fail("Expected NonLoopbackAddressBlocked for host='$host'")
            } catch (_: PrivilegeError.NonLoopbackAddressBlocked) {
                // Expected guardrail exception
            }
        }
    }
}
