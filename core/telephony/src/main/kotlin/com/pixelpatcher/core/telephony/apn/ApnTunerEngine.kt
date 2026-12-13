package com.pixelpatcher.core.telephony.apn

import com.pixelpatcher.core.privilege.PrivilegeBridge
import com.pixelpatcher.core.telephony.ApnAuditResult
import com.pixelpatcher.core.telephony.ApnIssueCode
import com.pixelpatcher.core.telephony.ApnProfile
import com.pixelpatcher.core.telephony.BearerBitmask
import com.pixelpatcher.core.telephony.PatchProgress
import com.pixelpatcher.core.telephony.R
import com.pixelpatcher.core.telephony.TelephonyStrings
import com.pixelpatcher.core.telephony.DefaultTelephonyStrings
import com.pixelpatcher.core.telephony.parser.TelephonyCarriersParser
import com.pixelpatcher.core.telephony.preset.CarrierPreset
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Audits, backs up, repairs, edits, and rolls back `content://telephony/carriers` APN records
 * via [PrivilegeBridge] (UID 2000 shell `content` tool).
 *
 * Safety invariants:
 * - Always snapshots original APNs via [ApnBackupStore] before ANY mutation
 * - Never deletes system APNs; rollback restores original columns and removes only
 *   PixelPatcher-created rows (`name LIKE 'PixelPatcher%'`)
 */
