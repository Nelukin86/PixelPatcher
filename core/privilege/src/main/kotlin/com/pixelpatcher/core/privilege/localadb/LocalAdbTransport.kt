package com.pixelpatcher.core.privilege.localadb

import com.pixelpatcher.core.privilege.CommandOutput
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeError
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pluggable transport abstraction for built-in Wireless Debugging (ADB over loopback TLS/SPAKE2).
 * Intentionally avoids hand-rolled SPAKE2/TLSv1.3 cryptography; a verified native BoringSSL/SPAKE2
 * library with 16 KB page-size alignment can be bound here without modifying upper layers.
 */
interface LocalAdbTransport {
    val isAvailable: Boolean
    val unavailableReason: String

    suspend fun connect(loopbackAddress: InetAddress, port: Int): Result<Unit>
    suspend fun executeShell(command: String, timeoutMs: Long): Result<CommandOutput>
    suspend fun disconnect()
}

/**
 * Default pluggable adapter when no native BoringSSL/SPAKE2 transport is bundled in the APK.
 * Keeps the application 100% offline-by-default with zero INTERNET permission required.
 */
@Singleton
class NoOpLocalAdbTransport @Inject constructor() : LocalAdbTransport {

    override val isAvailable: Boolean = false

    override val unavailableReason: String =
        "Built-in Wireless Debugging (SPAKE2/TLS) adapter is not bundled in this build to avoid " +
            "unaligned native binaries and INTERNET permission. Use Shizuku / Shizuku-Next / Sui."

    override suspend fun connect(loopbackAddress: InetAddress, port: Int): Result<Unit> =
        Result.failure(PrivilegeError.UnsupportedBackend(PrivilegeBackend.WIRELESS_ADB, unavailableReason))

    override suspend fun executeShell(command: String, timeoutMs: Long): Result<CommandOutput> =
        Result.failure(PrivilegeError.UnsupportedBackend(PrivilegeBackend.WIRELESS_ADB, unavailableReason))

    override suspend fun disconnect() = Unit
}
