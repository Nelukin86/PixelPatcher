package com.pixelpatcher.core.telephony.watchdog

import com.pixelpatcher.core.telephony.SimSlotInfo

sealed interface WatchdogDecision {
    data object NoAction : WatchdogDecision
    data class OtaDetected(
        val previousFingerprint: String,
        val currentFingerprint: String,
        val affectedSubIds: Set<Int>
    ) : WatchdogDecision
    data class PatchLostAfterReboot(
        val affectedSubIds: Set<Int>
    ) : WatchdogDecision
}

/**
 * Pure evaluator deciding whether an OTA update (`Build.FINGERPRINT` change) or reboot
 * cleared previously applied PixelPatcher overrides.
 * Never triggers for SIMs that have native VoLTE or were never patched by the user.
 */
object WatchdogEvaluator {

    fun evaluate(
        autoReapplyEnabled: Boolean,
        patchedSubIds: Set<Int>,
        lastBuildFingerprint: String,
        currentBuildFingerprint: String,
        activeSims: List<SimSlotInfo>
    ): WatchdogDecision {
        if (!autoReapplyEnabled || patchedSubIds.isEmpty()) {
            return WatchdogDecision.NoAction
        }

        val activeById = activeSims.associateBy { it.subId }
        val relevantSubs = if (activeSims.isEmpty()) {
            patchedSubIds
        } else {
            patchedSubIds.filter { subId ->
                val sim = activeById[subId]
                sim != null && !sim.isNativelySupported
            }.toSet()
        }
        if (relevantSubs.isEmpty()) return WatchdogDecision.NoAction

        // 1. Detect OTA update via Build.FINGERPRINT change
        if (lastBuildFingerprint.isNotBlank() &&
            currentBuildFingerprint.isNotBlank() &&
            lastBuildFingerprint != currentBuildFingerprint
        ) {
            return WatchdogDecision.OtaDetected(
                previousFingerprint = lastBuildFingerprint,
                currentFingerprint = currentBuildFingerprint,
                affectedSubIds = relevantSubs
            )
        }

        // 2. Detect reboot wiping transient CarrierConfig overrides
        val lostSubs = if (activeSims.isEmpty()) {
            // Bridge not yet connected after boot -> flag patched SIMs for verification/notification
            relevantSubs
        } else {
            relevantSubs.filter { subId ->
                val sim = activeById[subId]
                sim != null && !sim.isPatched && !sim.isNativelySupported
            }.toSet()
        }

        return if (lostSubs.isNotEmpty()) {
            WatchdogDecision.PatchLostAfterReboot(affectedSubIds = lostSubs)
        } else {
            WatchdogDecision.NoAction
        }
    }
}
