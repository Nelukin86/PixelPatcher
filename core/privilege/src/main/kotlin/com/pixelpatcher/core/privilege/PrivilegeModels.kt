package com.pixelpatcher.core.privilege

enum class PrivilegeBackend {
    SHIZUKU,
    WIRELESS_ADB,
    FAKE
}

data class PrivilegeCapabilities(
    val canOverrideCarrierConfig: Boolean = false,
    val canDelegateShellPermissions: Boolean = false,
    val canAccessTelephonyDb: Boolean = false,
    val canReadDumpsys: Boolean = false,
    val canReadRadioLog: Boolean = false,
    val canToggleAirplaneMode: Boolean = false
) {
    val isFullyOperational: Boolean
        get() = canOverrideCarrierConfig && canAccessTelephonyDb && canReadDumpsys && canReadRadioLog
}

sealed interface PrivilegeStatus {
    data object Disconnected : PrivilegeStatus
    data class Connecting(val backend: PrivilegeBackend) : PrivilegeStatus
    data class PermissionRequired(val backend: PrivilegeBackend, val hint: String) : PrivilegeStatus
    data class Ready(
        val backend: PrivilegeBackend,
        val uid: Int,
        val label: String,
        val capabilities: PrivilegeCapabilities
    ) : PrivilegeStatus
    data class Unavailable(val backend: PrivilegeBackend, val error: PrivilegeError) : PrivilegeStatus
}

sealed class PrivilegeError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Timeout(val timeoutMs: Long) : PrivilegeError("Operation timed out after ${timeoutMs}ms")
    class PermissionDenied(detail: String) : PrivilegeError(detail)
    class HiddenApiBlocked(val apiName: String) : PrivilegeError("Hidden API blocked: $apiName")
    class BridgeDisconnected(detail: String = "Privilege bridge is not connected") : PrivilegeError(detail)
    class BinderDied(detail: String = "Privileged UserService binder died") : PrivilegeError(detail)
    class ServiceNotInstalled(detail: String) : PrivilegeError(detail)
    class ServiceNotRunning(detail: String) : PrivilegeError(detail)
    class CommandFailed(val exitCode: Int, val stderr: String) : PrivilegeError("Command failed ($exitCode): $stderr")
    class NonLoopbackAddressBlocked(val host: String) : PrivilegeError("Blocked non-loopback host: $host (only 127.0.0.1 / ::1 allowed)")
    class UnsupportedBackend(val backend: PrivilegeBackend, detail: String = "Backend not enabled in this build: $backend") :
        PrivilegeError(detail)
}

data class CommandOutput(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long
) {
    val isSuccess: Boolean get() = exitCode == 0
}

data class SmokeProbeResult(
    val id: String,
    val commandLabel: String,
    val passed: Boolean,
    val exitCode: Int,
    val durationMs: Long,
    val preview: String
)

data class SmokeTestReport(
    val backend: PrivilegeBackend,
    val uid: Int?,
    val timestampMs: Long,
    val probes: List<SmokeProbeResult>
) {
    val allPassed: Boolean get() = probes.isNotEmpty() && probes.all { it.passed }
}
