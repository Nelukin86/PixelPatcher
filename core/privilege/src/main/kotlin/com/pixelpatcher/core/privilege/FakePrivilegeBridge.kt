package com.pixelpatcher.core.privilege

import android.os.PersistableBundle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Deterministic in-memory fake implementation of [PrivilegeBridge] for unit tests and UI previews.
 */
class FakePrivilegeBridge(
    initialBackend: PrivilegeBackend = PrivilegeBackend.SHIZUKU
) : PrivilegeBridge {

    private val _activeBackend = MutableStateFlow(initialBackend)
    override val activeBackend: StateFlow<PrivilegeBackend> = _activeBackend.asStateFlow()

    private val fullCapabilities = PrivilegeCapabilities(
        canOverrideCarrierConfig = true,
        canDelegateShellPermissions = true,
        canAccessTelephonyDb = true,
        canReadDumpsys = true,
        canReadRadioLog = true,
        canToggleAirplaneMode = true
    )

    private val _status = MutableStateFlow<PrivilegeStatus>(
        PrivilegeStatus.Ready(
            backend = initialBackend,
            uid = 2000,
            label = "Fake Shell UID 2000",
            capabilities = fullCapabilities
        )
    )
    override val status: StateFlow<PrivilegeStatus> = _status.asStateFlow()

    override suspend fun selectBackend(backend: PrivilegeBackend): Result<PrivilegeStatus> {
        _activeBackend.value = backend
        return connect()
    }

    override suspend fun connect(): Result<PrivilegeStatus> {
        val backend = _activeBackend.value
        _status.value = PrivilegeStatus.Connecting(backend)
        delay(20L)

        val ready = PrivilegeStatus.Ready(
            backend = backend,
            uid = 2000,
            label = when (backend) {
                PrivilegeBackend.SHIZUKU -> "Shizuku Shell UID 2000 (Fake)"
                PrivilegeBackend.WIRELESS_ADB -> "Local ADB 127.0.0.1 (Fake)"
                PrivilegeBackend.FAKE -> "Fake Privilege Bridge"
            },
            capabilities = fullCapabilities
        )
        _status.value = ready
        return Result.success(ready)
    }

    override suspend fun refreshCapabilities(): Result<PrivilegeCapabilities> {
        val current = _status.value
        return if (current is PrivilegeStatus.Ready) {
            Result.success(current.capabilities)
        } else {
            Result.failure(PrivilegeError.BridgeDisconnected())
        }
    }

    override suspend fun executeShell(command: String, timeoutMs: Long): Result<CommandOutput> {
        if (_status.value !is PrivilegeStatus.Ready) {
            return Result.failure(PrivilegeError.BridgeDisconnected())
        }
        val stdout = when {
            command.contains("ro.build.fingerprint") ->
                "google/tokay/tokay:16/BP2A.250605.031/13456789:user/release-keys"
            else -> "[FakePrivilegeBridge] executed: $command"
        }
        return Result.success(
            CommandOutput(
                exitCode = 0,
                stdout = stdout,
                stderr = "",
                durationMs = 15L
            )
        )
    }

    override suspend fun readDumpsys(
        service: String,
        args: List<String>,
        timeoutMs: Long
    ): Result<String> {
        if (_status.value !is PrivilegeStatus.Ready) {
            return Result.failure(PrivilegeError.BridgeDisconnected())
        }
        val output = when (service) {
            "carrier_config" -> """
                CarrierConfigLoader (simulated):
                subId=1 carrier_volte_available_bool=true
                subId=1 carrier_wfc_ims_available_bool=true
                subId=1 carrier_cross_sim_ims_available_bool=true
            """.trimIndent()
            "isub" -> """
                SubscriptionManagerService (simulated):
                Active subId=1 slotIndex=0 carrierName=MTS RUS mcc=250 mnc=01
                Active subId=2 slotIndex=1 carrierName=MegaFon mcc=250 mnc=02 isEmbedded=true
            """.trimIndent()
            "phone" -> """
                ImsResolver: bound ImsService=com.shannon.imsservice
                MmTelFeature: CAPABILITY_TYPE_VOICE=true CAPABILITY_TYPE_UT=true
            """.trimIndent()
            else -> "dumpsys $service ${args.joinToString(" ")} [OK]"
        }
        return Result.success(output)
    }

    override suspend fun captureRadioLog(durationMs: Long, maxLines: Int): Result<String> {
        if (_status.value !is PrivilegeStatus.Ready) {
            return Result.failure(PrivilegeError.BridgeDisconnected())
        }
        return Result.success(
            """
            12-09 20:15:01.102 D ImsPhone: [subId=1] IMS registration state changed: REGISTERED
            12-09 20:15:01.148 I ShannonIms: SIP/2.0 200 OK (REGISTER ims.mnc001.mcc250.3gppnetwork.org)
            """.trimIndent()
        )
    }

    override suspend fun startShellPermissionDelegation(
        targetUid: Int,
        permissions: List<String>
    ): Result<Boolean> {
        if (_status.value !is PrivilegeStatus.Ready) {
            return Result.failure(PrivilegeError.BridgeDisconnected())
        }
        return Result.success(true)
    }

    override suspend fun stopShellPermissionDelegation(): Result<Boolean> = Result.success(true)

    override suspend fun overrideCarrierConfig(
        subId: Int,
        values: PersistableBundle?,
        persistent: Boolean
    ): Result<CommandOutput> {
        if (_status.value !is PrivilegeStatus.Ready) {
            return Result.failure(PrivilegeError.BridgeDisconnected())
        }
        return Result.success(
            CommandOutput(0, if (persistent) "APPLIED_PERSISTENT" else "APPLIED_NON_PERSISTENT", "", 10L)
        )
    }

    override suspend fun setSubscriptionProperty(
        subId: Int,
        propKey: String,
        propValue: String
    ): Result<CommandOutput> {
        if (_status.value !is PrivilegeStatus.Ready) {
            return Result.failure(PrivilegeError.BridgeDisconnected())
        }
        return Result.success(CommandOutput(0, "OK:$propKey=$propValue", "", 5L))
    }

    override suspend fun startInstrumentationNoRestart(
        packageName: String,
        runnerClass: String
    ): Result<CommandOutput> {
        if (_status.value !is PrivilegeStatus.Ready) {
            return Result.failure(PrivilegeError.BridgeDisconnected())
        }
        return Result.success(CommandOutput(0, "INSTRUMENTATION_STARTED", "", 10L))
    }

    override suspend fun disconnect() {
        _status.value = PrivilegeStatus.Disconnected
    }
}
