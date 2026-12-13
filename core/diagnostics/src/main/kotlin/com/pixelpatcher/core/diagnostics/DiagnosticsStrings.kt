package com.pixelpatcher.core.diagnostics

import android.content.Context
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction over Android string resources for `:core:diagnostics` so production code
 * resolves 100% through `values/strings.xml` and `values-ru/strings.xml` while JVM unit
 * tests can run cleanly with [DefaultDiagnosticsStrings].
 */
interface DiagnosticsStrings {
    fun get(@StringRes resId: Int, vararg args: Any): String
}

@Singleton
class AndroidDiagnosticsStrings @Inject constructor(
    @ApplicationContext private val context: Context
) : DiagnosticsStrings {
    override fun get(@StringRes resId: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(resId) else context.getString(resId, *args)
}

/**
 * Pure JVM English fallback for unit tests where no Android [Context] is present.
 */
object DefaultDiagnosticsStrings : DiagnosticsStrings {
    override fun get(@StringRes resId: Int, vararg args: Any): String {
        val template = when (resId) {
            R.string.diag_stage_waiting -> "Waiting..."
            R.string.diag_bridge_disconnected_headline -> "Shizuku privilege bridge is not connected"
            R.string.diag_bridge_disconnected_explanation -> "Active Shizuku / Sui shell access (UID 2000) is required."
            R.string.diag_bridge_disconnected_action -> "Open Settings and grant Shizuku permission."
            R.string.diag_bridge_disconnected_stage -> "PrivilegeBridge is disconnected"
            R.string.diag_stage1_running -> "Reading dumpsys carrier_config and dumpsys isub..."
            R.string.diag_stage1_profile_override -> "overrides active"
            R.string.diag_stage1_profile_stock -> "stock profile"
            R.string.diag_stage1_slot_detail -> "slotIndex=%1\$d, subId=%2\$d (%3\$s)"
            R.string.diag_stage1_summary_enabled -> "VoLTE=%1\$s, VoWiFi=%2\$s (%3\$s)"
            R.string.diag_stage1_tag_patched -> "patched"
            R.string.diag_stage1_tag_native -> "native"
            R.string.diag_stage1_summary_disabled -> "VoLTE disabled in CarrierConfig (carrier_volte_available_bool=false)"
            R.string.diag_stage1_error_prefix -> "Stage 1 (CarrierConfig): %1\$s"
            R.string.diag_stage2_running -> "Checking ImsResolver, ImsService, and toggles..."
            R.string.diag_stage2_service_not_found -> "not found"
            R.string.diag_stage2_service_detail -> "ImsService: %1\$s (bound=%2\$s)"
            R.string.diag_stage2_mmtel_detail -> "MMTEL Feature: %1\$s"
            R.string.diag_stage2_toggles_detail -> "SIM toggles: 4G/VoLTE=%1\$s, VoWiFi=%2\$s, VoIMS Opt-In=%3\$s"
            R.string.diag_stage2_summary_ready -> "ImsService bound (%1\$s), MMTEL READY"
            R.string.diag_stage2_summary_bound_not_ready -> "ImsService bound, waiting for MMTEL READY"
            R.string.diag_stage2_summary_unbound -> "ImsService is not bound for slot %1\$d"
            R.string.diag_stage2_error_prefix -> "Stage 2 (IMS Stack): %1\$s"
            R.string.diag_stage2_caps_live -> "MmTelCapabilities (live): Voice=%1\$s, Video=%2\$s, UT=%3\$s, SMS=%4\$s"

            R.string.diag_phase_a_running -> "Testing VoWiFi (IWLAN) with Wi-Fi Preferred..."
            R.string.diag_phase_a_skipped_summary -> "Skipped — Wi-Fi is not connected"
            R.string.diag_phase_a_skipped_detail -> "Connect to Wi-Fi to run Phase A (VoWiFi / IWLAN) diagnostics."
            R.string.diag_phase_a_wfc_switched -> "Set wfc_ims_enabled=1, wfc_ims_mode=2 (Wi-Fi Preferred; Wi-Fi kept ON)"
            R.string.diag_phase_a_pdn_detail -> "IWLAN IMS PDN: %1\$s (%2\$s/%3\$s, iface=%4\$s, fail=%5\$s)"
            R.string.diag_phase_a_pdn_absent -> "IWLAN IMS PDN: not established"
            R.string.diag_phase_a_sip_ok -> "IWLAN SIP / IMS: registered (%1\$s)"
            R.string.diag_phase_a_sip_fail -> "IWLAN SIP / IMS: not registered (%1\$s)"
            R.string.diag_phase_a_summary_ok -> "VoWiFi registered (%1\$s)"
            R.string.diag_phase_a_summary_epdg -> "VoWiFi error: ePDG / IPSec Wi-Fi tunnel failed"
            R.string.diag_phase_a_summary_sip -> "VoWiFi rejected: SIP %1\$d %2\$s"
            R.string.diag_phase_a_summary_pdn_fail -> "VoWiFi IWLAN PDN failed: %1\$s"
            R.string.diag_phase_a_summary_not_reg -> "VoWiFi did not register over IWLAN"
            R.string.diag_phase_a_error_prefix -> "Phase A (VoWiFi): %1\$s"

            R.string.diag_phase_b_isolating -> "Closing IWLAN cleanly before testing cellular VoLTE..."
            R.string.diag_phase_b_running_airplane -> "Cycling Airplane Mode (4s) and testing cellular VoLTE (WWAN)..."
            R.string.diag_phase_b_running_passive -> "Testing cellular VoLTE (WWAN / 4G) without turning off Wi-Fi..."
            R.string.diag_phase_b_isolated_note -> "Radio buffer isolated after IWLAN teardown (wfc_ims_enabled=0)"
            R.string.diag_phase_b_pdn_detail -> "WWAN IMS PDN: %1\$s (%2\$s/%3\$s, iface=%4\$s, fail=%5\$s)"
            R.string.diag_phase_b_pdn_absent -> "WWAN IMS PDN: not established (active PDNs: %1\$d)"
            R.string.diag_phase_b_sip_ok -> "WWAN SIP / IMS: registered (%1\$s)"
            R.string.diag_phase_b_sip_fail -> "WWAN SIP / IMS: not registered (%1\$s)"
            R.string.diag_phase_b_summary_ok -> "VoLTE registered (%1\$s)"
            R.string.diag_phase_b_summary_sip -> "VoLTE rejected: SIP %1\$d %2\$s"
            R.string.diag_phase_b_summary_pdn_fail -> "Cellular IMS PDN rejected: %1\$s"
            R.string.diag_phase_b_summary_no_apn -> "Missing valid IMS APN in telephony.db"
            R.string.diag_phase_b_summary_not_reg -> "VoLTE not registered (%1\$s, VoPS=%2\$s)"
            R.string.diag_phase_b_error_prefix -> "Phase B (VoLTE): %1\$s"

            R.string.diag_stage3_network_detail -> "Network: voice=%1\$s, data=%2\$s (%3\$s)"
            R.string.diag_stage3_vops_supported -> "Cell tower VoPS: supported (mVopsSupport=2)"
            R.string.diag_stage3_vops_unsupported -> "Cell tower VoPS: NOT supported (mVopsSupport=1)"
            R.string.diag_stage3_apn_present -> "IMS APN in telephony.db: found"
            R.string.diag_stage3_apn_missing -> "IMS APN in telephony.db: missing"
            R.string.diag_stage3_fail_causes -> "DataFailCause in radio log: %1\$s"
            R.string.diag_stage3_fail_causes_historical -> "Historical DataFailCause in radio buffer (ignored — live IMS PDN is CONNECTED): %1\$s"
            R.string.diag_stage4_not_in_buffer -> "not observed in phase window"
            R.string.diag_stage4_sip_detail -> "Latest SIP code: %1\$d %2\$s"
            R.string.diag_stage4_reason_detail -> "ImsReasonInfo: %1\$s (%2\$s)"
            R.string.diag_stage4_epdg_detail -> "Detected ePDG / IPSec / IWLAN tunnel errors"
            R.string.diag_stage_failed_summary -> "Stage error: %1\$s"
            R.string.diag_ipc_interrupted_headline -> "Diagnostics interrupted by IPC failure"
            R.string.diag_ipc_interrupted_explanation -> "Errors occurred while reading system logs: %1\$s."
            R.string.diag_ipc_interrupted_action -> "Reconnect Shizuku in Settings and re-run Live Test."
            R.string.diag_unexpected_headline -> "Live Test execution error"
            R.string.diag_unexpected_explanation -> "Unexpected diagnostic error: %1\$s"
            R.string.diag_unexpected_action -> "Check Shizuku status in Settings and retry Live Test."

            R.string.verdict_matrix_both_ok_headline -> "Both VoLTE and VoWiFi are working"
            R.string.verdict_matrix_both_ok_explanation -> "Both cellular VoLTE (WWAN) and Wi-Fi Calling (IWLAN) registered cleanly on %1\$s."
            R.string.verdict_matrix_both_ok_action -> "No further action required — original Wi-Fi Calling settings restored."

            R.string.verdict_matrix_vowifi_ok_volte_blocked_headline -> "VoWiFi works, but carrier blocks cellular VoLTE"
            R.string.verdict_matrix_vowifi_ok_volte_blocked_explanation -> "Your Pixel and IMS account work properly (confirmed via VoWiFi), but %1\$s rejects the cellular LTE ims PDN (%2\$s)."
            R.string.verdict_matrix_vowifi_ok_volte_blocked_action -> "Contact %1\$s support to request VoLTE reprovisioning for this SIM."
            R.string.verdict_matrix_vowifi_ok_volte_generic_explanation -> "Your Pixel and IMS account work properly (confirmed via VoWiFi), but cellular LTE VoLTE did not register on %1\$s."
            R.string.verdict_matrix_vowifi_ok_volte_generic_action_no_cycle -> "Enable Cycle Airplane Mode and re-run Live Test, or request VoLTE reprovisioning from %1\$s support."
            R.string.verdict_matrix_vowifi_ok_volte_generic_action_cycled -> "Request VoLTE reprovisioning from %1\$s support or verify IMS APN settings."
            R.string.verdict_matrix_vowifi_ok_volte_novops_headline -> "VoWiFi works, but this LTE tower lacks VoLTE"
            R.string.verdict_matrix_vowifi_ok_volte_apn_headline -> "VoWiFi works, but cellular IMS APN needs repair"

            R.string.verdict_matrix_vowifi_fail_volte_ok_headline -> "Cellular VoLTE works — Wi-Fi Calling issue"
            R.string.verdict_matrix_vowifi_fail_volte_ok_explanation -> "Cellular VoLTE (WWAN) works on %1\$s, but VoWiFi (IWLAN) failed (router/ISP IPSec UDP 500/4500 or ePDG timeout)."
            R.string.verdict_matrix_vowifi_fail_volte_ok_sip403_explanation -> "Cellular VoLTE (WWAN) works on %1\$s, but carrier rejected VoWiFi with SIP %2\$d."
            R.string.verdict_matrix_vowifi_fail_volte_ok_action -> "Test another Wi-Fi network, check IPSec UDP 500/4500, and disable VPN/Private DNS."

            R.string.verdict_matrix_vowifi_skip_volte_ok_headline -> "Cellular VoLTE is active and working"
            R.string.verdict_matrix_vowifi_skip_volte_ok_explanation -> "Cellular VoLTE (WWAN) is registered on %1\$s. VoWiFi was skipped because Wi-Fi is not connected."
            R.string.verdict_matrix_vowifi_skip_volte_ok_action -> "Connect to Wi-Fi and re-run Live Test to also verify VoWiFi."

            R.string.verdict_regional_block_headline -> "Pixel regional restriction"
            R.string.verdict_regional_block_explanation -> "VoLTE and VoWiFi are disabled in CarrierConfig for %1\$s (%2\$s)."
            R.string.verdict_regional_block_action -> "Open Overview and tap Configure in 1 Tap."
            R.string.verdict_sip_rejected_headline -> "Carrier rejected IMS registration"
            R.string.verdict_sip_rejected_explanation -> "Carrier %1\$s returned SIP %2\$d."
            R.string.verdict_sip_rejected_action -> "Verify VoLTE on your plan or try Shannon S26 SIP UA."
            R.string.verdict_pdn_rejected_headline -> "Carrier rejected IMS PDN"
            R.string.verdict_pdn_rejected_explanation -> "Carrier %1\$s refused IMS bearer with %2\$s."
            R.string.verdict_pdn_rejected_action -> "Contact carrier support to enable VoLTE/IMS."
            R.string.verdict_timeout_headline -> "IMS timeout or Wi-Fi tunnel error"
            R.string.verdict_timeout_explanation -> "Registration timed out (SIP %1\$d) or ePDG tunnel failed."
            R.string.verdict_timeout_action -> "Test another Wi-Fi network or disable VPN."
            R.string.verdict_apn_issue_headline -> "IMS APN configuration issue"
            R.string.verdict_apn_issue_explanation -> "Failed to establish IMS PDN for %1\$s."
            R.string.verdict_apn_issue_action -> "Open APN tab and tap Fix APNs."
            R.string.verdict_server_5xx_headline -> "Temporary carrier IMS server error"
            R.string.verdict_server_5xx_explanation -> "%1\$s returned SIP %2\$d."
            R.string.verdict_server_5xx_action -> "Retry shortly or soft-restart IMS."
            R.string.verdict_stack_unready_headline -> "IMS stack is not ready"
            R.string.verdict_stack_unready_explanation -> "ImsService is not bound or unavailable."
            R.string.verdict_stack_unready_action -> "Soft-restart IMS or reboot."
            R.string.verdict_no_vops_headline -> "Cell tower does not support VoLTE"
            R.string.verdict_no_vops_explanation -> "Current %1\$s LTE cell reports mVopsSupport=1."
            R.string.verdict_no_vops_action -> "Try another LTE/5G location or Wi-Fi Calling."
            R.string.verdict_incomplete_headline -> "Settings OK, IMS not registered yet"
            R.string.verdict_incomplete_pdn_up -> "connected"
            R.string.verdict_incomplete_pdn_down -> "inactive"
            R.string.verdict_incomplete_explanation -> "No SIP 200 OK observed yet (WWAN IMS PDN: %1\$s)."
            R.string.verdict_incomplete_action_cycled -> "Re-apply APNs or check carrier VoLTE provisioning."
            R.string.verdict_incomplete_action_no_cycle -> "Enable Cycle Airplane Mode and re-run Live Test."
            else -> ""
        }
        return if (args.isEmpty()) template else String.format(java.util.Locale.US, template, *args)
    }
}
