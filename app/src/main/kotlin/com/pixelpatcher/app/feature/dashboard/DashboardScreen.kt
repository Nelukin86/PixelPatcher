package com.pixelpatcher.app.feature.dashboard

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelpatcher.app.R
import com.pixelpatcher.app.watchdog.WatchdogBannerState
import com.pixelpatcher.core.designsystem.components.ExpressiveProgressCard
import com.pixelpatcher.core.designsystem.components.PatchActionSplitButton
import com.pixelpatcher.core.designsystem.components.SegmentedListItem
import com.pixelpatcher.core.designsystem.components.SegmentedSection
import com.pixelpatcher.core.designsystem.components.SimSelectorButtonGroup
import com.pixelpatcher.core.designsystem.components.SimSelectorOption
import com.pixelpatcher.core.designsystem.components.SplitActionOption
import com.pixelpatcher.core.designsystem.components.StatusPill
import com.pixelpatcher.core.designsystem.components.StatusTone
import com.pixelpatcher.core.designsystem.icons.PixelIcons
import com.pixelpatcher.core.designsystem.theme.PixelCodeTextStyle
import com.pixelpatcher.core.designsystem.theme.PixelTheme
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.telephony.ImsRegistrationState
import com.pixelpatcher.core.telephony.PatchOperationMode
import com.pixelpatcher.core.telephony.SimSlotInfo
import com.pixelpatcher.core.telephony.SipUserAgentProfile
import com.pixelpatcher.core.telephony.watchdog.WatchdogDecision

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    onOpenLiveTest: () -> Unit,
    onOpenCarrierConfigEditor: (Int) -> Unit,
    onOpenRadioLogViewer: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DashboardEffect.ShowMessage -> onShowSnackbar(effect.message)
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
        // Header + Privilege Status pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = stringResource(R.string.dashboard_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val isReady = state.privilegeStatus is PrivilegeStatus.Ready
                StatusPill(
                    label = if (isReady) {
                        stringResource(R.string.bridge_connected_short)
                    } else {
                        stringResource(R.string.bridge_disconnected_short)
                    },
                    tone = if (isReady) StatusTone.SUCCESS else StatusTone.WARNING,
                    icon = if (isReady) PixelIcons.Shield else PixelIcons.Warning
                )
            }
        }

        // Watchdog Reboot / OTA Alert Banner
        if (state.watchdogBanner.decision !is WatchdogDecision.NoAction ||
            state.watchdogBanner.autoRestoredCount > 0
        ) {
            item {
                WatchdogBannerCard(
                    banner = state.watchdogBanner,
                    isBusy = state.isBusy,
                    onRestore = { viewModel.onIntent(DashboardIntent.RestoreWatchdogPatches) },
                    onDismiss = { viewModel.onIntent(DashboardIntent.DismissWatchdogBanner) }
                )
            }
        }

        // Connected ButtonGroup SIM Switcher (SIM 1 pSIM / SIM 2 eSIM)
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
                onSelect = { viewModel.onIntent(DashboardIntent.SelectSim(it)) }
            )
        }

        // Empty / Bridge-disconnected state card
        if (state.selectedSim == null) {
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
                        Icon(
                            imageVector = PixelIcons.SimCard,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = stringResource(R.string.dashboard_no_sim_title),
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = stringResource(R.string.dashboard_no_sim_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = { viewModel.onIntent(DashboardIntent.RefreshOrConnect) },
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

        // Hero Status Card (Honest Status)
        state.selectedSim?.let { sim ->
            item {
                SimHeroStatusCard(
                    sim = sim,
                    onOpenLiveTest = onOpenLiveTest
                )
            }

            // Progress banner (LoadingIndicator + LinearWavyProgressIndicator)
            item {
                val progress = state.activeProgress
                ExpressiveProgressCard(
                    visible = state.isBusy && progress != null,
                    title = progress?.stepTitle.orEmpty(),
                    subtitle = progress?.stepDetail.orEmpty(),
                    progress = progress?.fraction
                )
            }

            // Primary SplitButtonLayout ("Настроить связь" + dropdown)
            item {
                PatchActionSplitButton(
                    primaryLabel = if (sim.isNativelySupported) {
                        stringResource(R.string.dashboard_action_verify_or_enhance)
                    } else if (sim.isPatched) {
                        stringResource(R.string.dashboard_action_reapply_preset)
                    } else {
                        stringResource(R.string.dashboard_action_one_tap)
                    },
                    primaryIcon = PixelIcons.AutoFix,
                    onPrimaryClick = {
                        viewModel.onIntent(DashboardIntent.RunPatch(PatchOperationMode.FULL_ONE_TAP))
                    },
                    moreOptionsContentDescription = stringResource(R.string.cd_more_patch_options),
                    enabled = !state.isBusy,
                    dropdownOptions = listOf(
                        SplitActionOption(
                            label = stringResource(R.string.dashboard_menu_ims_only),
                            icon = PixelIcons.SignalCellular,
                            onClick = {
                                viewModel.onIntent(DashboardIntent.RunPatch(PatchOperationMode.IMS_ONLY))
                            }
                        ),
                        SplitActionOption(
                            label = stringResource(R.string.dashboard_menu_apn_only),
                            icon = PixelIcons.Apn,
                            onClick = {
                                viewModel.onIntent(DashboardIntent.RunPatch(PatchOperationMode.APN_ONLY))
                            }
                        ),
                        SplitActionOption(
                            label = stringResource(R.string.dashboard_menu_soft_restart),
                            icon = PixelIcons.Refresh,
                            onClick = {
                                viewModel.onIntent(DashboardIntent.SoftRestartIms)
                            }
                        ),
                        SplitActionOption(
                            label = stringResource(R.string.dashboard_menu_reset_stock),
                            icon = PixelIcons.Restore,
                            isDestructive = true,
                            onClick = {
                                viewModel.onIntent(DashboardIntent.RunPatch(PatchOperationMode.RESET_TO_STOCK))
                            }
                        )
                    )
                )
            }

            // Grouped IMS Feature Switches (Android 16/17 Settings expressive style)
            item {
                SegmentedSection(
                    title = stringResource(R.string.dashboard_features_section),
                    trailingHeader = {
                        sim.activePresetName?.let { preset ->
                            StatusPill(label = preset, tone = StatusTone.PRIMARY)
                        }
                    }
                ) {
                    val features = sim.features
                    val total = if (state.expertMode) 6 else 4

                    SegmentedListItem(
                        index = 0,
                        totalCount = total,
                        title = stringResource(R.string.feature_volte_title),
                        subtitle = stringResource(R.string.feature_volte_desc),
                        leadingIcon = PixelIcons.SignalCellular,
                        trailing = {
                            Switch(
                                checked = features.volte,
                                onCheckedChange = { checked ->
                                    viewModel.onIntent(
                                        DashboardIntent.ToggleFeature { it.copy(volte = checked) }
                                    )
                                }
                            )
                        }
                    )
                    SegmentedListItem(
                        index = 1,
                        totalCount = total,
                        title = stringResource(R.string.feature_vowifi_title),
                        subtitle = stringResource(R.string.feature_vowifi_desc),
                        leadingIcon = PixelIcons.WifiCalling,
                        leadingIconTint = MaterialTheme.colorScheme.tertiary,
                        trailing = {
                            Switch(
                                checked = features.vowifi,
                                onCheckedChange = { checked ->
                                    viewModel.onIntent(
                                        DashboardIntent.ToggleFeature {
                                            it.copy(vowifi = checked, vowifiRoaming = checked)
                                        }
                                    )
                                }
                            )
                        }
                    )
                    SegmentedListItem(
                        index = 2,
                        totalCount = total,
                        title = stringResource(R.string.feature_5g_vonr_title),
                        subtitle = stringResource(R.string.feature_5g_vonr_desc),
                        leadingIcon = PixelIcons.Bolt,
                        leadingIconTint = MaterialTheme.colorScheme.secondary,
                        trailing = {
                            Switch(
                                checked = features.nr5gSaNsa,
                                onCheckedChange = { checked ->
                                    viewModel.onIntent(
                                        DashboardIntent.ToggleFeature {
                                            it.copy(nr5gSaNsa = checked, vonr = checked)
                                        }
                                    )
                                }
                            )
                        }
                    )
                    SegmentedListItem(
                        index = 3,
                        totalCount = total,
                        title = stringResource(R.string.feature_backup_calling_title),
                        subtitle = stringResource(R.string.feature_backup_calling_desc),
                        leadingIcon = PixelIcons.SwapCalls,
                        trailing = {
                            Switch(
                                checked = features.crossSimBackupCalling,
                                onCheckedChange = { checked ->
                                    viewModel.onIntent(
                                        DashboardIntent.ToggleFeature {
                                            it.copy(crossSimBackupCalling = checked)
                                        }
                                    )
                                }
                            )
                        }
                    )

                    if (state.expertMode) {
                        SegmentedListItem(
                            index = 4,
                            totalCount = total,
                            title = stringResource(R.string.feature_evs_title),
                            subtitle = stringResource(R.string.feature_evs_desc),
                            leadingIcon = PixelIcons.HdVoice,
                            leadingIconTint = PixelTheme.semanticColors.success,
                            trailing = {
                                Switch(
                                    checked = features.evsHdVoice,
                                    onCheckedChange = { checked ->
                                        viewModel.onIntent(
                                            DashboardIntent.ToggleFeature {
                                                it.copy(evsHdVoice = checked)
                                            }
                                        )
                                    }
                                )
                            }
                        )
                        SegmentedListItem(
                            index = 5,
                            totalCount = total,
                            title = stringResource(R.string.feature_ut_xcap_title),
                            subtitle = stringResource(R.string.feature_ut_xcap_desc),
                            leadingIcon = PixelIcons.Tune,
                            trailing = {
                                Switch(
                                    checked = features.utXcap,
                                    onCheckedChange = { checked ->
                                        viewModel.onIntent(
                                            DashboardIntent.ToggleFeature {
                                                it.copy(utXcap = checked)
                                            }
                                        )
                                    }
                                )
                            }
                        )
                    }
                }
            }

            // Expert Mode: SIP User-Agent Spoofing & Active CarrierConfig Override Keys
            item {
                AnimatedVisibility(visible = state.expertMode) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        SegmentedSection(title = stringResource(R.string.dashboard_expert_section)) {
                            SegmentedListItem(
                                index = 0,
                                totalCount = 3,
                                title = stringResource(R.string.expert_sip_ua_title),
                                subtitle = stringResource(R.string.expert_sip_ua_desc),
                                leadingIcon = PixelIcons.Terminal,
                                bottomContent = {
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        SipUserAgentProfile.entries.forEachIndexed { idx, profile ->
                                            SegmentedButton(
                                                selected = sim.sipUserAgent == profile,
                                                onClick = {
                                                    viewModel.onIntent(DashboardIntent.SetSipUserAgent(profile))
                                                },
                                                shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(
                                                    index = idx,
                                                    count = SipUserAgentProfile.entries.size
                                                )
                                            ) {
                                                Text(
                                                    text = when (profile) {
                                                        SipUserAgentProfile.STOCK_PIXEL -> stringResource(R.string.sip_ua_stock)
                                                        SipUserAgentProfile.SHANNON_SAMSUNG_S26 -> stringResource(R.string.sip_ua_s26)
                                                    },
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                            SegmentedListItem(
                                index = 1,
                                totalCount = 3,
                                title = stringResource(R.string.expert_carrier_keys_title),
                                subtitle = stringResource(
                                    R.string.expert_carrier_keys_count,
                                    state.carrierConfigOverrides.size
                                ),
                                leadingIcon = PixelIcons.DeveloperMode,
                                onClick = { onOpenCarrierConfigEditor(sim.subId) },
                                trailing = { Icon(PixelIcons.ChevronRight, contentDescription = null) },
                                bottomContent = if (state.carrierConfigOverrides.isNotEmpty()) {
                                    {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                state.carrierConfigOverrides.entries.take(5).forEach { (k, v) ->
                                                    Text(
                                                        text = "$k = $v",
                                                        style = PixelCodeTextStyle,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else null
                            )
                            SegmentedListItem(
                                index = 2,
                                totalCount = 3,
                                title = stringResource(R.string.expert_radio_log_title),
                                subtitle = stringResource(R.string.expert_radio_log_entry_desc),
                                leadingIcon = PixelIcons.Diagnostics,
                                leadingIconTint = MaterialTheme.colorScheme.tertiary,
                                onClick = onOpenRadioLogViewer,
                                trailing = { Icon(PixelIcons.ChevronRight, contentDescription = null) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimHeroStatusCard(
    sim: SimSlotInfo,
    onOpenLiveTest: () -> Unit
) {
    val semantic = PixelTheme.semanticColors
    val (containerColor, contentColor, headline, explanation, badgeTone) = when {
        sim.isNativelySupported -> Quintuple(
            semantic.successContainer,
            semantic.onSuccessContainer,
            stringResource(R.string.status_native_headline),
            stringResource(R.string.status_native_desc, sim.carrierName),
            StatusTone.SUCCESS
        )
        sim.isPatched || sim.imsState == ImsRegistrationState.REGISTERED_VOLTE ||
            sim.imsState == ImsRegistrationState.REGISTERED_VOWIFI -> Quintuple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            stringResource(R.string.status_patched_headline),
            stringResource(R.string.status_patched_desc, sim.carrierName, sim.mccMnc),
            StatusTone.PRIMARY
        )
        else -> Quintuple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurface,
            stringResource(R.string.status_restricted_headline),
            stringResource(R.string.status_restricted_desc, sim.carrierName, sim.mccMnc),
            StatusTone.WARNING
        )
    }

    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${sim.carrierName} (${sim.mccMnc})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                StatusPill(
                    label = if (sim.isEsim) "eSIM • sub ${sim.subId}" else "pSIM • sub ${sim.subId}",
                    tone = badgeTone
                )
            }

            Text(
                text = headline,
                style = MaterialTheme.typography.headlineMedium
            )

            Text(
                text = explanation,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor.copy(alpha = 0.86f)
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    label = "VoLTE",
                    tone = if (sim.features.volte) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
                StatusPill(
                    label = "VoWiFi",
                    tone = if (sim.features.vowifi) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
                StatusPill(
                    label = "5G SA",
                    tone = if (sim.features.nr5gSaNsa) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
                StatusPill(
                    label = "EVS HD+",
                    tone = if (sim.features.evsHdVoice) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
            }

            Spacer(Modifier.height(2.dp))

            FilledTonalButton(
                onClick = onOpenLiveTest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(PixelIcons.Diagnostics, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.dashboard_run_live_test))
            }
        }
    }
}

@Composable
private fun WatchdogBannerCard(
    banner: WatchdogBannerState,
    isBusy: Boolean,
    onRestore: () -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = PixelTheme.semanticColors
    val isRestoredInfo = banner.decision is WatchdogDecision.NoAction && banner.autoRestoredCount > 0
    val bg = if (isRestoredInfo) semantic.successContainer else semantic.warningContainer
    val fg = if (isRestoredInfo) semantic.onSuccessContainer else semantic.onWarningContainer

    val (title, body) = when (val decision = banner.decision) {
        is WatchdogDecision.OtaDetected ->
            stringResource(R.string.watchdog_banner_ota_title) to
                stringResource(R.string.watchdog_banner_ota_body, decision.affectedSubIds.size)
        is WatchdogDecision.PatchLostAfterReboot ->
            stringResource(R.string.watchdog_banner_reboot_title) to
                stringResource(R.string.watchdog_banner_reboot_body, decision.affectedSubIds.size)
        WatchdogDecision.NoAction ->
            stringResource(R.string.watchdog_notif_restored_title) to
                stringResource(R.string.watchdog_notif_restored_body, banner.autoRestoredCount)
    }

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isRestoredInfo) PixelIcons.CheckCircle else PixelIcons.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.88f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isRestoredInfo) {
                    Button(
                        onClick = onRestore,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(PixelIcons.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.watchdog_banner_restore_action))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.watchdog_banner_dismiss),
                        color = fg
                    )
                }
            }
        }
    }
}

private data class Quintuple<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E
)
