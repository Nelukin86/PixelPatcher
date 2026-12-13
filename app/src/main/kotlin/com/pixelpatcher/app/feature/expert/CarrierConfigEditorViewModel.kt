package com.pixelpatcher.app.feature.expert

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelpatcher.app.R
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.telephony.CarrierConfigEntry
import com.pixelpatcher.core.telephony.SimSlotInfo
import com.pixelpatcher.core.telephony.TelephonyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CarrierConfigEditorUiState(
    val sims: List<SimSlotInfo> = emptyList(),
    val selectedSubId: Int = 1,
    val allEntries: List<CarrierConfigEntry> = emptyList(),
    val filteredEntries: List<CarrierConfigEntry> = emptyList(),
    val selectedFilter: CarrierConfigFilter = CarrierConfigFilter.ALL,
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val isApplying: Boolean = false,
    val isBridgeReady: Boolean = false,
    val errorMessage: String? = null
) {
    val overriddenCount: Int get() = allEntries.count { it.isOverridden }
}

sealed interface CarrierConfigEditorIntent {
    data class InitForSub(val subId: Int) : CarrierConfigEditorIntent
    data class SelectSim(val subId: Int) : CarrierConfigEditorIntent
    data object Refresh : CarrierConfigEditorIntent
    data class UpdateQuery(val query: String) : CarrierConfigEditorIntent
    data class SelectFilter(val filter: CarrierConfigFilter) : CarrierConfigEditorIntent
    data class SaveEntry(val entry: CarrierConfigEntry) : CarrierConfigEditorIntent
    data class RevertKey(val key: String) : CarrierConfigEditorIntent
    data object ResetAllOverrides : CarrierConfigEditorIntent
}

sealed interface CarrierConfigEditorEffect {
    data class ShowMessage(val message: String) : CarrierConfigEditorEffect
}

@HiltViewModel
class CarrierConfigEditorViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val telephonyRepository: TelephonyRepository,
    private val privilegeBridge: PrivilegeBridge
) : ViewModel() {

    private val _uiState = MutableStateFlow(CarrierConfigEditorUiState())
    val uiState: StateFlow<CarrierConfigEditorUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<CarrierConfigEditorEffect>()
    val effects: SharedFlow<CarrierConfigEditorEffect> = _effects.asSharedFlow()

    init {
        viewModelScope.launch {
            telephonyRepository.sims.collect { sims ->
                _uiState.update { state ->
                    val resolved = sims.firstOrNull { it.subId == state.selectedSubId }?.subId
                        ?: sims.firstOrNull()?.subId
                        ?: state.selectedSubId
                    state.copy(sims = sims, selectedSubId = resolved)
                }
            }
        }
        viewModelScope.launch {
            privilegeBridge.status.collect { status ->
                _uiState.update { it.copy(isBridgeReady = status is PrivilegeStatus.Ready) }
            }
        }
    }

    fun onIntent(intent: CarrierConfigEditorIntent) {
        when (intent) {
            is CarrierConfigEditorIntent.InitForSub -> {
                val target = if (intent.subId > 0) intent.subId else _uiState.value.selectedSubId
                _uiState.update { it.copy(selectedSubId = target) }
                loadEntries(target)
            }
            is CarrierConfigEditorIntent.SelectSim -> {
                _uiState.update { it.copy(selectedSubId = intent.subId) }
                loadEntries(intent.subId)
            }
            CarrierConfigEditorIntent.Refresh -> loadEntries(_uiState.value.selectedSubId)
            is CarrierConfigEditorIntent.UpdateQuery -> {
                _uiState.update { state ->
                    state.copy(
                        searchQuery = intent.query,
                        filteredEntries = CarrierConfigFilterEngine.filter(
                            state.allEntries,
                            state.selectedFilter,
                            intent.query
                        )
                    )
                }
            }
            is CarrierConfigEditorIntent.SelectFilter -> {
                _uiState.update { state ->
                    state.copy(
                        selectedFilter = intent.filter,
                        filteredEntries = CarrierConfigFilterEngine.filter(
                            state.allEntries,
                            intent.filter,
                            state.searchQuery
                        )
                    )
                }
            }
            is CarrierConfigEditorIntent.SaveEntry -> saveEntry(intent.entry)
            is CarrierConfigEditorIntent.RevertKey -> revertKey(intent.key)
            CarrierConfigEditorIntent.ResetAllOverrides -> resetAllOverrides()
        }
    }

    private fun loadEntries(subId: Int) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = telephonyRepository.getAllCarrierConfigEntries(subId)
            result.onSuccess { entries ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        allEntries = entries,
                        filteredEntries = CarrierConfigFilterEngine.filter(
                            entries,
                            state.selectedFilter,
                            state.searchQuery
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Failed to read dumpsys carrier_config"
                    )
                }
            }
        }
    }

    private fun saveEntry(entry: CarrierConfigEntry) {
        if (_uiState.value.isApplying) return
        val subId = _uiState.value.selectedSubId
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val result = telephonyRepository.applyCustomCarrierConfigOverrides(
                subId = subId,
                updatedEntries = listOf(entry)
            )
            _uiState.update { it.copy(isApplying = false) }
            result.onSuccess { entries ->
                _uiState.update { state ->
                    state.copy(
                        allEntries = entries,
                        filteredEntries = CarrierConfigFilterEngine.filter(
                            entries,
                            state.selectedFilter,
                            state.searchQuery
                        )
                    )
                }
                _effects.emit(CarrierConfigEditorEffect.ShowMessage("${entry.key} = ${entry.value}"))
            }.onFailure { err ->
                _effects.emit(
                    CarrierConfigEditorEffect.ShowMessage(err.message ?: "Failed to apply override")
                )
            }
        }
    }

    private fun revertKey(key: String) {
        if (_uiState.value.isApplying) return
        val subId = _uiState.value.selectedSubId
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val result = telephonyRepository.applyCustomCarrierConfigOverrides(
                subId = subId,
                updatedEntries = emptyList(),
                removedKeys = setOf(key)
            )
            _uiState.update { it.copy(isApplying = false) }
            result.onSuccess { entries ->
                _uiState.update { state ->
                    state.copy(
                        allEntries = entries,
                        filteredEntries = CarrierConfigFilterEngine.filter(
                            entries,
                            state.selectedFilter,
                            state.searchQuery
                        )
                    )
                }
                _effects.emit(CarrierConfigEditorEffect.ShowMessage("$key -> stock"))
            }.onFailure { err ->
                _effects.emit(
                    CarrierConfigEditorEffect.ShowMessage(err.message ?: "Failed to revert key")
                )
            }
        }
    }

    private fun resetAllOverrides() {
        if (_uiState.value.isApplying) return
        val subId = _uiState.value.selectedSubId
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val res = telephonyRepository.resetSimToStock(subId)
            _uiState.update { it.copy(isApplying = false) }
            res.onSuccess {
                loadEntries(subId)
                _effects.emit(
                    CarrierConfigEditorEffect.ShowMessage(context.getString(R.string.msg_cc_overrides_cleared))
                )
            }.onFailure { err ->
                _effects.emit(
                    CarrierConfigEditorEffect.ShowMessage(err.message ?: "Reset failed")
                )
            }
        }
    }
}
