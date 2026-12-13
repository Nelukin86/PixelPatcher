package com.pixelpatcher.core.privilege.localadb

import com.pixelpatcher.core.privilege.CommandOutput
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeCapabilities
import com.pixelpatcher.core.privilege.PrivilegeError
import com.pixelpatcher.core.privilege.PrivilegeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loopback-restricted Wireless Debugging adapter implementing [PrivilegeBridge].
 *
 * Enforces [LoopbackAddressGuard.requireLoopback] on every connection target and delegates
 * SPAKE2/TLS transport exclusively to a pluggable [LocalAdbTransport]. When no native SPAKE2
 * transport is bundled, honestly reports [PrivilegeStatus.Unavailable] without interfering
 * with the primary [com.pixelpatcher.core.privilege.shizuku.ShizukuPrivilegeBridge] flow.
 */
@Singleton
class LocalAdbPrivilegeBridge @Inject constructor(
    private val transport: LocalAdbTransport
) : PrivilegeBridge {

    private val _activeBackend = MutableStateFlow(PrivilegeBackend.WIRELESS_ADB)
    override val activeBackend: StateFlow<PrivilegeBackend> = _activeBackend.asStateFlow()

    private val _status = MutableStateFlow<PrivilegeStatus>(
        if (transport.isAvailable) {
            PrivilegeStatus.Disconnected
        } else {
            PrivilegeStatus.Unavailable(
                backend = PrivilegeBackend.WIRELESS_ADB,
                error = PrivilegeError.UnsupportedBackend(
                    PrivilegeBackend.WIRELESS_ADB,
                    transport.unavailableReason
                )
            )
        }
    )
    override val status: StateFlow<PrivilegeStatus> = _status.asStateFlow()

    @Volatile
    private var targetHost: String = DEFAULT_LOOPBACK_HOST

    @Volatile
    private var targetPort: Int = DEFAULT_ADB_PORT

    fun configureLoopbackEndpoint(host: String = DEFAULT_LOOPBACK_HOST, port: Int): Result<Unit> =
        runCatching {
            LoopbackAddressGuard.requireLoopback(host)
            require(port in 1..65535) { "Invalid port: $port" }
            targetHost = host
            targetPort = port
        }

    override suspend fun selectBackend(backend: PrivilegeBackend): Result<PrivilegeStatus> {
        return if (backend == PrivilegeBackend.WIRELESS_ADB) {
            connect()
        } else {
            Result.failure(PrivilegeError.UnsupportedBackend(backend))
        }
    }

    override suspend fun connect(): Result<PrivilegeStatus> {
        val address = runCatching {
            LoopbackAddressGuard.requireLoopback(targetHost)
        }.getOrElse { err ->
            val privErr = err as? PrivilegeError ?: PrivilegeError.NonLoopbackAddressBlocked(targetHost)
            _status.value = PrivilegeStatus.Unavailable(PrivilegeBackend.WIRELESS_ADB, privErr)
            return Result.failure(privErr)
        }

        if (!transport.isAvailable) {
            val error = PrivilegeError.UnsupportedBackend(
                PrivilegeBackend.WIRELESS_ADB,
                transport.unavailableReason
            )
            _status.value = PrivilegeStatus.Unavailable(PrivilegeBackend.WIRELESS_ADB, error)
            return Result.failure(error)
        }

        _status.value = PrivilegeStatus.Connecting(PrivilegeBackend.WIRELESS_ADB)
        val connectRes = transport.connect(address, targetPort)
        if (connectRes.isFailure) {
            val err = connectRes.exceptionOrNull() as? PrivilegeError
                ?: PrivilegeError.BridgeDisconnected(connectRes.exceptionOrNull()?.message ?: "Local ADB connect failed")
            _status.value = PrivilegeStatus.Unavailable(PrivilegeBackend.WIRELESS_ADB, err)
            return Result.failure(err)
        }

        val caps = probeCapabilities()
        val ready = PrivilegeStatus.Ready(
            backend = PrivilegeBackend.WIRELESS_ADB,
            uid = 2000,
            label = "Local ADB ${address.hostAddress}:$targetPort",
            capabilities = caps
        )
        _status.value = ready
        return Result.success(ready)
    }

    override suspend fun refreshCapabilities(): Result<PrivilegeCapabilities> {
        if (!transport.isAvailable) {
            return Result.failure(
                PrivilegeError.UnsupportedBackend(PrivilegeBackend.WIRELESS_ADB, transport.unavailableReason)
            )
        }
        val caps = probeCapabilities()
        return Result.success(caps)
    }

    override suspend fun executeShell(command: String, timeoutMs: Long): Result<CommandOutput> {
        if (!transport.isAvailable) {
            return Result.failure(
                PrivilegeError.UnsupportedBackend(PrivilegeBackend.WIRELESS_ADB, transport.unavailableReason)
            )
        }
        return transport.executeShell(command, timeoutMs)
    }

    override suspend fun readDumpsys(
        service: String,
        args: List<String>,
        timeoutMs: Long
    ): Result<String> {
        val argStr = if (args.isEmpty()) "" else " " + args.joinToString(" ")
        return executeShell("dumpsys $service$argStr", timeoutMs).mapCatching { out ->
            if (!out.isSuccess && out.stdout.isBlank()) {
                throw PrivilegeError.CommandFailed(out.exitCode, out.stderr)
            }
            out.stdout
        }
    }

    override suspend fun captureRadioLog(durationMs: Long, maxLines: Int): Result<String> {
        val clamped = maxLines.coerceIn(50, 5_000)
        return executeShell("logcat -b radio -d -v threadtime -t $clamped", durationMs + 10_000L)
            .mapCatching { out ->
                if (!out.isSuccess && out.stdout.isBlank()) {
                    throw PrivilegeError.CommandFailed(out.exitCode, out.stderr)
                }
                out.stdout
            }
    }

    override suspend fun disconnect() {
        transport.disconnect()
        if (transport.isAvailable) {
            _status.value = PrivilegeStatus.Disconnected
        }
    }

    private suspend fun probeCapabilities(): PrivilegeCapabilities {
        val canDumpsys = executeShell("dumpsys isub", 4_000L).getOrNull()?.isSuccess == true
        val canTelephonyDb = executeShell(
            "content query --uri content://telephony/carriers --projection _id",
            4_000L
        ).getOrNull()?.isSuccess == true
        val canRadio = executeShell("logcat -b radio -d -t 20", 4_000L).getOrNull()?.isSuccess == true
        return PrivilegeCapabilities(
            canOverrideCarrierConfig = false,
            canDelegateShellPermissions = false,
            canAccessTelephonyDb = canTelephonyDb,
            canReadDumpsys = canDumpsys,
            canReadRadioLog = canRadio,
            canToggleAirplaneMode = canDumpsys
        )
    }

    companion object {
        const val DEFAULT_LOOPBACK_HOST = "127.0.0.1"
        const val DEFAULT_ADB_PORT = 5555
    }
}
