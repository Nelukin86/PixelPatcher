package com.pixelpatcher.app.feature.expert

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RadioLogViewerUiState(
    val rawLog: String = "",
    val totalLineCount: Int = 0,
    val filteredLines: List<String> = emptyList(),
    val selectedFilter: RadioLogPresetFilter = RadioLogPresetFilter.IMS,
    val searchQuery: String = "",
    val autoRefresh: Boolean = false,
    val maskPii: Boolean = true,
    val isLoading: Boolean = false,
    val isBridgeReady: Boolean = false,
    val errorMessage: String? = null
)

sealed interface RadioLogViewerIntent {
    data object RefreshNow : RadioLogViewerIntent
    data class SelectFilter(val filter: RadioLogPresetFilter) : RadioLogViewerIntent
    data class UpdateQuery(val query: String) : RadioLogViewerIntent
    data class SetAutoRefresh(val enabled: Boolean) : RadioLogViewerIntent
    data class SetMaskPii(val enabled: Boolean) : RadioLogViewerIntent
    data object CopyRedactedLog : RadioLogViewerIntent
}

sealed interface RadioLogViewerEffect {
    data class CopyToClipboard(val text: String) : RadioLogViewerEffect
    data class ShowMessage(val message: String) : RadioLogViewerEffect
}

@HiltViewModel
class RadioLogViewerViewModel @Inject constructor(
    private val privilegeBridge: PrivilegeBridge
) : ViewModel() {

    private val _uiState = MutableStateFlow(RadioLogViewerUiState())
    val uiState: StateFlow<RadioLogViewerUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<RadioLogViewerEffect>()
    val effects: SharedFlow<RadioLogViewerEffect> = _effects.asSharedFlow()

    private var autoRefreshJob: Job? = null

    init {
        viewModelScope.launch {
            privilegeBridge.status.collect { status ->
                val ready = status is PrivilegeStatus.Ready
                _uiState.update { it.copy(isBridgeReady = ready) }
                if (ready && _uiState.value.rawLog.isEmpty()) {
                    captureOnce()
                }
            }
        }
    }

    fun onIntent(intent: RadioLogViewerIntent) {
        when (intent) {
            RadioLogViewerIntent.RefreshNow -> captureOnce()
            is RadioLogViewerIntent.SelectFilter -> {
                _uiState.update { state ->
                    state.copy(
                        selectedFilter = intent.filter,
                        filteredLines = RadioLogFilter.filterLines(
                            rawLog = state.rawLog,
                            preset = intent.filter,
                            query = state.searchQuery,
                            redactPii = state.maskPii
                        )
                    )
                }
            }
            is RadioLogViewerIntent.UpdateQuery -> {
                _uiState.update { state ->
                    state.copy(
                        searchQuery = intent.query,
                        filteredLines = RadioLogFilter.filterLines(
                            rawLog = state.rawLog,
                            preset = state.selectedFilter,
                            query = intent.query,
                            redactPii = state.maskPii
                        )
                    )
                }
            }
            is RadioLogViewerIntent.SetMaskPii -> {
                _uiState.update { state ->
                    state.copy(
                        maskPii = intent.enabled,
                        filteredLines = RadioLogFilter.filterLines(
                            rawLog = state.rawLog,
                            preset = state.selectedFilter,
                            query = state.searchQuery,
                            redactPii = intent.enabled
                        )
                    )
                }
            }
            is RadioLogViewerIntent.SetAutoRefresh -> toggleAutoRefresh(intent.enabled)
            RadioLogViewerIntent.CopyRedactedLog -> copyRedacted()
        }
    }

    private fun toggleAutoRefresh(enabled: Boolean) {
        _uiState.update { it.copy(autoRefresh = enabled) }
        autoRefreshJob?.cancel()
        autoRefreshJob = null
        if (enabled) {
            autoRefreshJob = viewModelScope.launch {
                while (isActive) {
                    captureOnce()
                    delay(3_000L)
                }
            }
        }
    }

    private fun captureOnce() {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = privilegeBridge.captureRadioLog(durationMs = 0L, maxLines = 1_500)
            result.onSuccess { raw ->
                val totalLines = raw.lineSequence().count { it.isNotBlank() }
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        rawLog = raw,
                        totalLineCount = totalLines,
                        filteredLines = RadioLogFilter.filterLines(
                            rawLog = raw,
                            preset = state.selectedFilter,
                            query = state.searchQuery,
                            redactPii = state.maskPii
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Unable to read logcat -b radio"
                    )
                }
            }
        }
    }

    private fun copyRedacted() {
        val lines = _uiState.value.filteredLines
        if (lines.isEmpty()) return
        val redacted = RadioLogFilter.buildRedactedExport(lines)
        viewModelScope.launch {
            _effects.emit(RadioLogViewerEffect.CopyToClipboard(redacted))
        }
    }

    override fun onCleared() {
        autoRefreshJob?.cancel()
        super.onCleared()
    }
}
