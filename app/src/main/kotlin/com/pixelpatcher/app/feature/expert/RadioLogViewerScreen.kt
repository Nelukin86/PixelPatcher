package com.pixelpatcher.app.feature.expert

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelpatcher.app.R
import com.pixelpatcher.core.designsystem.components.StatusPill
import com.pixelpatcher.core.designsystem.components.StatusTone
import com.pixelpatcher.core.designsystem.icons.PixelIcons
import com.pixelpatcher.core.designsystem.theme.PixelCodeTextStyle
import com.pixelpatcher.core.designsystem.theme.PixelTheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RadioLogViewerScreen(
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: RadioLogViewerViewModel = hiltViewModel()
) {
    BackHandler(onBack = onBack)

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val copiedMsg = stringResource(R.string.expert_radio_log_copied)

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is RadioLogViewerEffect.CopyToClipboard -> {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("PixelPatcher Radio Log", effect.text))
                    onShowSnackbar(copiedMsg)
                }
                is RadioLogViewerEffect.ShowMessage -> onShowSnackbar(effect.message)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .navigationBarsPadding()
    ) {
        Spacer(Modifier.height(8.dp))

        // Header bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = PixelIcons.ArrowBack,
                    contentDescription = stringResource(R.string.action_back)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.expert_radio_log_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.expert_radio_log_stats,
                        state.filteredLines.size,
                        state.totalLineCount
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { viewModel.onIntent(RadioLogViewerIntent.RefreshNow) },
                enabled = !state.isLoading
            ) {
                Icon(PixelIcons.Refresh, contentDescription = null)
            }
            IconButton(
                onClick = { viewModel.onIntent(RadioLogViewerIntent.CopyRedactedLog) },
                enabled = state.filteredLines.isNotEmpty()
            ) {
                Icon(
                    imageVector = PixelIcons.Copy,
                    contentDescription = stringResource(R.string.diagnostics_copy_redacted)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Search box
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = { viewModel.onIntent(RadioLogViewerIntent.UpdateQuery(it)) },
            placeholder = { Text(stringResource(R.string.expert_radio_search_hint)) },
            leadingIcon = { Icon(PixelIcons.Search, contentDescription = null) },
            trailingIcon = if (state.searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { viewModel.onIntent(RadioLogViewerIntent.UpdateQuery("")) }) {
                        Icon(PixelIcons.Close, contentDescription = null)
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RadioLogPresetFilter.entries.forEach { preset ->
                val label = when (preset) {
                    RadioLogPresetFilter.ALL -> stringResource(R.string.expert_filter_all)
                    RadioLogPresetFilter.IMS -> "IMS"
                    RadioLogPresetFilter.SIP -> "SIP"
                    RadioLogPresetFilter.PDN_APN -> "PDN / APN"
                    RadioLogPresetFilter.IWLAN_EPDG -> "IWLAN / ePDG"
                    RadioLogPresetFilter.ERRORS -> stringResource(R.string.expert_radio_filter_errors)
                }
                FilterChip(
                    selected = state.selectedFilter == preset,
                    onClick = { viewModel.onIntent(RadioLogViewerIntent.SelectFilter(preset)) },
                    label = { Text(label) }
                )
            }
        }

        // Auto-refresh + PII toggle row
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.expert_radio_auto_refresh),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = state.autoRefresh,
                        onCheckedChange = { viewModel.onIntent(RadioLogViewerIntent.SetAutoRefresh(it)) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        label = stringResource(R.string.expert_radio_pii_badge),
                        tone = if (state.maskPii) StatusTone.SUCCESS else StatusTone.WARNING
                    )
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = state.maskPii,
                        onCheckedChange = { viewModel.onIntent(RadioLogViewerIntent.SetMaskPii(it)) }
                    )
                }
            }
        }

        if (state.isLoading) {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
        }

        val err = state.errorMessage
        if (err != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 12.dp)
            ) {
                if (state.filteredLines.isEmpty() && !state.isLoading) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.expert_radio_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val semantic = PixelTheme.semanticColors
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(state.filteredLines) { _, line ->
                            val lineColor = when {
                                line.contains(" E ") || line.contains(" F ") ||
                                    line.contains("403") || line.contains("408") ||
                                    line.contains("FAIL", ignoreCase = true) -> MaterialTheme.colorScheme.error
                                line.contains(" W ") -> semantic.warning
                                line.contains("200 OK", ignoreCase = true) ||
                                    line.contains("REGISTERED", ignoreCase = true) -> semantic.success
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Text(
                                text = line,
                                style = PixelCodeTextStyle,
                                color = lineColor
                            )
                        }
                    }
                }
            }
        }
    }
}
