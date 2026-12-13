package com.pixelpatcher.core.privilege

import android.os.PersistableBundle
import com.pixelpatcher.core.privilege.localadb.LocalAdbPrivilegeBridge
import com.pixelpatcher.core.privilege.shizuku.ShizukuPrivilegeBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified runtime router implementing [PrivilegeBridge] across available transports:
 * - [PrivilegeBackend.SHIZUKU] (primary, production Shizuku / Shizuku-Next / Sui AIDL UserService)
 * - [PrivilegeBackend.WIRELESS_ADB] (pluggable loopback-only Local ADB adapter)
 * - [PrivilegeBackend.FAKE] (optional deterministic preview/test bridge)
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class AdaptivePrivilegeBridge internal constructor(
    private val shizukuBridge: PrivilegeBridge,
    private val localAdbBridge: PrivilegeBridge,
    private val fakeBridge: PrivilegeBridge,
    initialBackend: PrivilegeBackend = PrivilegeBackend.SHIZUKU,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
) : PrivilegeBridge {

    @Inject
    constructor(
        shizukuBridge: ShizukuPrivilegeBridge,
        localAdbBridge: LocalAdbPrivilegeBridge
    ) : this(
        shizukuBridge = shizukuBridge,
        localAdbBridge = localAdbBridge,
        fakeBridge = FakePrivilegeBridge(PrivilegeBackend.FAKE),
        initialBackend = PrivilegeBackend.SHIZUKU
    )

    private val _activeBackend = MutableStateFlow(initialBackend)
    override val activeBackend: StateFlow<PrivilegeBackend> = _activeBackend.asStateFlow()

    override val status: StateFlow<PrivilegeStatus> = _activeBackend
        .flatMapLatest { backend -> delegateFor(backend).status }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = delegateFor(initialBackend).status.value
        )

    private fun currentDelegate(): PrivilegeBridge = delegateFor(_activeBackend.value)

    private fun delegateFor(backend: PrivilegeBackend): PrivilegeBridge = when (backend) {
        PrivilegeBackend.SHIZUKU -> shizukuBridge
        PrivilegeBackend.WIRELESS_ADB -> localAdbBridge
        PrivilegeBackend.FAKE -> fakeBridge
    }

    override suspend fun selectBackend(backend: PrivilegeBackend): Result<PrivilegeStatus> {
        val previous = _activeBackend.value
        if (previous != backend) {
            runCatching { delegateFor(previous).disconnect() }
            _activeBackend.value = backend
        }
        return delegateFor(backend).connect()
    }

    override suspend fun connect(): Result<PrivilegeStatus> = currentDelegate().connect()

    override suspend fun requestPermission(): Result<Unit> = currentDelegate().requestPermission()

    override suspend fun refreshCapabilities(): Result<PrivilegeCapabilities> =
        currentDelegate().refreshCapabilities()

    override suspend fun executeShell(command: String, timeoutMs: Long): Result<CommandOutput> =
        currentDelegate().executeShell(command, timeoutMs)

    override suspend fun readDumpsys(
        service: String,
        args: List<String>,
        timeoutMs: Long
    ): Result<String> = currentDelegate().readDumpsys(service, args, timeoutMs)

    override suspend fun captureRadioLog(durationMs: Long, maxLines: Int): Result<String> =
        currentDelegate().captureRadioLog(durationMs, maxLines)

    override suspend fun captureRadioLogSince(sinceTimestamp: String, maxLines: Int): Result<String> =
        currentDelegate().captureRadioLogSince(sinceTimestamp, maxLines)

    override suspend fun startShellPermissionDelegation(
        targetUid: Int,
        permissions: List<String>
    ): Result<Boolean> = currentDelegate().startShellPermissionDelegation(targetUid, permissions)

    override suspend fun stopShellPermissionDelegation(): Result<Boolean> =
        currentDelegate().stopShellPermissionDelegation()

    override suspend fun overrideCarrierConfig(
        subId: Int,
        values: PersistableBundle?,
        persistent: Boolean
    ): Result<CommandOutput> = currentDelegate().overrideCarrierConfig(subId, values, persistent)

    override suspend fun setSubscriptionProperty(
        subId: Int,
        propKey: String,
        propValue: String
    ): Result<CommandOutput> = currentDelegate().setSubscriptionProperty(subId, propKey, propValue)

    override suspend fun startInstrumentationNoRestart(
        packageName: String,
        runnerClass: String
    ): Result<CommandOutput> = currentDelegate().startInstrumentationNoRestart(packageName, runnerClass)

    override suspend fun disconnect() {
        currentDelegate().disconnect()
    }
}
