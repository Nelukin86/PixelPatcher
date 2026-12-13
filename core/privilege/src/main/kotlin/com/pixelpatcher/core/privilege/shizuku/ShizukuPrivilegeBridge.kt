package com.pixelpatcher.core.privilege.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.PersistableBundle
import android.os.RemoteException
import android.os.TransactionTooLargeException
import com.pixelpatcher.core.privilege.BuildConfig
import com.pixelpatcher.core.privilege.CommandOutput
import com.pixelpatcher.core.privilege.IPixelShellService
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeCapabilities
import com.pixelpatcher.core.privilege.PrivilegeError
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.privilege.ShellExecResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production Shizuku / Shizuku-Next / Sui privilege transport backed by [PixelShellUserService] (AIDL).
 *
 * Handles:
 * - Original Shizuku (`moe.shizuku.privileged.api`), community forks (Shizuku-Next, etc.), and Sui
 * - Runtime permission request & revocation detection
 * - Explicit [IBinder.DeathRecipient] on the bound remote UserService + Shizuku server binder listeners
 * - Timeout-bounded IPC calls returning typed [Result] failures without crashing on hidden API restrictions
 */
@Singleton
class ShizukuPrivilegeBridge @Inject constructor(
    @ApplicationContext private val context: Context
) : PrivilegeBridge {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bindMutex = Mutex()
    private val listenersRegistered = AtomicBoolean(false)

    private val _activeBackend = MutableStateFlow(PrivilegeBackend.SHIZUKU)
    override val activeBackend: StateFlow<PrivilegeBackend> = _activeBackend.asStateFlow()

    private val _status = MutableStateFlow<PrivilegeStatus>(PrivilegeStatus.Disconnected)
    override val status: StateFlow<PrivilegeStatus> = _status.asStateFlow()

    @Volatile
    private var shellService: IPixelShellService? = null

    @Volatile
    private var remoteBinder: IBinder? = null

    @Volatile
    private var pendingBind: CompletableDeferred<IPixelShellService>? = null

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, PixelShellUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("pixel_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(USER_SERVICE_VERSION)
    }

    private val serviceDeathRecipient = IBinder.DeathRecipient {
        clearServiceReference()
        _status.value = if (isShizukuBinderAlive() && !hasShizukuPermission()) {
            PrivilegeStatus.PermissionRequired(
                backend = PrivilegeBackend.SHIZUKU,
                hint = "Shizuku permission was revoked. Grant permission again."
            )
        } else {
            PrivilegeStatus.Disconnected
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null || !service.pingBinder()) {
                pendingBind?.completeExceptionally(
                    PrivilegeError.BinderDied("UserService connected with dead binder")
                )
                return
            }
            val proxy = IPixelShellService.Stub.asInterface(service)
            runCatching { service.linkToDeath(serviceDeathRecipient, 0) }
            remoteBinder = service
            shellService = proxy
            pendingBind?.complete(proxy)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            clearServiceReference()
            if (_status.value is PrivilegeStatus.Ready) {
                _status.value = PrivilegeStatus.Disconnected
            }
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        scope.launch {
            if (hasShizukuPermission()) {
                connect()
            } else {
                _status.value = PrivilegeStatus.PermissionRequired(
                    backend = PrivilegeBackend.SHIZUKU,
                    hint = "Shizuku is running. Tap to grant shell permission to PixelPatcher."
                )
            }
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        clearServiceReference()
        _status.value = PrivilegeStatus.Unavailable(
            backend = PrivilegeBackend.SHIZUKU,
            error = PrivilegeError.BinderDied("Shizuku / Sui service stopped or binder died")
        )
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode != PERMISSION_REQUEST_CODE) return@OnRequestPermissionResultListener
            scope.launch {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    connect()
                } else {
                    _status.value = PrivilegeStatus.PermissionRequired(
                        backend = PrivilegeBackend.SHIZUKU,
                        hint = "Shizuku permission denied. Approve PixelPatcher in Shizuku manager."
                    )
                }
            }
        }

    init {
        PrivilegeProcessBootstrap.initialize(context.packageName)
        registerShizukuListeners()
    }

    private fun registerShizukuListeners() {
        if (!listenersRegistered.compareAndSet(false, true)) return
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
    }

    override suspend fun selectBackend(backend: PrivilegeBackend): Result<PrivilegeStatus> {
        return if (backend == PrivilegeBackend.SHIZUKU) {
            connect()
        } else {
            Result.failure(PrivilegeError.UnsupportedBackend(backend))
        }
    }

    override suspend fun connect(): Result<PrivilegeStatus> = withContext(Dispatchers.IO) {
        bindMutex.withLock {
            PrivilegeProcessBootstrap.initialize(context.packageName)
            registerShizukuListeners()

            if (!isShizukuBinderAlive()) {
                clearServiceReference()
                val installedPkg = detectInstalledShizukuPackage()
                val error = if (installedPkg == null && !PrivilegeProcessBootstrap.isSuiActive) {
                    PrivilegeError.ServiceNotInstalled(
                        "Shizuku or Sui is not detected. Install Shizuku (or Shizuku-Next) and start it via Wireless Debugging."
                    )
                } else {
                    PrivilegeError.ServiceNotRunning(
                        "Shizuku is installed ($installedPkg) but its service is not running. Open Shizuku and tap Start."
                    )
                }
                val unavailable = PrivilegeStatus.Unavailable(PrivilegeBackend.SHIZUKU, error)
                _status.value = unavailable
                return@withLock Result.failure(error)
            }

            if (runCatching { Shizuku.isPreV11() }.getOrDefault(false)) {
                val error = PrivilegeError.UnsupportedBackend(
                    PrivilegeBackend.SHIZUKU,
                    "Legacy Shizuku pre-v11 is not supported. Update Shizuku to v13+."
                )
                _status.value = PrivilegeStatus.Unavailable(PrivilegeBackend.SHIZUKU, error)
                return@withLock Result.failure(error)
            }

            if (!hasShizukuPermission()) {
                val permRequired = PrivilegeStatus.PermissionRequired(
                    backend = PrivilegeBackend.SHIZUKU,
                    hint = "Shizuku service is active. Grant permission to start PixelPatcher shell helper."
                )
                _status.value = permRequired
                return@withLock Result.success(permRequired)
            }

            _status.value = PrivilegeStatus.Connecting(PrivilegeBackend.SHIZUKU)

            val service = bindOrReuseUserService().getOrElse { err ->
                val privErr = err as? PrivilegeError ?: PrivilegeError.BridgeDisconnected(err.message ?: "Bind failed")
                _status.value = PrivilegeStatus.Unavailable(PrivilegeBackend.SHIZUKU, privErr)
                return@withLock Result.failure(privErr)
            }

            val uid = runCatching { service.uid }.getOrElse { err ->
                handleIpcException(err)
                return@withLock Result.failure(mapIpcError(err))
            }

            val capabilities = probeCapabilitiesLocked(service, uid)
            val label = buildProviderLabel(uid)
            val ready = PrivilegeStatus.Ready(
                backend = PrivilegeBackend.SHIZUKU,
                uid = uid,
                label = label,
                capabilities = capabilities
            )
            _status.value = ready
            Result.success(ready)
        }
    }

    override suspend fun requestPermission(): Result<Unit> = withContext(Dispatchers.Main) {
        if (!isShizukuBinderAlive()) {
            val error = PrivilegeError.ServiceNotRunning("Shizuku binder is not active. Start Shizuku first.")
            _status.value = PrivilegeStatus.Unavailable(PrivilegeBackend.SHIZUKU, error)
            return@withContext Result.failure(error)
        }
        if (hasShizukuPermission()) {
            scope.launch { connect() }
            return@withContext Result.success(Unit)
        }
        runCatching {
            Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
        }.onFailure { err ->
            val mapped = PrivilegeError.PermissionDenied(err.message ?: "Failed to request Shizuku permission")
            _status.value = PrivilegeStatus.Unavailable(PrivilegeBackend.SHIZUKU, mapped)
        }.map { Unit }
    }

    override suspend fun refreshCapabilities(): Result<PrivilegeCapabilities> = withContext(Dispatchers.IO) {
        val service = ensureBoundService().getOrElse { return@withContext Result.failure(it) }
        runCatching {
            val uid = service.uid
            val caps = probeCapabilitiesLocked(service, uid)
            _status.value = PrivilegeStatus.Ready(
                backend = PrivilegeBackend.SHIZUKU,
                uid = uid,
                label = buildProviderLabel(uid),
                capabilities = caps
            )
            caps
        }.recoverCatching { err ->
            handleIpcException(err)
            throw mapIpcError(err)
        }
    }

    override suspend fun executeShell(command: String, timeoutMs: Long): Result<CommandOutput> =
        invokeShellRpc(timeoutMs = timeoutMs) { service ->
            service.executeCommand(arrayOf("/system/bin/sh", "-c", command), timeoutMs)
        }.map { it.toCommandOutput() }

    override suspend fun readDumpsys(
        service: String,
        args: List<String>,
        timeoutMs: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        val rpc = ensureBoundService().getOrElse { return@withContext Result.failure(it) }
        runCatching {
            val pfd = withTimeout(timeoutMs + IPC_TIMEOUT_BUFFER_MS) {
                rpc.openDumpsysStream(service, args.toTypedArray(), timeoutMs)
            }
            if (pfd != null) {
                readStreamWithTimeout(pfd, timeoutMs + IPC_TIMEOUT_BUFFER_MS)
            } else {
                val exec = withTimeout(timeoutMs + IPC_TIMEOUT_BUFFER_MS) {
                    rpc.readDumpsys(service, args.toTypedArray(), timeoutMs)
                }
                if (exec.timedOut) throw PrivilegeError.Timeout(timeoutMs)
                if (exec.exitCode != 0 && exec.stdout.isBlank()) {
                    throw PrivilegeError.CommandFailed(exec.exitCode, exec.stderr)
                }
                exec.stdout
            }
        }.recoverCatching { err ->
            if (err is PrivilegeError) throw err
            handleIpcException(err)
            throw mapIpcError(err, timeoutMs)
        }
    }

    override suspend fun captureRadioLog(durationMs: Long, maxLines: Int): Result<String> =
        withContext(Dispatchers.IO) {
            val rpc = ensureBoundService().getOrElse { return@withContext Result.failure(it) }
            val waitMs = durationMs.coerceIn(0L, 25_000L)
            if (waitMs > 0L) {
                // Wait in cancellable coroutine instead of blocking a remote Binder thread
                delay(waitMs)
            }
            val readTimeoutMs = 15_000L
            runCatching {
                val pfd = withTimeout(readTimeoutMs) {
                    rpc.openRadioLogStream(0L, maxLines)
                }
                if (pfd != null) {
                    readStreamWithTimeout(pfd, readTimeoutMs)
                } else {
                    val exec = withTimeout(readTimeoutMs) {
                        rpc.captureRadioLog(0L, maxLines)
                    }
                    if (exec.timedOut) throw PrivilegeError.Timeout(readTimeoutMs)
                    if (exec.exitCode != 0 && exec.stdout.isBlank()) {
                        throw PrivilegeError.CommandFailed(exec.exitCode, exec.stderr)
                    }
                    exec.stdout
                }
            }.recoverCatching { err ->
                if (err is PrivilegeError) throw err
                handleIpcException(err)
                throw mapIpcError(err, readTimeoutMs)
            }
        }

    override suspend fun captureRadioLogSince(sinceTimestamp: String, maxLines: Int): Result<String> =
        withContext(Dispatchers.IO) {
            val rpc = ensureBoundService().getOrElse { return@withContext Result.failure(it) }
            val readTimeoutMs = 15_000L
            runCatching {
                val pfd = withTimeout(readTimeoutMs) {
                    rpc.openRadioLogStreamSince(sinceTimestamp, maxLines)
                }
                if (pfd != null) {
                    readStreamWithTimeout(pfd, readTimeoutMs)
                } else {
                    val exec = withTimeout(readTimeoutMs) {
                        rpc.captureRadioLog(0L, maxLines)
                    }
                    if (exec.timedOut) throw PrivilegeError.Timeout(readTimeoutMs)
                    if (exec.exitCode != 0 && exec.stdout.isBlank()) {
                        throw PrivilegeError.CommandFailed(exec.exitCode, exec.stderr)
                    }
                    exec.stdout
                }
            }.recoverCatching { err ->
                if (err is PrivilegeError) throw err
                handleIpcException(err)
                throw mapIpcError(err, readTimeoutMs)
            }
        }

    private suspend fun readStreamWithTimeout(
        pfd: ParcelFileDescriptor,
        timeoutMs: Long
    ): String = withTimeout(timeoutMs) {
        pfd.use { descriptor ->
            ParcelFileDescriptor.AutoCloseInputStream(descriptor)
                .bufferedReader(Charsets.UTF_8)
                .use { reader ->
                    val out = StringBuilder(32_768)
                    val chunk = CharArray(8_192)
                    var read = reader.read(chunk)
                    while (read != -1 && out.length < MAX_CLIENT_PIPE_CHARS) {
                        val toAppend = minOf(read, MAX_CLIENT_PIPE_CHARS - out.length)
                        out.append(chunk, 0, toAppend)
                        read = reader.read(chunk)
                    }
                    out.toString()
                }
        }
    }

    override suspend fun startShellPermissionDelegation(
        targetUid: Int,
        permissions: List<String>
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val rpc = ensureBoundService().getOrElse { return@withContext Result.failure(it) }
        runCatching {
            withTimeout(5_000L) {
                val permArg = if (permissions.isEmpty()) null else permissions.toTypedArray()
                rpc.startShellPermissionDelegation(targetUid, permArg)
            }
        }.recoverCatching { err ->
            handleIpcException(err)
            throw mapIpcError(err)
        }
    }

    override suspend fun stopShellPermissionDelegation(): Result<Boolean> = withContext(Dispatchers.IO) {
        val rpc = shellService ?: return@withContext Result.success(false)
        runCatching {
            withTimeout(3_000L) { rpc.stopShellPermissionDelegation() }
        }.recoverCatching { err ->
            handleIpcException(err)
            throw mapIpcError(err)
        }
    }

    override suspend fun overrideCarrierConfig(
        subId: Int,
        values: PersistableBundle?,
        persistent: Boolean
    ): Result<CommandOutput> = invokeShellRpc(timeoutMs = 10_000L) { rpc ->
        rpc.overrideCarrierConfig(subId, values, persistent)
    }.map { it.toCommandOutput() }

    override suspend fun setSubscriptionProperty(
        subId: Int,
        propKey: String,
        propValue: String
    ): Result<CommandOutput> = invokeShellRpc(timeoutMs = 6_000L) { rpc ->
        rpc.setSubscriptionProperty(subId, propKey, propValue)
    }.map { it.toCommandOutput() }

    override suspend fun startInstrumentationNoRestart(
        packageName: String,
        runnerClass: String
    ): Result<CommandOutput> = invokeShellRpc(timeoutMs = 15_000L) { rpc ->
        rpc.startInstrumentationNoRestart(packageName, runnerClass)
    }.map { it.toCommandOutput() }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        bindMutex.withLock {
            runCatching { shellService?.stopShellPermissionDelegation() }
            runCatching {
                if (isShizukuBinderAlive()) {
                    Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
                }
            }
            clearServiceReference()
            _status.value = PrivilegeStatus.Disconnected
        }
    }

    private suspend fun invokeShellRpc(
        timeoutMs: Long,
        call: (IPixelShellService) -> ShellExecResult
    ): Result<ShellExecResult> = withContext(Dispatchers.IO) {
        val rpc = ensureBoundService().getOrElse { return@withContext Result.failure(it) }
        runCatching {
            val result = withTimeout(timeoutMs + IPC_TIMEOUT_BUFFER_MS) {
                call(rpc)
            }
            if (result.timedOut) {
                throw PrivilegeError.Timeout(timeoutMs)
            }
            result
        }.recoverCatching { err ->
            if (err is PrivilegeError) throw err
            handleIpcException(err)
            throw mapIpcError(err, timeoutMs)
        }
    }

    private suspend fun ensureBoundService(): Result<IPixelShellService> {
        val existing = shellService
        val binder = remoteBinder
        if (existing != null && binder != null && binder.pingBinder()) {
            if (!hasShizukuPermission()) {
                clearServiceReference()
                val err = PrivilegeError.PermissionDenied("Shizuku permission revoked")
                _status.value = PrivilegeStatus.PermissionRequired(PrivilegeBackend.SHIZUKU, err.message.orEmpty())
                return Result.failure(err)
            }
            return Result.success(existing)
        }
        val connectRes = connect()
        if (connectRes.isFailure) {
            return Result.failure(connectRes.exceptionOrNull() ?: PrivilegeError.BridgeDisconnected())
        }
        val current = shellService
        return if (current != null) {
            Result.success(current)
        } else {
            val statusNow = _status.value
            val err = if (statusNow is PrivilegeStatus.PermissionRequired) {
                PrivilegeError.PermissionDenied(statusNow.hint)
            } else {
                PrivilegeError.BridgeDisconnected("Shizuku UserService is not bound")
            }
            Result.failure(err)
        }
    }

    private suspend fun bindOrReuseUserService(): Result<IPixelShellService> {
        val existing = shellService
        val existingBinder = remoteBinder
        if (existing != null && existingBinder != null && existingBinder.pingBinder()) {
            return Result.success(existing)
        }

        clearServiceReference()
        val deferred = CompletableDeferred<IPixelShellService>()
        pendingBind = deferred

        return runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
            withTimeout(BIND_TIMEOUT_MS) { deferred.await() }
        }.recoverCatching { err ->
            pendingBind = null
            throw mapIpcError(err, BIND_TIMEOUT_MS)
        }
    }

    private fun probeCapabilitiesLocked(
        service: IPixelShellService,
        uid: Int
    ): PrivilegeCapabilities {
        val canCarrierConfig = runCatching {
            service.probeHiddenApiMethod(
                "com.android.internal.telephony.ICarrierConfigLoader",
                "overrideConfig"
            )
        }.getOrDefault(false)

        val canDelegate = runCatching {
            service.probeHiddenApiMethod(
                "android.app.IActivityManager",
                "startDelegateShellPermissionIdentity"
            )
        }.getOrDefault(false)

        val canTelephonyDb = runCatching {
            service.probeContentQuery("content://telephony/carriers")
        }.getOrDefault(false)

        val canDumpsys = runCatching {
            val res = service.readDumpsys("isub", emptyArray(), 4_000L)
            !res.timedOut && res.exitCode == 0
        }.getOrDefault(false)

        val canRadioLog = runCatching {
            val res = service.captureRadioLog(0L, 60)
            !res.timedOut && res.exitCode == 0
        }.getOrDefault(false)

        return PrivilegeCapabilities(
            canOverrideCarrierConfig = canCarrierConfig,
            canDelegateShellPermissions = canDelegate,
            canAccessTelephonyDb = canTelephonyDb,
            canReadDumpsys = canDumpsys,
            canReadRadioLog = canRadioLog,
            canToggleAirplaneMode = uid == 2000 || uid == 0
        )
    }

    private fun buildProviderLabel(uid: Int): String {
        val role = if (uid == 0) "root" else "shell"
        val provider = when {
            PrivilegeProcessBootstrap.isSuiActive -> "Sui"
            else -> {
                val shizukuUid = runCatching { Shizuku.getUid() }.getOrDefault(uid)
                val version = runCatching { Shizuku.getVersion() }.getOrDefault(0)
                when {
                    version > 0 && shizukuUid != uid -> "Shizuku API v$version (srv:$shizukuUid)"
                    version > 0 -> "Shizuku API v$version"
                    else -> "Shizuku"
                }
            }
        }
        return "$provider • $role (UID $uid)"
    }

    private fun isShizukuBinderAlive(): Boolean = runCatching {
        Shizuku.pingBinder()
    }.getOrDefault(false)

    private fun hasShizukuPermission(): Boolean = runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    private fun detectInstalledShizukuPackage(): String? {
        val pm = context.packageManager
        return KNOWN_SHIZUKU_PACKAGES.firstOrNull { pkg ->
            runCatching {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                true
            }.getOrDefault(false)
        }
    }

    private fun clearServiceReference() {
        val binder = remoteBinder
        if (binder != null) {
            runCatching { binder.unlinkToDeath(serviceDeathRecipient, 0) }
        }
        remoteBinder = null
        shellService = null
        pendingBind = null
    }

    private fun handleIpcException(err: Throwable) {
        when (err) {
            is SecurityException -> {
                clearServiceReference()
                _status.value = PrivilegeStatus.PermissionRequired(
                    backend = PrivilegeBackend.SHIZUKU,
                    hint = "Shizuku permission was revoked or denied."
                )
            }
            is DeadObjectException -> {
                clearServiceReference()
                _status.value = PrivilegeStatus.Disconnected
            }
        }
    }

    private fun mapIpcError(err: Throwable, timeoutMs: Long = 10_000L): PrivilegeError = when (err) {
        is PrivilegeError -> err
        is kotlinx.coroutines.TimeoutCancellationException -> PrivilegeError.Timeout(timeoutMs)
        is SecurityException -> PrivilegeError.PermissionDenied(err.message ?: "Shizuku permission denied")
        is TransactionTooLargeException -> PrivilegeError.BridgeDisconnected("IPC payload exceeded Binder limit (TransactionTooLargeException)")
        is DeadObjectException -> PrivilegeError.BinderDied(err.message ?: "Shizuku UserService binder died")
        is RemoteException -> PrivilegeError.BridgeDisconnected("IPC RemoteException: ${err.message}")
        else -> PrivilegeError.BridgeDisconnected(err.message ?: err.javaClass.simpleName)
    }

    companion object {
        private const val PERMISSION_REQUEST_CODE = 0x5049
        private const val USER_SERVICE_VERSION = 4
        private const val BIND_TIMEOUT_MS = 10_000L
        private const val IPC_TIMEOUT_BUFFER_MS = 3_000L
        private const val MAX_CLIENT_PIPE_CHARS = 2_000_000

        private val KNOWN_SHIZUKU_PACKAGES = listOf(
            "moe.shizuku.privileged.api",
            "com.shizuku.next",
            "io.github.vvb2060.shizuku",
            "moe.shizuku.manager"
        )
    }
}
