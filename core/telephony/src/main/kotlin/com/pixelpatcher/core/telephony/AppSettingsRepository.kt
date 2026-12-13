package com.pixelpatcher.core.telephony

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pixelpatcher.core.privilege.PrivilegeBackend
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.pixelPatcherDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pixel_patcher_settings"
)

@Singleton
class AppSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val EXPERT_MODE = booleanPreferencesKey("expert_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val PREFERRED_BACKEND = stringPreferencesKey("preferred_backend")
        val AUTO_REAPPLY_REBOOT = booleanPreferencesKey("auto_reapply_reboot")
        val SOFT_RESTART_AIRPLANE = booleanPreferencesKey("soft_restart_airplane")
        val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors")
        val LAST_BUILD_FINGERPRINT = stringPreferencesKey("last_build_fingerprint")
        val PATCHED_SUB_IDS = stringSetPreferencesKey("patched_sub_ids")
    }

    val settings: Flow<AppSettings> = context.pixelPatcherDataStore.data.map { prefs ->
        AppSettings(
            expertMode = prefs[Keys.EXPERT_MODE] ?: false,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            preferredBackend = prefs[Keys.PREFERRED_BACKEND]
                ?.let { raw -> PrivilegeBackend.entries.firstOrNull { it.name == raw } }
                ?: PrivilegeBackend.SHIZUKU,
            autoReapplyAfterReboot = prefs[Keys.AUTO_REAPPLY_REBOOT] ?: true,
            softRestartWithAirplaneMode = prefs[Keys.SOFT_RESTART_AIRPLANE] ?: false,
            dynamicColors = prefs[Keys.DYNAMIC_COLORS] ?: true,
            lastBuildFingerprint = prefs[Keys.LAST_BUILD_FINGERPRINT].orEmpty(),
            patchedSubIds = prefs[Keys.PATCHED_SUB_IDS]
                ?.mapNotNull { it.toIntOrNull() }
                ?.toSet()
                ?: emptySet()
        )
    }

    suspend fun setExpertMode(enabled: Boolean) {
        context.pixelPatcherDataStore.edit { it[Keys.EXPERT_MODE] = enabled }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.pixelPatcherDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setPreferredBackend(backend: PrivilegeBackend) {
        context.pixelPatcherDataStore.edit { it[Keys.PREFERRED_BACKEND] = backend.name }
    }

    suspend fun setAutoReapplyAfterReboot(enabled: Boolean) {
        context.pixelPatcherDataStore.edit { it[Keys.AUTO_REAPPLY_REBOOT] = enabled }
    }

    suspend fun setSoftRestartWithAirplaneMode(enabled: Boolean) {
        context.pixelPatcherDataStore.edit { it[Keys.SOFT_RESTART_AIRPLANE] = enabled }
    }

    suspend fun setDynamicColors(enabled: Boolean) {
        context.pixelPatcherDataStore.edit { it[Keys.DYNAMIC_COLORS] = enabled }
    }

    suspend fun setLastBuildFingerprint(fingerprint: String) {
        context.pixelPatcherDataStore.edit { it[Keys.LAST_BUILD_FINGERPRINT] = fingerprint }
    }

    suspend fun markSubPatched(subId: Int, currentFingerprint: String) {
        context.pixelPatcherDataStore.edit { prefs ->
            val current = prefs[Keys.PATCHED_SUB_IDS].orEmpty()
            prefs[Keys.PATCHED_SUB_IDS] = current + subId.toString()
            if (currentFingerprint.isNotBlank()) {
                prefs[Keys.LAST_BUILD_FINGERPRINT] = currentFingerprint
            }
        }
    }

    suspend fun clearSubPatched(subId: Int) {
        context.pixelPatcherDataStore.edit { prefs ->
            val current = prefs[Keys.PATCHED_SUB_IDS].orEmpty()
            prefs[Keys.PATCHED_SUB_IDS] = current - subId.toString()
        }
    }

    suspend fun clearAllPatchedSubs() {
        context.pixelPatcherDataStore.edit { prefs ->
            prefs[Keys.PATCHED_SUB_IDS] = emptySet()
        }
    }
}
