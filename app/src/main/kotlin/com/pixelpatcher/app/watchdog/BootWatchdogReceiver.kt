package com.pixelpatcher.app.watchdog

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Listens for device reboot (`BOOT_COMPLETED`) and app/OTA updates (`MY_PACKAGE_REPLACED`)
 * to trigger [WatchdogCoordinator] restoration or notification.
 */
@AndroidEntryPoint
class BootWatchdogReceiver : BroadcastReceiver() {

    @Inject
    lateinit var watchdogCoordinator: WatchdogCoordinator

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                watchdogCoordinator.evaluateAndHandle(triggeredByBootOrOta = true)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
