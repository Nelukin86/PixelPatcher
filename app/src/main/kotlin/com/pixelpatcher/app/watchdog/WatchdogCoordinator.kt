package com.pixelpatcher.app.watchdog

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pixelpatcher.app.MainActivity
import com.pixelpatcher.app.R
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.telephony.AppSettingsRepository
import com.pixelpatcher.core.telephony.PatchOperationMode
import com.pixelpatcher.core.telephony.TelephonyRepository
import com.pixelpatcher.core.telephony.watchdog.WatchdogDecision
import com.pixelpatcher.core.telephony.watchdog.WatchdogEvaluator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

data class WatchdogBannerState(
    val decision: WatchdogDecision = WatchdogDecision.NoAction,
    val autoRestoredCount: Int = 0
)

/**
 * Coordinates Reboot & OTA Watchdog checks:
 * - If Shizuku / Sui is already available (e.g. Sui on boot), automatically re-applies presets.
 * - Otherwise posts an unobtrusive notification and surfaces a 1-tap restore banner in Dashboard.
 */
@Singleton
class WatchdogCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: AppSettingsRepository,
    private val privilegeBridge: PrivilegeBridge,
    private val telephonyRepository: TelephonyRepository
) {
    private val _bannerState = MutableStateFlow(WatchdogBannerState())
    val bannerState: StateFlow<WatchdogBannerState> = _bannerState.asStateFlow()

    suspend fun evaluateAndHandle(triggeredByBootOrOta: Boolean): WatchdogDecision {
        val settings = settingsRepository.settings.first()
        val currentFp = Build.FINGERPRINT.orEmpty()

        // Try connecting bridge silently so Sui or already-started Shizuku can auto-restore
        if (settings.autoReapplyAfterReboot && settings.patchedSubIds.isNotEmpty()) {
            if (privilegeBridge.status.value !is PrivilegeStatus.Ready) {
                privilegeBridge.selectBackend(settings.preferredBackend)
            }
            if (privilegeBridge.status.value is PrivilegeStatus.Ready) {
                telephonyRepository.refresh()
            }
        }

        val decision = WatchdogEvaluator.evaluate(
            autoReapplyEnabled = settings.autoReapplyAfterReboot,
            patchedSubIds = settings.patchedSubIds,
            lastBuildFingerprint = settings.lastBuildFingerprint,
            currentBuildFingerprint = currentFp,
            activeSims = telephonyRepository.sims.value
        )

        when (decision) {
            WatchdogDecision.NoAction -> {
                if (settings.lastBuildFingerprint.isBlank() && currentFp.isNotBlank()) {
                    settingsRepository.setLastBuildFingerprint(currentFp)
                }
                _bannerState.value = WatchdogBannerState(WatchdogDecision.NoAction)
            }
            is WatchdogDecision.OtaDetected -> {
                handleRestorationNeeded(
                    decision = decision,
                    affectedSubIds = decision.affectedSubIds,
                    currentFingerprint = currentFp,
                    isOta = true,
                    postNotification = triggeredByBootOrOta
                )
            }
            is WatchdogDecision.PatchLostAfterReboot -> {
                handleRestorationNeeded(
                    decision = decision,
                    affectedSubIds = decision.affectedSubIds,
                    currentFingerprint = currentFp,
                    isOta = false,
                    postNotification = triggeredByBootOrOta
                )
            }
        }

        return decision
    }

    suspend fun restoreAffectedNow(): Result<Int> {
        val currentDecision = _bannerState.value.decision
        val subIds = when (currentDecision) {
            is WatchdogDecision.OtaDetected -> currentDecision.affectedSubIds
            is WatchdogDecision.PatchLostAfterReboot -> currentDecision.affectedSubIds
            WatchdogDecision.NoAction -> settingsRepository.settings.first().patchedSubIds
        }
        if (subIds.isEmpty()) return Result.success(0)

        if (privilegeBridge.status.value !is PrivilegeStatus.Ready) {
            privilegeBridge.connect()
        }
        if (privilegeBridge.status.value !is PrivilegeStatus.Ready) {
            return Result.failure(IllegalStateException("Privilege bridge not ready"))
        }

        var restored = 0
        for (subId in subIds) {
            val res = telephonyRepository.applyPatch(subId, PatchOperationMode.FULL_ONE_TAP)
            if (res.isSuccess) restored++
        }
        if (restored > 0) {
            settingsRepository.setLastBuildFingerprint(Build.FINGERPRINT.orEmpty())
            _bannerState.value = WatchdogBannerState(WatchdogDecision.NoAction, autoRestoredCount = restored)
        }
        return Result.success(restored)
    }

    fun dismissBanner() {
        _bannerState.value = WatchdogBannerState(WatchdogDecision.NoAction)
    }

    private suspend fun handleRestorationNeeded(
        decision: WatchdogDecision,
        affectedSubIds: Set<Int>,
        currentFingerprint: String,
        isOta: Boolean,
        postNotification: Boolean
    ) {
        if (privilegeBridge.status.value is PrivilegeStatus.Ready) {
            var restored = 0
            for (subId in affectedSubIds) {
                if (telephonyRepository.applyPatch(subId, PatchOperationMode.FULL_ONE_TAP).isSuccess) {
                    restored++
                }
            }
            if (restored > 0) {
                settingsRepository.setLastBuildFingerprint(currentFingerprint)
                _bannerState.value = WatchdogBannerState(WatchdogDecision.NoAction, autoRestoredCount = restored)
                if (postNotification) {
                    showNotification(
                        title = context.getString(R.string.watchdog_notif_restored_title),
                        body = context.getString(R.string.watchdog_notif_restored_body, restored)
                    )
                }
                return
            }
        }

        _bannerState.value = WatchdogBannerState(decision = decision)
        if (postNotification) {
            val title = if (isOta) {
                context.getString(R.string.watchdog_notif_ota_title)
            } else {
                context.getString(R.string.watchdog_notif_reboot_title)
            }
            val body = context.getString(R.string.watchdog_notif_action_body)
            showNotification(title = title, body = body)
        }
    }

    private fun showNotification(title: String, body: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.watchdog_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.watchdog_channel_desc)
        }
        manager.createNotificationChannel(channel)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_WATCHDOG_RESTORE, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notif)
        }
    }

    companion object {
        const val CHANNEL_ID = "pixelpatcher_watchdog"
        const val NOTIFICATION_ID = 4102
        const val EXTRA_WATCHDOG_RESTORE = "extra_watchdog_restore"
    }
}
