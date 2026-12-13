package com.pixelpatcher.core.diagnostics

import kotlinx.coroutines.flow.Flow

interface DiagnosticsEngine {
    fun runLiveTest(
        subId: Int,
        includeAirplaneCycle: Boolean,
        scenario: LiveTestScenario = LiveTestScenario.AUTO_FROM_CURRENT_STATE
    ): Flow<LiveTestProgress>
}
