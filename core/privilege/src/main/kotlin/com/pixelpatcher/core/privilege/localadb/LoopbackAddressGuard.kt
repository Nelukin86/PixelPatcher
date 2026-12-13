package com.pixelpatcher.core.privilege.localadb

import com.pixelpatcher.core.privilege.PrivilegeError
import java.net.InetAddress

/**
 * Security guardrail ensuring any future Local ADB Wireless Debugging transport
 * can ONLY open sockets to loopback (`127.0.0.1` / `::1`), never external network hosts.
 */
object LoopbackAddressGuard {

    private val allowedLiteralHosts = setOf("127.0.0.1", "::1", "[::1]", "localhost")

    fun requireLoopback(host: String): InetAddress {
        val trimmed = host.trim()
        if (trimmed.isEmpty()) {
            throw PrivilegeError.NonLoopbackAddressBlocked(host)
        }
        // Reject raw hostnames that are not explicit loopback literals before DNS resolution
        val normalized = trimmed.lowercase()
        val isIpLiteral = normalized.all { it.isDigit() || it == '.' || it == ':' || it in 'a'..'f' || it == '[' || it == ']' }
        if (!isIpLiteral && normalized !in allowedLiteralHosts) {
            throw PrivilegeError.NonLoopbackAddressBlocked(host)
        }
        val cleanHost = trimmed.removePrefix("[").removeSuffix("]")
        val address = runCatching { InetAddress.getByName(cleanHost) }
            .getOrElse { throw PrivilegeError.NonLoopbackAddressBlocked(host) }

        if (!address.isLoopbackAddress) {
            throw PrivilegeError.NonLoopbackAddressBlocked(host)
        }
        return address
    }
}
