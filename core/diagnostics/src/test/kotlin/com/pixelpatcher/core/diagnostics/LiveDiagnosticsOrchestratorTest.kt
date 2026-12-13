package com.pixelpatcher.core.diagnostics

import com.pixelpatcher.core.privilege.CommandOutput
import com.pixelpatcher.core.privilege.FakePrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.telephony.FakeTelephonyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveDiagnosticsOrchestratorTest {

    private val sampleIsub = """
        Active subscriptions:
          [SubscriptionInfoInternal: id=2 iccId=897010000[****] simSlotIndex=0 isEmbedded=0 displayName=MegaFon carrierName=MegaFon mcc=250 mnc=02 isEnhanced4GModeEnabled=1 isWifiCallingEnabled=1 wifiCallingMode=CELLULAR_PREFERRED isVoImsOptInEnabled=1]
    """.trimIndent()

    private val samplePhoneBound = """
        [ImsServiceController: componentName=ComponentInfo{com.shannon.imsservice/com.shannon.imsservice.ShannonImsService}, features=[{s=0, f=MMTEL}], isBound=true, slotToSubIdMap={0=2}]
        CallbackWrapper={subId=2, feature=MMTEL, reason=READY, pkg=com.android.phone}
    """.trimIndent()

    private val sampleCarrierConfigEnabled = """
        Default Values from CarrierConfigManager :
                carrier_volte_available_bool = false
        mConfigFromDefaultApp :
                carrier_volte_available_bool = true
                carrier_wfc_ims_available_bool = true
                carrier_cross_sim_ims_available_bool = true
        mOverrideConfigs : null
    """.trimIndent()

    private val wifiConnectedConnectivityDump = """
        NetworkAgentInfo{network{104} handle{446676598797} ni{WIFI CONNECTED extra: } lp{InterfaceName: wlan0} nc{[ Transports: WIFI Capabilities: INTERNET&VALIDATED ]}}
    """.trimIndent()

    private val wifiDisconnectedConnectivityDump = """
        NetworkAgentInfo{network{105} handle{450971566093} ni{MOBILE[LTE] CONNECTED extra: internet} lp{InterfaceName: rmnet1} nc{[ Transports: CELLULAR Capabilities: INTERNET&VALIDATED ]}}
    """.trimIndent()

    private val registryIwlanConnected = """
        Phone Id=0
          mServiceState={mVoiceRegState=0(IN_SERVICE), mDataRegState=0(IN_SERVICE), getRilDataRadioTechnology=18(IWLAN), LteVopsSupportInfo : mVopsSupport = 2}
          mImsCallDisconnectCause=ImsReasonInfo :: {501 : CODE_USER_TERMINATED, 16, RADIO_RELEASE_NORMAL}
          mPreciseDataConnectionStates={Pair{2 [ApnSetting] PixelPatcher IMS, 3, 25002, ims, , null, , null, null, 0, ims, IPV4V6, IPV4V6, true, 663552}= state: CONNECTED, transport: WLAN, id: 104399, netId: 2151, network type: IWLAN, APN Setting: [ApnSetting] PixelPatcher IMS, 3, 25002, ims, , null, , null, null, 0, ims, IPV4V6, IPV4V6, true, 663552, link properties: {InterfaceName: ipsec15709 LinkAddresses: [ 198.51.100.7/28 ]}, fail cause: NONE(0x0)}
    """.trimIndent()

    private val registryWwanConnected = """
        Phone Id=0
          mServiceState={mVoiceRegState=0(IN_SERVICE), mDataRegState=0(IN_SERVICE), getRilDataRadioTechnology=14(LTE), LteVopsSupportInfo : mVopsSupport = 2}
          mImsCallDisconnectCause=ImsReasonInfo :: {0 : CODE_UNSPECIFIED, 0, null}
          mPreciseDataConnectionStates={Pair{2 [ApnSetting] Megafon IMS, 3, 25002, ims, , null, , null, null, 0, ims, IPV4V6, IPV4V6, true, 663552}= state: CONNECTED, transport: WWAN, id: 3, netId: 131, network type: LTE, APN Setting: [ApnSetting] Megafon IMS, 3, 25002, ims, , null, , null, null, 0, ims, IPV4V6, IPV4V6, true, 663552, link properties: {InterfaceName: rmnet2 LinkAddresses: [ 10.42.8.15/32 ]}, fail cause: NONE(0x0)}
    """.trimIndent()

    private val registryNoImsPdn = """
        Phone Id=0
          mServiceState={mVoiceRegState=0(IN_SERVICE), mDataRegState=0(IN_SERVICE), getRilDataRadioTechnology=14(LTE), LteVopsSupportInfo : mVopsSupport = 2}
          mImsCallDisconnectCause=ImsReasonInfo :: {0 : CODE_UNSPECIFIED, 0, null}
          mPreciseDataConnectionStates={}
    """.trimIndent()

    @Test
    fun `two-phase OK and OK restores original WFC settings masks PII and never disables Wi-Fi`() = runTest {
        val commands = mutableListOf<String>()
        val subPropCalls = mutableListOf<Triple<Int, String, String>>()
        var wfcEnabled = "1"

        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub
                    "carrier_config" -> sampleCarrierConfigEnabled
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiConnectedConnectivityDump
                    "telephony.registry" -> if (wfcEnabled == "1") registryIwlanConnected else registryWwanConnected
                    else -> ""
                }
            },
            radioSinceProvider = { _, _ ->
                if (wfcEnabled == "1") {
                    """
                    12-13 11:00:01.000 2687 2687 D Phone-0 : isImsRegistered =true
                    12-13 11:00:01.005 2687 2687 D Phone-0 : getImsRegistrationTechnology =1
                    12-13 11:00:01.010 2687 2687 I ShannonIms: SIP/2.0 200 OK; imei=358240051111110; sip:+79161234567@ims.mnc002.mcc250.3gppnetwork.org ip=10.42.8.15
                    """.trimIndent()
                } else {
                    """
                    12-13 11:00:06.000 2687 2687 D Phone-0 : isImsRegistered =true
                    12-13 11:00:06.005 2687 2687 D Phone-0 : getImsRegistrationTechnology =0
                    12-13 11:00:06.010 2687 2687 I ShannonIms: SIP/2.0 200 OK
                    """.trimIndent()
                }
            },
            onShell = { cmd ->
                commands.add(cmd)
                if (cmd.startsWith("date ")) "12-13_11:00:00.000" else "ok"
            },
            onSetSubProp = { subId, key, value ->
                subPropCalls.add(Triple(subId, key, value))
                if (key == "wfc_ims_enabled") wfcEnabled = value
            }
        )

        val orchestrator = createFastOrchestrator(bridge)
        val report = orchestrator.runLiveTest(subId = 2, includeAirplaneCycle = true).last().finalReport
        assertNotNull(report)
        assertEquals(VerdictSeverity.OK, report!!.verdict.severity)
        assertEquals(TransportTestStatus.PASSED, report.verdict.vowifiStatus)
        assertEquals(TransportTestStatus.PASSED, report.verdict.volteStatus)
        assertEquals(StageStatus.PASSED, report.stages.first { it.id == DiagnosticStageId.PHASE_A_VOWIFI }.status)
        assertEquals(StageStatus.PASSED, report.stages.first { it.id == DiagnosticStageId.PHASE_B_VOLTE }.status)

        // Airplane mode cycle ran for Phase B; Wi-Fi was NEVER toggled
        assertTrue(commands.any { it.contains("airplane-mode enable") })
        assertTrue(commands.any { it.contains("airplane-mode disable") })
        assertFalse("Must NEVER disable Wi-Fi via cmd wifi", commands.any { it.contains("set-wifi-enabled") })

        // Verify WFC properties sequence: Phase A (1, 2) -> Phase B (0) -> finally rollback (1, 1 [CELLULAR_PREFERRED])
        assertEquals(
            listOf(
                Triple(2, "wfc_ims_enabled", "1"),
                Triple(2, "wfc_ims_mode", "2"),
                Triple(2, "wfc_ims_enabled", "0"),
                Triple(2, "wfc_ims_enabled", "1"),
                Triple(2, "wfc_ims_mode", "1")
            ),
            subPropCalls
        )

        // Strict PII masking in exported report
        assertFalse(report.redactedExportText.contains("358240051111110"))
        assertFalse(report.redactedExportText.contains("+79161234567"))
        assertFalse(report.redactedExportText.contains("10.42.8.15"))
        assertTrue(report.redactedExportText.contains("PHASE_A_VOWIFI"))
        assertTrue(report.redactedExportText.contains("PHASE_B_VOLTE"))
    }

    @Test
    fun `two-phase VoWiFi PASSED and VoLTE FAILED with USER_AUTHENTICATION maps to OPERATOR_BLOCK`() = runTest {
        var wfcEnabled = "1"
        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub
                    "carrier_config" -> sampleCarrierConfigEnabled
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiConnectedConnectivityDump
                    "telephony.registry" -> if (wfcEnabled == "1") registryIwlanConnected else registryNoImsPdn
                    else -> ""
                }
            },
            radioSinceProvider = { _, _ ->
                if (wfcEnabled == "1") {
                    """
                    12-13 11:01:00.100 2687 2687 D Phone-0 : isImsRegistered =true
                    12-13 11:01:00.105 2687 2687 D Phone-0 : getImsRegistrationTechnology =1
                    12-13 11:01:00.110 2687 2687 I ShannonIms: SIP/2.0 200 OK
                    """.trimIndent()
                } else {
                    "12-13 11:01:05.000 2687 2687 W DataNetwork: setupDataCall failed failCause=USER_AUTHENTICATION(29)"
                }
            },
            onSetSubProp = { _, key, value -> if (key == "wfc_ims_enabled") wfcEnabled = value }
        )

        val report = createFastOrchestrator(bridge)
            .runLiveTest(subId = 2, includeAirplaneCycle = false)
            .last()
            .finalReport!!

        assertEquals(VerdictSeverity.OPERATOR_BLOCK, report.verdict.severity)
        assertEquals(TransportTestStatus.PASSED, report.verdict.vowifiStatus)
        assertEquals(TransportTestStatus.FAILED, report.verdict.volteStatus)
        assertEquals("USER_AUTHENTICATION", report.verdict.dataFailCause)
        assertFalse(report.verdict.headline.contains("USER_AUTHENTICATION"))
        assertEquals(StageStatus.PASSED, report.stages.first { it.id == DiagnosticStageId.PHASE_A_VOWIFI }.status)
        assertEquals(StageStatus.FAILED, report.stages.first { it.id == DiagnosticStageId.PHASE_B_VOLTE }.status)
    }

    @Test
    fun `two-phase VoWiFi FAILED with SIP 408 ePDG and VoLTE PASSED maps to TUNNEL_OR_NETWORK_ERROR`() = runTest {
        var wfcEnabled = "1"
        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub
                    "carrier_config" -> sampleCarrierConfigEnabled
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiConnectedConnectivityDump
                    "telephony.registry" -> if (wfcEnabled == "1") registryNoImsPdn else registryWwanConnected
                    else -> ""
                }
            },
            radioSinceProvider = { _, _ ->
                if (wfcEnabled == "1") {
                    """
                    12-13 11:02:00.100 2687 2687 E IwlanDataService: IKEv2 tunnel timeout
                    12-13 11:02:01.100 2687 2687 E ShannonIms: SIP/2.0 408 Request Timeout
                    """.trimIndent()
                } else {
                    """
                    12-13 11:02:06.100 2687 2687 D Phone-0 : isImsRegistered =true
                    12-13 11:02:06.105 2687 2687 D Phone-0 : getImsRegistrationTechnology =0
                    12-13 11:02:06.110 2687 2687 I ShannonIms: SIP/2.0 200 OK
                    """.trimIndent()
                }
            },
            onSetSubProp = { _, key, value -> if (key == "wfc_ims_enabled") wfcEnabled = value }
        )

        val report = createFastOrchestrator(bridge)
            .runLiveTest(subId = 2, includeAirplaneCycle = false)
            .last()
            .finalReport!!

        assertEquals(VerdictSeverity.TUNNEL_OR_NETWORK_ERROR, report.verdict.severity)
        assertEquals(TransportTestStatus.FAILED, report.verdict.vowifiStatus)
        assertEquals(TransportTestStatus.PASSED, report.verdict.volteStatus)
        assertEquals(408, report.verdict.sipCode)
        assertEquals(StageStatus.FAILED, report.stages.first { it.id == DiagnosticStageId.PHASE_A_VOWIFI }.status)
        assertEquals(StageStatus.PASSED, report.stages.first { it.id == DiagnosticStageId.PHASE_B_VOLTE }.status)
    }

    @Test
    fun `two-phase skips Phase A when Wi-Fi is disconnected and passes VoLTE`() = runTest {
        val subPropCalls = mutableListOf<Triple<Int, String, String>>()
        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub
                    "carrier_config" -> sampleCarrierConfigEnabled
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiDisconnectedConnectivityDump
                    "wifi" -> "Wi-Fi is disabled"
                    "telephony.registry" -> registryWwanConnected
                    else -> ""
                }
            },
            radioSinceProvider = { _, _ ->
                """
                12-13 11:03:00.000 2687 2687 D Phone-0 : isImsRegistered =true
                12-13 11:03:00.005 2687 2687 D Phone-0 : getImsRegistrationTechnology =0
                12-13 11:03:00.010 2687 2687 I ShannonIms: SIP/2.0 200 OK
                """.trimIndent()
            },
            onSetSubProp = { s, k, v -> subPropCalls.add(Triple(s, k, v)) }
        )

        val report = createFastOrchestrator(bridge)
            .runLiveTest(subId = 2, includeAirplaneCycle = false)
            .last()
            .finalReport!!

        assertEquals(VerdictSeverity.OK, report.verdict.severity)
        assertEquals(TransportTestStatus.SKIPPED, report.verdict.vowifiStatus)
        assertEquals(TransportTestStatus.PASSED, report.verdict.volteStatus)
        assertEquals(StageStatus.SKIPPED, report.stages.first { it.id == DiagnosticStageId.PHASE_A_VOWIFI }.status)
        assertEquals(StageStatus.PASSED, report.stages.first { it.id == DiagnosticStageId.PHASE_B_VOLTE }.status)
        assertTrue("No WFC properties should be mutated when Wi-Fi is off", subPropCalls.isEmpty())
    }

    @Test
    fun `inter-phase buffer isolation prevents Phase A teardown CODE_USER_TERMINATED and LOST_CONNECTION from polluting Phase B`() = runTest {
        var clockTick = 0
        var wfcEnabled = "1"
        val capturedCutoffs = mutableListOf<String>()

        // Dynamic ring buffer simulating real chronological logcat -b radio:
        // Phase A emits IWLAN OK at 11:00:01; disabling WFC emits teardown errors at 11:00:02;
        // Phase B (after cutoff 11:00:05) emits clean WWAN registration at 11:00:06.
        val radioRingBuffer = mutableListOf(
            "12-13 11:00:01.100 2687 2687 D Phone-0 : isImsRegistered =true",
            "12-13 11:00:01.105 2687 2687 D Phone-0 : getImsRegistrationTechnology =1",
            "12-13 11:00:01.110 2687 2687 I ShannonIms: SIP/2.0 200 OK"
        )

        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub
                    "carrier_config" -> sampleCarrierConfigEnabled
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiConnectedConnectivityDump
                    "telephony.registry" -> if (wfcEnabled == "1") registryIwlanConnected else registryWwanConnected
                    else -> ""
                }
            },
            radioSinceProvider = { sinceTs, _ ->
                capturedCutoffs.add(sinceTs)
                // Simulate real `logcat -b radio -T "<sinceTs>"` filtering lines >= sinceTs
                radioRingBuffer
                    .filter { line -> line.take(18) >= sinceTs }
                    .joinToString("\n")
            },
            onShell = { cmd ->
                if (cmd.startsWith("date ")) {
                    clockTick++
                    // First call = phaseAStart (11:00:00.000), second call = phaseBStart AFTER teardown (11:00:05.000)
                    if (clockTick == 1) {
                        "12-13_11:00:00.000"
                    } else {
                        // Phase B cellular events occur after phaseBStart cutoff
                        radioRingBuffer.addAll(
                            listOf(
                                "12-13 11:00:06.100 2687 2687 D Phone-0 : isImsRegistered =true",
                                "12-13 11:00:06.105 2687 2687 D Phone-0 : getImsRegistrationTechnology =0",
                                "12-13 11:00:06.110 2687 2687 I ShannonIms: SIP/2.0 200 OK"
                            )
                        )
                        "12-13_11:00:05.000"
                    }
                } else {
                    "ok"
                }
            },
            onSetSubProp = { _, key, value ->
                if (key == "wfc_ims_enabled") {
                    wfcEnabled = value
                    if (value == "0") {
                        // Graceful IWLAN teardown emits CODE_USER_TERMINATED + LOST_CONNECTION BEFORE phaseBStart
                        radioRingBuffer.addAll(
                            listOf(
                                "12-13 11:00:02.500 2687 2687 W ImsPhone: ImsReasonInfo :: {501 : CODE_USER_TERMINATED, 16, RADIO_RELEASE_NORMAL}",
                                "12-13 11:00:02.600 2687 2687 W DataNetwork: IWLAN teardown failCause=LOST_CONNECTION(65540)"
                            )
                        )
                    }
                }
            }
        )

        val report = createFastOrchestrator(bridge)
            .runLiveTest(subId = 2, includeAirplaneCycle = false)
            .last()
            .finalReport!!

        assertEquals(listOf("12-13 11:00:00.000", "12-13 11:00:05.000"), capturedCutoffs)
        assertEquals(VerdictSeverity.OK, report.verdict.severity)
        assertEquals(TransportTestStatus.PASSED, report.verdict.vowifiStatus)
        assertEquals(TransportTestStatus.PASSED, report.verdict.volteStatus)
        // Phase B details MUST NOT contain LOST_CONNECTION or CODE_USER_TERMINATED from Phase A teardown
        val phaseBStage = report.stages.first { it.id == DiagnosticStageId.PHASE_B_VOLTE }
        assertFalse(phaseBStage.details.any { it.contains("LOST_CONNECTION") })
        assertFalse(phaseBStage.details.any { it.contains("CODE_USER_TERMINATED") })
    }

    @Test
    fun `finally block restores original wfc_ims_enabled and wfc_ims_mode on CancellationException`() = runTest {
        val subPropCalls = mutableListOf<Triple<Int, String, String>>()
        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub // original: wfc_ims_enabled=1, wfc_ims_mode=1 (CELLULAR_PREFERRED)
                    "carrier_config" -> sampleCarrierConfigEnabled
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiConnectedConnectivityDump
                    "telephony.registry" -> registryNoImsPdn
                    else -> ""
                }
            },
            radioSinceProvider = { _, _ ->
                delay(5_000L) // Suspend during Phase A so caller can cancel mid-flight
                ""
            },
            onSetSubProp = { subId, key, value ->
                subPropCalls.add(Triple(subId, key, value))
            }
        )

        val orchestrator = LiveDiagnosticsOrchestrator(
            privilegeBridge = bridge,
            telephonyRepository = FakeTelephonyRepository(bridge),
            airplaneCycleDelayMs = 0L,
            phaseAPollTimeoutMs = 10_000L,
            phaseBPollTimeoutMs = 10_000L,
            pollIntervalMs = 1_000L,
            interPhaseTeardownDelayMs = 1_000L
        )

        var sawCancellation = false
        val job = launch {
            try {
                orchestrator.runLiveTest(subId = 2, includeAirplaneCycle = false).collect()
            } catch (_: CancellationException) {
                sawCancellation = true
            }
        }

        // Advance until Phase A has mutated WFC properties and is suspended in captureRadioLogSince
        delay(500L)
        job.cancel()
        job.join()

        assertTrue("Expected coroutine cancellation to propagate cleanly", sawCancellation)
        assertTrue(subPropCalls.size >= 4)
        // Final two calls MUST restore original wfc_ims_enabled=1 and wfc_ims_mode=1
        assertEquals(
            listOf(
                Triple(2, "wfc_ims_enabled", "1"),
                Triple(2, "wfc_ims_mode", "1")
            ),
            subPropCalls.takeLast(2)
        )
    }

    @Test
    fun `finally block restores original wfc_ims_enabled and wfc_ims_mode when IPC throws mid-test`() = runTest {
        val subPropCalls = mutableListOf<Triple<Int, String, String>>()
        var wfcEnabled = "1"
        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub // original: wfc_ims_enabled=1, wfc_ims_mode=1
                    "carrier_config" -> sampleCarrierConfigEnabled
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiConnectedConnectivityDump
                    "telephony.registry" -> {
                        if (wfcEnabled == "0") {
                            throw IllegalStateException("DeadObjectException: binder died in Phase B")
                        }
                        registryIwlanConnected
                    }
                    else -> ""
                }
            },
            radioSinceProvider = { _, _ ->
                "12-13 11:00:01.000 2687 2687 D Phone-0 : isImsRegistered =true\n12-13 11:00:01.005 2687 2687 D Phone-0 : getImsRegistrationTechnology =1"
            },
            onSetSubProp = { subId, key, value ->
                subPropCalls.add(Triple(subId, key, value))
                if (key == "wfc_ims_enabled") wfcEnabled = value
            }
        )

        val report = createFastOrchestrator(bridge)
            .runLiveTest(subId = 2, includeAirplaneCycle = false)
            .last()
            .finalReport

        assertNotNull(report)
        assertEquals(StageStatus.FAILED, report!!.stages.first { it.id == DiagnosticStageId.PHASE_B_VOLTE }.status)
        assertEquals(
            listOf(
                Triple(2, "wfc_ims_enabled", "1"),
                Triple(2, "wfc_ims_mode", "1")
            ),
            subPropCalls.takeLast(2)
        )
    }

    @Test
    fun `active IWLAN IMS PDN CONNECTED with fail NONE overrides stale LOST_CONNECTION in radio log`() = runTest {
        var wfcEnabled = "1"
        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub
                    "carrier_config" -> sampleCarrierConfigEnabled
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiConnectedConnectivityDump
                    "telephony.registry" -> if (wfcEnabled == "1") registryIwlanConnected else registryWwanConnected
                    else -> ""
                }
            },
            radioSinceProvider = { _, _ ->
                if (wfcEnabled == "1") {
                    """
                    12-13 09:50:11.100  2687  2687 W DataNetwork: old handoff disconnect failCause=LOST_CONNECTION(65540)
                    12-13 10:35:00.200  2687  2687 D Phone-0 : isImsRegistered =true
                    12-13 10:35:00.205  2687  2687 D Phone-0 : getImsRegistrationTechnology =1
                    12-13 10:35:00.210  2687  2687 I ShannonIms: SIP/2.0 200 OK
                    """.trimIndent()
                } else {
                    """
                    12-13 10:35:10.100  2687  2687 W DataNetwork: transient failCause=LOST_CONNECTION(65540)
                    12-13 10:35:11.200  2687  2687 D Phone-0 : isImsRegistered =true
                    12-13 10:35:11.205  2687  2687 D Phone-0 : getImsRegistrationTechnology =0
                    12-13 10:35:11.210  2687  2687 I ShannonIms: SIP/2.0 200 OK
                    """.trimIndent()
                }
            },
            onSetSubProp = { _, key, value -> if (key == "wfc_ims_enabled") wfcEnabled = value }
        )

        val report = createFastOrchestrator(bridge)
            .runLiveTest(subId = 2, includeAirplaneCycle = false)
            .last()
            .finalReport!!

        val phaseA = report.stages.first { it.id == DiagnosticStageId.PHASE_A_VOWIFI }
        val phaseB = report.stages.first { it.id == DiagnosticStageId.PHASE_B_VOLTE }
        assertEquals(StageStatus.PASSED, phaseA.status)
        assertEquals(StageStatus.PASSED, phaseB.status)
        assertTrue(phaseA.details.any { it.contains("Historical", ignoreCase = true) && it.contains("LOST_CONNECTION") })
        assertTrue(phaseB.details.any { it.contains("Historical", ignoreCase = true) && it.contains("LOST_CONNECTION") })
        assertEquals(VerdictSeverity.OK, report.verdict.severity)
    }

    @Test
    fun `already-registered VoWiFi detected via TelephonyDebugService when phase radio buffer is quiet`() = runTest {
        var wfcEnabled = "1"
        val debugServiceDump = """
              mPhoneId=0
                mMmTelCapabilities=MmTel Capabilities - [Voice: true Video: false UT: true SMS: true]
                mImsMmTelRegistrationState = 2
                2026-12-13T07:22:09.057058 - handleImsRegistered: onImsMmTelConnected imsTransportType=WLAN
        """.trimIndent()

        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub
                    "carrier_config" -> sampleCarrierConfigEnabled
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiConnectedConnectivityDump
                    "activity" -> debugServiceDump
                    "telephony.registry" -> if (wfcEnabled == "1") registryIwlanConnected else registryNoImsPdn
                    else -> ""
                }
            },
            radioSinceProvider = { _, _ ->
                // Empty for Phase A (already registered prior to cutoff!), USER_AUTHENTICATION in Phase B
                if (wfcEnabled == "1") "" else "12-13 11:05:00.000 2687 2687 W DataNetwork: failCause=USER_AUTHENTICATION(29)"
            },
            onSetSubProp = { _, key, value -> if (key == "wfc_ims_enabled") wfcEnabled = value }
        )

        val report = createFastOrchestrator(bridge)
            .runLiveTest(subId = 2, includeAirplaneCycle = false)
            .last()
            .finalReport!!

        assertEquals(StageStatus.PASSED, report.stages.first { it.id == DiagnosticStageId.PHASE_A_VOWIFI }.status)
        assertEquals(StageStatus.FAILED, report.stages.first { it.id == DiagnosticStageId.PHASE_B_VOLTE }.status)
        assertEquals(VerdictSeverity.OPERATOR_BLOCK, report.verdict.severity)
        assertEquals("USER_AUTHENTICATION", report.verdict.dataFailCause)
    }

    @Test
    fun `unpatched CarrierConfig returns CONFIG_ISSUE and disconnected bridge returns INCOMPLETE`() = runTest {
        val restrictedCc = """
            Default Values from CarrierConfigManager :
                    carrier_volte_available_bool = false
                    carrier_wfc_ims_available_bool = false
            mConfigFromDefaultApp :
                    carrier_volte_available_bool = false
            mOverrideConfigs : null
        """.trimIndent()
        val bridge = createDynamicBridge(
            dumpsysProvider = { service, _ ->
                when (service) {
                    "isub" -> sampleIsub
                    "carrier_config" -> restrictedCc
                    "phone" -> samplePhoneBound
                    "connectivity" -> wifiDisconnectedConnectivityDump
                    "telephony.registry" -> registryNoImsPdn
                    else -> ""
                }
            },
            radioSinceProvider = { _, _ -> "12-13 11:06:00.000 2687 2687 D Phone-0 : isImsRegistered =false" }
        )
        val orchestrator = createFastOrchestrator(bridge)

        val restrictedReport = orchestrator.runLiveTest(subId = 2, includeAirplaneCycle = false).last().finalReport!!
        assertEquals(VerdictSeverity.CONFIG_ISSUE, restrictedReport.verdict.severity)

        bridge.disconnect()
        val disconnectedReport = orchestrator.runLiveTest(subId = 2, includeAirplaneCycle = false).last().finalReport!!
        assertEquals(VerdictSeverity.INCOMPLETE, disconnectedReport.verdict.severity)
    }

    @Test
    fun `catastrophic IPC errors across all stages return INCOMPLETE report instead of crashing`() = runTest {
        val base = FakePrivilegeBridge(PrivilegeBackend.SHIZUKU)
        val brokenBridge = object : PrivilegeBridge by base {
            override suspend fun readDumpsys(
                service: String,
                args: List<String>,
                timeoutMs: Long
            ): Result<String> = throw AssertionError("Simulated IPC binder failure for imei=358240051111110")

            override suspend fun captureRadioLog(durationMs: Long, maxLines: Int): Result<String> =
                throw AssertionError("Simulated radio pipe failure")

            override suspend fun captureRadioLogSince(sinceTimestamp: String, maxLines: Int): Result<String> =
                throw AssertionError("Simulated radio pipe failure")
        }

        val report = createFastOrchestrator(brokenBridge)
            .runLiveTest(subId = 2, includeAirplaneCycle = false)
            .last()
            .finalReport

        assertNotNull(report)
        assertEquals(VerdictSeverity.INCOMPLETE, report!!.verdict.severity)
        assertFalse(report.redactedExportText.contains("358240051111110"))
    }

    private fun createFastOrchestrator(bridge: PrivilegeBridge) = LiveDiagnosticsOrchestrator(
        privilegeBridge = bridge,
        telephonyRepository = FakeTelephonyRepository(bridge),
        airplaneCycleDelayMs = 0L,
        phaseAPollTimeoutMs = 0L,
        phaseBPollTimeoutMs = 0L,
        pollIntervalMs = 0L,
        interPhaseTeardownDelayMs = 0L
    )

    private fun createDynamicBridge(
        dumpsysProvider: suspend (String, List<String>) -> String,
        radioSinceProvider: suspend (String, Int) -> String,
        onShell: (String) -> String = { if (it.startsWith("date ")) "12-13_11:00:00.000" else "ok" },
        onSetSubProp: (Int, String, String) -> Unit = { _, _, _ -> }
    ): PrivilegeBridge {
        val base = FakePrivilegeBridge(PrivilegeBackend.SHIZUKU)
        return object : PrivilegeBridge by base {
            override suspend fun readDumpsys(
                service: String,
                args: List<String>,
                timeoutMs: Long
            ): Result<String> = Result.success(dumpsysProvider(service, args))

            override suspend fun captureRadioLog(durationMs: Long, maxLines: Int): Result<String> =
                Result.success(radioSinceProvider("", maxLines))

            override suspend fun captureRadioLogSince(sinceTimestamp: String, maxLines: Int): Result<String> =
                Result.success(radioSinceProvider(sinceTimestamp, maxLines))

            override suspend fun executeShell(command: String, timeoutMs: Long): Result<CommandOutput> =
                Result.success(CommandOutput(0, onShell(command), "", 5L))

            override suspend fun setSubscriptionProperty(
                subId: Int,
                propKey: String,
                propValue: String
            ): Result<CommandOutput> {
                onSetSubProp(subId, propKey, propValue)
                return Result.success(CommandOutput(0, "OK:$propKey=$propValue", "", 5L))
            }
        }
    }
}
