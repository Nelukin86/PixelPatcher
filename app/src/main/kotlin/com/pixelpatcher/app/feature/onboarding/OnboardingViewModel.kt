package com.pixelpatcher.app.feature.onboarding

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelpatcher.core.diagnostics.PiiRedactor
import com.pixelpatcher.core.privilege.PrivilegeBackend
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.privilege.PrivilegeSmokeTestRunner
import com.pixelpatcher.core.privilege.PrivilegeStatus
import com.pixelpatcher.core.privilege.SmokeTestReport
import com.pixelpatcher.core.telephony.AppSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class OnboardingStep(val index: Int) {
    WELCOME(0),
    CHOOSE_ACCESS(1),
    VERIFY_READY(2)
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val previousStepIndex: Int = 0,
    val selectedBackend: PrivilegeBackend = PrivilegeBackend.SHIZUKU,
    val privilegeStatus: PrivilegeStatus = PrivilegeStatus.Disconnected,
    val isCheckingConnection: Boolean = false,
    val isRunningSmokeTest: Boolean = false,
    val smokeTestReport: SmokeTestReport? = null,
    val deviceModel: String = formatCompactDeviceModel(Build.MANUFACTURER, Build.MODEL),
    val androidVersionLabel: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
)

private fun formatCompactDeviceModel(manufacturer: String?, model: String?): String {
    val cleanMfg = manufacturer?.trim().orEmpty()
    val cleanModel = model?.trim().orEmpty()
    if (cleanModel.isEmpty()) return cleanMfg.ifEmpty { "Pixel" }
    if (cleanMfg.equals("Google", ignoreCase = true) && cleanModel.contains("Pixel", ignoreCase = true)) {
        return cleanModel
    }
    return if (cleanMfg.isEmpty() || cleanModel.startsWith(cleanMfg, ignoreCase = true)) {
        cleanModel
    } else {
        "$cleanMfg $cleanModel"
    }
}

sealed interface OnboardingIntent {
    data object NextStep : OnboardingIntent
    data object PreviousStep : OnboardingIntent
    data class SelectBackend(val backend: PrivilegeBackend) : OnboardingIntent
    data object RequestPrivilegePermission : OnboardingIntent
    data object RunConnectionCheck : OnboardingIntent
    data object RunSmokeTest : OnboardingIntent
    data object FinishOnboarding : OnboardingIntent
}

sealed interface OnboardingEffect {
    data object NavigateToDashboard : OnboardingEffect
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val privilegeBridge: PrivilegeBridge,
    private val smokeTestRunner: PrivilegeSmokeTestRunner,
    private val settingsRepository: AppSettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<OnboardingEffect>()
    val effects: SharedFlow<OnboardingEffect> = _effects.asSharedFlow()

    init {
        viewModelScope.launch {
            privilegeBridge.status.collect { status ->
                _uiState.update {
                    it.copy(
                        privilegeStatus = status,
                        isCheckingConnection = status is PrivilegeStatus.Connecting
                    )
                }
            }
        }
        viewModelScope.launch {
            privilegeBridge.activeBackend.collect { backend ->
                _uiState.update { it.copy(selectedBackend = backend) }
            }
        }
    }

    fun onIntent(intent: OnboardingIntent) {
        when (intent) {
            OnboardingIntent.NextStep -> {
                val current = _uiState.value.step
                val next = OnboardingStep.entries.getOrNull(current.index + 1) ?: return
                _uiState.update { it.copy(previousStepIndex = current.index, step = next) }
                if (next == OnboardingStep.VERIFY_READY) {
                    runConnectionCheck()
                }
            }
            OnboardingIntent.PreviousStep -> {
                val current = _uiState.value.step
                val prev = OnboardingStep.entries.getOrNull(current.index - 1) ?: return
                _uiState.update { it.copy(previousStepIndex = current.index, step = prev) }
            }
            is OnboardingIntent.SelectBackend -> {
                _uiState.update { it.copy(selectedBackend = intent.backend, smokeTestReport = null) }
                viewModelScope.launch {
                    settingsRepository.setPreferredBackend(intent.backend)
                    privilegeBridge.selectBackend(intent.backend)
                }
            }
            OnboardingIntent.RequestPrivilegePermission -> {
                viewModelScope.launch {
                    privilegeBridge.requestPermission()
                }
            }
            OnboardingIntent.RunConnectionCheck -> runConnectionCheck()
            OnboardingIntent.RunSmokeTest -> runSmokeTest()
            OnboardingIntent.FinishOnboarding -> {
                viewModelScope.launch {
                    settingsRepository.setOnboardingCompleted(true)
                    _effects.emit(OnboardingEffect.NavigateToDashboard)
                }
            }
        }
    }

    private fun runConnectionCheck() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingConnection = true) }
            privilegeBridge.selectBackend(_uiState.value.selectedBackend)
            _uiState.update { it.copy(isCheckingConnection = false) }
        }
    }

    private fun runSmokeTest() {
        if (_uiState.value.isRunningSmokeTest) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningSmokeTest = true) }
            val report = smokeTestRunner.run(sanitizer = PiiRedactor::redact)
            _uiState.update { it.copy(isRunningSmokeTest = false, smokeTestReport = report) }
        }
    }
}
