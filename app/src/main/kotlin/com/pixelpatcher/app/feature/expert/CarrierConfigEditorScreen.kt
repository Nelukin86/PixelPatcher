package com.pixelpatcher.app.feature.expert

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixelpatcher.app.R
import com.pixelpatcher.core.designsystem.components.SimSelectorButtonGroup
import com.pixelpatcher.core.designsystem.components.SimSelectorOption
import com.pixelpatcher.core.designsystem.components.StatusPill
import com.pixelpatcher.core.designsystem.components.StatusTone
import com.pixelpatcher.core.designsystem.icons.PixelIcons
import com.pixelpatcher.core.designsystem.theme.PixelCodeTextStyle
import com.pixelpatcher.core.telephony.CarrierConfigEntry
import com.pixelpatcher.core.telephony.CarrierConfigValueType
import com.pixelpatcher.core.telephony.ims.CarrierConfigEntryMapper

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CarrierConfigEditorScreen(
    initialSubId: Int,
    onBack: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: CarrierConfigEditorViewModel = hiltViewModel()
) {
    BackHandler(onBack = onBack)

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editingEntry by remember { mutableStateOf<CarrierConfigEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val nestedBundleHint = stringResource(R.string.msg_cc_nested_bundle_hint)

    LaunchedEffect(initialSubId) {
        viewModel.onIntent(CarrierConfigEditorIntent.InitForSub(initialSubId))
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is CarrierConfigEditorEffect.ShowMessage -> onShowSnackbar(effect.message)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            // Top header bar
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
                        text = stringResource(R.string.expert_cc_editor_title),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.expert_cc_editor_stats,
                            state.allEntries.size,
                            state.overriddenCount
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { viewModel.onIntent(CarrierConfigEditorIntent.Refresh) },
                    enabled = !state.isLoading && !state.isApplying
                ) {
                    Icon(PixelIcons.Refresh, contentDescription = null)
                }
                IconButton(
                    onClick = { viewModel.onIntent(CarrierConfigEditorIntent.ResetAllOverrides) },
                    enabled = !state.isLoading && !state.isApplying && state.overriddenCount > 0
                ) {
                    Icon(
                        imageVector = PixelIcons.Restore,
                        contentDescription = stringResource(R.string.action_reset),
                        tint = if (state.overriddenCount > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            if (state.sims.size > 1) {
                Spacer(Modifier.height(10.dp))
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
                    onSelect = { viewModel.onIntent(CarrierConfigEditorIntent.SelectSim(it)) }
                )
            }

            Spacer(Modifier.height(10.dp))

            // Search bar
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { viewModel.onIntent(CarrierConfigEditorIntent.UpdateQuery(it)) },
                placeholder = { Text(stringResource(R.string.expert_cc_search_hint)) },
                leadingIcon = { Icon(PixelIcons.Search, contentDescription = null) },
                trailingIcon = if (state.searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { viewModel.onIntent(CarrierConfigEditorIntent.UpdateQuery("")) }) {
                            Icon(PixelIcons.Close, contentDescription = null)
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))

            // Category Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CarrierConfigFilter.entries.forEach { filter ->
                    val label = when (filter) {
                        CarrierConfigFilter.ALL -> stringResource(R.string.expert_filter_all)
                        CarrierConfigFilter.OVERRIDDEN -> stringResource(R.string.expert_cc_filter_overridden)
                        CarrierConfigFilter.IMS_VOLTE -> stringResource(R.string.expert_cc_filter_ims)
                        CarrierConfigFilter.NR_5G -> stringResource(R.string.expert_cc_filter_5g)
                        CarrierConfigFilter.VOWIFI_WFC -> stringResource(R.string.expert_cc_filter_wfc)
                    }
                    FilterChip(
                        selected = state.selectedFilter == filter,
                        onClick = { viewModel.onIntent(CarrierConfigEditorIntent.SelectFilter(filter)) },
                        label = { Text(label) }
                    )
                }
            }

            if (state.isLoading || state.isApplying) {
                Spacer(Modifier.height(6.dp))
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Spacer(Modifier.height(8.dp))

            val errorMsg = state.errorMessage
            if (errorMsg != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else if (!state.isLoading && state.filteredEntries.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.expert_cc_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 104.dp + navBarBottom),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = state.filteredEntries,
                        key = { it.key }
                    ) { entry ->
                        CarrierConfigKeyRow(
                            entry = entry,
                            onClick = {
                                if (!CarrierConfigEntryMapper.isOpaqueBundleValue(entry.value)) {
                                    editingEntry = entry
                                } else {
                                    onShowSnackbar(nestedBundleHint)
                                }
                            }
                        )
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddDialog = true },
            icon = { Icon(PixelIcons.Add, contentDescription = null) },
            text = { Text(stringResource(R.string.expert_cc_add_key)) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(18.dp)
        )
    }

    editingEntry?.let { entry ->
        CarrierConfigEditDialog(
            existing = entry,
            onDismiss = { editingEntry = null },
            onSave = { updated ->
                editingEntry = null
                viewModel.onIntent(CarrierConfigEditorIntent.SaveEntry(updated))
            },
            onRevert = if (entry.isOverridden) {
                {
                    editingEntry = null
                    viewModel.onIntent(CarrierConfigEditorIntent.RevertKey(entry.key))
                }
            } else null
        )
    }

    if (showAddDialog) {
        CarrierConfigEditDialog(
            existing = null,
            onDismiss = { showAddDialog = false },
            onSave = { created ->
                showAddDialog = false
                viewModel.onIntent(CarrierConfigEditorIntent.SaveEntry(created))
            },
            onRevert = null
        )
    }
}

