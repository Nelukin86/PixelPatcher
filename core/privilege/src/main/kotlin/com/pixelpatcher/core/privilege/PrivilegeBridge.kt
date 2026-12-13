package com.pixelpatcher.core.privilege

import android.os.PersistableBundle
import kotlinx.coroutines.flow.StateFlow

/**
 * Isolated system-privilege boundary backed by either Shizuku/Sui UserService (UID 2000 / shell),
 * pluggable loopback-only Wireless Debugging (127.0.0.1), or FakePrivilegeBridge (unit tests).
 * Every privileged call returns Result<T> with timeouts and typed errors.
 */
interface PrivilegeBridge {
    val status: StateFlow<PrivilegeStatus>
    val activeBackend: StateFlow<PrivilegeBackend>

    suspend fun selectBackend(backend: PrivilegeBackend): Result<PrivilegeStatus>
    suspend fun connect(): Result<PrivilegeStatus>
    suspend fun requestPermission(): Result<Unit> = Result.success(Unit)
    suspend fun refreshCapabilities(): Result<PrivilegeCapabilities>
    suspend fun executeShell(command: String, timeoutMs: Long = 10_000L): Result<CommandOutput>
    suspend fun readDumpsys(
        service: String,
        args: List<String> = emptyList(),
        timeoutMs: Long = 10_000L
    ): Result<String>
    suspend fun captureRadioLog(durationMs: Long = 15_000L, maxLines: Int = 2_000): Result<String>
    suspend fun captureRadioLogSince(
        sinceTimestamp: String,
        maxLines: Int = 2_000
    ): Result<String> = captureRadioLog(durationMs = 0L, maxLines = maxLines)
    suspend fun startShellPermissionDelegation(
        targetUid: Int,
        permissions: List<String> = emptyList()
    ): Result<Boolean> = Result.success(false)
    suspend fun stopShellPermissionDelegation(): Result<Boolean> = Result.success(false)
    suspend fun overrideCarrierConfig(
        subId: Int,
        values: PersistableBundle?,
        persistent: Boolean
    ): Result<CommandOutput> = Result.failure(PrivilegeError.UnsupportedBackend(activeBackend.value))
    suspend fun setSubscriptionProperty(
        subId: Int,
        propKey: String,
        propValue: String
    ): Result<CommandOutput> = Result.failure(PrivilegeError.UnsupportedBackend(activeBackend.value))
    suspend fun startInstrumentationNoRestart(
        packageName: String,
        runnerClass: String
    ): Result<CommandOutput> = Result.failure(PrivilegeError.UnsupportedBackend(activeBackend.value))
    suspend fun disconnect()
}
