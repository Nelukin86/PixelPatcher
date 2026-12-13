package com.pixelpatcher.core.diagnostics

import com.pixelpatcher.core.diagnostics.parser.ImsStackAnalysis
import com.pixelpatcher.core.diagnostics.parser.ImsStackDumpParser
import com.pixelpatcher.core.diagnostics.parser.LiveImsRegistrationSnapshot
import com.pixelpatcher.core.diagnostics.parser.PdnRegistryAnalysis
import com.pixelpatcher.core.diagnostics.parser.PdnRegistryParser
import com.pixelpatcher.core.diagnostics.parser.RadioLogAnalysis
import com.pixelpatcher.core.diagnostics.parser.RadioLogSipParser
import com.pixelpatcher.core.diagnostics.parser.TelephonyDebugDumpParser
import com.pixelpatcher.core.diagnostics.parser.WifiConnectionParser
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.telephony.TelephonyRepository
import com.pixelpatcher.core.telephony.parser.CarrierConfigDumpParser
import com.pixelpatcher.core.telephony.parser.IsubParser
import com.pixelpatcher.core.telephony.parser.ParsedSubscription
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production two-phase Live Test orchestrator:
 * 1. Base Layer 1 — CarrierConfig (`dumpsys carrier_config`, `dumpsys isub` + WFC snapshot)
 * 2. Base Layer 2 — IMS Stack (`dumpsys phone` + Wi-Fi state detection via `dumpsys connectivity`/`wifi`)
 * 3. Phase A — VoWiFi (IWLAN): enables `wfc_ims_enabled=1`, `wfc_ims_mode=2` (NEVER disables Wi-Fi)
 *    with strict device-clock logcat cutoff (`-T <phaseAStart>`).
 * 4. Inter-phase buffer isolation: sets `wfc_ims_enabled=0`, pauses for graceful IWLAN teardown
 *    (`CODE_USER_TERMINATED` / `LOST_CONNECTION`), THEN captures `phaseBStart`.
 * 5. Phase B — VoLTE (WWAN / 4G): optional 4s airplane cycle + post-`phaseBStart` radio log + live PDN.
 * 6. Guaranteed `finally { withContext(NonCancellable) { ... } }` rollback of original
 *    `wfc_ims_enabled` and `wfc_ims_mode` even on cancellation, Predictive Back, or IPC failure.
 */
