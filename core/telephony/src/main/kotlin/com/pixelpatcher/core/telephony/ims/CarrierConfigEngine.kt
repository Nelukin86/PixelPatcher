package com.pixelpatcher.core.telephony.ims

import android.content.Context
import android.os.PersistableBundle
import android.os.Process
import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.telephony.CarrierConfigEntry
import com.pixelpatcher.core.telephony.CarrierConfigValueType
import com.pixelpatcher.core.telephony.ImsFeatureConfig
import com.pixelpatcher.core.telephony.SipUserAgentProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

data class CarrierConfigApplyOutcome(
    val persistentApplied: Boolean,
    val transportMode: String,
    val appliedKeys: Map<String, String>,
    val voImsOptInUpdated: Boolean
)

/**
 * Applies and resets `ICarrierConfigLoader.overrideConfig` + persistent `ISub` VoIMS opt-in flags.
 *
 * Implements 3-tier compatibility across Android 14–17:
 * 1. Direct `IPixelShellService.overrideCarrierConfig` (persistent=true, Android 14–15 / root)
 * 2. Automatic transient fallback (`persistent=false`) on Android 16 QPR2+ / 17 shell restriction
 * 3. In-process `PixelInstrumentation` (`INSTR_FLAG_NO_RESTART`) + `startDelegateShellPermissionIdentity`
 *    broker when direct shell calls receive `SecurityException` (CVE-2025-48617)
 */