@Singleton
class ApnTunerEngine @Inject constructor(
    private val privilegeBridge: PrivilegeBridge,
    private val backupStore: ApnBackupStore,
    private val strings: TelephonyStrings
) {
    internal constructor(
        privilegeBridge: PrivilegeBridge,
        backupStore: ApnBackupStore
    ) : this(privilegeBridge, backupStore, DefaultTelephonyStrings)

    suspend fun queryAndAudit(
        subId: Int,
        mcc: String,
        mnc: String
    ): Result<ApnAuditResult> {
        val entries = queryApns(subId, mcc, mnc).getOrElse { return Result.failure(it) }
        return Result.success(buildAudit(subId, "$mcc-$mnc", entries))
    }

    suspend fun repairApns(
        subId: Int,
        mcc: String,
        mnc: String,
        preset: CarrierPreset,
        onProgress: (PatchProgress) -> Unit = {}
    ): Result<ApnAuditResult> {
        val mccMnc = "$mcc-$mnc"
        val numeric = "$mcc$mnc"

        onProgress(
            PatchProgress(
                strings.get(R.string.tel_apn_read_title),
                strings.get(R.string.tel_apn_read_detail, mccMnc),
                0.2f
            )
        )
        val existing = queryApns(subId, mcc, mnc).getOrElse { return Result.failure(it) }

        onProgress(
            PatchProgress(
                strings.get(R.string.tel_apn_backup_title),
                strings.get(R.string.tel_apn_backup_detail),
                0.4f
            )
        )
        backupStore.saveIfAbsent(subId, mccMnc, existing)

        onProgress(
            PatchProgress(
                strings.get(R.string.tel_apn_tune_title),
                strings.get(R.string.tel_apn_tune_detail, preset.mtuV4),
                0.72f
            )
        )

        // 1. Ensure IMS APN exists and is properly tuned
        val existingIms = existing.firstOrNull { "ims" in it.types }
        if (existingIms != null) {
            val updateCmd = buildUpdateCommand(
                id = existingIms.id,
                apn = existingIms.apn.ifBlank { preset.imsApn },
                protocol = preset.protocol,
                roamingProtocol = preset.protocol,
                bearerBitmask = preset.bearerBitmask,
                mtuV4 = preset.mtuV4,
                mtuV6 = preset.mtuV6,
                userEditable = true
            )
            val res = privilegeBridge.executeShell(updateCmd).getOrElse { return Result.failure(it) }
            if (!res.isSuccess) {
                return Result.failure(IllegalStateException("IMS APN update failed: ${res.stderr.ifBlank { res.stdout }}"))
            }
        } else {
            val insertImsCmd = buildInsertCommand(
                name = "$PIXEL_PATCHER_PREFIX IMS",
                apn = preset.imsApn,
                type = "ims",
                mcc = mcc,
                mnc = mnc,
                numeric = numeric,
                protocol = preset.protocol,
                bearerBitmask = preset.bearerBitmask,
                mtuV4 = preset.mtuV4,
                mtuV6 = preset.mtuV6
            )
            val res = privilegeBridge.executeShell(insertImsCmd).getOrElse { return Result.failure(it) }
            if (!res.isSuccess) {
                return Result.failure(IllegalStateException("IMS APN insert failed: ${res.stderr.ifBlank { res.stdout }}"))
            }
        }

        // 2. Ensure XCAP APN exists and is properly tuned
        val existingXcap = existing.firstOrNull { "xcap" in it.types }
        if (existingXcap != null) {
            val updateCmd = buildUpdateCommand(
                id = existingXcap.id,
                apn = existingXcap.apn.ifBlank { preset.xcapApn },
                protocol = preset.protocol,
                roamingProtocol = preset.protocol,
                bearerBitmask = preset.bearerBitmask,
                mtuV4 = preset.mtuV4,
                mtuV6 = preset.mtuV6,
                userEditable = true
            )
            val res = privilegeBridge.executeShell(updateCmd).getOrElse { return Result.failure(it) }
            if (!res.isSuccess) {
                return Result.failure(IllegalStateException("XCAP APN update failed: ${res.stderr.ifBlank { res.stdout }}"))
            }
        } else {
            val insertXcapCmd = buildInsertCommand(
                name = "$PIXEL_PATCHER_PREFIX XCAP",
                apn = preset.xcapApn,
                type = "xcap",
                mcc = mcc,
                mnc = mnc,
                numeric = numeric,
                protocol = preset.protocol,
                bearerBitmask = preset.bearerBitmask,
                mtuV4 = preset.mtuV4,
                mtuV6 = preset.mtuV6
            )
            val res = privilegeBridge.executeShell(insertXcapCmd).getOrElse { return Result.failure(it) }
            if (!res.isSuccess) {
                return Result.failure(IllegalStateException("XCAP APN insert failed: ${res.stderr.ifBlank { res.stdout }}"))
            }
        }

        // 3. Upgrade default APN protocol/MTU safely without breaking carrier APN string
        existing.firstOrNull { "default" in it.types }?.let { def ->
            val needsProtocol = !def.protocol.equals(preset.protocol, ignoreCase = true)
            val needsMtu = def.mtuV4 < 1280 || def.mtuV6 < 1280
            if (needsProtocol || needsMtu) {
                val updateDef = buildUpdateCommand(
                    id = def.id,
                    apn = def.apn,
                    protocol = preset.protocol,
                    roamingProtocol = preset.protocol,
                    bearerBitmask = def.bearerBitmask,
                    mtuV4 = if (def.mtuV4 < 1280) preset.mtuV4 else def.mtuV4,
                    mtuV6 = if (def.mtuV6 < 1280) preset.mtuV6 else def.mtuV6,
                    userEditable = true
                )
                privilegeBridge.executeShell(updateDef)
            }
        }

        onProgress(
            PatchProgress(
                strings.get(R.string.tel_apn_verify_title),
                strings.get(R.string.tel_apn_verify_detail),
                0.95f
            )
        )
        val refreshed = queryApns(subId, mcc, mnc).getOrElse { return Result.failure(it) }
        return Result.success(buildAudit(subId, mccMnc, refreshed))
    }

    suspend fun updateApnEntry(
        subId: Int,
        mcc: String,
        mnc: String,
        updated: ApnProfile
    ): Result<ApnAuditResult> {
        val mccMnc = "$mcc-$mnc"
        val current = queryApns(subId, mcc, mnc).getOrElse { return Result.failure(it) }
        backupStore.saveIfAbsent(subId, mccMnc, current)

        val cmd = buildUpdateCommand(
            id = updated.id,
            apn = updated.apn,
            protocol = updated.protocol,
            roamingProtocol = updated.roamingProtocol,
            bearerBitmask = updated.bearerBitmask,
            mtuV4 = updated.mtuV4,
            mtuV6 = updated.mtuV6,
            userEditable = updated.userEditable
        )
        privilegeBridge.executeShell(cmd).getOrElse { return Result.failure(it) }
        val refreshed = queryApns(subId, mcc, mnc).getOrElse { return Result.failure(it) }
        return Result.success(buildAudit(subId, mccMnc, refreshed))
    }

    suspend fun restoreBackup(
        subId: Int,
        mcc: String,
        mnc: String
    ): Result<ApnAuditResult> {
        val mccMnc = "$mcc-$mnc"
        val numeric = "$mcc$mnc"
        val snapshot = backupStore.load(subId, mccMnc)
            ?: return Result.failure(IllegalStateException("No APN JSON backup found for $mccMnc"))

        // 1. Remove ONLY rows created by PixelPatcher (never deletes system APNs)
        val deleteAddedCmd =
            "content delete --uri $CARRIERS_URI --where \"numeric='${sqlEscape(numeric)}' AND name LIKE '${PIXEL_PATCHER_PREFIX}%'\""
        privilegeBridge.executeShell(deleteAddedCmd)

        // 2. Restore original columns on backed-up rows
        for (orig in snapshot.entries) {
            val restoreCmd = buildUpdateCommand(
                id = orig.id,
                apn = orig.apn,
                protocol = orig.protocol,
                roamingProtocol = orig.roamingProtocol,
                bearerBitmask = orig.bearerBitmask,
                mtuV4 = orig.mtuV4,
                mtuV6 = orig.mtuV6,
                userEditable = orig.userEditable
            )
            privilegeBridge.executeShell(restoreCmd)
        }

        val refreshed = queryApns(subId, mcc, mnc).getOrElse { return Result.failure(it) }
        return Result.success(buildAudit(subId, mccMnc, refreshed))
    }

    private suspend fun queryApns(subId: Int, mcc: String, mnc: String): Result<List<ApnProfile>> {
        val numeric = "$mcc$mnc".trim()
        val whereClause = if (numeric.isNotEmpty() && numeric.all(Char::isDigit)) {
            "numeric='$numeric'"
        } else {
            "current=1"
        }
        val queryCmd =
            "content query --uri $CARRIERS_URI --projection $PROJECTION --where \"$whereClause\""
        val out = privilegeBridge.executeShell(queryCmd, timeoutMs = 8_000L)
            .getOrElse { return Result.failure(it) }

        var parsed = TelephonyCarriersParser.parseRows(out.stdout, subId)
        if (parsed.isEmpty() && whereClause != "current=1") {
            val fallbackCmd = "content query --uri $CARRIERS_URI --projection $PROJECTION --where \"current=1\""
            val fallbackOut = privilegeBridge.executeShell(fallbackCmd, timeoutMs = 8_000L)
                .getOrNull()
            if (fallbackOut != null) {
                parsed = TelephonyCarriersParser.parseRows(fallbackOut.stdout, subId)
            }
        }
        return Result.success(parsed)
    }

    fun buildAudit(subId: Int, mccMnc: String, entries: List<ApnProfile>): ApnAuditResult {
        val imsEntries = entries.filter { "ims" in it.types }
        val hasIms = imsEntries.isNotEmpty()
        val hasXcap = entries.any { "xcap" in it.types }
        val hasBearer = imsEntries.any {
            (it.bearerBitmask and BearerBitmask.LTE_IWLAN_NR) == BearerBitmask.LTE_IWLAN_NR
        }
        val hasMtu = imsEntries.any { it.mtuV4 >= 1280 && it.mtuV6 >= 1280 }
        val allDualStack = entries
            .filter { "ims" in it.types || "default" in it.types }
            .all { it.protocol.equals("IPV4V6", ignoreCase = true) }

        val issues = buildList {
            if (!hasIms) add(ApnIssueCode.MISSING_IMS_APN)
            if (!hasXcap) add(ApnIssueCode.MISSING_XCAP_APN)
            if (!hasBearer) add(ApnIssueCode.MISSING_BEARER_BITMASK)
            if (!allDualStack) add(ApnIssueCode.SUBOPTIMAL_PROTOCOL)
            if (!hasMtu) add(ApnIssueCode.MISSING_MTU_V4_V6)
        }

        val backup = backupStore.load(subId, mccMnc)
        return ApnAuditResult(
            subId = subId,
            hasValidImsApn = hasIms,
            hasValidXcapApn = hasXcap,
            hasRecommendedBearerMask = hasBearer,
            hasRecommendedMtu = hasMtu,
            issues = issues,
            apns = entries,
            hasBackup = backup != null,
            lastBackupTimestampMs = backup?.createdAtMs
        )
    }

    internal fun buildInsertCommand(
        name: String,
        apn: String,
        type: String,
        mcc: String,
        mnc: String,
        numeric: String,
        protocol: String,
        bearerBitmask: Int,
        mtuV4: Int,
        mtuV6: Int
    ): String = buildString {
        append("content insert --uri ").append(CARRIERS_URI)
        append(" --bind name:s:").append(shellQuote(name))
        append(" --bind apn:s:").append(shellQuote(apn))
        append(" --bind type:s:").append(shellQuote(type))
        append(" --bind mcc:s:").append(shellQuote(mcc))
        append(" --bind mnc:s:").append(shellQuote(mnc))
        append(" --bind numeric:s:").append(shellQuote(numeric))
        append(" --bind protocol:s:").append(shellQuote(protocol))
        append(" --bind roaming_protocol:s:").append(shellQuote(protocol))
        append(" --bind bearer_bitmask:i:").append(bearerBitmask)
        append(" --bind mtu_v4:i:").append(mtuV4)
        append(" --bind mtu_v6:i:").append(mtuV6)
        append(" --bind user_editable:i:1")
        append(" --bind edited:i:1")
        append(" --bind carrier_enabled:i:1")
        append(" --bind current:i:1")
    }

    internal fun buildUpdateCommand(
        id: Long,
        apn: String,
        protocol: String,
        roamingProtocol: String,
        bearerBitmask: Int,
        mtuV4: Int,
        mtuV6: Int,
        userEditable: Boolean
    ): String = buildString {
        append("content update --uri ").append(CARRIERS_URI)
        append(" --where \"_id=").append(id).append("\"")
        append(" --bind apn:s:").append(shellQuote(apn))
        append(" --bind protocol:s:").append(shellQuote(protocol))
        append(" --bind roaming_protocol:s:").append(shellQuote(roamingProtocol))
        append(" --bind bearer_bitmask:i:").append(bearerBitmask)
        append(" --bind mtu_v4:i:").append(mtuV4)
        append(" --bind mtu_v6:i:").append(mtuV6)
        append(" --bind user_editable:i:").append(if (userEditable) 1 else 0)
        append(" --bind edited:i:1")
    }

    private fun shellQuote(value: String): String {
        val safe = value.replace("'", "'\\''")
        return "'$safe'"
    }

    private fun sqlEscape(value: String): String = value.replace("'", "''")

    companion object {
        const val CARRIERS_URI = "content://telephony/carriers"
        const val PIXEL_PATCHER_PREFIX = "PixelPatcher"
        const val PROJECTION =
            "_id:name:apn:type:protocol:roaming_protocol:bearer_bitmask:mtu_v4:mtu_v6:user_editable:edited:numeric:carrier_enabled"
    }
}
