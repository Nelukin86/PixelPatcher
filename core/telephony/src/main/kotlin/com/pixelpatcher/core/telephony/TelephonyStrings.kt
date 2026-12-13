package com.pixelpatcher.core.telephony

import android.content.Context
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

interface TelephonyStrings {
    fun get(@StringRes resId: Int, vararg args: Any): String
}

@Singleton
class AndroidTelephonyStrings @Inject constructor(
    @ApplicationContext private val context: Context
) : TelephonyStrings {
    override fun get(@StringRes resId: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(resId) else context.getString(resId, *args)
}

object DefaultTelephonyStrings : TelephonyStrings {
    override fun get(@StringRes resId: Int, vararg args: Any): String {
        val template = when (resId) {
            R.string.tel_progress_reset_title -> "Resetting"
            R.string.tel_progress_reset_detail -> "Clearing CarrierConfig overrides & restoring APNs"
            R.string.tel_progress_done_title -> "Done"
            R.string.tel_progress_done_detail -> "Stock configuration restored"
            R.string.tel_progress_cc_title -> "Applying CarrierConfig"
            R.string.tel_progress_cc_detail -> "Preset %1\$s: VoLTE, VoWiFi, 5G SA/NSA, EVS & Persistent opt-in"
            R.string.tel_progress_apn_title -> "Provisioning IMS & XCAP APNs"
            R.string.tel_progress_apn_detail -> "Saving JSON backup and writing IPV4V6 + LTE|IWLAN|NR + MTU %1\$d"
            R.string.tel_progress_verify_title -> "Verifying state"
            R.string.tel_progress_verify_detail -> "Reloading active SIM & APN audit"
            R.string.tel_apn_read_title -> "Reading APNs"
            R.string.tel_apn_read_detail -> "Auditing content://telephony/carriers for %1\$s"
            R.string.tel_apn_backup_title -> "Saving JSON backup"
            R.string.tel_apn_backup_detail -> "Preserving original stock APNs for 1-tap rollback"
            R.string.tel_apn_tune_title -> "Tuning IMS & XCAP APNs"
            R.string.tel_apn_tune_detail -> "Applying IPV4V6, LTE|IWLAN|NR (663552) & MTU %1\$d"
            R.string.tel_apn_verify_title -> "Verifying APNs"
            R.string.tel_apn_verify_detail -> "Re-reading telephony.db carriers"
            else -> ""
        }
        return if (args.isEmpty()) template else String.format(Locale.US, template, *args)
    }
}
