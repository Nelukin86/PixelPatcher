package com.pixelpatcher.core.telephony

import com.pixelpatcher.core.privilege.PrivilegeBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Interactive Stage 1 implementation of TelephonyRepository backed by PrivilegeBridge.
 * Models a realistic Google Pixel Dual-SIM (pSIM MTS 250-01 + eSIM MegaFon 250-02) setup so
 * every M3 Expressive control, 1-tap preset, APN repair/backup, and stock rollback works smoothly.
 * Stage 3 will replace this with real ICarrierConfigLoader + telephony.db engines.
 */
@Singleton
class FakeTelephonyRepository @Inject constructor(
    private val privilegeBridge: PrivilegeBridge
) : TelephonyRepository {

    private val stockSims = listOf(
        SimSlotInfo(
            subId = 1,
            slotIndex = 0,
            displayName = "SIM 1",
            carrierName = "MTS RUS",
            mcc = "250",
            mnc = "01",
            isEsim = false,
            imsState = ImsRegistrationState.NOT_REGISTERED,
            isNativelySupported = false,
            isPatched = false,
            activePresetName = "MTS (250-01)",
            features = ImsFeatureConfig(),
            sipUserAgent = SipUserAgentProfile.STOCK_PIXEL
        ),
        SimSlotInfo(
            subId = 2,
            slotIndex = 1,
            displayName = "SIM 2 (eSIM)",
            carrierName = "MegaFon",
            mcc = "250",
            mnc = "02",
            isEsim = true,
            imsState = ImsRegistrationState.NATIVE_READY,
            isNativelySupported = true,
            isPatched = false,
            activePresetName = "MegaFon (250-02)",
            features = ImsFeatureConfig(
                volte = true,
                vowifi = true,
                utXcap = true,
                evsHdVoice = true
            ),
            sipUserAgent = SipUserAgentProfile.STOCK_PIXEL
        )
    )

    private val stockApns: Map<Int, List<ApnProfile>> = mapOf(
        1 to listOf(
            ApnProfile(
                id = 101L,
                subId = 1,
                name = "MTS Internet",
                apn = "internet.mts.ru",
                types = setOf("default", "supl"),
                protocol = "IP",
                roamingProtocol = "IP",
                bearerBitmask = 0,
                mtuV4 = 0,
                mtuV6 = 0,
                userEditable = false,
                readOnly = true,
                isSystemDefault = true
            ),
            ApnProfile(
                id = 102L,
                subId = 1,
                name = "MTS MMS",
                apn = "mms.mts.ru",
                types = setOf("mms"),
                protocol = "IP",
                roamingProtocol = "IP",
                bearerBitmask = 0,
                mtuV4 = 0,
                mtuV6 = 0,
                userEditable = false,
                readOnly = true,
                isSystemDefault = true
            )
        ),
        2 to listOf(
            ApnProfile(
                id = 201L,
                subId = 2,
                name = "MegaFon Internet",
                apn = "internet",
                types = setOf("default", "supl"),
                protocol = "IPV4V6",
                roamingProtocol = "IPV4V6",
                bearerBitmask = BearerBitmask.LTE_IWLAN_NR,
                mtuV4 = 1420,
                mtuV6 = 1420,
                userEditable = true,
                readOnly = false,
                isSystemDefault = true
            ),
            ApnProfile(
                id = 202L,
                subId = 2,
                name = "MegaFon IMS",
                apn = "ims",
                types = setOf("ims", "xcap"),
                protocol = "IPV4V6",
                roamingProtocol = "IPV4V6",
                bearerBitmask = BearerBitmask.LTE_IWLAN_NR,
                mtuV4 = 1420,
                mtuV6 = 1420,
                userEditable = true,
                readOnly = false,
                isSystemDefault = true
            )
        )
    )

    private val backups = mutableMapOf<Int, ApnBackupSnapshot>()

    private val _sims = MutableStateFlow(stockSims)
    override val sims: StateFlow<List<SimSlotInfo>> = _sims.asStateFlow()

    private val _apnAudits = MutableStateFlow(
        stockApns.mapValues { (subId, entries) -> buildAudit(subId, entries) }
    )
    override val apnAudits: StateFlow<Map<Int, ApnAuditResult>> = _apnAudits.asStateFlow()

    private val _carrierConfigOverrides = MutableStateFlow<Map<Int, Map<String, String>>>(emptyMap())
    override val carrierConfigOverrides: StateFlow<Map<Int, Map<String, String>>> =
        _carrierConfigOverrides.asStateFlow()

    override suspend fun applyPatch(
        subId: Int,
        mode: PatchOperationMode,
        onProgress: (PatchProgress) -> Unit
    ): Result<SimSlotInfo> {
        if (mode == PatchOperationMode.RESET_TO_STOCK) {
            onProgress(PatchProgress("Resetting", "Clearing CarrierConfig overrides", 0.4f))
            delay(350L)
            val resetResult = resetSimToStock(subId)
            onProgress(PatchProgress("Done", "Stock configuration restored", 1.0f))
            return resetResult
        }

        val sim = _sims.value.firstOrNull { it.subId == subId }
            ?: return Result.failure(IllegalArgumentException("Unknown subId=$subId"))

        onProgress(PatchProgress("Checking privilege bridge", "Verifying UID 2000 shell access", 0.18f))
        privilegeBridge.executeShell("echo patch_sub_$subId").getOrElse { return Result.failure(it) }
        delay(320L)

        if (mode == PatchOperationMode.FULL_ONE_TAP || mode == PatchOperationMode.IMS_ONLY) {
            onProgress(
                PatchProgress(
                    "Applying CarrierConfig",
                    "VoLTE, VoWiFi, 5G SA/NSA, EVS HD+ Voice & Persistent opt-in",
                    0.52f
                )
            )
            delay(460L)

            val patchedFeatures = ImsFeatureConfig(
                volte = true,
                vowifi = true,
                vowifiRoaming = true,
                vonr = true,
                nr5gSaNsa = true,
                vilte = false,
                utXcap = true,
                crossSimBackupCalling = true,
                evsHdVoice = true,
                persistentSimInfoOptIn = true,
                vowifiMssSize = 1350
            )
            _sims.update { list ->
                list.map {
                    if (it.subId == subId) {
                        it.copy(
                            isPatched = true,
                            imsState = ImsRegistrationState.REGISTERED_VOLTE,
                            features = patchedFeatures
                        )
                    } else it
                }
            }
            _carrierConfigOverrides.update { map ->
                map + (subId to buildCarrierConfigMap(patchedFeatures, sim.sipUserAgent))
            }
        }

        if (mode == PatchOperationMode.FULL_ONE_TAP || mode == PatchOperationMode.APN_ONLY) {
            onProgress(
                PatchProgress(
                    "Provisioning IMS & XCAP APN",
                    "Backing up telephony.db & applying LTE|IWLAN|NR + MTU 1420",
                    0.84f
                )
            )
            repairApns(subId).getOrElse { return Result.failure(it) }
        }

        onProgress(PatchProgress("Rebinding IMS Stack", "Verifying MmTel registration", 1.0f))
        delay(280L)

        val updated = _sims.value.first { it.subId == subId }
        return Result.success(updated)
    }

    override suspend fun updateFeatureConfig(
        subId: Int,
        transform: (ImsFeatureConfig) -> ImsFeatureConfig
    ): Result<SimSlotInfo> {
        var updatedSim: SimSlotInfo? = null
        _sims.update { list ->
            list.map { sim ->
                if (sim.subId == subId) {
                    val newFeatures = transform(sim.features)
                    val anyActive = newFeatures.volte || newFeatures.vowifi || newFeatures.nr5gSaNsa
                    val next = sim.copy(
                        features = newFeatures,
                        isPatched = !sim.isNativelySupported && anyActive,
                        imsState = when {
                            sim.isNativelySupported -> ImsRegistrationState.NATIVE_READY
                            newFeatures.vowifi && newFeatures.volte -> ImsRegistrationState.REGISTERED_VOWIFI
                            newFeatures.volte -> ImsRegistrationState.REGISTERED_VOLTE
                            else -> ImsRegistrationState.NOT_REGISTERED
                        }
                    )
                    updatedSim = next
                    next
                } else sim
            }
        }
        val resultSim = updatedSim ?: return Result.failure(IllegalArgumentException("Unknown subId=$subId"))
        _carrierConfigOverrides.update { map ->
            map + (subId to buildCarrierConfigMap(resultSim.features, resultSim.sipUserAgent))
        }
        return Result.success(resultSim)
    }

    override suspend fun setSipUserAgent(
        subId: Int,
        profile: SipUserAgentProfile
    ): Result<SimSlotInfo> {
        var updatedSim: SimSlotInfo? = null
        _sims.update { list ->
            list.map { sim ->
                if (sim.subId == subId) {
                    val next = sim.copy(sipUserAgent = profile)
                    updatedSim = next
                    next
                } else sim
            }
        }
        val resultSim = updatedSim ?: return Result.failure(IllegalArgumentException("Unknown subId=$subId"))
        _carrierConfigOverrides.update { map ->
            map + (subId to buildCarrierConfigMap(resultSim.features, profile))
        }
        return Result.success(resultSim)
    }

    override suspend fun repairApns(
        subId: Int,
        onProgress: (PatchProgress) -> Unit
    ): Result<ApnAuditResult> {
        val currentAudit = _apnAudits.value[subId]
            ?: return Result.failure(IllegalArgumentException("Unknown subId=$subId"))

        onProgress(PatchProgress("Creating JSON backup", "Snapshotting original telephony.db rows", 0.35f))
        if (!backups.containsKey(subId)) {
            val sim = _sims.value.firstOrNull { it.subId == subId }
            backups[subId] = ApnBackupSnapshot(
                subId = subId,
                mccMnc = sim?.mccMnc ?: "000-00",
                createdAtMs = System.currentTimeMillis(),
                entries = currentAudit.apns
            )
        }
        delay(320L)

        onProgress(PatchProgress("Writing IMS & XCAP APN", "Setting IPV4V6, LTE|IWLAN|NR & MTU 1420", 0.8f))
        delay(360L)

        val repairedBase = currentAudit.apns.map { entry ->
            entry.copy(
                protocol = "IPV4V6",
                roamingProtocol = "IPV4V6",
                bearerBitmask = BearerBitmask.LTE_IWLAN_NR,
                mtuV4 = if (entry.mtuV4 <= 0) 1420 else entry.mtuV4,
                mtuV6 = if (entry.mtuV6 <= 0) 1420 else entry.mtuV6,
                userEditable = true,
                readOnly = false
            )
        }.toMutableList()

        if (repairedBase.none { "ims" in it.types }) {
            repairedBase.add(
                ApnProfile(
                    id = subId * 1000L + 91L,
                    subId = subId,
                    name = "PixelPatcher IMS",
                    apn = "ims",
                    types = setOf("ims"),
                    protocol = "IPV4V6",
                    roamingProtocol = "IPV4V6",
                    bearerBitmask = BearerBitmask.LTE_IWLAN_NR,
                    mtuV4 = 1420,
                    mtuV6 = 1420,
                    userEditable = true,
                    readOnly = false,
                    isSystemDefault = false
                )
            )
        }
        if (repairedBase.none { "xcap" in it.types }) {
            repairedBase.add(
                ApnProfile(
                    id = subId * 1000L + 92L,
                    subId = subId,
                    name = "PixelPatcher XCAP",
                    apn = "xcap",
                    types = setOf("xcap"),
                    protocol = "IPV4V6",
                    roamingProtocol = "IPV4V6",
                    bearerBitmask = BearerBitmask.LTE_IWLAN_NR,
                    mtuV4 = 1420,
                    mtuV6 = 1420,
                    userEditable = true,
                    readOnly = false,
                    isSystemDefault = false
                )
            )
        }

        val updatedAudit = buildAudit(subId, repairedBase)
        _apnAudits.update { it + (subId to updatedAudit) }
        onProgress(PatchProgress("Completed", "APN provisioning complete", 1.0f))
        return Result.success(updatedAudit)
    }

    override suspend fun updateApnEntry(subId: Int, updated: ApnProfile): Result<ApnAuditResult> {
        val currentAudit = _apnAudits.value[subId]
            ?: return Result.failure(IllegalArgumentException("Unknown subId=$subId"))
        if (!backups.containsKey(subId)) {
            val sim = _sims.value.firstOrNull { it.subId == subId }
            backups[subId] = ApnBackupSnapshot(
                subId = subId,
                mccMnc = sim?.mccMnc ?: "000-00",
                createdAtMs = System.currentTimeMillis(),
                entries = currentAudit.apns
            )
        }
        val nextEntries = currentAudit.apns.map { if (it.id == updated.id) updated else it }
        val nextAudit = buildAudit(subId, nextEntries)
        _apnAudits.update { it + (subId to nextAudit) }
        return Result.success(nextAudit)
    }

    override suspend fun restoreApnBackup(subId: Int): Result<ApnAuditResult> {
        val backup = backups[subId]
            ?: return Result.failure(IllegalStateException("No APN backup snapshot available for subId=$subId"))
        delay(260L)
        val restored = buildAudit(subId, backup.entries)
        _apnAudits.update { it + (subId to restored) }
        return Result.success(restored)
    }

    override suspend fun resetSimToStock(subId: Int): Result<SimSlotInfo> {
        val original = stockSims.firstOrNull { it.subId == subId }
            ?: return Result.failure(IllegalArgumentException("Unknown subId=$subId"))
        delay(250L)
        _sims.update { list -> list.map { if (it.subId == subId) original else it } }
        _carrierConfigOverrides.update { it - subId }
        backups[subId]?.let { backup ->
            _apnAudits.update { it + (subId to buildAudit(subId, backup.entries)) }
        } ?: stockApns[subId]?.let { origApns ->
            _apnAudits.update { it + (subId to buildAudit(subId, origApns)) }
        }
        return Result.success(original)
    }

    override suspend fun resetAllToStock(): Result<Unit> {
        delay(350L)
        _sims.value = stockSims
        _carrierConfigOverrides.value = emptyMap()
        _apnAudits.value = stockApns.mapValues { (subId, entries) -> buildAudit(subId, entries) }
        return Result.success(Unit)
    }

    override suspend fun softRestartIms(subId: Int, useAirplaneMode: Boolean): Result<Unit> {
        privilegeBridge.executeShell(
            if (useAirplaneMode) "cmd connectivity airplane-mode enable && cmd connectivity airplane-mode disable"
            else "am broadcast -a com.android.internal.telephony.ims.REBIND"
        ).getOrElse { return Result.failure(it) }
        delay(400L)
        return Result.success(Unit)
    }

    private fun buildAudit(subId: Int, entries: List<ApnProfile>): ApnAuditResult {
        val hasIms = entries.any { "ims" in it.types }
        val hasXcap = entries.any { "xcap" in it.types }
        val hasBearer = entries.any { "ims" in it.types && (it.bearerBitmask and BearerBitmask.LTE_IWLAN_NR) == BearerBitmask.LTE_IWLAN_NR }
        val hasMtu = entries.any { "ims" in it.types && it.mtuV4 >= 1280 && it.mtuV6 >= 1280 }
        val allDualStack = entries.filter { "ims" in it.types || "default" in it.types }
            .all { it.protocol.equals("IPV4V6", ignoreCase = true) }

        val issues = buildList {
            if (!hasIms) add(ApnIssueCode.MISSING_IMS_APN)
            if (!hasXcap) add(ApnIssueCode.MISSING_XCAP_APN)
            if (!hasBearer) add(ApnIssueCode.MISSING_BEARER_BITMASK)
            if (!allDualStack) add(ApnIssueCode.SUBOPTIMAL_PROTOCOL)
            if (!hasMtu) add(ApnIssueCode.MISSING_MTU_V4_V6)
        }
        val backup = backups[subId]
        return ApnAuditResult(
            subId = subId,
            hasValidImsApn = hasIms,
            hasValidXcapApn = hasXcap,
            hasRecommendedBearerMask = hasBearer,
            hasRecommendedMtu = hasMtu,
            issues = issues,
            apns = entries,
            hasBackup = backup != null,
            lastBackupTimestampMs = backup?.createdAtMs
        )
    }

    private fun buildCarrierConfigMap(
        features: ImsFeatureConfig,
        sipUserAgent: SipUserAgentProfile
    ): Map<String, String> = linkedMapOf(
        "carrier_volte_available_bool" to features.volte.toString(),
        "carrier_wfc_ims_available_bool" to features.vowifi.toString(),
        "carrier_default_wfc_ims_roaming_enabled_bool" to features.vowifiRoaming.toString(),
        "vonr_enabled_bool" to features.vonr.toString(),
        "carrier_nr_availabilities_int_array" to if (features.nr5gSaNsa) "[1, 2]" else "[1]",
        "carrier_vt_available_bool" to features.vilte.toString(),
        "carrier_supports_ss_over_ut_bool" to features.utXcap.toString(),
        "carrier_cross_sim_ims_available_bool" to features.crossSimBackupCalling.toString(),
        "ims.evs_codec_enabled_bool" to features.evsHdVoice.toString(),
        "ims.sip_mss_size_int" to features.vowifiMssSize.toString(),
        "siminfo.volte_opt_in_persistent" to features.persistentSimInfoOptIn.toString(),
        "ims.sip_user_agent_profile" to when (sipUserAgent) {
            SipUserAgentProfile.STOCK_PIXEL -> "Stock Pixel"
            SipUserAgentProfile.SHANNON_SAMSUNG_S26 -> "Samsung-S26-Shannon-IMS"
        }
    )
}
