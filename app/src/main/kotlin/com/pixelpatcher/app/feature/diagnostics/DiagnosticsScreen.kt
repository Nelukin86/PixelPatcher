package com.pixelpatcher.app.feature.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelpatcher.app.R
import com.pixelpatcher.core.designsystem.components.ExpressiveInlineSpinner
import com.pixelpatcher.core.designsystem.components.SegmentedListItem
import com.pixelpatcher.core.designsystem.components.SegmentedSection
import com.pixelpatcher.core.designsystem.components.SimSelectorButtonGroup
import com.pixelpatcher.core.designsystem.components.SimSelectorOption
import com.pixelpatcher.core.designsystem.components.StatusPill
import com.pixelpatcher.core.designsystem.components.StatusTone
import com.pixelpatcher.core.designsystem.icons.PixelIcons
import com.pixelpatcher.core.designsystem.theme.PixelCodeTextStyle
import com.pixelpatcher.core.designsystem.theme.PixelTheme
import com.pixelpatcher.core.diagnostics.DiagnosticStageId
import com.pixelpatcher.core.diagnostics.DiagnosticStageResult
import com.pixelpatcher.core.diagnostics.DiagnosticVerdict
import com.pixelpatcher.core.diagnostics.LiveTestPhase
import com.pixelpatcher.core.diagnostics.StageStatus
import com.pixelpatcher.core.diagnostics.TransportTestStatus
import com.pixelpatcher.core.diagnostics.VerdictSeverity

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiagnosticsScreen(
    onShowSnackbar: (String) -> Unit,
    viewModel: DiagnosticsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val copiedMessage = stringResource(R.string.diagnostics_report_copied)
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DiagnosticsEffect.CopyToClipboard -> {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("PixelPatcher Live Test", effect.text))
                    onShowSnackbar(copiedMessage)
                }
                is DiagnosticsEffect.ShowMessage -> onShowSnackbar(effect.message)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = 12.dp,
            bottom = 112.dp + navBarBottom
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.diagnostics_title),
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = stringResource(R.string.diagnostics_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    label = if (state.isBridgeReady) {
                        stringResource(R.string.bridge_connected_short)
                    } else {
                        stringResource(R.string.bridge_disconnected_short)
                    },
                    tone = if (state.isBridgeReady) StatusTone.SUCCESS else StatusTone.WARNING,
                    icon = if (state.isBridgeReady) PixelIcons.Shield else PixelIcons.Warning
                )
            }
        }

        // SIM Selector (when active SIMs are loaded)
        if (state.sims.isNotEmpty()) {
            item {
                SimSelectorButtonGroup(
                    options = state.sims.map { sim ->
                        SimSelectorOption(
                            id = sim.subId,
                            title = sim.displayName,
                            subtitle = "${sim.carrierName} • ${sim.mccMnc}",
                            isEsim = sim.isEsim
                        )
                    },
                    selectedId = state.selectedSubId,
                    onSelect = { viewModel.onIntent(DiagnosticsIntent.SelectSim(it)) }
                )
            }
        }

        // Verdict Hero Card (visible after run)
        state.report?.let { report ->
            item {
                VerdictHeroCard(
                    verdict = report.verdict,
                    onCopyReport = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.onIntent(DiagnosticsIntent.CopyRedactedReport)
                    }
                )
            }
        }

        // Run controls + Wavy progress
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.diagnostics_airplane_cycle_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = stringResource(R.string.diagnostics_airplane_cycle_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.includeAirplaneCycle,
                            enabled = !state.isRunning,
                            onCheckedChange = {
                                viewModel.onIntent(DiagnosticsIntent.ToggleAirplaneCycle(it))
                            }
                        )
                    }

                    if (state.isRunning) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.activePhase?.let { phase ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ExpressiveInlineSpinner()
                                    Text(
                                        text = activePhaseLabel(phase),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            LinearWavyProgressIndicator(
                                progress = { state.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.onIntent(DiagnosticsIntent.RunLiveTest)
                        },
                        enabled = !state.isRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(PixelIcons.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (state.isRunning) {
                                stringResource(R.string.diagnostics_running)
                            } else if (state.report != null) {
                                stringResource(R.string.diagnostics_rerun_button)
                            } else {
                                stringResource(R.string.diagnostics_run_button)
                            }
                        )
                    }
                }
            }
        }

        // 4-layer pipeline cards
        item {
            SegmentedSection(title = stringResource(R.string.diagnostics_pipeline_section)) {
                state.stages.forEachIndexed { index, stage ->
                    val expanded = stage.id in state.expandedStageIds
                    val (title, defaultSummary) = stageLabels(stage.id)
                    val summaryText = stage.summary.ifBlank { defaultSummary }

                    SegmentedListItem(
                        index = index,
                        totalCount = state.stages.size,
                        title = "${index + 1}. $title",
                        subtitle = summaryText,
                        leadingIcon = stageIcon(stage.status),
                        leadingIconTint = stageTint(stage.status),
                        onClick = {
                            if (stage.details.isNotEmpty() || stage.rawSnippet != null) {
                                viewModel.onIntent(DiagnosticsIntent.ToggleStageExpanded(stage.id))
                            }
                        },
                        trailing = {
                            if (stage.status == StageStatus.RUNNING) {
                                ExpressiveInlineSpinner()
                            } else {
                                StatusPill(
                                    label = stageStatusLabel(stage.status),
                                    tone = stageStatusTone(stage.status)
                                )
                            }
                        },
                        bottomContent = if (expanded && (stage.details.isNotEmpty() || stage.rawSnippet != null)) {
                            {
                                StageExpandedDetails(
                                    stage = stage,
                                    showRawEvidence = state.expertMode
                                )
                            }
                        } else null
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VerdictHeroCard(
    verdict: DiagnosticVerdict,
    onCopyReport: () -> Unit
) {
    val semantic = PixelTheme.semanticColors
    val (bg, fg, icon) = when (verdict.severity) {
        VerdictSeverity.OK -> Triple(semantic.successContainer, semantic.onSuccessContainer, PixelIcons.CheckCircle)
        VerdictSeverity.OPERATOR_BLOCK -> Triple(semantic.warningContainer, semantic.onWarningContainer, PixelIcons.Warning)
        VerdictSeverity.CONFIG_ISSUE -> Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, PixelIcons.AutoFix)
        VerdictSeverity.TUNNEL_OR_NETWORK_ERROR -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, PixelIcons.ErrorCircle)
        VerdictSeverity.INCOMPLETE -> Triple(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface, PixelIcons.Info)
    }

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
                Text(
                    text = stringResource(R.string.diagnostics_verdict_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = verdict.headline,
                style = MaterialTheme.typography.headlineMedium
            )
            if (verdict.vowifiStatus != null || verdict.volteStatus != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    verdict.vowifiStatus?.let { status ->
                        StatusPill(
                            label = transportChipLabel(
                                transportName = stringResource(R.string.verdict_transport_vowifi),
                                status = status
                            ),
                            tone = transportChipTone(status),
                            icon = PixelIcons.WifiCalling
                        )
                    }
                    verdict.volteStatus?.let { status ->
                        StatusPill(
                            label = transportChipLabel(
                                transportName = stringResource(R.string.verdict_transport_volte),
                                status = status
                            ),
                            tone = transportChipTone(status),
                            icon = PixelIcons.SignalCellular
                        )
                    }
                }
            }
            if (!verdict.dataFailCause.isNullOrBlank() || verdict.sipCode != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    verdict.dataFailCause?.takeIf { it.isNotBlank() }?.let { cause ->
                        Surface(
                            color = fg.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = cause,
                                style = PixelCodeTextStyle.copy(fontWeight = FontWeight.SemiBold),
                                color = fg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    verdict.sipCode?.let { sip ->
                        Surface(
                            color = fg.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "SIP $sip",
                                style = PixelCodeTextStyle.copy(fontWeight = FontWeight.SemiBold),
                                color = fg,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
            Text(
                text = verdict.explanation,
                style = MaterialTheme.typography.bodyMedium,
                color = fg.copy(alpha = 0.88f)
            )
            Surface(
                color = fg.copy(alpha = 0.08f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = verdict.recommendedAction,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(Modifier.height(2.dp))
            FilledTonalButton(
                onClick = onCopyReport,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(PixelIcons.Copy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.diagnostics_copy_redacted))
            }
        }
    }
}

@Composable
private fun StageExpandedDetails(
    stage: DiagnosticStageResult,
    showRawEvidence: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        stage.details.forEach { line ->
            Text(
                text = "• $line",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (showRawEvidence && !stage.rawSnippet.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stage.rawSnippet.orEmpty(),
                    style = PixelCodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun activePhaseLabel(phase: LiveTestPhase): String = when (phase) {
    LiveTestPhase.CARRIER_CONFIG -> stringResource(R.string.phase_progress_carrier_config)
    LiveTestPhase.IMS_STACK -> stringResource(R.string.phase_progress_ims_stack)
    LiveTestPhase.PHASE_A_VOWIFI -> stringResource(R.string.phase_progress_vowifi)
    LiveTestPhase.PHASE_B_VOLTE -> stringResource(R.string.phase_progress_volte)
    LiveTestPhase.RESTORING_SETTINGS -> stringResource(R.string.phase_progress_restoring)
}

@Composable
private fun transportChipLabel(transportName: String, status: TransportTestStatus): String {
    val statusText = when (status) {
        TransportTestStatus.PASSED -> stringResource(R.string.stage_status_passed)
        TransportTestStatus.FAILED -> stringResource(R.string.stage_status_failed)
        TransportTestStatus.SKIPPED -> stringResource(R.string.stage_status_skipped)
    }
    return "$transportName: $statusText"
}

private fun transportChipTone(status: TransportTestStatus): StatusTone = when (status) {
    TransportTestStatus.PASSED -> StatusTone.SUCCESS
    TransportTestStatus.FAILED -> StatusTone.ERROR
    TransportTestStatus.SKIPPED -> StatusTone.NEUTRAL
}

@Composable
private fun stageLabels(id: DiagnosticStageId): Pair<String, String> = when (id) {
    DiagnosticStageId.CARRIER_CONFIG -> stringResource(R.string.stage_carrier_config) to stringResource(R.string.stage_carrier_config_hint)
    DiagnosticStageId.IMS_STACK -> stringResource(R.string.stage_ims_stack) to stringResource(R.string.stage_ims_stack_hint)
    DiagnosticStageId.PHASE_A_VOWIFI -> stringResource(R.string.stage_phase_a_vowifi) to stringResource(R.string.stage_phase_a_vowifi_hint)
    DiagnosticStageId.PHASE_B_VOLTE -> stringResource(R.string.stage_phase_b_volte) to stringResource(R.string.stage_phase_b_volte_hint)
}

private fun stageIcon(status: StageStatus) = when (status) {
    StageStatus.PASSED -> PixelIcons.CheckCircle
    StageStatus.WARNING -> PixelIcons.Warning
    StageStatus.FAILED -> PixelIcons.ErrorCircle
    StageStatus.RUNNING -> PixelIcons.Diagnostics
    StageStatus.PENDING -> PixelIcons.Info
    StageStatus.SKIPPED -> PixelIcons.Info
}

@Composable
private fun stageTint(status: StageStatus) = when (status) {
    StageStatus.PASSED -> PixelTheme.semanticColors.success
    StageStatus.WARNING -> PixelTheme.semanticColors.warning
    StageStatus.FAILED -> MaterialTheme.colorScheme.error
    StageStatus.RUNNING -> MaterialTheme.colorScheme.primary
    StageStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
    StageStatus.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun stageStatusLabel(status: StageStatus): String = when (status) {
    StageStatus.PENDING -> stringResource(R.string.stage_status_pending)
    StageStatus.RUNNING -> stringResource(R.string.stage_status_running)
    StageStatus.PASSED -> stringResource(R.string.stage_status_passed)
    StageStatus.WARNING -> stringResource(R.string.stage_status_warning)
    StageStatus.FAILED -> stringResource(R.string.stage_status_failed)
    StageStatus.SKIPPED -> stringResource(R.string.stage_status_skipped)
}

private fun stageStatusTone(status: StageStatus): StatusTone = when (status) {
    StageStatus.PENDING -> StatusTone.NEUTRAL
    StageStatus.RUNNING -> StatusTone.PRIMARY
    StageStatus.PASSED -> StatusTone.SUCCESS
    StageStatus.WARNING -> StatusTone.WARNING
    StageStatus.FAILED -> StatusTone.ERROR
    StageStatus.SKIPPED -> StatusTone.NEUTRAL
}
