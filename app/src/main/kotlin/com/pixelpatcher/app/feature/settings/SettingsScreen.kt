package com.pixelpatcher.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelpatcher.app.R
import com.pixelpatcher.app.feature.common.SmokeTestSectionCard
import com.pixelpatcher.core.designsystem.components.SegmentedListItem
import com.pixelpatcher.core.designsystem.components.SegmentedSection
import com.pixelpatcher.core.designsystem.components.StatusPill
import com.pixelpatcher.core.designsystem.components.StatusTone
import com.pixelpatcher.core.designsystem.icons.PixelIcons
import com.pixelpatcher.core.designsystem.theme.PixelTheme
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeStatus

@Composable
fun SettingsScreen(
    onOpenOnboarding: () -> Unit,
    onOpenCarrierConfigEditor: () -> Unit,
    onOpenRadioLogViewer: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showResetDialog by remember { mutableStateOf(false) }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SettingsEffect.ShowMessage -> onShowSnackbar(effect.message)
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
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Interface & Appearance
        item {
            SegmentedSection(title = stringResource(R.string.settings_section_interface)) {
                val itemCount = if (state.settings.expertMode) 4 else 2
                SegmentedListItem(
                    index = 0,
                    totalCount = itemCount,
                    title = stringResource(R.string.settings_expert_mode_title),
                    subtitle = stringResource(R.string.settings_expert_mode_desc),
                    leadingIcon = PixelIcons.DeveloperMode,
                    trailing = {
                        Switch(
                            checked = state.settings.expertMode,
                            onCheckedChange = {
                                viewModel.onIntent(SettingsIntent.SetExpertMode(it))
                            }
                        )
                    }
                )
                SegmentedListItem(
                    index = 1,
                    totalCount = itemCount,
                    title = stringResource(R.string.settings_dynamic_color_title),
                    subtitle = stringResource(R.string.settings_dynamic_color_desc),
                    leadingIcon = PixelIcons.AutoFix,
                    leadingIconTint = MaterialTheme.colorScheme.tertiary,
                    trailing = {
                        Switch(
                            checked = state.settings.dynamicColors,
                            onCheckedChange = {
                                viewModel.onIntent(SettingsIntent.SetDynamicColors(it))
                            }
                        )
                    }
                )
                if (state.settings.expertMode) {
                    SegmentedListItem(
                        index = 2,
                        totalCount = itemCount,
                        title = stringResource(R.string.expert_cc_editor_title),
                        subtitle = stringResource(R.string.expert_cc_editor_entry_desc),
                        leadingIcon = PixelIcons.Tune,
                        onClick = onOpenCarrierConfigEditor,
                        trailing = { Icon(PixelIcons.ChevronRight, contentDescription = null) }
                    )
                    SegmentedListItem(
                        index = 3,
                        totalCount = itemCount,
                        title = stringResource(R.string.expert_radio_log_title),
                        subtitle = stringResource(R.string.expert_radio_log_entry_desc),
                        leadingIcon = PixelIcons.Terminal,
                        leadingIconTint = MaterialTheme.colorScheme.secondary,
                        onClick = onOpenRadioLogViewer,
                        trailing = { Icon(PixelIcons.ChevronRight, contentDescription = null) }
                    )
                }
            }
        }

        // Privilege Bridge
        item {
            val status = state.privilegeStatus
            val (pillLabel, pillTone) = when (status) {
                is PrivilegeStatus.Ready -> "${status.label}" to StatusTone.SUCCESS
                is PrivilegeStatus.PermissionRequired -> stringResource(R.string.privilege_perm_short) to StatusTone.WARNING
                is PrivilegeStatus.Connecting -> stringResource(R.string.stage_status_running) to StatusTone.PRIMARY
                is PrivilegeStatus.Unavailable -> stringResource(R.string.privilege_unavailable_short) to StatusTone.ERROR
                PrivilegeStatus.Disconnected -> stringResource(R.string.bridge_disconnected_short) to StatusTone.NEUTRAL
            }

            SegmentedSection(
                title = stringResource(R.string.settings_section_privilege),
                trailingHeader = {
                    StatusPill(label = pillLabel, tone = pillTone)
                }
            ) {
                SegmentedListItem(
                    index = 0,
                    totalCount = 4,
                    title = stringResource(R.string.backend_shizuku_title),
                    subtitle = stringResource(R.string.backend_shizuku_desc),
                    leadingIcon = PixelIcons.Terminal,
                    onClick = { viewModel.onIntent(SettingsIntent.SelectBackend(PrivilegeBackend.SHIZUKU)) },
                    trailing = {
                        RadioButton(
                            selected = state.activeBackend == PrivilegeBackend.SHIZUKU,
                            onClick = { viewModel.onIntent(SettingsIntent.SelectBackend(PrivilegeBackend.SHIZUKU)) }
                        )
                    }
                )
                SegmentedListItem(
                    index = 1,
                    totalCount = 4,
                    title = stringResource(R.string.backend_wireless_adb_title),
                    subtitle = stringResource(R.string.backend_wireless_adb_adapter_desc),
                    leadingIcon = PixelIcons.WirelessAdb,
                    leadingIconTint = MaterialTheme.colorScheme.secondary,
                    onClick = { viewModel.onIntent(SettingsIntent.SelectBackend(PrivilegeBackend.WIRELESS_ADB)) },
                    trailing = {
                        RadioButton(
                            selected = state.activeBackend == PrivilegeBackend.WIRELESS_ADB,
                            onClick = { viewModel.onIntent(SettingsIntent.SelectBackend(PrivilegeBackend.WIRELESS_ADB)) }
                        )
                    }
                )
                SegmentedListItem(
                    index = 2,
                    totalCount = 4,
                    title = stringResource(R.string.settings_bridge_status_title),
                    subtitle = when (status) {
                        is PrivilegeStatus.Ready -> stringResource(
                            R.string.settings_bridge_caps_summary,
                            status.uid,
                            if (status.capabilities.canDelegateShellPermissions) "OK" else "N/A",
                            if (status.capabilities.canOverrideCarrierConfig) "OK" else "N/A"
                        )
                        is PrivilegeStatus.PermissionRequired -> status.hint
                        is PrivilegeStatus.Unavailable -> status.error.message.orEmpty()
                        is PrivilegeStatus.Connecting -> stringResource(R.string.onboarding_verifying_subtitle)
                        PrivilegeStatus.Disconnected -> stringResource(R.string.settings_bridge_disconnected_hint)
                    },
                    leadingIcon = when (status) {
                        is PrivilegeStatus.Ready -> PixelIcons.CheckCircle
                        is PrivilegeStatus.PermissionRequired -> PixelIcons.Lock
                        is PrivilegeStatus.Unavailable -> PixelIcons.ErrorCircle
                        else -> PixelIcons.Refresh
                    },
                    leadingIconTint = when (status) {
                        is PrivilegeStatus.Ready -> PixelTheme.semanticColors.success
                        is PrivilegeStatus.PermissionRequired -> PixelTheme.semanticColors.warning
                        is PrivilegeStatus.Unavailable -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                    bottomContent = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (status is PrivilegeStatus.PermissionRequired) {
                                Button(
                                    onClick = { viewModel.onIntent(SettingsIntent.RequestPrivilegePermission) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(PixelIcons.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.privilege_grant_shizuku))
                                }
                            }
                            FilledTonalButton(
                                onClick = { viewModel.onIntent(SettingsIntent.ReconnectPrivilege) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(PixelIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_bridge_reconnect))
                            }
                        }
                    }
                )
                SegmentedListItem(
                    index = 3,
                    totalCount = 4,
                    title = stringResource(R.string.settings_reopen_wizard_title),
                    subtitle = stringResource(R.string.settings_reopen_wizard_desc),
                    leadingIcon = PixelIcons.Info,
                    onClick = onOpenOnboarding,
                    trailing = { Icon(PixelIcons.ChevronRight, contentDescription = null) }
                )
            }
        }

        // Live Smoke Test card
        item {
            SmokeTestSectionCard(
                report = state.smokeTestReport,
                isRunning = state.isRunningSmokeTest,
                canRun = state.privilegeStatus is PrivilegeStatus.Ready,
                onRunSmokeTest = { viewModel.onIntent(SettingsIntent.RunSmokeTest) }
            )
        }

        // Watchdog & Persistence
        item {
            SegmentedSection(title = stringResource(R.string.settings_section_watchdog)) {
                SegmentedListItem(
                    index = 0,
                    totalCount = 2,
                    title = stringResource(R.string.settings_auto_reapply_title),
                    subtitle = stringResource(R.string.settings_auto_reapply_desc),
                    leadingIcon = PixelIcons.Refresh,
                    trailing = {
                        Switch(
                            checked = state.settings.autoReapplyAfterReboot,
                            onCheckedChange = {
                                viewModel.onIntent(SettingsIntent.SetAutoReapply(it))
                            }
                        )
                    }
                )
                SegmentedListItem(
                    index = 1,
                    totalCount = 2,
                    title = stringResource(R.string.settings_soft_restart_airplane_title),
                    subtitle = stringResource(R.string.settings_soft_restart_airplane_desc),
                    leadingIcon = PixelIcons.Bolt,
                    leadingIconTint = MaterialTheme.colorScheme.secondary,
                    trailing = {
                        Switch(
                            checked = state.settings.softRestartWithAirplaneMode,
                            onCheckedChange = {
                                viewModel.onIntent(SettingsIntent.SetSoftRestartAirplane(it))
                            }
                        )
                    }
                )
            }
        }

        // Safety, Reset & Privacy
        item {
            SegmentedSection(title = stringResource(R.string.settings_section_safety)) {
                SegmentedListItem(
                    index = 0,
                    totalCount = 2,
                    title = stringResource(R.string.settings_reset_all_title),
                    subtitle = stringResource(R.string.settings_reset_all_desc),
                    leadingIcon = PixelIcons.Restore,
                    leadingIconTint = MaterialTheme.colorScheme.error,
                    onClick = { showResetDialog = true },
                    trailing = { Icon(PixelIcons.ChevronRight, contentDescription = null) }
                )
                SegmentedListItem(
                    index = 1,
                    totalCount = 2,
                    title = stringResource(R.string.settings_privacy_offline_title),
                    subtitle = stringResource(R.string.settings_privacy_offline_desc),
                    leadingIcon = PixelIcons.Shield,
                    leadingIconTint = PixelTheme.semanticColors.success
                )
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            shape = RoundedCornerShape(28.dp),
            icon = { Icon(PixelIcons.Restore, contentDescription = null) },
            title = { Text(stringResource(R.string.dialog_reset_title)) },
            text = { Text(stringResource(R.string.dialog_reset_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        viewModel.onIntent(SettingsIntent.ResetAllToStock)
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_reset),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
