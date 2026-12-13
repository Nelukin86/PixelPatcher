package com.pixelpatcher.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.pixelpatcher.app.navigation.PixelPatcherRoot
import com.pixelpatcher.app.watchdog.WatchdogCoordinator
import com.pixelpatcher.core.designsystem.theme.PixelPatcherTheme
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.telephony.AppSettings
import com.pixelpatcher.core.telephony.AppSettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: AppSettingsRepository

    @Inject
    lateinit var privilegeBridge: PrivilegeBridge

    @Inject
    lateinit var watchdogCoordinator: WatchdogCoordinator

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        lifecycleScope.launch {
            val savedBackend = settingsRepository.settings.first().preferredBackend
            privilegeBridge.selectBackend(savedBackend)
            watchdogCoordinator.evaluateAndHandle(triggeredByBootOrOta = false)
        }

        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            PixelPatcherTheme(dynamicColor = settings.dynamicColors) {
                PixelPatcherRoot(settings = settings)
            }
        }
    }
}
