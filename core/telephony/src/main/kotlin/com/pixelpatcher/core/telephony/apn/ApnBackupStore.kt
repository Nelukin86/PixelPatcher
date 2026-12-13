package com.pixelpatcher.core.telephony.apn

import android.content.Context
import com.pixelpatcher.core.telephony.ApnBackupSnapshot
import com.pixelpatcher.core.telephony.ApnProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists pre-patch JSON snapshots of `content://telephony/carriers` rows so every APN
 * modification can be rolled back in one tap, even across app restarts and OS reboots.
 */
@Singleton
class ApnBackupStore internal constructor(
    private val backupDir: File
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        File(context.filesDir, "apn_backups")
    )

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    fun saveIfAbsent(subId: Int, mccMnc: String, entries: List<ApnProfile>): ApnBackupSnapshot {
        load(subId, mccMnc)?.let { return it }
        return save(
            ApnBackupSnapshot(
                subId = subId,
                mccMnc = mccMnc,
                createdAtMs = System.currentTimeMillis(),
                entries = entries
            )
        )
    }

    fun save(snapshot: ApnBackupSnapshot): ApnBackupSnapshot {
        if (!backupDir.exists()) backupDir.mkdirs()
        val file = fileFor(snapshot.subId, snapshot.mccMnc)
        file.writeText(json.encodeToString(ApnBackupSnapshot.serializer(), snapshot))
        return snapshot
    }

    fun load(subId: Int, mccMnc: String): ApnBackupSnapshot? {
        val file = fileFor(subId, mccMnc)
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString(ApnBackupSnapshot.serializer(), file.readText())
        }.getOrNull()
    }

    fun hasBackup(subId: Int, mccMnc: String): Boolean = fileFor(subId, mccMnc).exists()

    fun delete(subId: Int, mccMnc: String) {
        fileFor(subId, mccMnc).delete()
    }

    private fun fileFor(subId: Int, mccMnc: String): File {
        val safeMccMnc = mccMnc.replace(Regex("[^0-9A-Za-z_-]"), "_")
        return File(backupDir, "apn_backup_sub${subId}_${safeMccMnc}.json")
    }
}
