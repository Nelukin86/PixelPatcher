package com.pixelpatcher.app.feature.diagnostics

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelpatcher.app.R
import com.pixelpatcher.core.diagnostics.DiagnosticStageId
import com.pixelpatcher.core.diagnostics.DiagnosticStageResult
import com.pixelpatcher.core.diagnostics.DiagnosticVerdict
import com.pixelpatcher.core.diagnostics.DiagnosticsEngine
import com.pixelpatcher.core.diagnostics.LiveTestPhase
import com.pixelpatcher.core.diagnostics.LiveTestReport
import com.pixelpatcher.core.diagnostics.PiiRedactor
import com.pixelpatcher.core.diagnostics.StageStatus
import com.pixelpatcher.core.diagnostics.VerdictSeverity
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.telephony.AppSettingsRepository
import com.pixelpatcher.core.telephony.SimSlotInfo
import com.pixelpatcher.core.telephony.TelephonyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DiagnosticsUiState(
    val sims: List<SimSlotInfo> = emptyList(),
    val selectedSubId: Int = 1,
    val privilegeStatus: PrivilegeStatus = PrivilegeStatus.Disconnected,
    val expertMode: Boolean = false,
    val includeAirplaneCycle: Boolean = false,
    val isRunning: Boolean = false,
    val progressFraction: Float = 0f,
    val activePhase: LiveTestPhase? = null,
    val stages: List<DiagnosticStageResult> = defaultPendingStages(),
    val report: LiveTestReport? = null,
    val expandedStageIds: Set<DiagnosticStageId> = emptySet()
) {
    val isBridgeReady: Boolean get() = privilegeStatus is PrivilegeStatus.Ready
}

sealed interface DiagnosticsIntent {
    data class SelectSim(val subId: Int) : DiagnosticsIntent
    data class ToggleAirplaneCycle(val enabled: Boolean) : DiagnosticsIntent
    data class ToggleStageExpanded(val stageId: DiagnosticStageId) : DiagnosticsIntent
    data object RunLiveTest : DiagnosticsIntent
    data object CopyRedactedReport : DiagnosticsIntent
}

sealed interface DiagnosticsEffect {
    data class CopyToClipboard(val text: String) : DiagnosticsEffect
    data class ShowMessage(val message: String) : DiagnosticsEffect
}

