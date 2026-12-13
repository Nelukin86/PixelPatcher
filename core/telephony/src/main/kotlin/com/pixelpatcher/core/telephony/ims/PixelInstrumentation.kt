package com.pixelpatcher.core.telephony.ims

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PersistableBundle
import android.os.Process
import android.telephony.CarrierConfigManager
import android.util.Log
import androidx.annotation.Keep
import kotlinx.coroutines.CompletableDeferred
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicReference

/**
 * In-process broker coordinating [PixelInstrumentation] (`am instrument --no-restart`)
 * for Android 16 QPR2+ / 17 devices where direct shell `ICarrierConfigLoader.overrideConfig`
 * is restricted (CVE-2025-48617).
 *
 * Uses public [UiAutomation.adoptShellPermissionIdentity] (API 29+) inside the live
 * Instrumentation context so it remains immune to Android 17 hidden `IActivityManager` API removals.
 */
object CarrierConfigDelegationBroker {

    private const val TAG = "PixelPatcher"

    internal data class PendingRequest(
        val subId: Int,
        val bundle: PersistableBundle?,
        val persistent: Boolean,
        val beforeInvoke: () -> Unit,
        val afterInvoke: () -> Unit,
        val result: CompletableDeferred<Result<String>>
    )

    private val pending = AtomicReference<PendingRequest?>(null)

    internal fun enqueue(request: PendingRequest) {
        pending.set(request)
    }

    internal fun consume(): PendingRequest? = pending.getAndSet(null)

    internal fun invokeLocalOverrideConfig(
        context: Context,
        subId: Int,
        bundle: PersistableBundle?,
        persistent: Boolean
    ): Result<String> {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("") }

        // Android 16 QPR2+ / 17 (API 36+) forbids persistent=true outside system apps
        val effectivePersistent = if (Build.VERSION.SDK_INT >= 36) false else persistent

        // 1. Primary: CarrierConfigManager.overrideConfig (official @SystemApi)
        val mgrResult = invokeViaCarrierConfigManager(context, subId, bundle, effectivePersistent)
        if (mgrResult.isSuccess) return mgrResult

        // 2. Secondary: Direct ICarrierConfigLoader.overrideConfig under adopted shell identity
        val loaderResult = invokeViaICarrierConfigLoader(subId, bundle, effectivePersistent)
        if (loaderResult.isSuccess) return loaderResult

