package com.pixelpatcher.core.privilege.shizuku

import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.sui.Sui
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-wide bootstrap for HiddenApiBypass and Sui (Shizuku root/Magisk counterpart).
 * Safe to call on Android 14–17 and during unit tests.
 */
object PrivilegeProcessBootstrap {

    private val initialized = AtomicBoolean(false)

    @Volatile
    var isSuiActive: Boolean = false
        private set

    @Volatile
    var hiddenApiExempted: Boolean = false
        private set

    fun initialize(packageName: String) {
        if (!initialized.compareAndSet(false, true)) return

        hiddenApiExempted = runCatching {
            HiddenApiBypass.addHiddenApiExemptions("")
        }.getOrDefault(false)

        isSuiActive = runCatching {
            Sui.init(packageName)
        }.getOrDefault(false)
    }
}
