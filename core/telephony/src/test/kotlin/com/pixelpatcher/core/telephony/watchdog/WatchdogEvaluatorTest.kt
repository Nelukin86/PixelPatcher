package com.pixelpatcher.core.telephony.watchdog

import com.pixelpatcher.core.telephony.ImsRegistrationState
import com.pixelpatcher.core.telephony.SimSlotInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchdogEvaluatorTest {

    private fun sim(
        subId: Int,
        isPatched: Boolean = false,
        isNative: Boolean = false
    ) = SimSlotInfo(
        subId = subId,
        slotIndex = subId - 1,
        displayName = "SIM $subId",
        carrierName = "Carrier $subId",
        mcc = "250",
        mnc = "01",
        isEsim = false,
        imsState = if (isPatched) ImsRegistrationState.REGISTERED_VOLTE else ImsRegistrationState.NOT_REGISTERED,
        isNativelySupported = isNative,
        isPatched = isPatched
    )

    @Test
    fun returnsNoActionWhenDisabled() {
        val decision = WatchdogEvaluator.evaluate(
            autoReapplyEnabled = false,
            patchedSubIds = setOf(1),
            lastBuildFingerprint = "fp/old",
            currentBuildFingerprint = "fp/new",
            activeSims = listOf(sim(subId = 1, isPatched = false))
        )
        assertEquals(WatchdogDecision.NoAction, decision)
    }

    @Test
    fun returnsNoActionWhenNoSubsPatched() {
        val decision = WatchdogEvaluator.evaluate(
            autoReapplyEnabled = true,
            patchedSubIds = emptySet(),
            lastBuildFingerprint = "fp/old",
            currentBuildFingerprint = "fp/new",
            activeSims = listOf(sim(subId = 1, isPatched = false))
        )
        assertEquals(WatchdogDecision.NoAction, decision)
    }

    @Test
    fun ignoresNativeVolteSims() {
        val decision = WatchdogEvaluator.evaluate(
            autoReapplyEnabled = true,
            patchedSubIds = setOf(2),
            lastBuildFingerprint = "fp/old",
            currentBuildFingerprint = "fp/new",
            activeSims = listOf(sim(subId = 2, isPatched = false, isNative = true))
        )
        assertEquals(WatchdogDecision.NoAction, decision)
    }

    @Test
    fun detectsOtaUpdateWhenFingerprintChanges() {
        val decision = WatchdogEvaluator.evaluate(
            autoReapplyEnabled = true,
            patchedSubIds = setOf(1, 2),
            lastBuildFingerprint = "google/frankel/frankel:17/CP4A.261205.008.B3/16940461:user/release-keys",
            currentBuildFingerprint = "google/frankel/frankel:17/CP4A.270105.012/17000111:user/release-keys",
            activeSims = listOf(
                sim(subId = 1, isPatched = true),
                sim(subId = 2, isPatched = false, isNative = true)
            )
        )
        assertTrue(decision is WatchdogDecision.OtaDetected)
        val ota = decision as WatchdogDecision.OtaDetected
        assertEquals(setOf(1), ota.affectedSubIds)
    }

    @Test
    fun detectsPatchLostAfterRebootWhenOverrideCleared() {
        val fp = "google/frankel/frankel:17/CP4A.261205.008.B3/16940461:user/release-keys"
        val decision = WatchdogEvaluator.evaluate(
            autoReapplyEnabled = true,
            patchedSubIds = setOf(1),
            lastBuildFingerprint = fp,
            currentBuildFingerprint = fp,
            activeSims = listOf(sim(subId = 1, isPatched = false))
        )
        assertEquals(WatchdogDecision.PatchLostAfterReboot(setOf(1)), decision)
    }

    @Test
    fun flagsPatchedSubsAfterBootWhenBridgeDisconnected() {
        val fp = "google/frankel/frankel:17/CP4A.261205.008.B3/16940461:user/release-keys"
        val decision = WatchdogEvaluator.evaluate(
            autoReapplyEnabled = true,
            patchedSubIds = setOf(1, 3),
            lastBuildFingerprint = fp,
            currentBuildFingerprint = fp,
            activeSims = emptyList()
        )
        assertEquals(WatchdogDecision.PatchLostAfterReboot(setOf(1, 3)), decision)
    }

    @Test
    fun returnsNoActionWhenPatchedSimIsHealthyAndFingerprintMatches() {
        val fp = "google/frankel/frankel:17/CP4A.261205.008.B3/16940461:user/release-keys"
        val decision = WatchdogEvaluator.evaluate(
            autoReapplyEnabled = true,
            patchedSubIds = setOf(1),
            lastBuildFingerprint = fp,
            currentBuildFingerprint = fp,
            activeSims = listOf(sim(subId = 1, isPatched = true))
        )
        assertEquals(WatchdogDecision.NoAction, decision)
    }
}
