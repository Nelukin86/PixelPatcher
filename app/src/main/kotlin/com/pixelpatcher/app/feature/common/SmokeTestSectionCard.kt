package com.pixelpatcher.app.feature.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelpatcher.app.R
import com.pixelpatcher.core.designsystem.components.ExpressiveProgressCard
import com.pixelpatcher.core.designsystem.components.StatusPill
import com.pixelpatcher.core.designsystem.components.StatusTone
import com.pixelpatcher.core.designsystem.icons.PixelIcons
import com.pixelpatcher.core.designsystem.theme.PixelCodeTextStyle
import com.pixelpatcher.core.designsystem.theme.PixelTheme
import com.pixelpatcher.core.privilege.SmokeTestReport

/**
 * Reusable Material 3 Expressive card for executing and inspecting the live Privilege Smoke Test
 * (`getprop ro.build.fingerprint`, `dumpsys isub`, `dumpsys carrier_config`).
 */
@Composable
fun SmokeTestSectionCard(
    report: SmokeTestReport?,
    isRunning: Boolean,
    canRun: Boolean,
    onRunSmokeTest: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.smoke_test_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.smoke_test_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                report?.let {
                    StatusPill(
                        label = if (it.allPassed) stringResource(R.string.status_ok) else stringResource(R.string.stage_status_failed),
                        tone = if (it.allPassed) StatusTone.SUCCESS else StatusTone.ERROR,
                        icon = if (it.allPassed) PixelIcons.CheckCircle else PixelIcons.Warning
                    )
                }
            }

            ExpressiveProgressCard(
                visible = isRunning,
                title = stringResource(R.string.smoke_test_running_title),
                subtitle = stringResource(R.string.smoke_test_running_desc)
            )

            FilledTonalButton(
                onClick = onRunSmokeTest,
                enabled = canRun && !isRunning,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(PixelIcons.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (report == null) {
                        stringResource(R.string.smoke_test_run_button)
                    } else {
                        stringResource(R.string.smoke_test_rerun_button)
                    }
                )
            }

            AnimatedVisibility(visible = report != null) {
                report?.let { r ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.probes.forEach { probe ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = if (probe.passed) PixelIcons.CheckCircle else PixelIcons.ErrorCircle,
                                                contentDescription = null,
                                                tint = if (probe.passed) PixelTheme.semanticColors.success else MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = probe.commandLabel,
                                                style = PixelCodeTextStyle,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Text(
                                            text = "${probe.durationMs} ms",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = probe.preview,
                                        style = PixelCodeTextStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
