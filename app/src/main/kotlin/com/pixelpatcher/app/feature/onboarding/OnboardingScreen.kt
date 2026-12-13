package com.pixelpatcher.app.feature.onboarding

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelpatcher.app.R
import com.pixelpatcher.app.feature.common.SmokeTestSectionCard
import com.pixelpatcher.core.designsystem.components.ExpressiveProgressCard
import com.pixelpatcher.core.designsystem.components.PixelMotionTransitions
import com.pixelpatcher.core.designsystem.components.SegmentedListItem
import com.pixelpatcher.core.designsystem.components.SegmentedSection
import com.pixelpatcher.core.designsystem.components.StatusPill
import com.pixelpatcher.core.designsystem.components.StatusTone
import com.pixelpatcher.core.designsystem.icons.PixelIcons
import com.pixelpatcher.core.designsystem.theme.PixelTheme
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeStatus

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val motionScheme = MaterialTheme.motionScheme

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                OnboardingEffect.NavigateToDashboard -> onFinished()
            }
        }
    }

    BackHandler(enabled = state.step != OnboardingStep.WELCOME) {
        viewModel.onIntent(OnboardingIntent.PreviousStep)
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    label = stringResource(
                        R.string.onboarding_step_counter,
                        state.step.index + 1,
                        OnboardingStep.entries.size
                    ),
                    tone = StatusTone.PRIMARY,
                    icon = PixelIcons.AutoFix
                )
                TextButton(
                    onClick = { viewModel.onIntent(OnboardingIntent.FinishOnboarding) }
                ) {
                    Text(stringResource(R.string.onboarding_skip))
                }
            }

            Spacer(Modifier.height(10.dp))

            LinearWavyProgressIndicator(
                progress = { (state.step.index + 1f) / OnboardingStep.entries.size.toFloat() },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(20.dp))

            AnimatedContent(
                targetState = state.step,
                transitionSpec = {
                    val forward = targetState.index >= initialState.index
                    PixelMotionTransitions.horizontalSharedAxis(motionScheme, forward)
                },
                modifier = Modifier.weight(1f),
                label = "onboardingStepTransition"
            ) { step ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (step) {
                        OnboardingStep.WELCOME -> WelcomeStepContent(state)
                        OnboardingStep.CHOOSE_ACCESS -> ChooseAccessStepContent(
                            state = state,
                            onSelectBackend = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.onIntent(OnboardingIntent.SelectBackend(it))
                            },
                            onOpenShizuku = { openShizukuApp(context) },
                            onOpenDevOptions = { openDeveloperSettings(context) },
                            onOpenSimSettings = { openNetworkSettings(context) }
                        )
                        OnboardingStep.VERIFY_READY -> VerifyReadyStepContent(
                            state = state,
                            onRequestPermission = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.onIntent(OnboardingIntent.RequestPrivilegePermission)
                            },
                            onOpenShizuku = { openShizukuApp(context) },
                            onRecheck = { viewModel.onIntent(OnboardingIntent.RunConnectionCheck) },
                            onRunSmokeTest = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.onIntent(OnboardingIntent.RunSmokeTest)
                            }
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.step != OnboardingStep.WELCOME) {
                    OutlinedButton(
                        onClick = { viewModel.onIntent(OnboardingIntent.PreviousStep) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(PixelIcons.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_back))
                    }
                }

                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (state.step == OnboardingStep.VERIFY_READY) {
                            viewModel.onIntent(OnboardingIntent.FinishOnboarding)
                        } else {
                            viewModel.onIntent(OnboardingIntent.NextStep)
                        }
                    },
                    modifier = Modifier.weight(1.4f)
                ) {
                    Text(
                        text = if (state.step == OnboardingStep.VERIFY_READY) {
                            stringResource(R.string.onboarding_finish)
                        } else {
                            stringResource(R.string.action_continue)
                        }
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(PixelIcons.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun WelcomeStepContent(state: OnboardingUiState) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(PixelIcons.SignalCellular, contentDescription = null, modifier = Modifier.size(30.dp))
                }
            }
            Text(
                text = stringResource(R.string.onboarding_welcome_title),
                style = MaterialTheme.typography.displaySmall
            )
            Text(
                text = stringResource(R.string.onboarding_welcome_body),
                style = MaterialTheme.typography.bodyLarge
            )
            StatusPill(
                label = "${state.deviceModel} • ${state.androidVersionLabel}",
                tone = StatusTone.NEUTRAL,
                icon = PixelIcons.Info,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    SegmentedSection(title = stringResource(R.string.onboarding_highlights_section)) {
        SegmentedListItem(
            index = 0,
            totalCount = 3,
            title = stringResource(R.string.onboarding_highlight_1_title),
            subtitle = stringResource(R.string.onboarding_highlight_1_desc),
            leadingIcon = PixelIcons.AutoFix
        )
        SegmentedListItem(
            index = 1,
            totalCount = 3,
            title = stringResource(R.string.onboarding_highlight_2_title),
            subtitle = stringResource(R.string.onboarding_highlight_2_desc),
            leadingIcon = PixelIcons.Diagnostics,
            leadingIconTint = MaterialTheme.colorScheme.tertiary
        )
        SegmentedListItem(
            index = 2,
            totalCount = 3,
            title = stringResource(R.string.onboarding_highlight_3_title),
            subtitle = stringResource(R.string.onboarding_highlight_3_desc),
            leadingIcon = PixelIcons.Shield,
            leadingIconTint = PixelTheme.semanticColors.success
        )
    }
}

@Composable
private fun ChooseAccessStepContent(
    state: OnboardingUiState,
    onSelectBackend: (PrivilegeBackend) -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenDevOptions: () -> Unit,
    onOpenSimSettings: () -> Unit
) {
    Text(
        text = stringResource(R.string.onboarding_access_title),
        style = MaterialTheme.typography.headlineMedium
    )
    Text(
        text = stringResource(R.string.onboarding_access_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    SegmentedSection(title = stringResource(R.string.onboarding_backend_section)) {
        SegmentedListItem(
            index = 0,
            totalCount = 2,
            title = stringResource(R.string.backend_shizuku_title),
            subtitle = stringResource(R.string.backend_shizuku_desc),
            leadingIcon = PixelIcons.Terminal,
            onClick = { onSelectBackend(PrivilegeBackend.SHIZUKU) },
            trailing = {
                RadioButton(
                    selected = state.selectedBackend == PrivilegeBackend.SHIZUKU,
                    onClick = { onSelectBackend(PrivilegeBackend.SHIZUKU) }
                )
            }
        )
        SegmentedListItem(
            index = 1,
            totalCount = 2,
            title = stringResource(R.string.backend_wireless_adb_title),
            subtitle = stringResource(R.string.backend_wireless_adb_adapter_desc),
            leadingIcon = PixelIcons.WirelessAdb,
            leadingIconTint = MaterialTheme.colorScheme.secondary,
            onClick = { onSelectBackend(PrivilegeBackend.WIRELESS_ADB) },
            trailing = {
                RadioButton(
                    selected = state.selectedBackend == PrivilegeBackend.WIRELESS_ADB,
                    onClick = { onSelectBackend(PrivilegeBackend.WIRELESS_ADB) }
                )
            }
        )
    }

    SegmentedSection(title = stringResource(R.string.onboarding_shortcuts_section)) {
        SegmentedListItem(
            index = 0,
            totalCount = 3,
            title = stringResource(R.string.onboarding_open_shizuku),
            subtitle = stringResource(R.string.onboarding_open_shizuku_desc),
            leadingIcon = PixelIcons.Shield,
            onClick = onOpenShizuku,
            trailing = { Icon(PixelIcons.ChevronRight, contentDescription = null) }
        )
        SegmentedListItem(
            index = 1,
            totalCount = 3,
            title = stringResource(R.string.onboarding_open_dev_settings),
            subtitle = stringResource(R.string.onboarding_open_dev_settings_desc),
            leadingIcon = PixelIcons.DeveloperMode,
            onClick = onOpenDevOptions,
            trailing = { Icon(PixelIcons.ChevronRight, contentDescription = null) }
        )
        SegmentedListItem(
            index = 2,
            totalCount = 3,
            title = stringResource(R.string.onboarding_open_sim_settings),
            subtitle = stringResource(R.string.onboarding_open_sim_settings_desc),
            leadingIcon = PixelIcons.SimCard,
            leadingIconTint = MaterialTheme.colorScheme.tertiary,
            onClick = onOpenSimSettings,
            trailing = { Icon(PixelIcons.ChevronRight, contentDescription = null) }
        )
    }
}

@Composable
private fun VerifyReadyStepContent(
    state: OnboardingUiState,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onRecheck: () -> Unit,
    onRunSmokeTest: () -> Unit
) {
    Text(
        text = stringResource(R.string.onboarding_verify_title),
        style = MaterialTheme.typography.headlineMedium
    )
    Text(
        text = stringResource(R.string.onboarding_verify_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    ExpressiveProgressCard(
        visible = state.isCheckingConnection,
        title = stringResource(R.string.onboarding_verifying_title),
        subtitle = stringResource(R.string.onboarding_verifying_subtitle)
    )

    when (val status = state.privilegeStatus) {
        is PrivilegeStatus.Ready -> {
            val caps = status.capabilities
            Surface(
                color = PixelTheme.semanticColors.successContainer,
                contentColor = PixelTheme.semanticColors.onSuccessContainer,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(PixelIcons.CheckCircle, contentDescription = null, modifier = Modifier.size(28.dp))
                        Text(
                            text = stringResource(R.string.onboarding_ready_headline),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    val statusText = if (status.label.contains("UID ${status.uid}")) {
                        status.label
                    } else {
                        "${status.label} • UID ${status.uid}"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            SegmentedSection(title = stringResource(R.string.onboarding_capabilities_section)) {
                val items = listOf(
                    stringResource(R.string.cap_carrier_config) to caps.canOverrideCarrierConfig,
                    stringResource(R.string.cap_shell_delegation) to caps.canDelegateShellPermissions,
                    stringResource(R.string.cap_telephony_db) to caps.canAccessTelephonyDb,
                    stringResource(R.string.cap_dumpsys) to caps.canReadDumpsys,
                    stringResource(R.string.cap_radio_log) to caps.canReadRadioLog
                )
                items.forEachIndexed { index, (label, ok) ->
                    SegmentedListItem(
                        index = index,
                        totalCount = items.size,
                        title = label,
                        leadingIcon = if (ok) PixelIcons.CheckCircle else PixelIcons.Warning,
                        leadingIconTint = if (ok) PixelTheme.semanticColors.success else PixelTheme.semanticColors.warning,
                        trailing = {
                            StatusPill(
                                label = if (ok) stringResource(R.string.status_ok) else stringResource(R.string.status_limited),
                                tone = if (ok) StatusTone.SUCCESS else StatusTone.WARNING
                            )
                        }
                    )
                }
            }
        }

        is PrivilegeStatus.PermissionRequired -> {
            Surface(
                color = PixelTheme.semanticColors.warningContainer,
                contentColor = PixelTheme.semanticColors.onWarningContainer,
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
                        Icon(PixelIcons.Lock, contentDescription = null, modifier = Modifier.size(28.dp))
                        Text(
                            text = stringResource(R.string.privilege_perm_required_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    Text(text = status.hint, style = MaterialTheme.typography.bodyMedium)
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(PixelIcons.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.privilege_grant_shizuku))
                    }
                }
            }
        }

        is PrivilegeStatus.Unavailable -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(PixelIcons.ErrorCircle, contentDescription = null, modifier = Modifier.size(28.dp))
                        Text(
                            text = stringResource(R.string.privilege_unavailable_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    Text(
                        text = status.error.message ?: stringResource(R.string.privilege_unavailable_fallback),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (status.backend == PrivilegeBackend.SHIZUKU) {
                        FilledTonalButton(
                            onClick = onOpenShizuku,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(PixelIcons.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.onboarding_open_shizuku))
                        }
                    }
                }
            }
        }

        PrivilegeStatus.Disconnected, is PrivilegeStatus.Connecting -> Unit
    }

    SmokeTestSectionCard(
        report = state.smokeTestReport,
        isRunning = state.isRunningSmokeTest,
        canRun = state.privilegeStatus is PrivilegeStatus.Ready,
        onRunSmokeTest = onRunSmokeTest
    )

    FilledTonalButton(
        onClick = onRecheck,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(PixelIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.onboarding_recheck_button))
    }
}

private fun openShizukuApp(context: Context) {
    val packages = listOf(
        "moe.shizuku.privileged.api",
        "com.shizuku.next",
        "io.github.vvb2060.shizuku",
        "moe.shizuku.manager"
    )
    for (pkg in packages) {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(launch) }.isSuccess) return
        }
    }
    openDeveloperSettings(context)
}

private fun openDeveloperSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

private fun openNetworkSettings(context: Context) {
    val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
