package com.pixelpatcher.app.feature.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelpatcher.app.R
import com.pixelpatcher.app.watchdog.WatchdogBannerState
import com.pixelpatcher.app.watchdog.WatchdogCoordinator
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.telephony.AppSettingsRepository
import com.pixelpatcher.core.telephony.ImsFeatureConfig
import com.pixelpatcher.core.telephony.PatchOperationMode
import com.pixelpatcher.core.telephony.PatchProgress
import com.pixelpatcher.core.telephony.SimSlotInfo
import com.pixelpatcher.core.telephony.SipUserAgentProfile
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

data class DashboardUiState(
    val sims: List<SimSlotInfo> = emptyList(),
    val selectedSubId: Int = 1,
    val privilegeStatus: PrivilegeStatus = PrivilegeStatus.Disconnected,
    val expertMode: Boolean = false,
    val softRestartWithAirplaneMode: Boolean = false,
    val carrierConfigOverrides: Map<String, String> = emptyMap(),
    val watchdogBanner: WatchdogBannerState = WatchdogBannerState(),
    val activeProgress: PatchProgress? = null,
    val isBusy: Boolean = false
) {
    val selectedSim: SimSlotInfo?
        get() = sims.firstOrNull { it.subId == selectedSubId } ?: sims.firstOrNull()
}

sealed interface DashboardIntent {
    data class SelectSim(val subId: Int) : DashboardIntent
    data class RunPatch(val mode: PatchOperationMode) : DashboardIntent
    data class ToggleFeature(val transform: (ImsFeatureConfig) -> ImsFeatureConfig) : DashboardIntent
    data class SetSipUserAgent(val profile: SipUserAgentProfile) : DashboardIntent
    data object SoftRestartIms : DashboardIntent
    data object RefreshOrConnect : DashboardIntent
    data object RestoreWatchdogPatches : DashboardIntent
    data object DismissWatchdogBanner : DashboardIntent
}

sealed interface DashboardEffect {
    data class ShowMessage(val message: String) : DashboardEffect
}

