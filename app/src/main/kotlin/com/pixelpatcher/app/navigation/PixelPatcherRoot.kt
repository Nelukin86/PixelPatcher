package com.pixelpatcher.app.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pixelpatcher.app.R
import com.pixelpatcher.app.feature.apn.ApnTunerScreen
import com.pixelpatcher.app.feature.dashboard.DashboardScreen
import com.pixelpatcher.app.feature.diagnostics.DiagnosticsScreen
import com.pixelpatcher.app.feature.expert.CarrierConfigEditorScreen
import com.pixelpatcher.app.feature.expert.RadioLogViewerScreen
import com.pixelpatcher.app.feature.onboarding.OnboardingScreen
import com.pixelpatcher.app.feature.settings.SettingsScreen
import com.pixelpatcher.core.designsystem.components.FloatingNavDestination
import com.pixelpatcher.core.designsystem.components.PixelFloatingNavBar
import com.pixelpatcher.core.designsystem.components.PixelMotionTransitions
import com.pixelpatcher.core.designsystem.icons.PixelIcons
import com.pixelpatcher.core.telephony.AppSettings
import kotlinx.coroutines.launch

private object Routes {
    const val DASHBOARD = "dashboard"
    const val DIAGNOSTICS = "diagnostics"
    const val APN = "apn"
    const val SETTINGS = "settings"
}

private object ExpertRoutes {
    const val NONE = "none"
    const val CARRIER_CONFIG = "expert_carrier_config"
    const val RADIO_LOG = "expert_radio_log"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PixelPatcherRoot(
    settings: AppSettings
) {
    var forceOnboarding by rememberSaveable { mutableStateOf(false) }
    val showOnboarding = !settings.onboardingCompleted || forceOnboarding
    val motionScheme = MaterialTheme.motionScheme

    AnimatedContent(
        targetState = showOnboarding,
        transitionSpec = {
            PixelMotionTransitions.horizontalSharedAxis(
                motionScheme = motionScheme,
                forward = !targetState
            )
        },
        label = "rootOnboardingTransition"
    ) { inOnboarding ->
        if (inOnboarding) {
            OnboardingScreen(
                onFinished = { forceOnboarding = false }
            )
        } else {
            MainShell(
                onOpenOnboarding = { forceOnboarding = true }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainShell(
    onOpenOnboarding: () -> Unit
) {
    var currentRoute by rememberSaveable { mutableStateOf(Routes.DASHBOARD) }
    var activeExpertRoute by rememberSaveable { mutableStateOf(ExpertRoutes.NONE) }
    var expertTargetSubId by rememberSaveable { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val motionScheme = MaterialTheme.motionScheme

    val showSnackbar: (String) -> Unit = remember(scope, snackbarHostState) {
        { message ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    val destinations = listOf(
        FloatingNavDestination(
            route = Routes.DASHBOARD,
            label = stringResource(R.string.nav_dashboard),
            icon = PixelIcons.Dashboard
        ),
        FloatingNavDestination(
            route = Routes.DIAGNOSTICS,
            label = stringResource(R.string.nav_diagnostics),
            icon = PixelIcons.Diagnostics
        ),
        FloatingNavDestination(
            route = Routes.APN,
            label = stringResource(R.string.nav_apn),
            icon = PixelIcons.Apn
        ),
        FloatingNavDestination(
            route = Routes.SETTINGS,
            label = stringResource(R.string.nav_settings),
            icon = PixelIcons.Settings
        )
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = if (activeExpertRoute == ExpertRoutes.NONE) 98.dp else 16.dp)
            )
        }
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            AnimatedContent(
                targetState = activeExpertRoute,
                transitionSpec = {
                    PixelMotionTransitions.horizontalSharedAxis(
                        motionScheme = motionScheme,
                        forward = targetState != ExpertRoutes.NONE
                    )
                },
                modifier = Modifier.fillMaxSize(),
                label = "expertSubRouteTransition"
            ) { expertRoute ->
                when (expertRoute) {
                    ExpertRoutes.CARRIER_CONFIG -> CarrierConfigEditorScreen(
                        initialSubId = expertTargetSubId,
                        onBack = { activeExpertRoute = ExpertRoutes.NONE },
                        onShowSnackbar = showSnackbar
                    )
                    ExpertRoutes.RADIO_LOG -> RadioLogViewerScreen(
                        onBack = { activeExpertRoute = ExpertRoutes.NONE },
                        onShowSnackbar = showSnackbar
                    )
                    else -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AnimatedContent(
                                targetState = currentRoute,
                                transitionSpec = {
                                    PixelMotionTransitions.fadeThrough(motionScheme)
                                },
                                modifier = Modifier.fillMaxSize(),
                                label = "mainTabTransition"
                            ) { route ->
                                when (route) {
                                    Routes.DASHBOARD -> DashboardScreen(
                                        onOpenLiveTest = { currentRoute = Routes.DIAGNOSTICS },
                                        onOpenCarrierConfigEditor = { subId ->
                                            expertTargetSubId = subId
                                            activeExpertRoute = ExpertRoutes.CARRIER_CONFIG
                                        },
                                        onOpenRadioLogViewer = {
                                            activeExpertRoute = ExpertRoutes.RADIO_LOG
                                        },
                                        onShowSnackbar = showSnackbar
                                    )
                                    Routes.DIAGNOSTICS -> DiagnosticsScreen(
                                        onShowSnackbar = showSnackbar
                                    )
                                    Routes.APN -> ApnTunerScreen(
                                        onShowSnackbar = showSnackbar
                                    )
                                    Routes.SETTINGS -> SettingsScreen(
                                        onOpenOnboarding = onOpenOnboarding,
                                        onOpenCarrierConfigEditor = {
                                            expertTargetSubId = 0
                                            activeExpertRoute = ExpertRoutes.CARRIER_CONFIG
                                        },
                                        onOpenRadioLogViewer = {
                                            activeExpertRoute = ExpertRoutes.RADIO_LOG
                                        },
                                        onShowSnackbar = showSnackbar
                                    )
                                }
                            }

                            PixelFloatingNavBar(
                                destinations = destinations,
                                currentRoute = currentRoute,
                                onNavigate = { currentRoute = it },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(bottom = 14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
