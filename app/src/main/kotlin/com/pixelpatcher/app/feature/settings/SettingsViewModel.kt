package com.pixelpatcher.app.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelpatcher.app.R
import com.pixelpatcher.core.diagnostics.PiiRedactor
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeSmokeTestRunner
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.privilege.SmokeTestReport
import com.pixelpatcher.core.telephony.AppSettings
import com.pixelpatcher.core.telephony.AppSettingsRepository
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

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val privilegeStatus: PrivilegeStatus = PrivilegeStatus.Disconnected,
    val activeBackend: PrivilegeBackend = PrivilegeBackend.SHIZUKU,
    val isRunningSmokeTest: Boolean = false,
    val smokeTestReport: SmokeTestReport? = null
)

sealed interface SettingsIntent {
    data class SetExpertMode(val enabled: Boolean) : SettingsIntent
    data class SetDynamicColors(val enabled: Boolean) : SettingsIntent
    data class SelectBackend(val backend: PrivilegeBackend) : SettingsIntent
    data object RequestPrivilegePermission : SettingsIntent
    data object ReconnectPrivilege : SettingsIntent
    data object RunSmokeTest : SettingsIntent
    data class SetAutoReapply(val enabled: Boolean) : SettingsIntent
    data class SetSoftRestartAirplane(val enabled: Boolean) : SettingsIntent
    data object ResetAllToStock : SettingsIntent
}

sealed interface SettingsEffect {
    data class ShowMessage(val message: String) : SettingsEffect
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: AppSettingsRepository,
    private val privilegeBridge: PrivilegeBridge,
    private val smokeTestRunner: PrivilegeSmokeTestRunner,
    private val telephonyRepository: TelephonyRepository
) : ViewModel() {

    private val _smokeRunning = MutableStateFlow(false)
    private val _smokeReport = MutableStateFlow<SmokeTestReport?>(null)

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<SettingsEffect>()
    val effects: SharedFlow<SettingsEffect> = _effects.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                settingsRepository.settings,
                privilegeBridge.status,
                privilegeBridge.activeBackend,
                _smokeRunning,
                _smokeReport
            ) { settings, status, backend, smokeRunning, smokeReport ->
                SettingsUiState(
                    settings = settings,
                    privilegeStatus = status,
                    activeBackend = backend,
                    isRunningSmokeTest = smokeRunning,
                    smokeTestReport = smokeReport
                )
            }.collect { _uiState.value = it }
        }
    }

    fun onIntent(intent: SettingsIntent) {
        viewModelScope.launch {
            when (intent) {
                is SettingsIntent.SetExpertMode -> settingsRepository.setExpertMode(intent.enabled)
                is SettingsIntent.SetDynamicColors -> settingsRepository.setDynamicColors(intent.enabled)
                is SettingsIntent.SelectBackend -> {
                    _smokeReport.value = null
                    settingsRepository.setPreferredBackend(intent.backend)
                    privilegeBridge.selectBackend(intent.backend)
                }
                SettingsIntent.RequestPrivilegePermission -> {
                    privilegeBridge.requestPermission()
                }
                SettingsIntent.ReconnectPrivilege -> {
                    privilegeBridge.connect()
                }
                SettingsIntent.RunSmokeTest -> runSmokeTest()
                is SettingsIntent.SetAutoReapply -> settingsRepository.setAutoReapplyAfterReboot(intent.enabled)
                is SettingsIntent.SetSoftRestartAirplane -> settingsRepository.setSoftRestartWithAirplaneMode(intent.enabled)
                SettingsIntent.ResetAllToStock -> {
                    telephonyRepository.resetAllToStock()
                        .onSuccess {
                            _effects.emit(SettingsEffect.ShowMessage(context.getString(R.string.msg_reset_all_done)))
                        }
                        .onFailure { err ->
                            _effects.emit(
                                SettingsEffect.ShowMessage(
                                    err.message ?: context.getString(R.string.msg_reset_all_failed)
                                )
                            )
                        }
                }
            }
        }
    }

    private fun runSmokeTest() {
        if (_smokeRunning.value) return
        viewModelScope.launch {
            _smokeRunning.value = true
            val report = smokeTestRunner.run(sanitizer = PiiRedactor::redact)
            _smokeReport.value = report
            _smokeRunning.value = false
            _uiState.update { it.copy(isRunningSmokeTest = false, smokeTestReport = report) }
        }
    }
}