private fun defaultPendingStages(): List<DiagnosticStageResult> =
    DiagnosticStageId.entries.map {
        DiagnosticStageResult(
            id = it,
            status = StageStatus.PENDING,
            summary = ""
        )
    }

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val diagnosticsEngine: DiagnosticsEngine,
    private val telephonyRepository: TelephonyRepository,
    private val privilegeBridge: PrivilegeBridge,
    private val settingsRepository: AppSettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiagnosticsUiState())
    val uiState: StateFlow<DiagnosticsUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<DiagnosticsEffect>()
    val effects: SharedFlow<DiagnosticsEffect> = _effects.asSharedFlow()

    private var activeTestJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                telephonyRepository.sims,
                privilegeBridge.status,
                settingsRepository.settings
            ) { sims, privStatus, settings -> Triple(sims, privStatus, settings) }
                .collect { (sims, privStatus, settings) ->
                    _uiState.update { current ->
                        val resolvedSub = sims.firstOrNull { it.subId == current.selectedSubId }?.subId
                            ?: sims.firstOrNull()?.subId
                            ?: current.selectedSubId
                        current.copy(
                            sims = sims,
                            selectedSubId = resolvedSub,
                            privilegeStatus = privStatus,
                            expertMode = settings.expertMode
                        )
                    }
                }
        }
    }

    fun onIntent(intent: DiagnosticsIntent) {
        when (intent) {
            is DiagnosticsIntent.SelectSim -> {
                _uiState.update { it.copy(selectedSubId = intent.subId) }
            }
            is DiagnosticsIntent.ToggleAirplaneCycle -> {
                _uiState.update { it.copy(includeAirplaneCycle = intent.enabled) }
            }
            is DiagnosticsIntent.ToggleStageExpanded -> {
                _uiState.update { state ->
                    val next = if (intent.stageId in state.expandedStageIds) {
                        state.expandedStageIds - intent.stageId
                    } else {
                        state.expandedStageIds + intent.stageId
                    }
                    state.copy(expandedStageIds = next)
                }
            }
            DiagnosticsIntent.RunLiveTest -> startLiveTest()
            DiagnosticsIntent.CopyRedactedReport -> {
                val text = _uiState.value.report?.redactedExportText ?: return
                viewModelScope.launch {
                    _effects.emit(DiagnosticsEffect.CopyToClipboard(text))
                }
            }
        }
    }

    private fun startLiveTest() {
        activeTestJob?.cancel()
        val snapshot = _uiState.value
        activeTestJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunning = true,
                    progressFraction = 0.05f,
                    activePhase = LiveTestPhase.CARRIER_CONFIG,
                    report = null,
                    stages = defaultPendingStages()
                )
            }
            try {
                diagnosticsEngine.runLiveTest(
                    subId = snapshot.selectedSubId,
                    includeAirplaneCycle = snapshot.includeAirplaneCycle
                ).catch { err ->
                    if (err is CancellationException) throw err
                    handleUnexpectedLiveTestError(snapshot.selectedSubId, snapshot.includeAirplaneCycle, err)
                }.collect { progress ->
                    _uiState.update { current ->
                        current.copy(
                            isRunning = progress.finalReport == null,
                            progressFraction = progress.completedFraction,
                            activePhase = progress.activePhase,
                            stages = progress.stages,
                            report = progress.finalReport,
                            expandedStageIds = if (progress.finalReport != null) {
                                progress.stages
                                    .filter { it.status == StageStatus.FAILED || it.status == StageStatus.WARNING }
                                    .map { it.id }
                                    .toSet()
                            } else current.expandedStageIds
                        )
                    }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                handleUnexpectedLiveTestError(snapshot.selectedSubId, snapshot.includeAirplaneCycle, t)
            }
        }
    }

    private suspend fun handleUnexpectedLiveTestError(
        subId: Int,
        includeAirplaneCycle: Boolean,
        err: Throwable
    ) {
        val root = err.cause ?: err
        val safeMsg = PiiRedactor.redact("${root.javaClass.simpleName}: ${root.message.orEmpty()}").take(220)
        val failedStages = _uiState.value.stages.map { stage ->
            if (stage.status == StageStatus.RUNNING || stage.status == StageStatus.PENDING) {
                stage.copy(
                    status = StageStatus.FAILED,
                    summary = safeMsg.take(90),
                    details = listOf(safeMsg),
                    rawSnippet = safeMsg
                )
            } else {
                stage
            }
        }
        val verdict = DiagnosticVerdict(
            severity = VerdictSeverity.INCOMPLETE,
            headline = context.getString(R.string.msg_diag_error_headline),
            explanation = safeMsg,
            recommendedAction = context.getString(R.string.msg_diag_error_action)
        )
        val report = LiveTestReport(
            timestampMs = System.currentTimeMillis(),
            subId = subId,
            carrierLabel = _uiState.value.sims.firstOrNull { it.subId == subId }?.carrierName ?: "SIM $subId",
            mccMnc = _uiState.value.sims.firstOrNull { it.subId == subId }?.mccMnc ?: "unknown",
            usedAirplaneModeCycle = includeAirplaneCycle,
            stages = failedStages,
            verdict = verdict,
            redactedExportText = "PixelPatcher Live Test Error: $safeMsg"
        )
        _uiState.update { current ->
            current.copy(
                isRunning = false,
                progressFraction = 1f,
                activePhase = null,
                stages = failedStages,
                report = report,
                expandedStageIds = failedStages
                    .filter { it.status == StageStatus.FAILED }
                    .map { it.id }
                    .toSet()
            )
        }
        _effects.emit(DiagnosticsEffect.ShowMessage(safeMsg))
    }
}
