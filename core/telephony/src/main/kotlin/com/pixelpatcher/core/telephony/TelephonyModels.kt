package com.pixelpatcher.core.telephony

import com.pixelpatcher.core.privilege.PrivilegeBackend
import kotlinx.serialization.Serializable

enum class ImsRegistrationState {
    REGISTERED_VOLTE,
    REGISTERED_VOWIFI,
    REGISTERED_VONR,
    NATIVE_READY,
    NOT_REGISTERED,
    REJECTED_BY_CARRIER
}

enum class SipUserAgentProfile {
    STOCK_PIXEL,
    SHANNON_SAMSUNG_S26
}

data class ImsFeatureConfig(
    val volte: Boolean = false,
    val vowifi: Boolean = false,
    val vowifiRoaming: Boolean = false,
    val vonr: Boolean = false,
    val nr5gSaNsa: Boolean = false,
    val vilte: Boolean = false,
    val utXcap: Boolean = false,
    val crossSimBackupCalling: Boolean = false,
    val evsHdVoice: Boolean = false,
    val persistentSimInfoOptIn: Boolean = false,
    val vowifiMssSize: Int = 1350
)

data class SimSlotInfo(
    val subId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val mcc: String,
    val mnc: String,
    val isEsim: Boolean,
    val isActive: Boolean = true,
    val imsState: ImsRegistrationState,
    val isNativelySupported: Boolean = false,
    val isPatched: Boolean = false,
    val activePresetName: String? = null,
    val features: ImsFeatureConfig = ImsFeatureConfig(),
    val sipUserAgent: SipUserAgentProfile = SipUserAgentProfile.STOCK_PIXEL
) {
    val mccMnc: String get() = "$mcc-$mnc"
}

/**
 * Standard Android bearer bitmask flags for preventing 3G / P-CSCF fallback lockouts.
 */
object BearerBitmask {
    const val LTE = 1 shl 13       // 8192 (NETWORK_TYPE_LTE = 13 -> bit 12/13 depending on 1-indexed TelephonyManager)
    const val IWLAN = 1 shl 17     // 131072
    const val NR = 1 shl 19        // 524288
    const val LTE_IWLAN_NR = LTE or IWLAN or NR

    fun format(bitmask: Int): String {
        if (bitmask == 0) return "UNSPECIFIED"
        val labels = buildList {
            if ((bitmask and LTE) != 0) add("LTE")
            if ((bitmask and IWLAN) != 0) add("IWLAN")
            if ((bitmask and NR) != 0) add("NR")
        }
        return if (labels.isEmpty()) "0x${bitmask.toString(16)}" else labels.joinToString(" | ")
    }
}

@Serializable
data class ApnProfile(
    val id: Long,
    val subId: Int,
    val name: String,
    val apn: String,
    val types: Set<String>,
    val protocol: String = "IPV4V6",
    val roamingProtocol: String = "IPV4V6",
    val bearerBitmask: Int = 0,
    val mtuV4: Int = 1420,
    val mtuV6: Int = 1420,
    val userEditable: Boolean = true,
    val readOnly: Boolean = false,
    val isSystemDefault: Boolean = false
)

enum class ApnIssueCode {
    MISSING_IMS_APN,
    MISSING_XCAP_APN,
    MISSING_BEARER_BITMASK,
    SUBOPTIMAL_PROTOCOL,
    MISSING_MTU_V4_V6
}

data class ApnAuditResult(
    val subId: Int,
    val hasValidImsApn: Boolean,
    val hasValidXcapApn: Boolean,
    val hasRecommendedBearerMask: Boolean,
    val hasRecommendedMtu: Boolean,
    val issues: List<ApnIssueCode>,
    val apns: List<ApnProfile>,
    val hasBackup: Boolean,
    val lastBackupTimestampMs: Long? = null
) {
    val isHealthy: Boolean get() = issues.isEmpty()
}

@Serializable
data class ApnBackupSnapshot(
    val subId: Int,
    val mccMnc: String,
    val createdAtMs: Long,
    val entries: List<ApnProfile>
)

enum class PatchOperationMode {
    FULL_ONE_TAP,
    IMS_ONLY,
    APN_ONLY,
    RESET_TO_STOCK
}

data class PatchProgress(
    val stepTitle: String,
    val stepDetail: String,
    val fraction: Float
)

data class AppSettings(
    val expertMode: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val preferredBackend: PrivilegeBackend = PrivilegeBackend.SHIZUKU,
    val autoReapplyAfterReboot: Boolean = true,
    val softRestartWithAirplaneMode: Boolean = false,
    val dynamicColors: Boolean = true,
    val lastBuildFingerprint: String = "",
    val patchedSubIds: Set<Int> = emptySet()
)

enum class CarrierConfigValueType {
    BOOLEAN,
    INT,
    STRING,
    INT_ARRAY
}

data class CarrierConfigEntry(
    val key: String,
    val value: String,
    val stockValue: String?,
    val isOverridden: Boolean,
    val valueType: CarrierConfigValueType
)