@Singleton
class LiveDiagnosticsOrchestrator internal constructor(
    private val privilegeBridge: PrivilegeBridge,
    private val telephonyRepository: TelephonyRepository,
    private val strings: DiagnosticsStrings = DefaultDiagnosticsStrings,
    private val airplaneCycleDelayMs: Long,
    private val phaseAPollTimeoutMs: Long,
    private val phaseBPollTimeoutMs: Long,
    private val pollIntervalMs: Long,
    private val interPhaseTeardownDelayMs: Long
) : DiagnosticsEngine {

    @Inject
    constructor(
        privilegeBridge: PrivilegeBridge,
        telephonyRepository: TelephonyRepository,
        strings: DiagnosticsStrings
    ) : this(
        privilegeBridge = privilegeBridge,
        telephonyRepository = telephonyRepository,
        strings = strings,
        airplaneCycleDelayMs = DEFAULT_AIRPLANE_CYCLE_MS,
        phaseAPollTimeoutMs = DEFAULT_PHASE_A_POLL_TIMEOUT_MS,
        phaseBPollTimeoutMs = DEFAULT_PHASE_B_POLL_TIMEOUT_MS,
        pollIntervalMs = DEFAULT_POLL_INTERVAL_MS,
        interPhaseTeardownDelayMs = DEFAULT_INTER_PHASE_TEARDOWN_MS
    )

    override fun runLiveTest(
        subId: Int,
        includeAirplaneCycle: Boolean,
        scenario: LiveTestScenario
    ): Flow<LiveTestProgress> = flow {
        val sim = telephonyRepository.sims.value.firstOrNull { it.subId == subId }
        val carrierLabel = sim?.carrierName ?: "SIM (subId=$subId)"
        val mccMnc = sim?.mccMnc ?: "unknown"

        val stages = DiagnosticStageId.entries.map {
            DiagnosticStageResult(
                id = it,
                status = StageStatus.PENDING,
                summary = strings.get(R.string.diag_stage_waiting)
            )
        }.toMutableList()

        try {
            // Guard: require active PrivilegeBridge
            if (privilegeBridge.status.value !is PrivilegeStatus.Ready) {
                val verdict = DiagnosticVerdict(
                    severity = VerdictSeverity.INCOMPLETE,
                    headline = strings.get(R.string.diag_bridge_disconnected_headline),
                    explanation = strings.get(R.string.diag_bridge_disconnected_explanation),
                    recommendedAction = strings.get(R.string.diag_bridge_disconnected_action)
                )
                stages[0] = DiagnosticStageResult(
                    id = DiagnosticStageId.CARRIER_CONFIG,
                    status = StageStatus.FAILED,
                    summary = strings.get(R.string.diag_bridge_disconnected_stage)
                )
                val export = PiiRedactor.redact(buildExportReport(subId, carrierLabel, mccMnc, stages, verdict))
                emit(
                    LiveTestProgress(
                        currentStage = null,
                        completedFraction = 1.0f,
                        stages = stages.toList(),
                        activePhase = null,
                        finalReport = LiveTestReport(
                            timestampMs = System.currentTimeMillis(),
                            subId = subId,
                            carrierLabel = carrierLabel,
                            mccMnc = mccMnc,
                            usedAirplaneModeCycle = includeAirplaneCycle,
                            stages = stages.toList(),
                            verdict = verdict,
                            redactedExportText = export
                        )
                    )
                )
                return@flow
            }

            var resolvedSubId = subId
            var slotIndex = sim?.slotIndex ?: 0
            var resolvedCarrier = carrierLabel
            var resolvedMccMnc = mccMnc
            var parsedSub: ParsedSubscription? = null
            var originalWfcEnabled = -1
            var originalWfcMode = -1
            var volteAvailable = false
            var wfcAvailable = false
            val stageErrors = mutableListOf<String>()

            // ==================== STAGE 1: CarrierConfig & WFC Snapshot ====================
            stages[0] = DiagnosticStageResult(
                id = DiagnosticStageId.CARRIER_CONFIG,
                status = StageStatus.RUNNING,
                summary = strings.get(R.string.diag_stage1_running)
            )
            emit(
                LiveTestProgress(
                    currentStage = DiagnosticStageId.CARRIER_CONFIG,
                    completedFraction = 0.08f,
                    stages = stages.toList(),
                    activePhase = LiveTestPhase.CARRIER_CONFIG
                )
            )

            runStageSafe {
                val isubRaw = privilegeBridge.readDumpsys("isub", timeoutMs = 8_000L).getOrThrow()
                val parsedSubs = IsubParser.parseActiveSubscriptions(isubRaw)
                parsedSub = parsedSubs.firstOrNull { it.subId == subId } ?: parsedSubs.firstOrNull()
                resolvedSubId = parsedSub?.subId ?: subId
                slotIndex = parsedSub?.slotIndex ?: sim?.slotIndex ?: 0
                originalWfcEnabled = parsedSub?.rawWifiCallingEnabled ?: -1
                originalWfcMode = parsedSub?.wifiCallingMode ?: -1
                resolvedCarrier = parsedSub?.carrierName?.ifBlank { parsedSub?.displayName.orEmpty() }
                    ?.ifBlank { carrierLabel }
                    ?: carrierLabel
                resolvedMccMnc = parsedSub?.let { s ->
                    if (s.mcc.isNotBlank()) "${s.mcc}-${s.mnc}" else mccMnc
                } ?: mccMnc

                val ccRaw = privilegeBridge.readDumpsys("carrier_config", timeoutMs = 10_000L).getOrThrow()
                val ccDump = CarrierConfigDumpParser.parse(ccRaw)
                val slotCc = ccDump.slots[slotIndex]
                volteAvailable = ccDump.effectiveBoolean(slotIndex, "carrier_volte_available_bool")
                wfcAvailable = ccDump.effectiveBoolean(slotIndex, "carrier_wfc_ims_available_bool")
                val crossSimAvailable = ccDump.effectiveBoolean(slotIndex, "carrier_cross_sim_ims_available_bool")
                val vonrAvailable = ccDump.effectiveBoolean(slotIndex, "vonr_enabled_bool")
                val sipUa = ccDump.effectiveValue(slotIndex, "ims.ims_user_agent_string")
                val hasOverrides = slotCc?.hasActiveOverrides == true

                val profileMode = strings.get(
                    if (hasOverrides) R.string.diag_stage1_profile_override else R.string.diag_stage1_profile_stock
                )
                val stage1Details = buildList {
                    add(strings.get(R.string.diag_stage1_slot_detail, slotIndex, resolvedSubId, profileMode))
                    add("carrier_volte_available_bool = $volteAvailable")
                    add("carrier_wfc_ims_available_bool = $wfcAvailable")
                    add("carrier_cross_sim_ims_available_bool = $crossSimAvailable")
                    add("vonr_enabled_bool = $vonrAvailable")
                    sipUa?.let { add("ims.ims_user_agent_string = $it") }
                }
                val patchTag = strings.get(
                    if (hasOverrides) R.string.diag_stage1_tag_patched else R.string.diag_stage1_tag_native
                )
                stages[0] = DiagnosticStageResult(
                    id = DiagnosticStageId.CARRIER_CONFIG,
                    status = when {
                        volteAvailable && wfcAvailable -> StageStatus.PASSED
                        volteAvailable || wfcAvailable -> StageStatus.WARNING
                        else -> StageStatus.FAILED
                    },
                    summary = if (volteAvailable) {
                        strings.get(
                            R.string.diag_stage1_summary_enabled,
                            volteAvailable.toString(),
                            wfcAvailable.toString(),
                            patchTag
                        )
                    } else {
                        strings.get(R.string.diag_stage1_summary_disabled)
                    },
                    details = stage1Details,
                    rawSnippet = PiiRedactor.redact(
                        "slot=$slotIndex overrides=${slotCc?.allOverrides?.size ?: 0} volte=$volteAvailable wfc=$wfcAvailable ua=${sipUa ?: "default"}"
                    )
                )
            }.onFailure { err ->
                val msg = formatRedactedError(err)
                stageErrors.add(strings.get(R.string.diag_stage1_error_prefix, msg))
                stages[0] = failedStage(DiagnosticStageId.CARRIER_CONFIG, msg)
            }

            // ==================== STAGE 2: IMS Stack & Wi-Fi State ====================
            stages[1] = DiagnosticStageResult(
                id = DiagnosticStageId.IMS_STACK,
                status = StageStatus.RUNNING,
                summary = strings.get(R.string.diag_stage2_running)
            )
            emit(
                LiveTestProgress(
                    currentStage = DiagnosticStageId.IMS_STACK,
                    completedFraction = 0.22f,
                    stages = stages.toList(),
                    activePhase = LiveTestPhase.IMS_STACK
                )
            )

            var imsStack = ImsStackAnalysis(
                boundServiceComponent = null,
                isImsServiceBound = false,
                isMmTelReady = false,
                isDisconnectedForSlot = false,
                evidenceLines = emptyList()
            )
            val stage2Details = mutableListOf<String>()

            runStageSafe {
                val phoneDump = privilegeBridge.readDumpsys("phone", timeoutMs = 10_000L).getOrThrow()
                imsStack = ImsStackDumpParser.parse(phoneDump, slotIndex = slotIndex, subId = resolvedSubId)

                val serviceName = imsStack.boundServiceComponent ?: strings.get(R.string.diag_stage2_service_not_found)
                stage2Details.add(
                    strings.get(R.string.diag_stage2_service_detail, serviceName, imsStack.isImsServiceBound.toString())
                )
                stage2Details.add(
                    strings.get(
                        R.string.diag_stage2_mmtel_detail,
                        if (imsStack.isMmTelReady) "READY" else "NOT READY"
                    )
                )
                parsedSub?.let { s ->
                    stage2Details.add(
                        strings.get(
                            R.string.diag_stage2_toggles_detail,
                            s.isEnhanced4GModeEnabled.toString(),
                            s.isWifiCallingEnabled.toString(),
                            s.isVoImsOptInEnabled.toString()
                        )
                    )
                }
                stages[1] = DiagnosticStageResult(
                    id = DiagnosticStageId.IMS_STACK,
                    status = when {
                        imsStack.isImsServiceBound && imsStack.isMmTelReady -> StageStatus.PASSED
                        imsStack.isImsServiceBound -> StageStatus.WARNING
                        else -> StageStatus.FAILED
                    },
                    summary = when {
                        imsStack.isImsServiceBound && imsStack.isMmTelReady ->
                            strings.get(
                                R.string.diag_stage2_summary_ready,
                                imsStack.boundServiceComponent?.substringAfterLast('/') ?: "IMS"
                            )
                        imsStack.isImsServiceBound ->
                            strings.get(R.string.diag_stage2_summary_bound_not_ready)
                        else ->
                            strings.get(R.string.diag_stage2_summary_unbound, slotIndex)
                    },
                    details = stage2Details.toList(),
                    rawSnippet = PiiRedactor.redact(imsStack.evidenceLines.joinToString("\n")).ifBlank { null }
                )
            }.onFailure { err ->
                val msg = formatRedactedError(err)
                stageErrors.add(strings.get(R.string.diag_stage2_error_prefix, msg))
                stages[1] = failedStage(DiagnosticStageId.IMS_STACK, msg)
            }

            // Detect Wi-Fi connection safely via dumpsys (no extra Android permissions, Wi-Fi never toggled)
            val isWifiConnected = detectWifiConnected()
            val cachedApnAudit = telephonyRepository.apnAudits.value[resolvedSubId]
            var hasValidImsApn = cachedApnAudit?.hasValidImsApn ?: true

            var vowifiPhase = TransportPhaseResult(status = TransportTestStatus.SKIPPED)
            var voltePhase = TransportPhaseResult(status = TransportTestStatus.FAILED)
            var observedCapsSnapshot: com.pixelpatcher.core.diagnostics.parser.MmTelCapabilitiesSnapshot? = null
            var observedStackEvidence = emptyList<String>()

            // ==================== TWO-PHASE TRANSPORT TESTING WITH GUARANTEED FINALLY ROLLBACK ====================
            var touchedWfcProps = false
            try {
                // -------------------- PHASE A: VoWiFi (IWLAN) --------------------
                if (!isWifiConnected) {
                    vowifiPhase = TransportPhaseResult(status = TransportTestStatus.SKIPPED)
                    stages[2] = DiagnosticStageResult(
                        id = DiagnosticStageId.PHASE_A_VOWIFI,
                        status = StageStatus.SKIPPED,
                        summary = strings.get(R.string.diag_phase_a_skipped_summary),
                        details = listOf(strings.get(R.string.diag_phase_a_skipped_detail))
                    )
                    emit(
                        LiveTestProgress(
                            currentStage = DiagnosticStageId.PHASE_B_VOLTE,
                            completedFraction = 0.45f,
                            stages = stages.toList(),
                            activePhase = LiveTestPhase.PHASE_B_VOLTE
                        )
                    )
                } else {
                    stages[2] = DiagnosticStageResult(
                        id = DiagnosticStageId.PHASE_A_VOWIFI,
                        status = StageStatus.RUNNING,
                        summary = strings.get(R.string.diag_phase_a_running)
                    )
                    emit(
                        LiveTestProgress(
                            currentStage = DiagnosticStageId.PHASE_A_VOWIFI,
                            completedFraction = 0.36f,
                            stages = stages.toList(),
                            activePhase = LiveTestPhase.PHASE_A_VOWIFI
                        )
                    )

                    runStageSafe {
                        val phaseAStart = captureDeviceLogcatTimestamp()

                        // Switch transport to IWLAN exclusively via ISub properties (NEVER disable Wi-Fi)
                        touchedWfcProps = true
                        privilegeBridge.setSubscriptionProperty(resolvedSubId, PROP_WFC_IMS_ENABLED, "1")
                        privilegeBridge.setSubscriptionProperty(resolvedSubId, PROP_WFC_IMS_MODE, WFC_MODE_WIFI_PREFERRED)

                        val pollA = pollTransportPhase(
                            iwlan = true,
                            slotIndex = slotIndex,
                            sinceTimestamp = phaseAStart,
                            timeoutMs = phaseAPollTimeoutMs
                        )
                        val regA = pollA.registry
                        val radioA = pollA.radio
                        val debugA = pollA.debugSnapshot

                        if (radioA.mmTelCapabilities != null) {
                            observedCapsSnapshot = radioA.mmTelCapabilities
                            observedStackEvidence = radioA.imsStackEvidenceLines
                        }

                        val iwlanPdn = regA.imsPdnForTransport(iwlan = true)
                        val iwlanPdnConnected = regA.isImsPdnConnectedFor(iwlan = true)
                        val iwlanPdnHealthy = regA.isImsPdnHealthyConnectedFor(iwlan = true)
                        val iwlanRegistered = pollA.isRegistered

                        if (iwlanPdn != null && cachedApnAudit == null) {
                            hasValidImsApn = true
                        }

                        val activeFailCausesA = if (iwlanPdnHealthy) {
                            emptyList()
                        } else {
                            buildList {
                                addAll(radioA.dataFailCauses)
                                iwlanPdn?.failCause
                                    ?.takeIf { it.isNotBlank() && !it.equals("NONE", ignoreCase = true) }
                                    ?.let { add(it) }
                            }.distinct()
                        }

                        val phaseAStatus = if (iwlanRegistered) {
                            TransportTestStatus.PASSED
                        } else {
                            TransportTestStatus.FAILED
                        }

                        val phaseASipCode = when {
                            iwlanRegistered -> radioA.latestSipCode ?: 200
                            else -> radioA.latestSipCode
                        }

                        vowifiPhase = TransportPhaseResult(
                            status = phaseAStatus,
                            pdnConnected = iwlanPdnConnected,
                            pdnHealthyConnected = iwlanPdnHealthy,
                            isRegistered = iwlanRegistered,
                            sipCode = phaseASipCode,
                            sipReason = radioA.latestSipReason,
                            imsReasonCode = radioA.latestImsReasonCode,
                            imsReasonName = radioA.latestImsReasonName,
                            dataFailCauses = activeFailCausesA,
                            hasEpdgOrIpsecError = !iwlanRegistered && radioA.hasEpdgOrIpsecError,
                            vopsSupported = regA.vopsSupported
                        )

                        val detailsA = buildList {
                            add(strings.get(R.string.diag_phase_a_wfc_switched))
                            if (iwlanPdn != null) {
                                add(
                                    strings.get(
                                        R.string.diag_phase_a_pdn_detail,
                                        iwlanPdn.state,
                                        iwlanPdn.transport,
                                        iwlanPdn.networkType,
                                        iwlanPdn.interfaceName ?: "none",
                                        iwlanPdn.failCause
                                    )
                                )
                            } else {
                                add(strings.get(R.string.diag_phase_a_pdn_absent))
                            }
                            if (radioA.dataFailCauses.isNotEmpty()) {
                                add(
                                    strings.get(
                                        if (iwlanPdnHealthy) {
                                            R.string.diag_stage3_fail_causes_historical
                                        } else {
                                            R.string.diag_stage3_fail_causes
                                        },
                                        radioA.dataFailCauses.joinToString(", ")
                                    )
                                )
                            }
                            if (iwlanRegistered) {
                                val techLabel = radioA.registrationTechLabel
                                    ?: debugA?.lastTransportType
                                    ?: "IWLAN (VoWiFi)"
                                add(strings.get(R.string.diag_phase_a_sip_ok, techLabel))
                            } else {
                                val reasonLabel = when {
                                    radioA.latestSipCode != null -> "SIP ${radioA.latestSipCode} ${radioA.latestSipReason.orEmpty()}".trim()
                                    radioA.hasEpdgOrIpsecError -> "ePDG / IPSec"
                                    else -> strings.get(R.string.diag_stage4_not_in_buffer)
                                }
                                add(strings.get(R.string.diag_phase_a_sip_fail, reasonLabel))
                            }
                            radioA.latestSipCode?.let { code ->
                                add(
                                    strings.get(
                                        R.string.diag_stage4_sip_detail,
                                        code,
                                        radioA.latestSipReason.orEmpty()
                                    ).trim()
                                )
                            }
                            if (radioA.latestImsReasonCode != null || radioA.latestImsReasonName != null) {
                                add(
                                    strings.get(
                                        R.string.diag_stage4_reason_detail,
                                        (radioA.latestImsReasonCode ?: "?").toString(),
                                        radioA.latestImsReasonName ?: "UNKNOWN"
                                    )
                                )
                            }
                            if (!iwlanRegistered && radioA.hasEpdgOrIpsecError) {
                                add(strings.get(R.string.diag_stage4_epdg_detail))
                            }
                        }

                        val evidenceA = (regA.evidenceLines + radioA.pdnEvidenceLines + radioA.sipEvidenceLines)
                            .distinct()
                            .take(6)

                        val summaryA = when {
                            phaseAStatus == TransportTestStatus.PASSED ->
                                strings.get(
                                    R.string.diag_phase_a_summary_ok,
                                    iwlanPdn?.interfaceName ?: "IWLAN"
                                )
                            radioA.latestSipCode != null && radioA.latestSipCode >= 400 ->
                                strings.get(
                                    R.string.diag_phase_a_summary_sip,
                                    radioA.latestSipCode,
                                    radioA.latestSipReason.orEmpty()
                                ).trim()
                            radioA.hasEpdgOrIpsecError ->
                                strings.get(R.string.diag_phase_a_summary_epdg)
                            activeFailCausesA.isNotEmpty() ->
                                strings.get(R.string.diag_phase_a_summary_pdn_fail, activeFailCausesA.first())
                            else ->
                                strings.get(R.string.diag_phase_a_summary_not_reg)
                        }

                        stages[2] = DiagnosticStageResult(
                            id = DiagnosticStageId.PHASE_A_VOWIFI,
                            status = if (phaseAStatus == TransportTestStatus.PASSED) StageStatus.PASSED else StageStatus.FAILED,
                            summary = summaryA,
                            details = detailsA,
                            rawSnippet = PiiRedactor.redact(evidenceA.joinToString("\n")).ifBlank { null }
                        )
                    }.onFailure { err ->
                        val msg = formatRedactedError(err)
                        stageErrors.add(strings.get(R.string.diag_phase_a_error_prefix, msg))
                        vowifiPhase = TransportPhaseResult(status = TransportTestStatus.FAILED)
                        stages[2] = failedStage(DiagnosticStageId.PHASE_A_VOWIFI, msg)
                    }

                    // -------------------- INTER-PHASE BUFFER ISOLATION --------------------
                    // Disable VoWiFi via ISub ONLY (never disable Wi-Fi!) and wait for graceful IWLAN
                    // teardown (CODE_USER_TERMINATED / LOST_CONNECTION) to finish BEFORE phaseBStart.
                    stages[3] = DiagnosticStageResult(
                        id = DiagnosticStageId.PHASE_B_VOLTE,
                        status = StageStatus.RUNNING,
                        summary = strings.get(R.string.diag_phase_b_isolating)
                    )
                    emit(
                        LiveTestProgress(
                            currentStage = DiagnosticStageId.PHASE_B_VOLTE,
                            completedFraction = 0.56f,
                            stages = stages.toList(),
                            activePhase = LiveTestPhase.PHASE_B_VOLTE
                        )
                    )
                    touchedWfcProps = true
                    runStageSafe {
                        privilegeBridge.setSubscriptionProperty(resolvedSubId, PROP_WFC_IMS_ENABLED, "0")
                    }
                    if (interPhaseTeardownDelayMs > 0L) {
                        delay(interPhaseTeardownDelayMs)
                    }
                }

                // -------------------- PHASE B: VoLTE (WWAN / 4G) --------------------
                stages[3] = DiagnosticStageResult(
                    id = DiagnosticStageId.PHASE_B_VOLTE,
                    status = StageStatus.RUNNING,
                    summary = strings.get(
                        if (includeAirplaneCycle) {
                            R.string.diag_phase_b_running_airplane
                        } else {
                            R.string.diag_phase_b_running_passive
                        }
                    )
                )
                emit(
                    LiveTestProgress(
                        currentStage = DiagnosticStageId.PHASE_B_VOLTE,
                        completedFraction = 0.68f,
                        stages = stages.toList(),
                        activePhase = LiveTestPhase.PHASE_B_VOLTE
                    )
                )

                runStageSafe {
                    // Capture cutoff STRICTLY AFTER IWLAN teardown so Phase A events stay before -T
                    val phaseBStart = captureDeviceLogcatTimestamp()

                    if (includeAirplaneCycle) {
                        privilegeBridge.executeShell("cmd connectivity airplane-mode enable", timeoutMs = 5_000L)
                        if (airplaneCycleDelayMs > 0L) delay(airplaneCycleDelayMs)
                        privilegeBridge.executeShell("cmd connectivity airplane-mode disable", timeoutMs = 5_000L)
                    }

                    val pollB = pollTransportPhase(
                        iwlan = false,
                        slotIndex = slotIndex,
                        sinceTimestamp = phaseBStart,
                        timeoutMs = phaseBPollTimeoutMs
                    )
                    val regB = pollB.registry
                    val radioB = pollB.radio
                    val debugB = pollB.debugSnapshot

                    if (radioB.mmTelCapabilities != null) {
                        observedCapsSnapshot = radioB.mmTelCapabilities
                        observedStackEvidence = (observedStackEvidence + radioB.imsStackEvidenceLines).distinct()
                    }

                    val wwanPdn = regB.imsPdnForTransport(iwlan = false)
                    val wwanPdnConnected = regB.isImsPdnConnectedFor(iwlan = false)
                    val wwanPdnHealthy = regB.isImsPdnHealthyConnectedFor(iwlan = false)
                    val wwanRegistered = pollB.isRegistered

                    if (cachedApnAudit == null && wwanPdn != null) {
                        hasValidImsApn = true
                    }

                    // Strict live-state priority: live WWAN IMS PDN CONNECTED + fail=NONE overrides transient fail causes
                    val activeFailCausesB = if (wwanPdnHealthy) {
                        emptyList()
                    } else {
                        buildList {
                            addAll(radioB.dataFailCauses)
                            wwanPdn?.failCause
                                ?.takeIf { it.isNotBlank() && !it.equals("NONE", ignoreCase = true) }
                                ?.let { add(it) }
                        }.distinct()
                    }

                    val phaseBStatus = if (wwanRegistered) {
                        TransportTestStatus.PASSED
                    } else {
                        TransportTestStatus.FAILED
                    }

                    val phaseBSipCode = when {
                        wwanRegistered -> radioB.latestSipCode ?: 200
                        else -> radioB.latestSipCode
                    }

                    val reasonCodeB = radioB.latestImsReasonCode
                        ?: regB.imsDisconnectCause?.code?.takeIf { it != 0 && it != CODE_USER_TERMINATED }
                    val reasonNameB = radioB.latestImsReasonName
                        ?: regB.imsDisconnectCause?.codeName?.takeIf {
                            it != "CODE_UNSPECIFIED" && it != "CODE_USER_TERMINATED"
                        }

                    voltePhase = TransportPhaseResult(
                        status = phaseBStatus,
                        pdnConnected = wwanPdnConnected,
                        pdnHealthyConnected = wwanPdnHealthy,
                        isRegistered = wwanRegistered,
                        sipCode = phaseBSipCode,
                        sipReason = radioB.latestSipReason,
                        imsReasonCode = reasonCodeB,
                        imsReasonName = reasonNameB,
                        dataFailCauses = activeFailCausesB,
                        hasEpdgOrIpsecError = !wwanRegistered && radioB.hasEpdgOrIpsecError,
                        vopsSupported = regB.vopsSupported
                    )

                    val detailsB = buildList {
                        if (isWifiConnected) {
                            add(strings.get(R.string.diag_phase_b_isolated_note))
                        }
                        add(
                            strings.get(
                                R.string.diag_stage3_network_detail,
                                regB.voiceRegState,
                                regB.dataRegState,
                                regB.dataRadioTech
                            )
                        )
                        regB.vopsSupported?.let { vops ->
                            add(
                                strings.get(
                                    if (vops) R.string.diag_stage3_vops_supported else R.string.diag_stage3_vops_unsupported
                                )
                            )
                        }
                        add(
                            strings.get(
                                if (hasValidImsApn) R.string.diag_stage3_apn_present else R.string.diag_stage3_apn_missing
                            )
                        )
                        if (wwanPdn != null) {
                            add(
                                strings.get(
                                    R.string.diag_phase_b_pdn_detail,
                                    wwanPdn.state,
                                    wwanPdn.transport,
                                    wwanPdn.networkType,
                                    wwanPdn.interfaceName ?: "none",
                                    wwanPdn.failCause
                                )
                            )
                        } else {
                            add(strings.get(R.string.diag_phase_b_pdn_absent, regB.pdnConnections.size))
                        }
                        if (radioB.dataFailCauses.isNotEmpty()) {
                            add(
                                strings.get(
                                    if (wwanPdnHealthy) {
                                        R.string.diag_stage3_fail_causes_historical
                                    } else {
                                        R.string.diag_stage3_fail_causes
                                    },
                                    radioB.dataFailCauses.joinToString(", ")
                                )
                            )
                        }
                        if (wwanRegistered) {
                            val techLabel = radioB.registrationTechLabel
                                ?: debugB?.lastTransportType
                                ?: "LTE (WWAN)"
                            add(strings.get(R.string.diag_phase_b_sip_ok, techLabel))
                        } else {
                            val reasonLabel = when {
                                radioB.latestSipCode != null -> "SIP ${radioB.latestSipCode} ${radioB.latestSipReason.orEmpty()}".trim()
                                activeFailCausesB.isNotEmpty() -> activeFailCausesB.first()
                                else -> strings.get(R.string.diag_stage4_not_in_buffer)
                            }
                            add(strings.get(R.string.diag_phase_b_sip_fail, reasonLabel))
                        }
                        radioB.latestSipCode?.let { code ->
                            add(
                                strings.get(
                                    R.string.diag_stage4_sip_detail,
                                    code,
                                    radioB.latestSipReason.orEmpty()
                                ).trim()
                            )
                        }
                        if (reasonCodeB != null || reasonNameB != null) {
                            add(
                                strings.get(
                                    R.string.diag_stage4_reason_detail,
                                    (reasonCodeB ?: "?").toString(),
                                    reasonNameB ?: "UNKNOWN"
                                )
                            )
                        }
                    }

                    val evidenceB = (regB.evidenceLines + radioB.pdnEvidenceLines + radioB.sipEvidenceLines)
                        .distinct()
                        .take(6)

                    val summaryB = when {
                        phaseBStatus == TransportTestStatus.PASSED ->
                            strings.get(
                                R.string.diag_phase_b_summary_ok,
                                wwanPdn?.interfaceName ?: regB.dataRadioTech
                            )
                        radioB.latestSipCode != null && radioB.latestSipCode >= 400 ->
                            strings.get(
                                R.string.diag_phase_b_summary_sip,
                                radioB.latestSipCode,
                                radioB.latestSipReason.orEmpty()
                            ).trim()
                        activeFailCausesB.isNotEmpty() ->
                            strings.get(R.string.diag_phase_b_summary_pdn_fail, activeFailCausesB.first())
                        !hasValidImsApn && !wwanPdnConnected ->
                            strings.get(R.string.diag_phase_b_summary_no_apn)
                        else ->
                            strings.get(
                                R.string.diag_phase_b_summary_not_reg,
                                regB.dataRadioTech,
                                (regB.vopsSupported ?: "?").toString()
                            )
                    }

                    stages[3] = DiagnosticStageResult(
                        id = DiagnosticStageId.PHASE_B_VOLTE,
                        status = if (phaseBStatus == TransportTestStatus.PASSED) StageStatus.PASSED else StageStatus.FAILED,
                        summary = summaryB,
                        details = detailsB,
                        rawSnippet = PiiRedactor.redact(evidenceB.joinToString("\n")).ifBlank { null }
                    )
                }.onFailure { err ->
                    val msg = formatRedactedError(err)
                    stageErrors.add(strings.get(R.string.diag_phase_b_error_prefix, msg))
                    voltePhase = TransportPhaseResult(status = TransportTestStatus.FAILED)
                    stages[3] = failedStage(DiagnosticStageId.PHASE_B_VOLTE, msg)
                }
            } finally {
                // Guaranteed non-cancellable rollback of user's original WFC settings.
                // Emit RESTORING_SETTINGS on the Flow's original context (never inside withContext),
                // and nest the actual IPC rollback in inner finally { withContext(NonCancellable) }.
                if (touchedWfcProps) {
                    try {
                        if (currentCoroutineContext().isActive) {
                            emit(
                                LiveTestProgress(
                                    currentStage = null,
                                    completedFraction = 0.94f,
                                    stages = stages.toList(),
                                    activePhase = LiveTestPhase.RESTORING_SETTINGS
                                )
                            )
                        }
                    } finally {
                        withContext(NonCancellable) {
                            runCatching {
                                privilegeBridge.setSubscriptionProperty(
                                    resolvedSubId,
                                    PROP_WFC_IMS_ENABLED,
                                    originalWfcEnabled.toString()
                                )
                            }
                            runCatching {
                                privilegeBridge.setSubscriptionProperty(
                                    resolvedSubId,
                                    PROP_WFC_IMS_MODE,
                                    originalWfcMode.toString()
                                )
                            }
                        }
                    }
                }
            }

            // Enrich Stage 2 with live MmTelCapabilities if observed during Phase A or Phase B
            observedCapsSnapshot?.let { caps ->
                if (stages[1].status != StageStatus.FAILED || stage2Details.isNotEmpty()) {
                    val enrichedDetails = stage2Details + strings.get(
                        R.string.diag_stage2_caps_live,
                        caps.voice.toString(),
                        caps.video.toString(),
                        caps.ut.toString(),
                        caps.sms.toString()
                    )
                    stages[1] = stages[1].copy(
                        details = enrichedDetails,
                        rawSnippet = PiiRedactor.redact(
                            (imsStack.evidenceLines + observedStackEvidence)
                                .distinct().take(6).joinToString("\n")
                        ).ifBlank { stages[1].rawSnippet }
                    )
                }
            }

            val verdict = if (stageErrors.size >= 3) {
                DiagnosticVerdict(
                    severity = VerdictSeverity.INCOMPLETE,
                    headline = strings.get(R.string.diag_ipc_interrupted_headline),
                    explanation = strings.get(
                        R.string.diag_ipc_interrupted_explanation,
                        stageErrors.joinToString("; ")
                    ),
                    recommendedAction = strings.get(R.string.diag_ipc_interrupted_action),
                    vowifiStatus = vowifiPhase.status,
                    volteStatus = voltePhase.status
                )
            } else {
                VerdictMapper.evaluate(
                    input = VerdictInput(
                        carrierLabel = resolvedCarrier,
                        mccMnc = resolvedMccMnc,
                        carrierVolteAvailable = volteAvailable,
                        carrierWfcAvailable = wfcAvailable,
                        hasValidImsApn = hasValidImsApn,
                        imsStack = imsStack,
                        vowifiPhase = vowifiPhase,
                        voltePhase = voltePhase,
                        usedAirplaneCycle = includeAirplaneCycle
                    ),
                    strings = strings
                )
            }

            val redactedExport = PiiRedactor.redact(
                buildExportReport(
                    subId = resolvedSubId,
                    carrierLabel = resolvedCarrier,
                    mccMnc = resolvedMccMnc,
                    stages = stages,
                    verdict = verdict
                )
            )

            val report = LiveTestReport(
                timestampMs = System.currentTimeMillis(),
                subId = resolvedSubId,
                carrierLabel = resolvedCarrier,
                mccMnc = resolvedMccMnc,
                usedAirplaneModeCycle = includeAirplaneCycle,
                stages = stages.toList(),
                verdict = verdict,
                redactedExportText = redactedExport,
                vowifiPhase = vowifiPhase,
                voltePhase = voltePhase
            )

            emit(
                LiveTestProgress(
                    currentStage = null,
                    completedFraction = 1.0f,
                    stages = stages.toList(),
                    activePhase = null,
                    finalReport = report
                )
            )
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val msg = formatRedactedError(t)
            for (i in stages.indices) {
                if (stages[i].status == StageStatus.RUNNING || stages[i].status == StageStatus.PENDING) {
                    stages[i] = failedStage(stages[i].id, msg)
                }
            }
            val fallbackVerdict = DiagnosticVerdict(
                severity = VerdictSeverity.INCOMPLETE,
                headline = strings.get(R.string.diag_unexpected_headline),
                explanation = strings.get(R.string.diag_unexpected_explanation, msg),
                recommendedAction = strings.get(R.string.diag_unexpected_action)
            )
            val export = PiiRedactor.redact(
                buildExportReport(subId, carrierLabel, mccMnc, stages, fallbackVerdict)
            )
            emit(
                LiveTestProgress(
                    currentStage = null,
                    completedFraction = 1.0f,
                    stages = stages.toList(),
                    activePhase = null,
                    finalReport = LiveTestReport(
                        timestampMs = System.currentTimeMillis(),
                        subId = subId,
                        carrierLabel = carrierLabel,
                        mccMnc = mccMnc,
                        usedAirplaneModeCycle = includeAirplaneCycle,
                        stages = stages.toList(),
                        verdict = fallbackVerdict,
                        redactedExportText = export
                    )
                )
            )
        }
    }

    private data class PhasePollResult(
        val registry: PdnRegistryAnalysis,
        val radio: RadioLogAnalysis,
        val debugSnapshot: LiveImsRegistrationSnapshot?,
        val isRegistered: Boolean
    )

    private suspend fun pollTransportPhase(
        iwlan: Boolean,
        slotIndex: Int,
        sinceTimestamp: String,
        timeoutMs: Long
    ): PhasePollResult {
        val deadlineMs = System.currentTimeMillis() + timeoutMs.coerceAtLeast(0L)
        var elapsedVirtualMs = 0L
        var lastRegistry = emptyPdnRegistry(slotIndex)
        var lastRadio = RadioLogAnalysis()
        var lastDebug: LiveImsRegistrationSnapshot? = null
        var isRegistered = false

        while (true) {
            val registryRaw = privilegeBridge.readDumpsys("telephony.registry", timeoutMs = 8_000L).getOrThrow()
            lastRegistry = PdnRegistryParser.parse(registryRaw, phoneId = slotIndex)

            val radioRaw = privilegeBridge.captureRadioLogSince(
                sinceTimestamp = sinceTimestamp,
                maxLines = 2_000
            ).getOrThrow()
            lastRadio = RadioLogSipParser.parse(radioRaw, slotIndex = slotIndex)

            val pdnHealthy = lastRegistry.isImsPdnHealthyConnectedFor(iwlan = iwlan)
            val pdnConnected = lastRegistry.isImsPdnConnectedFor(iwlan = iwlan)

            val radioRegistered = isRegisteredInRadioLog(lastRadio, iwlan = iwlan, pdnConnected = pdnConnected)
            lastDebug = if (!radioRegistered && pdnHealthy) {
                readOptionalTelephonyDebugSnapshot(slotIndex)
            } else {
                null
            }
            val debugRegistered = pdnHealthy && lastDebug?.isRegisteredFor(iwlan = iwlan) == true
            isRegistered = radioRegistered || debugRegistered

            // Early exit on confirmed transport registration + healthy live PDN
            if (pdnHealthy && isRegistered) break

            // Early exit on explicit terminal failure inside this phase's post-cutoff radio log
            val hasTerminalSipFail = lastRadio.latestSipCode in TERMINAL_SIP_FAIL_CODES ||
                lastRadio.latestImsReasonCode in TERMINAL_IMS_REASON_CODES ||
                lastRadio.latestImsReasonName in TERMINAL_IMS_REASON_NAMES
            val hasTerminalPdnFail = !pdnHealthy && lastRadio.dataFailCauses.any {
                it in VerdictMapper.CARRIER_BLOCKED_FAIL_CAUSES || it in VerdictMapper.APN_CONFIG_FAIL_CAUSES
            }
            val hasTerminalEpdgFail = iwlan && !pdnHealthy && lastRadio.hasEpdgOrIpsecError

            if (hasTerminalSipFail || hasTerminalPdnFail || hasTerminalEpdgFail) break
            if (timeoutMs <= 0L || elapsedVirtualMs >= timeoutMs || System.currentTimeMillis() >= deadlineMs) break

            val remainingWall = deadlineMs - System.currentTimeMillis()
            val remainingVirtual = timeoutMs - elapsedVirtualMs
            val stepMs = minOf(pollIntervalMs, remainingWall, remainingVirtual)
            if (stepMs > 0L) {
                delay(stepMs)
                elapsedVirtualMs += stepMs
            } else {
                break
            }
        }

        return PhasePollResult(
            registry = lastRegistry,
            radio = lastRadio,
            debugSnapshot = lastDebug,
            isRegistered = isRegistered
        )
    }

    private fun isRegisteredInRadioLog(
        radio: RadioLogAnalysis,
        iwlan: Boolean,
        pdnConnected: Boolean
    ): Boolean {
        val latestSip = radio.latestSipCode
        if (latestSip != null && latestSip >= 400 && radio.isImsRegistered != true) {
            return false
        }
        val tech = radio.registrationTech
        val techMatches = when {
            iwlan -> tech == 1 || (tech == null && pdnConnected)
            else -> tech == 0 || tech == 3 || (tech == null && pdnConnected)
        }
        val caps = radio.mmTelCapabilities
        val capsMatch = when {
            iwlan -> caps?.vowifiEnabled == true || (caps?.voice == true && techMatches)
            else -> caps?.volteEnabled == true || (caps?.voice == true && techMatches)
        }
        if (capsMatch) return true
        if (radio.isImsRegistered == true && techMatches) return true
        if (latestSip == 200 && pdnConnected && (tech == null || techMatches)) return true
        return false
    }

    private suspend fun detectWifiConnected(): Boolean {
        val connDump = runStageSafe {
            privilegeBridge.readDumpsys("connectivity", timeoutMs = 5_000L).getOrNull().orEmpty()
        }.getOrDefault("")
        if (WifiConnectionParser.isWifiConnected(connectivityDump = connDump)) {
            return true
        }
        val wifiDump = runStageSafe {
            privilegeBridge.readDumpsys("wifi", timeoutMs = 5_000L).getOrNull().orEmpty()
        }.getOrDefault("")
        return WifiConnectionParser.isWifiConnected(connectivityDump = connDump, wifiDump = wifiDump)
    }

    private suspend fun readOptionalTelephonyDebugSnapshot(slotIndex: Int): LiveImsRegistrationSnapshot? =
        runStageSafe {
            val dump = privilegeBridge.readDumpsys(
                service = "activity",
                args = listOf("service", "com.android.phone/.TelephonyDebugService"),
                timeoutMs = 5_000L
            ).getOrNull().orEmpty()
            TelephonyDebugDumpParser.parse(dump, slotIndex = slotIndex)
        }.getOrNull()

    private suspend fun captureDeviceLogcatTimestamp(): String {
        val deviceTs = runStageSafe {
            val out = privilegeBridge.executeShell("date +%m-%d_%H:%M:%S.%3N", timeoutMs = 3_000L).getOrNull()
            val formatted = out?.stdout?.trim()?.replace('_', ' ').orEmpty()
            formatted.takeIf { LOGCAT_TIMESTAMP_REGEX.matches(it) }
        }.getOrNull()
        if (deviceTs != null) return deviceTs
        return SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
    }

    private fun emptyPdnRegistry(slotIndex: Int) = PdnRegistryAnalysis(
        phoneId = slotIndex,
        voiceRegState = "UNKNOWN",
        dataRegState = "UNKNOWN",
        dataRadioTech = "UNKNOWN",
        vopsSupported = null,
        pdnConnections = emptyList(),
        imsDisconnectCause = null,
        evidenceLines = emptyList()
    )

    private inline fun <T> runStageSafe(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (t: Throwable) {
        if (t is CancellationException) throw t
        Result.failure(t)
    }

    private fun formatRedactedError(t: Throwable): String {
        val root = t.cause ?: t
        val raw = "${root.javaClass.simpleName}: ${root.message.orEmpty().ifBlank { t.message.orEmpty() }}".trim()
        return PiiRedactor.redact(raw).take(220)
    }

    private fun failedStage(id: DiagnosticStageId, redactedError: String): DiagnosticStageResult =
        DiagnosticStageResult(
            id = id,
            status = StageStatus.FAILED,
            summary = strings.get(R.string.diag_stage_failed_summary, redactedError.take(90)),
            details = listOf(redactedError),
            rawSnippet = redactedError
        )

    private fun buildExportReport(
        subId: Int,
        carrierLabel: String,
        mccMnc: String,
        stages: List<DiagnosticStageResult>,
        verdict: DiagnosticVerdict
    ): String = buildString {
        appendLine("=== PixelPatcher Live Test Report ===")
        appendLine("SIM: subId=$subId | Carrier: $carrierLabel ($mccMnc)")
        if (verdict.vowifiStatus != null || verdict.volteStatus != null) {
            appendLine(
                "Transports: VoWiFi=${verdict.vowifiStatus?.name ?: "N/A"} | VoLTE=${verdict.volteStatus?.name ?: "N/A"}"
            )
        }
        appendLine("Verdict: [${verdict.severity}] ${verdict.headline}")
        verdict.sipCode?.let { appendLine("SIP Code: $it") }
        verdict.dataFailCause?.let { appendLine("DataFailCause: $it") }
        appendLine()
        stages.forEachIndexed { index, stage ->
            appendLine("${index + 1}. ${stage.id.name}: ${stage.status.name} — ${stage.summary}")
            stage.details.forEach { d -> appendLine("   - $d") }
            stage.rawSnippet?.let { raw ->
                raw.lineSequence().take(3).forEach { line ->
                    appendLine("   > $line")
                }
            }
        }
        appendLine()
        appendLine("Recommendation: ${verdict.recommendedAction}")
    }

    companion object {
        private const val PROP_WFC_IMS_ENABLED = "wfc_ims_enabled"
        private const val PROP_WFC_IMS_MODE = "wfc_ims_mode"
        private const val WFC_MODE_WIFI_PREFERRED = "2"
        private const val CODE_USER_TERMINATED = 501

        private const val DEFAULT_AIRPLANE_CYCLE_MS = 4_000L
        private const val DEFAULT_PHASE_A_POLL_TIMEOUT_MS = 11_000L
        private const val DEFAULT_PHASE_B_POLL_TIMEOUT_MS = 13_000L
        private const val DEFAULT_POLL_INTERVAL_MS = 1_500L
        private const val DEFAULT_INTER_PHASE_TEARDOWN_MS = 2_500L

        private val LOGCAT_TIMESTAMP_REGEX = Regex("""^\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}(?:\.\d{1,6})?$""")
        private val TERMINAL_SIP_FAIL_CODES = setOf(403, 404, 408, 504)
        private val TERMINAL_IMS_REASON_CODES = setOf(332, 333, 335)
        private val TERMINAL_IMS_REASON_NAMES = setOf(
            "CODE_SIP_FORBIDDEN",
            "CODE_SIP_NOT_FOUND",
            "CODE_SIP_REQUEST_TIMEOUT"
        )
    }
}