@Singleton
class CarrierConfigEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val privilegeBridge: PrivilegeBridge
) {
    suspend fun applyFeatures(
        subId: Int,
        features: ImsFeatureConfig,
        sipUserAgent: SipUserAgentProfile,
        persistent: Boolean = true
    ): Result<CarrierConfigApplyOutcome> {
        val keyMap = CarrierConfigBundleBuilder.buildKeyMap(features, sipUserAgent)
        val bundle = CarrierConfigBundleBuilder.buildPersistableBundle(features, sipUserAgent)

        val overrideRes = applyOverrideBundle(subId, bundle, persistent)
            .getOrElse { return Result.failure(it) }

        val optInUpdated = applySubscriptionOptInProperties(subId, features)

        return Result.success(
            CarrierConfigApplyOutcome(
                persistentApplied = overrideRes.contains("PERSISTENT") && !overrideRes.contains("NON_PERSISTENT"),
                transportMode = overrideRes,
                appliedKeys = keyMap,
                voImsOptInUpdated = optInUpdated
            )
        )
    }

    suspend fun applyCustomOverrides(
        subId: Int,
        entries: List<CarrierConfigEntry>,
        preserveEvsBundles: Boolean = false,
        persistent: Boolean = true
    ): Result<String> {
        val scalarEntries = entries.filterNot { CarrierConfigEntryMapper.isOpaqueBundleValue(it.value) }
        if (scalarEntries.isEmpty() && !preserveEvsBundles) {
            return resetToStock(subId)
        }

        val bundle = PersistableBundle()
        if (preserveEvsBundles) {
            CarrierConfigBundleBuilder.attachEvsBundles(bundle)
        }

        for (entry in scalarEntries) {
            when (entry.valueType) {
                CarrierConfigValueType.BOOLEAN -> {
                    val v = CarrierConfigEntryMapper.parseBooleanValue(entry.value)
                        .getOrElse { return Result.failure(it) }
                    bundle.putBoolean(entry.key, v)
                }
                CarrierConfigValueType.INT -> {
                    val v = CarrierConfigEntryMapper.parseIntValue(entry.value)
                        .getOrElse { return Result.failure(it) }
                    bundle.putInt(entry.key, v)
                }
                CarrierConfigValueType.INT_ARRAY -> {
                    val v = CarrierConfigEntryMapper.parseIntArrayValue(entry.value)
                        .getOrElse { return Result.failure(it) }
                    bundle.putIntArray(entry.key, v)
                }
                CarrierConfigValueType.STRING -> {
                    bundle.putString(entry.key, entry.value)
                }
            }
        }

        return applyOverrideBundle(subId, bundle, persistent)
    }

    suspend fun resetToStock(subId: Int): Result<String> {
        return applyOverrideBundle(subId, bundle = null, persistent = true)
    }

    private suspend fun applyOverrideBundle(
        subId: Int,
        bundle: PersistableBundle?,
        persistent: Boolean
    ): Result<String> {
        val direct = privilegeBridge.overrideCarrierConfig(subId, bundle, persistent)
        if (direct.isSuccess) {
            val out = direct.getOrThrow()
            if (out.isSuccess) {
                return Result.success(out.stdout.ifBlank { "APPLIED" })
            }
            if (out.exitCode == 403 || out.stdout == "DELEGATION_REQUIRED") {
                return applyViaInstrumentationDelegation(subId, bundle, persistent)
            }
            return Result.failure(IllegalStateException(out.stderr.ifBlank { "overrideConfig failed (${out.exitCode})" }))
        }
        return Result.failure(direct.exceptionOrNull() ?: IllegalStateException("overrideConfig failed"))
    }

    private suspend fun applyViaInstrumentationDelegation(
        subId: Int,
        bundle: PersistableBundle?,
        persistent: Boolean
    ): Result<String> {
        val deferred = CompletableDeferred<Result<String>>()
        val myUid = Process.myUid()
        val delegatedPerms = listOf(
            "android.permission.MODIFY_PHONE_STATE",
            "android.permission.READ_PRIVILEGED_PHONE_STATE"
        )

        CarrierConfigDelegationBroker.enqueue(
            CarrierConfigDelegationBroker.PendingRequest(
                subId = subId,
                bundle = bundle,
                persistent = persistent,
                beforeInvoke = {
                    runBlocking {
                        privilegeBridge.startShellPermissionDelegation(myUid, delegatedPerms)
                    }
                },
                afterInvoke = {
                    runBlocking {
                        privilegeBridge.stopShellPermissionDelegation()
                    }
                },
                result = deferred
            )
        )

        val startRes = privilegeBridge.startInstrumentationNoRestart(
            packageName = context.packageName,
            runnerClass = PixelInstrumentation::class.java.name
        )

        // With `am instrument --no-restart -w`, PixelInstrumentation completes `deferred`
        // before startInstrumentationNoRestart returns. Prefer the completed result if available.
        if (deferred.isCompleted) {
            return runCatching { deferred.await() }.fold(
                onSuccess = { it },
                onFailure = { err -> Result.failure(err) }
            )
        }

        if (startRes.isFailure || startRes.getOrNull()?.isSuccess != true) {
            CarrierConfigDelegationBroker.consume()
            val detail = startRes.exceptionOrNull()?.message
                ?: startRes.getOrNull()?.stderr?.takeIf { it.isNotBlank() }
                ?: startRes.getOrNull()?.stdout?.takeIf { it.isNotBlank() }
                ?: "Failed to start PixelInstrumentation"
            return Result.failure(IllegalStateException(detail))
        }

        return runCatching {
            withTimeout(12_000L) { deferred.await() }
        }.fold(
            onSuccess = { it },
            onFailure = { err ->
                CarrierConfigDelegationBroker.consume()
                Result.failure(err)
            }
        )
    }

    private suspend fun applySubscriptionOptInProperties(
        subId: Int,
        features: ImsFeatureConfig
    ): Boolean {
        val props = buildList {
            if (features.persistentSimInfoOptIn) {
                add("voims_opt_in_status" to if (features.volte || features.vowifi) "1" else "0")
            }
            add("volte_vt_enabled" to if (features.volte) "1" else "0")
            add("wfc_ims_enabled" to if (features.vowifi) "1" else "0")
            add("wfc_ims_roaming_enabled" to if (features.vowifiRoaming) "1" else "0")
            add("cross_sim_calling_enabled" to if (features.crossSimBackupCalling) "1" else "0")
        }
        var anySuccess = false
        for ((key, value) in props) {
            val res = privilegeBridge.setSubscriptionProperty(subId, key, value)
            if (res.getOrNull()?.isSuccess == true) {
                anySuccess = true
            }
        }
        return anySuccess
    }
}
