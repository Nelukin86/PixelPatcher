package com.pixelpatcher.core.telephony

import kotlinx.coroutines.flow.StateFlow

interface TelephonyRepository {
    val sims: StateFlow<List<SimSlotInfo>>
    val apnAudits: StateFlow<Map<Int, ApnAuditResult>>
    val carrierConfigOverrides: StateFlow<Map<Int, Map<String, String>>>

    suspend fun refresh(): Result<List<SimSlotInfo>> = Result.success(sims.value)

    suspend fun applyPatch(
        subId: Int,
        mode: PatchOperationMode,
        onProgress: (PatchProgress) -> Unit = {}
    ): Result<SimSlotInfo>

    suspend fun updateFeatureConfig(
        subId: Int,
        transform: (ImsFeatureConfig) -> ImsFeatureConfig
    ): Result<SimSlotInfo>

    suspend fun setSipUserAgent(subId: Int, profile: SipUserAgentProfile): Result<SimSlotInfo>

    suspend fun repairApns(
        subId: Int,
        onProgress: (PatchProgress) -> Unit = {}
    ): Result<ApnAuditResult>

    suspend fun updateApnEntry(subId: Int, updated: ApnProfile): Result<ApnAuditResult>

    suspend fun restoreApnBackup(subId: Int): Result<ApnAuditResult>

    suspend fun resetSimToStock(subId: Int): Result<SimSlotInfo>

    suspend fun resetAllToStock(): Result<Unit>

    suspend fun softRestartIms(subId: Int, useAirplaneMode: Boolean): Result<Unit>

    suspend fun getAllCarrierConfigEntries(subId: Int): Result<List<CarrierConfigEntry>> =
        Result.success(emptyList())

    suspend fun applyCustomCarrierConfigOverrides(
        subId: Int,
        updatedEntries: List<CarrierConfigEntry>,
        removedKeys: Set<String> = emptySet()
    ): Result<List<CarrierConfigEntry>> = Result.success(emptyList())
}
