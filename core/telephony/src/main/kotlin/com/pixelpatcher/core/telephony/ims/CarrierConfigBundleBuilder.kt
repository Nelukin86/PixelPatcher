package com.pixelpatcher.core.telephony.ims

import android.os.PersistableBundle
import com.pixelpatcher.core.telephony.ImsFeatureConfig
import com.pixelpatcher.core.telephony.SipUserAgentProfile

/**
 * Constructs both a human-readable CarrierConfig override map (for Expert Mode & unit tests)
 * and an AOSP-compliant [PersistableBundle] matching Android 14–17 Tensor/Shannon Pixel keys.
 */
object CarrierConfigBundleBuilder {

    const val STOCK_PIXEL_SIP_UA = "#MANUFACTURE#_#MODEL#_Android #AV#_#BUILD#"
    const val SHANNON_S26_SIP_UA = "Samsung-SM-S948B-IMS-Android16"

    fun buildKeyMap(
        features: ImsFeatureConfig,
        sipUserAgent: SipUserAgentProfile
    ): Map<String, String> = linkedMapOf<String, String>().apply {
        // VoLTE
        put("carrier_volte_available_bool", features.volte.toString())
        put("carrier_volte_provisioned_bool", features.volte.toString())
        put("carrier_volte_provisioning_required_bool", "false")
        put("editable_enhanced_4g_lte_bool", "true")
        put("hide_enhanced_4g_lte_bool", "false")
        put("carrier_volte_tty_supported_bool", features.volte.toString())

        // VoWiFi & Roaming & Safe SIP MSS
        put("carrier_wfc_ims_available_bool", features.vowifi.toString())
        put("carrier_default_wfc_ims_enabled_bool", features.vowifi.toString())
        put("carrier_default_wfc_ims_roaming_enabled_bool", features.vowifiRoaming.toString())
        put("carrier_wfc_supports_wifi_only_bool", features.vowifi.toString())
        put("editable_wfc_mode_bool", "true")
        put("editable_wfc_roaming_mode_bool", "true")
        put("carrier_volte_override_wfc_provisioning_bool", "true")
        if (features.vowifi && features.vowifiMssSize > 0) {
            put("ims.sip_mss_size_int", features.vowifiMssSize.toString())
        }

        // 5G SA/NSA & VoNR
        put("vonr_enabled_bool", features.vonr.toString())
        put("vonr_setting_visibility_bool", features.vonr.toString())
        put(
            "carrier_nr_availabilities_int_array",
            if (features.nr5gSaNsa) "[1, 2]" else "[1]"
        )

        // ViLTE & UT/XCAP & Cross-SIM Backup Calling
        put("carrier_vt_available_bool", features.vilte.toString())
        put("carrier_supports_ss_over_ut_bool", features.utXcap.toString())
        put("carrier_ut_provisioning_required_bool", "false")
        put("carrier_cross_sim_ims_available_bool", features.crossSimBackupCalling.toString())

        // 3GPP EVS (HD+ Voice)
        if (features.evsHdVoice) {
            put("imsvoice.evs_payload_type_int_array", "[127]")
            put("imsvoice.evs_codec_attribute_bitrate_int_array", "[3, 6]")
        }

        // Optional SIP User-Agent spoofing for carriers filtering Pixel models
        if (sipUserAgent == SipUserAgentProfile.SHANNON_SAMSUNG_S26) {
            put("ims.ims_user_agent_string", SHANNON_S26_SIP_UA)
        }
    }

    fun buildPersistableBundle(
        features: ImsFeatureConfig,
        sipUserAgent: SipUserAgentProfile
    ): PersistableBundle = PersistableBundle().apply {
        // VoLTE
        putBoolean("carrier_volte_available_bool", features.volte)
        putBoolean("carrier_volte_provisioned_bool", features.volte)
        putBoolean("carrier_volte_provisioning_required_bool", false)
        putBoolean("editable_enhanced_4g_lte_bool", true)
        putBoolean("hide_enhanced_4g_lte_bool", false)
        putBoolean("carrier_volte_tty_supported_bool", features.volte)

        // VoWiFi & Roaming & Safe SIP MSS
        putBoolean("carrier_wfc_ims_available_bool", features.vowifi)
        putBoolean("carrier_default_wfc_ims_enabled_bool", features.vowifi)
        putBoolean("carrier_default_wfc_ims_roaming_enabled_bool", features.vowifiRoaming)
        putBoolean("carrier_wfc_supports_wifi_only_bool", features.vowifi)
        putBoolean("editable_wfc_mode_bool", true)
        putBoolean("editable_wfc_roaming_mode_bool", true)
        putBoolean("carrier_volte_override_wfc_provisioning_bool", true)
        if (features.vowifi && features.vowifiMssSize > 0) {
            putInt("ims.sip_mss_size_int", features.vowifiMssSize)
        }

        // 5G SA/NSA & VoNR
        putBoolean("vonr_enabled_bool", features.vonr)
        putBoolean("vonr_setting_visibility_bool", features.vonr)
        putIntArray(
            "carrier_nr_availabilities_int_array",
            if (features.nr5gSaNsa) intArrayOf(1, 2) else intArrayOf(1)
        )

        // ViLTE & UT/XCAP & Cross-SIM Backup Calling
        putBoolean("carrier_vt_available_bool", features.vilte)
        putBoolean("carrier_supports_ss_over_ut_bool", features.utXcap)
        putBoolean("carrier_ut_provisioning_required_bool", false)
        putBoolean("carrier_cross_sim_ims_available_bool", features.crossSimBackupCalling)

        // 3GPP EVS (HD+ Voice) nested bundles matching Android 14-17 Pixel Shannon schema
        if (features.evsHdVoice) {
            attachEvsBundles(this)
        }

        // SIP User-Agent override (only override when user/preset selects Shannon S26)
        if (sipUserAgent == SipUserAgentProfile.SHANNON_SAMSUNG_S26) {
            putString("ims.ims_user_agent_string", SHANNON_S26_SIP_UA)
        }
    }

    fun attachEvsBundles(target: PersistableBundle) {
        val codecPayloads = PersistableBundle().apply {
            putIntArray("imsvoice.evs_payload_type_int_array", intArrayOf(127))
            putIntArray("imsvoice.amrwb_payload_type_int_array", intArrayOf(100, 105))
            putIntArray("imsvoice.amrnb_payload_type_int_array", intArrayOf(98, 103))
            putIntArray("imsvoice.dtmfwb_payload_type_int_array", intArrayOf(96))
            putIntArray("imsvoice.dtmfnb_payload_type_int_array", intArrayOf(97))
        }
        target.putPersistableBundle("imsvoice.audio_codec_capability_payload_types_bundle", codecPayloads)

        val evsDesc = PersistableBundle().apply {
            putPersistableBundle(
                "127",
                PersistableBundle().apply {
                    putIntArray("imsvoice.evs_codec_attribute_bitrate_int_array", intArrayOf(3, 6))
                }
            )
        }
        target.putPersistableBundle("imsvoice.evs_payload_description_bundle", evsDesc)
    }
}
