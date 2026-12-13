package com.pixelpatcher.core.telephony

import android.os.Build
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeError
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.telephony.apn.ApnTunerEngine
import com.pixelpatcher.core.telephony.ims.CarrierConfigBundleBuilder
import com.pixelpatcher.core.telephony.ims.CarrierConfigEngine
import com.pixelpatcher.core.telephony.ims.CarrierConfigEntryMapper
import com.pixelpatcher.core.telephony.parser.CarrierConfigDumpParser
import com.pixelpatcher.core.telephony.parser.IsubParser
import com.pixelpatcher.core.telephony.parser.ParsedCarrierConfigDump
import com.pixelpatcher.core.telephony.parser.ParsedSubscription
import com.pixelpatcher.core.telephony.preset.CarrierPresetRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production Stage 3 [TelephonyRepository] operating directly against real Android 14–17
 * telephony services via [PrivilegeBridge], [CarrierConfigEngine], [ApnTunerEngine],
 * and [CarrierPresetRepository].
 */
@Singleton
class RealTelephonyRepository @Inject constructor(
    private val privilegeBridge: PrivilegeBridge,
    private val carrierConfigEngine: CarrierConfigEngine,
    private val apnTunerEngine: ApnTunerEngine,
    private val presetRepository: CarrierPresetRepository,
    private val settingsRepository: AppSettingsRepository,
    private val strings: TelephonyStrings
) : TelephonyRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _sims = MutableStateFlow<List<SimSlotInfo>>(emptyList())
    override val sims: StateFlow<List<SimSlotInfo>> = _sims.asStateFlow()

    private val _apnAudits = MutableStateFlow<Map<Int, ApnAuditResult>>(emptyMap())
    override val apnAudits: StateFlow<Map<Int, ApnAuditResult>> = _apnAudits.asStateFlow()

    private val _carrierConfigOverrides = MutableStateFlow<Map<Int, Map<String, String>>>(emptyMap())
    override val carrierConfigOverrides: StateFlow<Map<Int, Map<String, String>>> =
        _carrierConfigOverrides.asStateFlow()

    init {
        scope.launch {
            privilegeBridge.status.collect { status ->
                if (status is PrivilegeStatus.Ready) {
                    refresh()
                }
            }
        }
    }

    override suspend fun refresh(): Result<List<SimSlotInfo>> {
        if (privilegeBridge.status.value !is PrivilegeStatus.Ready) {
            return Result.failure(PrivilegeError.BridgeDisconnected("Privilege bridge is not connected"))
        }

        val isubRaw = privilegeBridge.readDumpsys("isub", timeoutMs = 8_000L)
            .getOrElse { return Result.failure(it) }
        val parsedSubs = IsubParser.parseActiveSubscriptions(isubRaw)

        val ccRaw = privilegeBridge.readDumpsys("carrier_config", timeoutMs = 10_000L)
            .getOrDefault("")
        val ccDump = CarrierConfigDumpParser.parse(ccRaw)

        val nextSims = mutableListOf<SimSlotInfo>()
        val nextAudits = LinkedHashMap<Int, ApnAuditResult>()
        val nextOverrides = LinkedHashMap<Int, Map<String, String>>()

        for (sub in parsedSubs) {
            val preset = presetRepository.findPreset(sub.mcc, sub.mnc)
            val sim = buildSimSlotInfo(sub, ccDump, preset.name)
            nextSims.add(sim)

            val slotOverrides = ccDump.slots[sub.slotIndex]?.allOverrides.orEmpty()
            nextOverrides[sub.subId] = slotOverrides

            apnTunerEngine.queryAndAudit(sub.subId, sub.mcc, sub.mnc)
                .onSuccess { audit -> nextAudits[sub.subId] = audit }
        }

        _sims.value = nextSims
        _apnAudits.value = nextAudits
        _carrierConfigOverrides.value = nextOverrides
        return Result.success(nextSims)
    }

    override suspend fun applyPatch(
        subId: Int,
        mode: PatchOperationMode,
        onProgress: (PatchProgress) -> Unit
    ): Result<SimSlotInfo> {
        if (mode == PatchOperationMode.RESET_TO_STOCK) {
            onProgress(
                PatchProgress(
                    strings.get(R.string.tel_progress_reset_title),
                    strings.get(R.string.tel_progress_reset_detail),
                    0.45f
                )
            )
            val res = resetSimToStock(subId)
            onProgress(
                PatchProgress(
                    strings.get(R.string.tel_progress_done_title),
                    strings.get(R.string.tel_progress_done_detail),
                    1.0f
                )
            )
            return res
        }

        val sim = findSimOrRefresh(subId).getOrElse { return Result.failure(it) }
        val preset = presetRepository.findPreset(sim.mcc, sim.mnc)

        if (mode == PatchOperationMode.FULL_ONE_TAP || mode == PatchOperationMode.IMS_ONLY) {
            onProgress(
                PatchProgress(
                    strings.get(R.string.tel_progress_cc_title),
                    strings.get(R.string.tel_progress_cc_detail, preset.name),
                    0.38f
                )
            )
            val features = preset.toFeatureConfig()
            val ua = if (sim.sipUserAgent == SipUserAgentProfile.SHANNON_SAMSUNG_S26) {
                SipUserAgentProfile.SHANNON_SAMSUNG_S26
            } else {
                preset.toSipUserAgent()
            }
            val outcome = carrierConfigEngine.applyFeatures(
                subId = subId,
                features = features,
                sipUserAgent = ua,
                persistent = true
            ).getOrElse { return Result.failure(it) }

            _carrierConfigOverrides.update { it + (subId to outcome.appliedKeys) }
            settingsRepository.markSubPatched(subId, Build.FINGERPRINT.orEmpty())
        }

        if (mode == PatchOperationMode.FULL_ONE_TAP || mode == PatchOperationMode.APN_ONLY) {
            onProgress(
                PatchProgress(
                    strings.get(R.string.tel_progress_apn_title),
                    strings.get(R.string.tel_progress_apn_detail, preset.mtuV4),
                    0.75f
                )
            )
            apnTunerEngine.repairApns(
                subId = subId,
                mcc = sim.mcc,
                mnc = sim.mnc,
                preset = preset,
                onProgress = onProgress
            ).getOrElse { return Result.failure(it) }
        }

        onProgress(
            PatchProgress(
                strings.get(R.string.tel_progress_verify_title),
                strings.get(R.string.tel_progress_verify_detail),
                0.96f
            )
        )
        refresh()
        val updated = _sims.value.firstOrNull { it.subId == subId } ?: sim
        return Result.success(updated)
    }

    override suspend fun updateFeatureConfig(
        subId: Int,
        transform: (ImsFeatureConfig) -> ImsFeatureConfig
    ): Result<SimSlotInfo> {
        val sim = findSimOrRefresh(subId).getOrElse { return Result.failure(it) }
        val nextFeatures = transform(sim.features)
        val outcome = carrierConfigEngine.applyFeatures(
            subId = subId,
            features = nextFeatures,
            sipUserAgent = sim.sipUserAgent,
            persistent = true
        ).getOrElse { return Result.failure(it) }

        _carrierConfigOverrides.update { it + (subId to outcome.appliedKeys) }
        settingsRepository.markSubPatched(subId, Build.FINGERPRINT.orEmpty())
        refresh()
        val updated = _sims.value.firstOrNull { it.subId == subId } ?: sim.copy(features = nextFeatures)
        return Result.success(updated)
    }

    override suspend fun setSipUserAgent(
        subId: Int,
        profile: SipUserAgentProfile
    ): Result<SimSlotInfo> {
        val sim = findSimOrRefresh(subId).getOrElse { return Result.failure(it) }
        val outcome = carrierConfigEngine.applyFeatures(
            subId = subId,
            features = sim.features,
            sipUserAgent = profile,
            persistent = true
        ).getOrElse { return Result.failure(it) }

        _carrierConfigOverrides.update { it + (subId to outcome.appliedKeys) }
        settingsRepository.markSubPatched(subId, Build.FINGERPRINT.orEmpty())
        refresh()
        val updated = _sims.value.firstOrNull { it.subId == subId } ?: sim.copy(sipUserAgent = profile)
        return Result.success(updated)
    }

    override suspend fun repairApns(
        subId: Int,
        onProgress: (PatchProgress) -> Unit
    ): Result<ApnAuditResult> {
        val sim = findSimOrRefresh(subId).getOrElse { return Result.failure(it) }
        val preset = presetRepository.findPreset(sim.mcc, sim.mnc)
        val result = apnTunerEngine.repairApns(subId, sim.mcc, sim.mnc, preset, onProgress)
        result.onSuccess { audit ->
            _apnAudits.update { it + (subId to audit) }
        }
        return result
    }

    override suspend fun updateApnEntry(subId: Int, updated: ApnProfile): Result<ApnAuditResult> {
        val sim = findSimOrRefresh(subId).getOrElse { return Result.failure(it) }
        val result = apnTunerEngine.updateApnEntry(subId, sim.mcc, sim.mnc, updated)
        result.onSuccess { audit ->
            _apnAudits.update { it + (subId to audit) }
        }
        return result
    }

    override suspend fun restoreApnBackup(subId: Int): Result<ApnAuditResult> {
        val sim = findSimOrRefresh(subId).getOrElse { return Result.failure(it) }
        val result = apnTunerEngine.restoreBackup(subId, sim.mcc, sim.mnc)
        result.onSuccess { audit ->
            _apnAudits.update { it + (subId to audit) }
        }
        return result
    }

    override suspend fun resetSimToStock(subId: Int): Result<SimSlotInfo> {
        val sim = findSimOrRefresh(subId).getOrElse { return Result.failure(it) }
        carrierConfigEngine.resetToStock(subId).getOrElse { return Result.failure(it) }

        if (_apnAudits.value[subId]?.hasBackup == true) {
            apnTunerEngine.restoreBackup(subId, sim.mcc, sim.mnc)
        }
        settingsRepository.clearSubPatched(subId)
        refresh()
        val updated = _sims.value.firstOrNull { it.subId == subId } ?: sim
        return Result.success(updated)
    }

    override suspend fun resetAllToStock(): Result<Unit> {
        val currentSims = _sims.value.ifEmpty {
            refresh().getOrDefault(emptyList())
        }
        var lastFailure: Throwable? = null
        for (sim in currentSims) {
            resetSimToStock(sim.subId).onFailure { lastFailure = it }
        }
        if (lastFailure == null) {
            settingsRepository.clearAllPatchedSubs()
        }
        val failure = lastFailure
        return if (failure != null && currentSims.isNotEmpty()) {
            Result.failure(failure)
        } else {
            Result.success(Unit)
        }
    }

    override suspend fun softRestartIms(subId: Int, useAirplaneMode: Boolean): Result<Unit> {
        if (useAirplaneMode) {
            privilegeBridge.executeShell("cmd connectivity airplane-mode enable", timeoutMs = 5_000L)
                .getOrElse { return Result.failure(it) }
            delay(4_000L)
            privilegeBridge.executeShell("cmd connectivity airplane-mode disable", timeoutMs = 5_000L)
                .getOrElse { return Result.failure(it) }
        } else {
            // Soft trigger without full reboot: toggle IMS registration refresh via carrier config re-notify
            val sim = _sims.value.firstOrNull { it.subId == subId }
            val slot = sim?.slotIndex ?: 0
            privilegeBridge.executeShell(
                "cmd phone ims disable -s $slot && sleep 1 && cmd phone ims enable -s $slot",
                timeoutMs = 8_000L
            ).onFailure {
                // Fallback to safe airplane cycle if vendor ImsService rejects cmd phone ims
                return Result.failure(it)
            }
        }
        refresh()
        return Result.success(Unit)
    }

    override suspend fun getAllCarrierConfigEntries(subId: Int): Result<List<CarrierConfigEntry>> {
        val sim = findSimOrRefresh(subId).getOrElse { return Result.failure(it) }
        val ccRaw = privilegeBridge.readDumpsys("carrier_config", timeoutMs = 10_000L)
            .getOrElse { return Result.failure(it) }
        val dump = CarrierConfigDumpParser.parse(ccRaw)
        return Result.success(CarrierConfigEntryMapper.buildEntriesForSlot(dump, sim.slotIndex))
    }

    override suspend fun applyCustomCarrierConfigOverrides(
        subId: Int,
        updatedEntries: List<CarrierConfigEntry>,
        removedKeys: Set<String>
    ): Result<List<CarrierConfigEntry>> {
        val existingEntries = getAllCarrierConfigEntries(subId).getOrElse { return Result.failure(it) }
        val mergedOverrides = LinkedHashMap<String, CarrierConfigEntry>()
        var preserveEvs = false

        for (entry in existingEntries) {
            if (!entry.isOverridden || entry.key in removedKeys) continue
            if (entry.key == "imsvoice.audio_codec_capability_payload_types_bundle" ||
                entry.key == "imsvoice.evs_payload_description_bundle"
            ) {
                preserveEvs = true
                continue
            }
            if (!CarrierConfigEntryMapper.isOpaqueBundleValue(entry.value)) {
                mergedOverrides[entry.key] = entry
            }
        }
        for (entry in updatedEntries) {
            if (entry.key !in removedKeys) {
                mergedOverrides[entry.key] = entry.copy(isOverridden = true)
            }
        }

        val desiredList = mergedOverrides.values.toList()
        carrierConfigEngine.applyCustomOverrides(
            subId = subId,
            entries = desiredList,
            preserveEvsBundles = preserveEvs,
            persistent = true
        ).getOrElse { return Result.failure(it) }

        if (desiredList.isNotEmpty() || preserveEvs) {
            settingsRepository.markSubPatched(subId, Build.FINGERPRINT.orEmpty())
        } else {
            settingsRepository.clearSubPatched(subId)
        }
        refresh()
        return getAllCarrierConfigEntries(subId)
    }

    private suspend fun findSimOrRefresh(subId: Int): Result<SimSlotInfo> {
        _sims.value.firstOrNull { it.subId == subId }?.let { return Result.success(it) }
        refresh().getOrElse { return Result.failure(it) }
        return _sims.value.firstOrNull { it.subId == subId }
            ?.let { Result.success(it) }
            ?: Result.failure(IllegalArgumentException("Active SIM not found for subId=$subId"))
    }

    private fun buildSimSlotInfo(
        sub: ParsedSubscription,
        ccDump: ParsedCarrierConfigDump,
        presetName: String
    ): SimSlotInfo {
        val slot = sub.slotIndex
        val slotCc = ccDump.slots[slot]
        val hasOverrides = slotCc?.hasActiveOverrides == true

        val stockVolte = ccDump.stockBoolean(slot, "carrier_volte_available_bool")
        val effectiveVolte = ccDump.effectiveBoolean(slot, "carrier_volte_available_bool")
        val effectiveWfc = ccDump.effectiveBoolean(slot, "carrier_wfc_ims_available_bool")
        val effectiveWfcRoam = ccDump.effectiveBoolean(slot, "carrier_default_wfc_ims_roaming_enabled_bool")
        val effectiveVonr = ccDump.effectiveBoolean(slot, "vonr_enabled_bool")
        val effectiveVt = ccDump.effectiveBoolean(slot, "carrier_vt_available_bool")
        val effectiveUt = ccDump.effectiveBoolean(slot, "carrier_supports_ss_over_ut_bool")
        val effectiveCrossSim = ccDump.effectiveBoolean(slot, "carrier_cross_sim_ims_available_bool")
        val nrArray = ccDump.effectiveValue(slot, "carrier_nr_availabilities_int_array").orEmpty()
        val has5gSaNsa = nrArray.contains("2")
        val evsBundle = ccDump.effectiveValue(slot, "imsvoice.audio_codec_capability_payload_types_bundle").orEmpty()
        val hasEvs = evsBundle.contains("evs_payload_type", ignoreCase = true) ||
            ccDump.effectiveValue(slot, "imsvoice.evs_payload_type_int_array") != null
        val sipUaRaw = ccDump.effectiveValue(slot, "ims.ims_user_agent_string").orEmpty()
        val sipUa = if (sipUaRaw.contains("Samsung", ignoreCase = true) ||
            sipUaRaw == CarrierConfigBundleBuilder.SHANNON_S26_SIP_UA
        ) {
            SipUserAgentProfile.SHANNON_SAMSUNG_S26
        } else {
            SipUserAgentProfile.STOCK_PIXEL
        }
        val mssSize = ccDump.effectiveValue(slot, "ims.sip_mss_size_int")?.toIntOrNull() ?: 1350

        val isNative = stockVolte && !hasOverrides
        val imsState = when {
            isNative -> ImsRegistrationState.NATIVE_READY
            effectiveVolte && effectiveWfc -> ImsRegistrationState.REGISTERED_VOWIFI
            effectiveVolte -> ImsRegistrationState.REGISTERED_VOLTE
            else -> ImsRegistrationState.NOT_REGISTERED
        }

        val slotTitle = if (sub.isEmbedded) {
            "SIM ${slot + 1} (eSIM)"
        } else {
            "SIM ${slot + 1}"
        }

        return SimSlotInfo(
            subId = sub.subId,
            slotIndex = slot,
            displayName = slotTitle,
            carrierName = sub.carrierName.ifBlank { sub.displayName },
            mcc = sub.mcc,
            mnc = sub.mnc,
            isEsim = sub.isEmbedded,
            isActive = true,
            imsState = imsState,
            isNativelySupported = isNative,
            isPatched = hasOverrides,
            activePresetName = presetName,
            features = ImsFeatureConfig(
                volte = effectiveVolte,
                vowifi = effectiveWfc,
                vowifiRoaming = effectiveWfcRoam,
                vonr = effectiveVonr,
                nr5gSaNsa = has5gSaNsa,
                vilte = effectiveVt,
                utXcap = effectiveUt,
                crossSimBackupCalling = effectiveCrossSim,
                evsHdVoice = hasEvs,
                persistentSimInfoOptIn = sub.isVoImsOptInEnabled,
                vowifiMssSize = mssSize
            ),
            sipUserAgent = sipUa
        )
    }
}