@HiltViewModel
class DashboardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val telephonyRepository: TelephonyRepository,
    private val privilegeBridge: PrivilegeBridge,
    private val settingsRepository: AppSettingsRepository,
    private val watchdogCoordinator: WatchdogCoordinator
) : ViewModel() {

    private val _selectedSubId = MutableStateFlow(1)
    private val _activeProgress = MutableStateFlow<PatchProgress?>(null)
    private val _isBusy = MutableStateFlow(false)

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<DashboardEffect>()
    val effects: SharedFlow<DashboardEffect> = _effects.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                telephonyRepository.sims,
                _selectedSubId,
                privilegeBridge.status,
                settingsRepository.settings,
                telephonyRepository.carrierConfigOverrides
            ) { sims, selectedSubId, privStatus, settings, overrides ->
                val resolvedSubId = sims.firstOrNull { it.subId == selectedSubId }?.subId
                    ?: sims.firstOrNull()?.subId
                    ?: 1
                DashboardUiState(
                    sims = sims,
                    selectedSubId = resolvedSubId,
                    privilegeStatus = privStatus,
                    expertMode = settings.expertMode,
                    softRestartWithAirplaneMode = settings.softRestartWithAirplaneMode,
                    carrierConfigOverrides = overrides[resolvedSubId].orEmpty(),
                    watchdogBanner = watchdogCoordinator.bannerState.value,
                    activeProgress = _activeProgress.value,
                    isBusy = _isBusy.value
                )
            }.collect { combined ->
                _uiState.value = combined
            }
        }

        viewModelScope.launch {
            combine(_activeProgress, _isBusy, watchdogCoordinator.bannerState) { progress, busy, banner ->
                Triple(progress, busy, banner)
            }.collect { (progress, busy, banner) ->
                _uiState.update {
                    it.copy(
                        activeProgress = progress,
                        isBusy = busy,
                        watchdogBanner = banner
                    )
                }
            }
        }
    }

    fun onIntent(intent: DashboardIntent) {
        when (intent) {
            is DashboardIntent.SelectSim -> _selectedSubId.value = intent.subId
            is DashboardIntent.RunPatch -> runPatch(intent.mode)
            is DashboardIntent.ToggleFeature -> toggleFeature(intent.transform)
            is DashboardIntent.SetSipUserAgent -> setSipUserAgent(intent.profile)
            DashboardIntent.SoftRestartIms -> softRestartIms()
            DashboardIntent.RefreshOrConnect -> refreshOrConnect()
            DashboardIntent.RestoreWatchdogPatches -> restoreWatchdogPatches()
            DashboardIntent.DismissWatchdogBanner -> watchdogCoordinator.dismissBanner()
        }
    }

    private fun restoreWatchdogPatches() {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _activeProgress.value = PatchProgress(
                stepTitle = "Watchdog",
                stepDetail = context.getString(R.string.msg_watchdog_restoring_detail),
                fraction = 0.55f
            )
            val result = watchdogCoordinator.restoreAffectedNow()
            _activeProgress.value = null
            _isBusy.value = false
            result.onSuccess { count ->
                _effects.emit(DashboardEffect.ShowMessage(context.getString(R.string.msg_watchdog_restored, count)))
            }.onFailure { err ->
                _effects.emit(
                    DashboardEffect.ShowMessage(
                        formatErrorMessage(err, context.getString(R.string.msg_watchdog_restore_failed))
                    )
                )
            }
        }
    }

    private fun refreshOrConnect() {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val status = privilegeBridge.status.value
            if (status is PrivilegeStatus.PermissionRequired) {
                privilegeBridge.requestPermission()
            } else if (status !is PrivilegeStatus.Ready) {
                privilegeBridge.connect()
            }
            val result = telephonyRepository.refresh()
            _isBusy.value = false
            result.onFailure { err ->
                _effects.emit(
                    DashboardEffect.ShowMessage(
                        formatErrorMessage(err, context.getString(R.string.msg_sim_read_failed))
                    )
                )
            }
        }
    }

    private fun runPatch(mode: PatchOperationMode) {
        if (_isBusy.value) return
        val subId = _uiState.value.selectedSubId
        viewModelScope.launch {
            _isBusy.value = true
            val result = telephonyRepository.applyPatch(subId, mode) { progress ->
                _activeProgress.value = progress
            }
            _activeProgress.value = null
            _isBusy.value = false
            result.onSuccess { sim ->
                val msg = when (mode) {
                    PatchOperationMode.FULL_ONE_TAP ->
                        context.getString(R.string.msg_patch_full_done, sim.carrierName)
                    PatchOperationMode.IMS_ONLY ->
                        context.getString(R.string.msg_patch_ims_done, sim.carrierName)
                    PatchOperationMode.APN_ONLY ->
                        context.getString(R.string.msg_patch_apn_done, sim.carrierName)
                    PatchOperationMode.RESET_TO_STOCK ->
                        context.getString(R.string.msg_patch_reset_done, sim.carrierName)
                }
                _effects.emit(DashboardEffect.ShowMessage(msg))
            }.onFailure { err ->
                _effects.emit(
                    DashboardEffect.ShowMessage(
                        formatErrorMessage(err, context.getString(R.string.msg_patch_failed))
                    )
                )
            }
        }
    }

    private fun toggleFeature(transform: (ImsFeatureConfig) -> ImsFeatureConfig) {
        val subId = _uiState.value.selectedSubId
        viewModelScope.launch {
            telephonyRepository.updateFeatureConfig(subId, transform).onFailure { err ->
                _effects.emit(
                    DashboardEffect.ShowMessage(
                        formatErrorMessage(err, context.getString(R.string.msg_feature_update_failed))
                    )
                )
            }
        }
    }

    private fun setSipUserAgent(profile: SipUserAgentProfile) {
        val subId = _uiState.value.selectedSubId
        viewModelScope.launch {
            telephonyRepository.setSipUserAgent(subId, profile).onFailure { err ->
                _effects.emit(
                    DashboardEffect.ShowMessage(
                        formatErrorMessage(err, context.getString(R.string.msg_sip_ua_update_failed))
                    )
                )
            }
        }
    }

    private fun formatErrorMessage(err: Throwable, fallback: String): String {
        val root = err.cause ?: err
        val msg = err.message?.takeIf { it.isNotBlank() }
            ?: root.message?.takeIf { it.isNotBlank() }
        return if (msg != null) {
            msg.take(180)
        } else {
            "$fallback (${root.javaClass.simpleName})"
        }
    }

    private fun softRestartIms() {
        if (_isBusy.value) return
        val subId = _uiState.value.selectedSubId
        val useAirplane = _uiState.value.softRestartWithAirplaneMode
        viewModelScope.launch {
            _isBusy.value = true
            _activeProgress.value = PatchProgress(
                context.getString(R.string.msg_ims_restarting_title),
                context.getString(R.string.msg_ims_restarting_detail),
                0.6f
            )
            val result = telephonyRepository.softRestartIms(subId, useAirplane)
            _activeProgress.value = null
            _isBusy.value = false
            result.onSuccess {
                _effects.emit(DashboardEffect.ShowMessage(context.getString(R.string.msg_ims_restarted)))
            }.onFailure { err ->
                _effects.emit(
                    DashboardEffect.ShowMessage(
                        formatErrorMessage(err, context.getString(R.string.msg_ims_restart_failed))
                    )
                )
            }
        }
    }
}
