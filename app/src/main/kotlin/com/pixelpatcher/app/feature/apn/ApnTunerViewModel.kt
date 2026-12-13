package com.pixelpatcher.app.feature.apn

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelpatcher.app.R
import com.pixelpatcher.core.telephony.ApnAuditResult
import com.pixelpatcher.core.telephony.ApnProfile
import com.pixelpatcher.core.telephony.AppSettingsRepository
import com.pixelpatcher.core.telephony.PatchProgress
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ApnTunerUiState(
    val sims: List<SimSlotInfo> = emptyList(),
    val selectedSubId: Int = 1,
    val audit: ApnAuditResult? = null,
    val expertMode: Boolean = false,
    val isBusy: Boolean = false,
    val progress: PatchProgress? = null,
    val editingApn: ApnProfile? = null
)

sealed interface ApnTunerIntent {
    data class SelectSim(val subId: Int) : ApnTunerIntent
    data object Refresh : ApnTunerIntent
    data object RepairApns : ApnTunerIntent
    data object RestoreBackup : ApnTunerIntent
    data class OpenEditor(val apn: ApnProfile) : ApnTunerIntent
    data object DismissEditor : ApnTunerIntent
    data class SaveApn(val apn: ApnProfile) : ApnTunerIntent
}

sealed interface ApnTunerEffect {
    data class ShowMessage(val message: String) : ApnTunerEffect
}

@HiltViewModel
class ApnTunerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val telephonyRepository: TelephonyRepository,
    private val settingsRepository: AppSettingsRepository
) : ViewModel() {

    private val _selectedSubId = MutableStateFlow(1)
    private val _isBusy = MutableStateFlow(false)
    private val _progress = MutableStateFlow<PatchProgress?>(null)
    private val _editingApn = MutableStateFlow<ApnProfile?>(null)

    private val _uiState = MutableStateFlow(ApnTunerUiState())
    val uiState: StateFlow<ApnTunerUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<ApnTunerEffect>()
    val effects: SharedFlow<ApnTunerEffect> = _effects.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                telephonyRepository.sims,
                telephonyRepository.apnAudits,
                _selectedSubId,
                settingsRepository.settings
            ) { sims, audits, selectedSubId, settings ->
                val resolvedSubId = sims.firstOrNull { it.subId == selectedSubId }?.subId
                    ?: sims.firstOrNull()?.subId
                    ?: 1
                ApnTunerUiState(
                    sims = sims,
                    selectedSubId = resolvedSubId,
                    audit = audits[resolvedSubId],
                    expertMode = settings.expertMode,
                    isBusy = _isBusy.value,
                    progress = _progress.value,
                    editingApn = _editingApn.value
                )
            }.collect { combined ->
                _uiState.value = combined
            }
        }

        viewModelScope.launch {
            combine(_isBusy, _progress, _editingApn) { busy, progress, editing ->
                Triple(busy, progress, editing)
            }.collect { (busy, progress, editing) ->
                _uiState.update { it.copy(isBusy = busy, progress = progress, editingApn = editing) }
            }
        }
    }

    fun onIntent(intent: ApnTunerIntent) {
        when (intent) {
            is ApnTunerIntent.SelectSim -> _selectedSubId.value = intent.subId
            ApnTunerIntent.Refresh -> viewModelScope.launch {
                _isBusy.value = true
                telephonyRepository.refresh().onFailure { err ->
                    _effects.emit(
                        ApnTunerEffect.ShowMessage(err.message ?: context.getString(R.string.msg_refresh_failed))
                    )
                }
                _isBusy.value = false
            }
            ApnTunerIntent.RepairApns -> repairApns()
            ApnTunerIntent.RestoreBackup -> restoreBackup()
            is ApnTunerIntent.OpenEditor -> {
                if (_uiState.value.expertMode) {
                    _editingApn.value = intent.apn
                }
            }
            ApnTunerIntent.DismissEditor -> _editingApn.value = null
            is ApnTunerIntent.SaveApn -> saveApn(intent.apn)
        }
    }

    private fun repairApns() {
        if (_isBusy.value) return
        val subId = _uiState.value.selectedSubId
        viewModelScope.launch {
            _isBusy.value = true
            val result = telephonyRepository.repairApns(subId) { p -> _progress.value = p }
            _progress.value = null
            _isBusy.value = false
            result.onSuccess {
                _effects.emit(ApnTunerEffect.ShowMessage(context.getString(R.string.msg_apn_repaired)))
            }.onFailure { err ->
                _effects.emit(
                    ApnTunerEffect.ShowMessage(err.message ?: context.getString(R.string.msg_apn_repair_failed))
                )
            }
        }
    }

    private fun restoreBackup() {
        if (_isBusy.value) return
        val subId = _uiState.value.selectedSubId
        viewModelScope.launch {
            _isBusy.value = true
            val result = telephonyRepository.restoreApnBackup(subId)
            _isBusy.value = false
            result.onSuccess {
                _effects.emit(ApnTunerEffect.ShowMessage(context.getString(R.string.msg_apn_restored)))
            }.onFailure { err ->
                _effects.emit(
                    ApnTunerEffect.ShowMessage(err.message ?: context.getString(R.string.msg_apn_restore_failed))
                )
            }
        }
    }

    private fun saveApn(updated: ApnProfile) {
        val subId = _uiState.value.selectedSubId
        viewModelScope.launch {
            telephonyRepository.updateApnEntry(subId, updated).onSuccess {
                _editingApn.value = null
                _effects.emit(
                    ApnTunerEffect.ShowMessage(context.getString(R.string.msg_apn_saved, updated.name))
                )
            }.onFailure { err ->
                _effects.emit(
                    ApnTunerEffect.ShowMessage(err.message ?: context.getString(R.string.msg_apn_save_failed))
                )
            }
        }
    }
}
