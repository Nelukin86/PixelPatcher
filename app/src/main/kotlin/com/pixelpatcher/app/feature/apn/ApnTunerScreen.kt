package com.pixelpatcher.app.feature.apn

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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelpatcher.app.R
import com.pixelpatcher.core.designsystem.components.ExpressiveProgressCard
import com.pixelpatcher.core.designsystem.components.SegmentedListItem
import com.pixelpatcher.core.designsystem.components.SegmentedSection
import com.pixelpatcher.core.designsystem.components.SimSelectorButtonGroup
import com.pixelpatcher.core.designsystem.components.SimSelectorOption
import com.pixelpatcher.core.designsystem.components.StatusPill
import com.pixelpatcher.core.designsystem.components.StatusTone
import com.pixelpatcher.core.designsystem.icons.PixelIcons
import com.pixelpatcher.core.designsystem.theme.PixelTheme
import com.pixelpatcher.core.telephony.ApnAuditResult
import com.pixelpatcher.core.telephony.ApnProfile
import com.pixelpatcher.core.telephony.BearerBitmask

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ApnTunerScreen(
    onShowSnackbar: (String) -> Unit,
    viewModel: ApnTunerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ApnTunerEffect.ShowMessage -> onShowSnackbar(effect.message)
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
            Column {
                Text(
                    text = stringResource(R.string.apn_title),
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = stringResource(R.string.apn_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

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
                onSelect = { viewModel.onIntent(ApnTunerIntent.SelectSim(it)) }
            )
        }

        if (state.audit == null) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(PixelIcons.Apn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        Text(
                            text = stringResource(R.string.apn_empty_title),
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = stringResource(R.string.apn_empty_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = { viewModel.onIntent(ApnTunerIntent.Refresh) },
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(PixelIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.dashboard_connect_refresh))
                        }
                    }
                }
            }
        }

        state.audit?.let { audit ->
            item {
                ApnAuditHeroCard(
                    audit = audit,
                    isBusy = state.isBusy,
                    onRepair = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.onIntent(ApnTunerIntent.RepairApns)
                    },
                    onRestoreBackup = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.onIntent(ApnTunerIntent.RestoreBackup)
                    }
                )
            }

            item {
                val progress = state.progress
                ExpressiveProgressCard(
                    visible = state.isBusy && progress != null,
                    title = progress?.stepTitle.orEmpty(),
                    subtitle = progress?.stepDetail.orEmpty(),
                    progress = progress?.fraction
                )
            }

            item {
                SegmentedSection(
                    title = stringResource(R.string.apn_list_section),
                    trailingHeader = {
                        if (state.expertMode) {
                            StatusPill(
                                label = stringResource(R.string.apn_tap_to_edit),
                                tone = StatusTone.PRIMARY,
                                icon = PixelIcons.Edit
                            )
                        }
                    }
                ) {
                    audit.apns.forEachIndexed { index, apn ->
                        SegmentedListItem(
                            index = index,
                            totalCount = audit.apns.size,
                            title = apn.name,
                            subtitle = "${apn.apn} • ${apn.protocol}",
                            leadingIcon = if ("ims" in apn.types) PixelIcons.SignalCellular else PixelIcons.Apn,
                            leadingIconTint = if ("ims" in apn.types) {
                                PixelTheme.semanticColors.success
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            onClick = if (state.expertMode) {
                                { viewModel.onIntent(ApnTunerIntent.OpenEditor(apn)) }
                            } else null,
                            trailing = {
                                if (apn.readOnly) {
                                    StatusPill(
                                        label = stringResource(R.string.apn_readonly_badge),
                                        tone = StatusTone.WARNING,
                                        icon = PixelIcons.Lock
                                    )
                                } else if (state.expertMode) {
                                    Icon(PixelIcons.Edit, contentDescription = null)
                                }
                            },
                            bottomContent = {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    apn.types.forEach { type ->
                                        StatusPill(
                                            label = type.uppercase(),
                                            tone = if (type == "ims" || type == "xcap") StatusTone.PRIMARY else StatusTone.NEUTRAL
                                        )
                                    }
                                    StatusPill(
                                        label = BearerBitmask.format(apn.bearerBitmask),
                                        tone = if (apn.bearerBitmask == BearerBitmask.LTE_IWLAN_NR) {
                                            StatusTone.SUCCESS
                                        } else {
                                            StatusTone.WARNING
                                        }
                                    )
                                    if (apn.mtuV4 > 0 || apn.mtuV6 > 0) {
                                        StatusPill(
                                            label = "MTU ${apn.mtuV4}/${apn.mtuV6}",
                                            tone = StatusTone.NEUTRAL
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    state.editingApn?.let { apnToEdit ->
        ApnExpertEditorSheet(
            apn = apnToEdit,
            onDismiss = { viewModel.onIntent(ApnTunerIntent.DismissEditor) },
            onSave = { viewModel.onIntent(ApnTunerIntent.SaveApn(it)) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApnAuditHeroCard(
    audit: ApnAuditResult,
    isBusy: Boolean,
    onRepair: () -> Unit,
    onRestoreBackup: () -> Unit
) {
    val semantic = PixelTheme.semanticColors
    val (bg, fg) = if (audit.isHealthy) {
        semantic.successContainer to semantic.onSuccessContainer
    } else {
        semantic.warningContainer to semantic.onWarningContainer
    }

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (audit.isHealthy) PixelIcons.CheckCircle else PixelIcons.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = if (audit.isHealthy) {
                        stringResource(R.string.apn_audit_healthy_title)
                    } else {
                        stringResource(R.string.apn_audit_issues_title, audit.issues.size)
                    },
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    label = "IMS APN",
                    tone = if (audit.hasValidImsApn) StatusTone.SUCCESS else StatusTone.ERROR
                )
                StatusPill(
                    label = "XCAP APN",
                    tone = if (audit.hasValidXcapApn) StatusTone.SUCCESS else StatusTone.WARNING
                )
                StatusPill(
                    label = "LTE|IWLAN|NR",
                    tone = if (audit.hasRecommendedBearerMask) StatusTone.SUCCESS else StatusTone.WARNING
                )
                StatusPill(
                    label = "MTU v4/v6",
                    tone = if (audit.hasRecommendedMtu) StatusTone.SUCCESS else StatusTone.WARNING
                )
                if (audit.hasBackup) {
                    StatusPill(
                        label = stringResource(R.string.apn_backup_ready),
                        tone = StatusTone.PRIMARY,
                        icon = PixelIcons.Shield
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRepair,
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(PixelIcons.AutoFix, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.apn_repair_button),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (audit.hasBackup) {
                    FilledTonalButton(
                        onClick = onRestoreBackup,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(PixelIcons.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.apn_restore_button),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApnExpertEditorSheet(
    apn: ApnProfile,
    onDismiss: () -> Unit,
    onSave: (ApnProfile) -> Unit
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    var apnValue by remember(apn) { mutableStateOf(apn.apn) }
    var protocol by remember(apn) { mutableStateOf(apn.protocol) }
    var mtuV4Text by remember(apn) { mutableStateOf(apn.mtuV4.toString()) }
    var mtuV6Text by remember(apn) { mutableStateOf(apn.mtuV6.toString()) }
    var bearerBitmask by remember(apn) { mutableIntStateOf(apn.bearerBitmask) }
    var userEditable by remember(apn) { mutableStateOf(apn.userEditable) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.apn_editor_title, apn.name),
                style = MaterialTheme.typography.headlineSmall
            )

            OutlinedTextField(
                value = apnValue,
                onValueChange = { apnValue = it },
                label = { Text("APN") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = protocol,
                onValueChange = { protocol = it.uppercase() },
                label = { Text("Protocol (IP / IPV6 / IPV4V6)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = mtuV4Text,
                    onValueChange = { mtuV4Text = it.filter(Char::isDigit) },
                    label = { Text("mtu_v4") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = mtuV6Text,
                    onValueChange = { mtuV6Text = it.filter(Char::isDigit) },
                    label = { Text("mtu_v6") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Bearer Bitmask (${BearerBitmask.format(bearerBitmask)})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BearerCheckbox("LTE", (bearerBitmask and BearerBitmask.LTE) != 0) { checked ->
                    bearerBitmask = if (checked) bearerBitmask or BearerBitmask.LTE else bearerBitmask and BearerBitmask.LTE.inv()
                }
                BearerCheckbox("IWLAN", (bearerBitmask and BearerBitmask.IWLAN) != 0) { checked ->
                    bearerBitmask = if (checked) bearerBitmask or BearerBitmask.IWLAN else bearerBitmask and BearerBitmask.IWLAN.inv()
                }
                BearerCheckbox("NR", (bearerBitmask and BearerBitmask.NR) != 0) { checked ->
                    bearerBitmask = if (checked) bearerBitmask or BearerBitmask.NR else bearerBitmask and BearerBitmask.NR.inv()
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.apn_editor_unlock_readonly),
                    style = MaterialTheme.typography.bodyLarge
                )
                Switch(
                    checked = userEditable,
                    onCheckedChange = { userEditable = it }
                )
            }

            Button(
                onClick = {
                    onSave(
                        apn.copy(
                            apn = apnValue.trim().ifEmpty { apn.apn },
                            protocol = protocol.trim().ifEmpty { "IPV4V6" },
                            roamingProtocol = protocol.trim().ifEmpty { "IPV4V6" },
                            bearerBitmask = bearerBitmask,
                            mtuV4 = mtuV4Text.toIntOrNull() ?: 1420,
                            mtuV6 = mtuV6Text.toIntOrNull() ?: 1420,
                            userEditable = userEditable,
                            readOnly = !userEditable
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_save))
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BearerCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}