@Composable
private fun CarrierConfigKeyRow(
    entry: CarrierConfigEntry,
    onClick: () -> Unit
) {
    val isBundle = CarrierConfigEntryMapper.isOpaqueBundleValue(entry.value)
    Surface(
        onClick = onClick,
        color = if (entry.isOverridden) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.key,
                    style = PixelCodeTextStyle.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                if (entry.isOverridden) {
                    StatusPill(
                        label = stringResource(R.string.expert_cc_overridden_badge),
                        tone = StatusTone.PRIMARY
                    )
                } else {
                    StatusPill(
                        label = when {
                            isBundle -> "BUNDLE"
                            entry.valueType == CarrierConfigValueType.BOOLEAN -> "BOOL"
                            entry.valueType == CarrierConfigValueType.INT -> "INT"
                            entry.valueType == CarrierConfigValueType.INT_ARRAY -> "INT[]"
                            else -> "STR"
                        },
                        tone = StatusTone.NEUTRAL
                    )
                }
            }

            Text(
                text = entry.value.ifBlank { "<empty>" },
                style = PixelCodeTextStyle,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (entry.isOverridden && entry.stockValue != null && entry.stockValue != entry.value) {
                Text(
                    text = stringResource(R.string.expert_cc_stock_value, entry.stockValue.orEmpty()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CarrierConfigEditDialog(
    existing: CarrierConfigEntry?,
    onDismiss: () -> Unit,
    onSave: (CarrierConfigEntry) -> Unit,
    onRevert: (() -> Unit)?
) {
    var keyText by remember { mutableStateOf(existing?.key.orEmpty()) }
    var selectedType by remember {
        mutableStateOf(existing?.valueType ?: CarrierConfigValueType.BOOLEAN)
    }
    var boolValue by remember {
        mutableStateOf(existing?.value.equals("true", ignoreCase = true))
    }
    var textValue by remember {
        mutableStateOf(existing?.value.orEmpty())
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        icon = { Icon(PixelIcons.Edit, contentDescription = null) },
        title = {
            Text(
                text = if (existing == null) {
                    stringResource(R.string.expert_cc_add_dialog_title)
                } else {
                    stringResource(R.string.expert_cc_edit_dialog_title)
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (existing == null) {
                    OutlinedTextField(
                        value = keyText,
                        onValueChange = { next ->
                            keyText = next
                            selectedType = CarrierConfigEntryMapper.inferValueType(next, null)
                        },
                        label = { Text(stringResource(R.string.expert_cc_key_label)) },
                        placeholder = { Text("carrier_volte_available_bool") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        CarrierConfigValueType.entries.forEachIndexed { idx, type ->
                            SegmentedButton(
                                selected = selectedType == type,
                                onClick = { selectedType = type },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = CarrierConfigValueType.entries.size
                                )
                            ) {
                                Text(
                                    text = when (type) {
                                        CarrierConfigValueType.BOOLEAN -> "Bool"
                                        CarrierConfigValueType.INT -> "Int"
                                        CarrierConfigValueType.INT_ARRAY -> "Int[]"
                                        CarrierConfigValueType.STRING -> "Str"
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = existing.key,
                        style = PixelCodeTextStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                when (selectedType) {
                    CarrierConfigValueType.BOOLEAN -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (boolValue) "true" else "false",
                                style = PixelCodeTextStyle
                            )
                            Switch(
                                checked = boolValue,
                                onCheckedChange = { boolValue = it }
                            )
                        }
                    }
                    CarrierConfigValueType.INT,
                    CarrierConfigValueType.INT_ARRAY,
                    CarrierConfigValueType.STRING -> {
                        OutlinedTextField(
                            value = textValue,
                            onValueChange = {
                                textValue = it
                                validationError = null
                            },
                            label = { Text(stringResource(R.string.expert_cc_value_label)) },
                            placeholder = {
                                Text(
                                    when (selectedType) {
                                        CarrierConfigValueType.INT -> "1350"
                                        CarrierConfigValueType.INT_ARRAY -> "[1, 2]"
                                        else -> "value"
                                    }
                                )
                            },
                            isError = validationError != null,
                            supportingText = validationError?.let { err -> { Text(err) } },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (onRevert != null) {
                    TextButton(onClick = onRevert) {
                        Icon(PixelIcons.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.expert_cc_revert_key),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedKey = keyText.trim()
                    if (trimmedKey.isEmpty()) {
                        validationError = "Key cannot be empty"
                        return@Button
                    }
                    val finalValue = when (selectedType) {
                        CarrierConfigValueType.BOOLEAN -> boolValue.toString()
                        CarrierConfigValueType.INT -> {
                            val parsed = CarrierConfigEntryMapper.parseIntValue(textValue)
                            if (parsed.isFailure) {
                                validationError = parsed.exceptionOrNull()?.message
                                return@Button
                            }
                            parsed.getOrThrow().toString()
                        }
                        CarrierConfigValueType.INT_ARRAY -> {
                            val parsed = CarrierConfigEntryMapper.parseIntArrayValue(textValue)
                            if (parsed.isFailure) {
                                validationError = parsed.exceptionOrNull()?.message
                                return@Button
                            }
                            CarrierConfigEntryMapper.formatIntArray(parsed.getOrThrow())
                        }
                        CarrierConfigValueType.STRING -> textValue
                    }
                    onSave(
                        CarrierConfigEntry(
                            key = trimmedKey,
                            value = finalValue,
                            stockValue = existing?.stockValue,
                            isOverridden = true,
                            valueType = selectedType
                        )
                    )
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
