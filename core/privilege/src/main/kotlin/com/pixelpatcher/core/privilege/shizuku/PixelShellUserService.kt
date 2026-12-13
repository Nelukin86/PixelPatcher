package com.pixelpatcher.core.privilege.shizuku

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.PersistableBundle
import android.os.Process
import androidx.annotation.Keep
import com.pixelpatcher.core.privilege.IPixelShellService
import com.pixelpatcher.core.privilege.ShellExecResult
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Remote Shizuku / Sui UserService executing with UID 2000 (shell) or UID 0 (root).
 *
 * Kept intact via @Keep and consumer ProGuard rules so Shizuku can instantiate it remotely.
 * Supports:
 * - Bounded process execution with concurrent stdout/stderr draining and hard timeouts
 * - Direct `dumpsys`, `logcat -b radio`, and `content` queries
 * - Hidden API probing via AndroidHiddenApiBypass
 * - Shell permission delegation via `IActivityManager.startDelegateShellPermissionIdentity`
 *   for Android 16 QPR2+ (CVE-2025-48617) and Android 17 CarrierConfig compatibility.
 */
@Keep
class PixelShellUserService : IPixelShellService.Stub {

    @Suppress("unused")
    private val context: Context?

    @Keep
    constructor() {
        this.context = null
        initHiddenApiBypass()
    }

    @Keep
    constructor(context: Context) {
        this.context = context
        initHiddenApiBypass()
    }

    private fun initHiddenApiBypass() {
        runCatching {
            HiddenApiBypass.addHiddenApiExemptions("")
        }
    }