        val primaryErr = mgrResult.exceptionOrNull()
        val secondaryErr = loaderResult.exceptionOrNull()
        val combined = formatThrowable(primaryErr ?: secondaryErr)
        Log.e(TAG, "invokeLocalOverrideConfig failed: $combined", primaryErr)
        return Result.failure(IllegalStateException(combined, primaryErr ?: secondaryErr))
    }

    private fun invokeViaCarrierConfigManager(
        context: Context,
        subId: Int,
        bundle: PersistableBundle?,
        persistent: Boolean
    ): Result<String> {
        return try {
            val mgr = context.getSystemService(CarrierConfigManager::class.java)
                ?: return Result.failure(IllegalStateException("CarrierConfigManager unavailable"))

            val m3 = findMethod(
                mgr.javaClass,
                "overrideConfig",
                Int::class.javaPrimitiveType!!,
                PersistableBundle::class.java,
                Boolean::class.javaPrimitiveType!!
            )
            val m2 = findMethod(
                mgr.javaClass,
                "overrideConfig",
                Int::class.javaPrimitiveType!!,
                PersistableBundle::class.java
            )

            when {
                m3 != null -> {
                    m3.isAccessible = true
                    try {
                        m3.invoke(mgr, subId, bundle, persistent)
                        Result.success(if (persistent) "DELEGATED_PERSISTENT" else "DELEGATED_NON_PERSISTENT")
                    } catch (t: Throwable) {
                        val root = unwrap(t)
                        if (persistent) {
                            m3.invoke(mgr, subId, bundle, false)
                            Result.success("DELEGATED_NON_PERSISTENT_FALLBACK")
                        } else {
                            Result.failure(IllegalStateException(formatThrowable(root), root))
                        }
                    }
                }
                m2 != null -> {
                    m2.isAccessible = true
                    m2.invoke(mgr, subId, bundle)
                    Result.success("DELEGATED_LEGACY")
                }
                else -> Result.failure(IllegalStateException("CarrierConfigManager.overrideConfig not found"))
            }
        } catch (t: Throwable) {
            val root = unwrap(t)
            Result.failure(IllegalStateException(formatThrowable(root), root))
        }
    }

    private fun invokeViaICarrierConfigLoader(
        subId: Int,
        bundle: PersistableBundle?,
        persistent: Boolean
    ): Result<String> {
        return try {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = findMethod(smClass, "getService", String::class.java)
                ?: return Result.failure(IllegalStateException("ServiceManager.getService not found"))
            val binder = getService.invoke(null, "carrier_config") as? IBinder
                ?: return Result.failure(IllegalStateException("carrier_config binder unavailable"))
            val stubClass = Class.forName("com.android.internal.telephony.ICarrierConfigLoader\$Stub")
            val asInterface = findMethod(stubClass, "asInterface", IBinder::class.java)
                ?: return Result.failure(IllegalStateException("ICarrierConfigLoader.Stub.asInterface not found"))
            val loader = asInterface.invoke(null, binder)
                ?: return Result.failure(IllegalStateException("ICarrierConfigLoader proxy null"))

            val m3 = findMethod(
                loader.javaClass,
                "overrideConfig",
                Int::class.javaPrimitiveType!!,
                PersistableBundle::class.java,
                Boolean::class.javaPrimitiveType!!
            )
            if (m3 != null) {
                m3.isAccessible = true
                m3.invoke(loader, subId, bundle, persistent)
                Result.success(if (persistent) "LOADER_DELEGATED_PERSISTENT" else "LOADER_DELEGATED_NON_PERSISTENT")
            } else {
                Result.failure(IllegalStateException("ICarrierConfigLoader.overrideConfig not found"))
            }
        } catch (t: Throwable) {
            val root = unwrap(t)
            Result.failure(IllegalStateException(formatThrowable(root), root))
        }
    }

    internal fun unwrap(t: Throwable): Throwable {
        var cur = t
        while (cur is InvocationTargetException && cur.targetException != null) {
            cur = cur.targetException
        }
        return cur
    }

    internal fun formatThrowable(t: Throwable?): String {
        if (t == null) return "Unknown CarrierConfig error"
        val root = unwrap(t)
        val msg = root.message?.takeIf { it.isNotBlank() }
        return if (msg != null) {
            "${root.javaClass.simpleName}: $msg"
        } else {
            root.javaClass.simpleName
        }
    }

    private fun findMethod(clazz: Class<*>, name: String, vararg paramTypes: Class<*>): Method? {
        runCatching { return clazz.getDeclaredMethod(name, *paramTypes) }
        runCatching { return clazz.getMethod(name, *paramTypes) }
        return runCatching {
            HiddenApiBypass.getDeclaredMethods(clazz)
                .filterIsInstance<Method>()
                .firstOrNull { it.name == name && it.parameterTypes.contentEquals(paramTypes) }
        }.getOrNull()
    }
}

/**
 * Lightweight in-process [Instrumentation] started via `am instrument --no-restart` from Shizuku shell.
 * Never restarts the app or interrupts Compose UI; adopts shell permission identity via the public
 * [UiAutomation.adoptShellPermissionIdentity] API, applies the pending CarrierConfig override,
 * drops permissions, and exits cleanly.
 */
@Keep
class PixelInstrumentation : Instrumentation() {

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        val req = CarrierConfigDelegationBroker.consume()
        if (req == null) {
            finish(0, Bundle())
            return
        }

        // Execute off the main UI thread so getUiAutomation() / Binder calls never stall Compose
        Thread {
            var uiAutomation: UiAutomation? = null
            var adoptedViaUiAutomation = false
            val outcome = try {
                uiAutomation = runCatching {
                    getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
                }.getOrNull() ?: runCatching {
                    getUiAutomation()
                }.getOrNull()

                if (uiAutomation != null) {
                    // Public SDK API (API 29+): delegates all shell permissions cleanly on Android 14–17
                    uiAutomation.adoptShellPermissionIdentity()
                    adoptedViaUiAutomation = true
                } else {
                    req.beforeInvoke()
                }

                val ctx = targetContext ?: context
                CarrierConfigDelegationBroker.invokeLocalOverrideConfig(
                    context = ctx,
                    subId = req.subId,
                    bundle = req.bundle,
                    persistent = req.persistent
                )
            } catch (t: Throwable) {
                val root = CarrierConfigDelegationBroker.unwrap(t)
                val desc = CarrierConfigDelegationBroker.formatThrowable(root)
                Log.e(TAG, "PixelInstrumentation failed: $desc", root)
                Result.failure(IllegalStateException(desc, root))
            } finally {
                if (adoptedViaUiAutomation) {
                    runCatching { uiAutomation?.dropShellPermissionIdentity() }
                } else {
                    runCatching { req.afterInvoke() }
                }
            }
            req.result.complete(outcome)
            finish(0, Bundle())
        }.apply {
            isDaemon = true
            name = "pixel-instr-worker"
            start()
        }
    }

    companion object {
        private const val TAG = "PixelPatcher"
        val MY_UID: Int get() = Process.myUid()
    }
}