    override fun destroy() {
        runCatching { stopShellPermissionDelegation() }
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun getPid(): Int = Process.myPid()

    override fun getSeLinuxContext(): String {
        val result = runProcess(listOf("/system/bin/id", "-Z"), timeoutMs = 2_000L, keepTail = false)
        return result.stdout.trim().ifEmpty { "unknown" }
    }

    override fun executeCommand(argv: Array<out String>?, timeoutMs: Long): ShellExecResult {
        val args = argv?.filterNotNull().orEmpty()
        if (args.isEmpty()) {
            return ShellExecResult(
                exitCode = -1,
                stdout = "",
                stderr = "Empty command arguments",
                durationMs = 0L
            )
        }
        val clampedTimeout = timeoutMs.coerceIn(500L, MAX_TIMEOUT_MS)
        return runProcess(args, timeoutMs = clampedTimeout, keepTail = false)
    }

    override fun readDumpsys(
        service: String?,
        args: Array<out String>?,
        timeoutMs: Long
    ): ShellExecResult {
        val svc = service?.trim().orEmpty()
        if (svc.isEmpty() || !SERVICE_NAME_REGEX.matches(svc)) {
            return ShellExecResult(
                exitCode = -1,
                stdout = "",
                stderr = "Invalid dumpsys service name: $service",
                durationMs = 0L
            )
        }
        val cmd = buildList {
            add("/system/bin/dumpsys")
            add(svc)
            args?.filterNotNull()?.forEach { add(it) }
        }
        val clampedTimeout = timeoutMs.coerceIn(1_000L, MAX_TIMEOUT_MS)
        return runProcess(cmd, timeoutMs = clampedTimeout, keepTail = false)
    }

    override fun captureRadioLog(durationMs: Long, maxLines: Int): ShellExecResult {
        val clampedLines = maxLines.coerceIn(50, 5_000)
        // If caller requests an active wait window (e.g. after airplane toggle), wait safely before dump
        val waitMs = durationMs.coerceIn(0L, 25_000L)
        if (waitMs > 0L) {
            try {
                Thread.sleep(waitMs)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        val cmd = listOf(
            "/system/bin/logcat",
            "-b", "radio",
            "-d",
            "-v", "threadtime",
            "-t", clampedLines.toString()
        )
        return runProcess(cmd, timeoutMs = 12_000L, keepTail = true)
    }

    override fun openDumpsysStream(
        service: String?,
        args: Array<out String>?,
        timeoutMs: Long
    ): ParcelFileDescriptor? {
        val svc = service?.trim().orEmpty()
        if (svc.isEmpty() || !SERVICE_NAME_REGEX.matches(svc)) return null
        val cmd = buildList {
            add("/system/bin/dumpsys")
            add(svc)
            args?.filterNotNull()?.forEach { add(it) }
        }
        val clampedTimeout = timeoutMs.coerceIn(1_000L, MAX_TIMEOUT_MS)
        return openProcessPipe(cmd, timeoutMs = clampedTimeout)
    }

    override fun openRadioLogStream(durationMs: Long, maxLines: Int): ParcelFileDescriptor? {
        val clampedLines = maxLines.coerceIn(50, 5_000)
        val waitMs = durationMs.coerceIn(0L, 25_000L)
        val cmd = listOf(
            "/system/bin/logcat",
            "-b", "radio",
            "-d",
            "-v", "threadtime",
            "-t", clampedLines.toString()
        )
        return openProcessPipe(cmd, timeoutMs = 12_000L, preDelayMs = waitMs)
    }

    override fun openRadioLogStreamSince(sinceTimestamp: String?, maxLines: Int): ParcelFileDescriptor? {
        val trimmed = sinceTimestamp?.trim().orEmpty()
        if (trimmed.isEmpty() || !LOGCAT_TIMESTAMP_REGEX.matches(trimmed)) {
            return openRadioLogStream(0L, maxLines)
        }
        val cmd = listOf(
            "/system/bin/logcat",
            "-b", "radio",
            "-d",
            "-v", "threadtime",
            "-T", trimmed
        )
        return openProcessPipe(cmd, timeoutMs = 12_000L, preDelayMs = 0L)
    }

    override fun probeHiddenApiMethod(className: String?, methodName: String?): Boolean {
        val clsName = className?.trim().orEmpty()
        val mName = methodName?.trim().orEmpty()
        if (clsName.isEmpty() || mName.isEmpty()) return false

        return runCatching {
            val clazz = Class.forName(clsName)
            val bypassed = runCatching {
                HiddenApiBypass.getDeclaredMethods(clazz)
                    .filterIsInstance<Method>()
                    .any { it.name == mName }
            }.getOrDefault(false)
            bypassed || clazz.declaredMethods.any { it.name == mName } || clazz.methods.any { it.name == mName }
        }.getOrDefault(false)
    }

    override fun probeContentQuery(uriString: String?): Boolean {
        val uri = uriString?.trim().orEmpty()
        if (!uri.startsWith("content://")) return false
        val result = runProcess(
            argv = listOf("/system/bin/content", "query", "--uri", uri, "--projection", "_id"),
            timeoutMs = 5_000L,
            keepTail = false
        )
        return !result.timedOut && result.exitCode == 0 && !result.stderr.contains("SecurityException", ignoreCase = true)
    }

    override fun startShellPermissionDelegation(
        targetUid: Int,
        permissions: Array<out String>?
    ): Boolean {
        return runCatching {
            val activityManager = getActivityManagerInterface() ?: return false
            val permArray: Array<String>? = permissions?.mapNotNull { it }?.toTypedArray()

            // AOSP signature: startDelegateShellPermissionIdentity(int uid, String[] permissions)
            val method = findMethod(
                activityManager.javaClass,
                "startDelegateShellPermissionIdentity",
                Int::class.javaPrimitiveType!!,
                Array<String>::class.java
            ) ?: return false

            method.isAccessible = true
            method.invoke(activityManager, targetUid, permArray)
            true
        }.getOrDefault(false)
    }

    override fun stopShellPermissionDelegation(): Boolean {
        return runCatching {
            val activityManager = getActivityManagerInterface() ?: return false
            val method = findMethod(
                activityManager.javaClass,
                "stopDelegateShellPermissionIdentity"
            ) ?: return false

            method.isAccessible = true
            method.invoke(activityManager)
            true
        }.getOrDefault(false)
    }

    override fun overrideCarrierConfig(
        subId: Int,
        values: PersistableBundle?,
        persistent: Boolean
    ): ShellExecResult {
        val startNs = System.nanoTime()
        return try {
            val loader = getSystemServiceInterface(
                serviceName = "carrier_config",
                stubClassName = "com.android.internal.telephony.ICarrierConfigLoader\$Stub"
            ) ?: return ShellExecResult(
                exitCode = -1,
                stdout = "",
                stderr = "ICarrierConfigLoader service unavailable",
                durationMs = elapsedMs(startNs)
            )

            val m3 = findMethod(
                loader.javaClass,
                "overrideConfig",
                Int::class.javaPrimitiveType!!,
                PersistableBundle::class.java,
                Boolean::class.javaPrimitiveType!!
            )
            val m2 = if (m3 == null) {
                findMethod(
                    loader.javaClass,
                    "overrideConfig",
                    Int::class.javaPrimitiveType!!,
                    PersistableBundle::class.java
                )
            } else null

            if (m3 == null && m2 == null) {
                return ShellExecResult(
                    exitCode = -2,
                    stdout = "",
                    stderr = "ICarrierConfigLoader.overrideConfig method not found",
                    durationMs = elapsedMs(startNs)
                )
            }

            // Android 16 QPR2+ / 17 (API 36+) blocks persistent=true from non-root shell UID (CVE-2025-48617)
            val effectivePersistent = if (Build.VERSION.SDK_INT >= 36 && Process.myUid() != 0) {
                false
            } else {
                persistent
            }

            if (m3 != null) {
                m3.isAccessible = true
                try {
                    m3.invoke(loader, subId, values, effectivePersistent)
                    return ShellExecResult(
                        exitCode = 0,
                        stdout = if (effectivePersistent) "APPLIED_PERSISTENT" else "APPLIED_NON_PERSISTENT",
                        stderr = "",
                        durationMs = elapsedMs(startNs)
                    )
                } catch (ite: InvocationTargetException) {
                    val cause = ite.targetException ?: ite
                    if (cause is SecurityException && effectivePersistent) {
                        // Retry transient override on Android 15/16 if persistent=true was rejected
                        try {
                            m3.invoke(loader, subId, values, false)
                            return ShellExecResult(
                                exitCode = 0,
                                stdout = "APPLIED_NON_PERSISTENT_FALLBACK",
                                stderr = cause.message.orEmpty(),
                                durationMs = elapsedMs(startNs)
                            )
                        } catch (ite2: InvocationTargetException) {
                            val cause2 = ite2.targetException ?: ite2
                            return ShellExecResult(
                                exitCode = if (cause2 is SecurityException) 403 else -1,
                                stdout = if (cause2 is SecurityException) "DELEGATION_REQUIRED" else "",
                                stderr = "${cause2.javaClass.simpleName}: ${cause2.message.orEmpty()}",
                                durationMs = elapsedMs(startNs)
                            )
                        }
                    }
                    return ShellExecResult(
                        exitCode = if (cause is SecurityException) 403 else -1,
                        stdout = if (cause is SecurityException) "DELEGATION_REQUIRED" else "",
                        stderr = "${cause.javaClass.simpleName}: ${cause.message.orEmpty()}",
                        durationMs = elapsedMs(startNs)
                    )
                }
            } else {
                m2!!.isAccessible = true
                m2.invoke(loader, subId, values)
                ShellExecResult(
                    exitCode = 0,
                    stdout = "APPLIED_LEGACY",
                    stderr = "",
                    durationMs = elapsedMs(startNs)
                )
            }
        } catch (t: Throwable) {
            val root = (t as? InvocationTargetException)?.targetException ?: t
            ShellExecResult(
                exitCode = if (root is SecurityException) 403 else -1,
                stdout = if (root is SecurityException) "DELEGATION_REQUIRED" else "",
                stderr = "${root.javaClass.simpleName}: ${root.message.orEmpty()}",
                durationMs = elapsedMs(startNs)
            )
        }
    }

    override fun setSubscriptionProperty(
        subId: Int,
        propKey: String?,
        propValue: String?
    ): ShellExecResult {
        val startNs = System.nanoTime()
        val key = propKey?.trim().orEmpty()
        if (key.isEmpty()) {
            return ShellExecResult(-1, "", "Empty subscription property key", 0L)
        }
        return try {
            val isub = getSystemServiceInterface(
                serviceName = "isub",
                stubClassName = "com.android.internal.telephony.ISub\$Stub"
            ) ?: return ShellExecResult(-1, "", "ISub service unavailable", elapsedMs(startNs))

            val method = findMethod(
                isub.javaClass,
                "setSubscriptionProperty",
                Int::class.javaPrimitiveType!!,
                String::class.java,
                String::class.java
            ) ?: return ShellExecResult(
                -2,
                "",
                "ISub.setSubscriptionProperty not found",
                elapsedMs(startNs)
            )
            method.isAccessible = true
            method.invoke(isub, subId, key, propValue)
            ShellExecResult(0, "OK:$key=$propValue", "", elapsedMs(startNs))
        } catch (t: Throwable) {
            val root = (t as? InvocationTargetException)?.targetException ?: t
            ShellExecResult(
                exitCode = if (root is SecurityException) 403 else -1,
                stdout = "",
                stderr = "${root.javaClass.simpleName}: ${root.message.orEmpty()}",
                durationMs = elapsedMs(startNs)
            )
        }
    }

    override fun startInstrumentationNoRestart(
        packageName: String?,
        runnerClass: String?
    ): ShellExecResult {
        val startNs = System.nanoTime()
        val pkg = packageName?.trim().orEmpty()
        val runner = runnerClass?.trim().orEmpty()
        if (pkg.isEmpty() || runner.isEmpty()) {
            return ShellExecResult(-1, "", "Missing packageName or runnerClass", 0L)
        }

        // Primary path for Android 14–17: `am instrument --no-restart` attaches a genuine
        // framework UiAutomationConnection without depending on hidden IActivityManager APIs
        // removed in Android 17 (e.g., stopDelegateShellPermissionIdentity).
        val amRes = runProcess(
            argv = listOf(
                "/system/bin/am",
                "instrument",
                "--no-restart",
                "--no-window-animation",
                "--no-hidden-api-checks",
                "-w",
                "$pkg/$runner"
            ),
            timeoutMs = 12_000L,
            keepTail = false
        )
        if (!amRes.timedOut && amRes.exitCode == 0 && amRes.stdout.contains("INSTRUMENTATION_CODE: 0")) {
            return ShellExecResult(
                exitCode = 0,
                stdout = "INSTRUMENTATION_AM_COMPLETED",
                stderr = amRes.stderr,
                durationMs = elapsedMs(startNs)
            )
        }

        // Fallback path: direct IActivityManager.startInstrumentation with live UiAutomationConnection
        return try {
            val am = getActivityManagerInterface()
                ?: return ShellExecResult(
                    -1,
                    amRes.stdout,
                    "am instrument failed (${amRes.stderr.ifBlank { amRes.stdout }}); IActivityManager unavailable",
                    elapsedMs(startNs)
                )
            val component = ComponentName(pkg, runner)
            val watcherClass = Class.forName("android.app.IInstrumentationWatcher")
            val uiAutoClass = Class.forName("android.app.IUiAutomationConnection")
            val uiAutoConn = runCatching {
                val connCls = Class.forName("android.app.UiAutomationConnection")
                connCls.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            }.getOrNull()

            val method = findMethod(
                am.javaClass,
                "startInstrumentation",
                ComponentName::class.java,
                String::class.java,
                Int::class.javaPrimitiveType!!,
                Bundle::class.java,
                watcherClass,
                uiAutoClass,
                Int::class.javaPrimitiveType!!,
                String::class.java
            ) ?: return ShellExecResult(-2, "", "startInstrumentation method not found", elapsedMs(startNs))

            method.isAccessible = true
            val flags = INSTR_FLAG_NO_RESTART or INSTR_FLAG_DISABLE_HIDDEN_API_CHECKS
            val started = method.invoke(
                am,
                component,
                null,
                flags,
                Bundle(),
                null,
                uiAutoConn,
                0,
                null
            ) as? Boolean ?: false

            ShellExecResult(
                exitCode = if (started) 0 else -1,
                stdout = if (started) "INSTRUMENTATION_STARTED" else "INSTRUMENTATION_FAILED",
                stderr = if (started) "" else amRes.stderr.ifBlank { amRes.stdout },
                durationMs = elapsedMs(startNs)
            )
        } catch (t: Throwable) {
            val root = (t as? InvocationTargetException)?.targetException ?: t
            ShellExecResult(
                exitCode = -1,
                stdout = "",
                stderr = "${root.javaClass.simpleName}: ${root.message.orEmpty()}",
                durationMs = elapsedMs(startNs)
            )
        }
    }

    private fun elapsedMs(startNs: Long): Long =
        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

    private fun getActivityManagerInterface(): Any? = getSystemServiceInterface(
        serviceName = "activity",
        stubClassName = "android.app.IActivityManager\$Stub"
    )

    private fun getSystemServiceInterface(serviceName: String, stubClassName: String): Any? {
        val smClass = Class.forName("android.os.ServiceManager")
        val getService = findMethod(smClass, "getService", String::class.java) ?: return null
        val binder = getService.invoke(null, serviceName) as? IBinder ?: return null
        val stubClass = Class.forName(stubClassName)
        val asInterface = findMethod(stubClass, "asInterface", IBinder::class.java) ?: return null
        return asInterface.invoke(null, binder)
    }

    private fun findMethod(clazz: Class<*>, name: String, vararg paramTypes: Class<*>): Method? {
        runCatching {
            return clazz.getDeclaredMethod(name, *paramTypes)
        }
        runCatching {
            return clazz.getMethod(name, *paramTypes)
        }
        return runCatching {
            HiddenApiBypass.getDeclaredMethods(clazz)
                .filterIsInstance<Method>()
                .firstOrNull { method ->
                    method.name == name && method.parameterTypes.contentEquals(paramTypes)
                }
        }.getOrNull()
    }

    private fun runProcess(
        argv: List<String>,
        timeoutMs: Long,
        keepTail: Boolean
    ): ShellExecResult {
        val startNs = System.nanoTime()
        var process: java.lang.Process? = null
        return try {
            process = ProcessBuilder(argv)
                .redirectErrorStream(false)
                .start()

            val stdoutBuf = StringBuilder()
            val stderrBuf = StringBuilder()

            val outThread = Thread {
                drainStream(process.inputStream, stdoutBuf, MAX_IPC_STDOUT_CHARS, keepTail)
            }.apply { isDaemon = true; start() }

            val errThread = Thread {
                drainStream(process.errorStream, stderrBuf, MAX_IPC_STDERR_CHARS, keepTail = false)
            }.apply { isDaemon = true; start() }

            val completed = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!completed) {
                process.destroyForcibly()
            }
            outThread.join(1_000L)
            errThread.join(1_000L)

            val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
            val exitCode = if (completed) process.exitValue() else -1
            ShellExecResult(
                exitCode = exitCode,
                stdout = stdoutBuf.toString(),
                stderr = stderrBuf.toString(),
                durationMs = durationMs,
                timedOut = !completed
            )
        } catch (t: Throwable) {
            process?.destroyForcibly()
            val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
            ShellExecResult(
                exitCode = -1,
                stdout = "",
                stderr = "${t.javaClass.simpleName}: ${t.message.orEmpty()}",
                durationMs = durationMs,
                timedOut = false
            )
        }
    }

    private fun drainStream(
        stream: InputStream,
        target: StringBuilder,
        maxChars: Int,
        keepTail: Boolean
    ) {
        runCatching {
            BufferedReader(InputStreamReader(stream)).use { reader ->
                val buffer = CharArray(4096)
                var read = reader.read(buffer)
                while (read != -1) {
                    if (keepTail) {
                        target.append(buffer, 0, read)
                        if (target.length > maxChars) {
                            target.delete(0, target.length - maxChars)
                        }
                    } else if (target.length < maxChars) {
                        val remaining = maxChars - target.length
                        target.append(buffer, 0, minOf(read, remaining))
                    }
                    read = reader.read(buffer)
                }
            }
        }
    }

    private fun openProcessPipe(
        argv: List<String>,
        timeoutMs: Long,
        preDelayMs: Long = 0L
    ): ParcelFileDescriptor? {
        return try {
            val pipe = ParcelFileDescriptor.createPipe()
            val readEnd = pipe[0]
            val writeEnd = pipe[1]

            Thread {
                var process: java.lang.Process? = null
                try {
                    if (preDelayMs > 0L) {
                        Thread.sleep(preDelayMs)
                    }
                    process = ProcessBuilder(argv)
                        .redirectErrorStream(false)
                        .start()

                    // Drain stderr in background so child process never deadlocks on full stderr pipe
                    val errThread = Thread {
                        runCatching {
                            process.errorStream.use { err ->
                                val discard = ByteArray(4096)
                                while (err.read(discard) != -1) {
                                    // discard
                                }
                            }
                        }
                    }.apply { isDaemon = true; start() }

                    // Hard timeout killer if client stops reading or dumpsys stalls
                    val killer = Thread {
                        val finished = runCatching {
                            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                        }.getOrDefault(false)
                        if (!finished) {
                            process.destroyForcibly()
                        }
                    }.apply { isDaemon = true; start() }

                    ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                        process.inputStream.use { inp ->
                            val buf = ByteArray(16_384)
                            var written = 0
                            var n = inp.read(buf)
                            while (n != -1 && written < MAX_PIPE_STREAM_BYTES) {
                                val toWrite = minOf(n, MAX_PIPE_STREAM_BYTES - written)
                                out.write(buf, 0, toWrite)
                                written += toWrite
                                n = inp.read(buf)
                            }
                            out.flush()
                        }
                    }

                    process.waitFor(2_000L, TimeUnit.MILLISECONDS)
                    errThread.join(500L)
                    killer.interrupt()
                } catch (_: Throwable) {
                    process?.destroyForcibly()
                    runCatching { writeEnd.close() }
                } finally {
                    process?.destroyForcibly()
                }
            }.apply {
                isDaemon = true
                name = "pixel-pipe-writer"
                start()
            }

            readEnd
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val MAX_TIMEOUT_MS = 30_000L
        // Keep inline Binder IPC safely below ~200 KB UTF-16 (Android Binder transaction limit is 1 MB shared)
        private const val MAX_IPC_STDOUT_CHARS = 96_000
        private const val MAX_IPC_STDERR_CHARS = 16_000
        // Pipe streams bypass Binder buffer completely; cap at 4 MB UTF-8 for safety
        private const val MAX_PIPE_STREAM_BYTES = 4 * 1024 * 1024
        private const val INSTR_FLAG_DISABLE_HIDDEN_API_CHECKS = 0x1
        private const val INSTR_FLAG_NO_RESTART = 0x8
        private val SERVICE_NAME_REGEX = Regex("^[a-zA-Z0-9._-]+$")
        private val LOGCAT_TIMESTAMP_REGEX = Regex("""^\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}(?:\.\d{1,6})?$""")
    }
}
