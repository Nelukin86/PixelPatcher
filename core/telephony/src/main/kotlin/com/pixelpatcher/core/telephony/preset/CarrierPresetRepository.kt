package com.pixelpatcher.core.telephony.preset

import android.content.Context
import com.pixelpatcher.core.telephony.BearerBitmask
import com.pixelpatcher.core.telephony.ImsFeatureConfig
import com.pixelpatcher.core.telephony.SipUserAgentProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class CarrierPresetCatalog(
    val schemaVersion: Int = 1,
    val presets: List<CarrierPreset> = emptyList()
)

@Serializable
data class CarrierPreset(
    val id: String,
    val name: String,
    val mcc: String,
    val mnc: String,
    val countryIso: String = "",
    val imsApn: String = "ims",
    val xcapApn: String = "xcap",
    val protocol: String = "IPV4V6",
    val bearerBitmask: Int = BearerBitmask.LTE_IWLAN_NR,
    val mtuV4: Int = 1420,
    val mtuV6: Int = 1420,
    val vowifiMssSize: Int = 1350,
    val enableVolte: Boolean = true,
    val enableVowifi: Boolean = true,
    val enableVowifiRoaming: Boolean = true,
    val enableVonr: Boolean = true,
    val enable5gSaNsa: Boolean = true,
    val enableUtXcap: Boolean = true,
    val enableCrossSimBackup: Boolean = true,
    val enableEvsHdVoice: Boolean = true,
    val recommendedSipUserAgent: String = "STOCK_PIXEL",
    val notes: String = ""
) {
    fun toFeatureConfig(): ImsFeatureConfig = ImsFeatureConfig(
        volte = enableVolte,
        vowifi = enableVowifi,
        vowifiRoaming = enableVowifiRoaming,
        vonr = enableVonr,
        nr5gSaNsa = enable5gSaNsa,
        vilte = false,
        utXcap = enableUtXcap,
        crossSimBackupCalling = enableCrossSimBackup,
        evsHdVoice = enableEvsHdVoice,
        persistentSimInfoOptIn = true,
        vowifiMssSize = vowifiMssSize
    )

    fun toSipUserAgent(): SipUserAgentProfile =
        SipUserAgentProfile.entries.firstOrNull { it.name == recommendedSipUserAgent }
            ?: SipUserAgentProfile.STOCK_PIXEL
}

@Singleton
class CarrierPresetRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cachedPresets: List<CarrierPreset>? = null

    fun loadAll(): List<CarrierPreset> {
        cachedPresets?.let { return it }
        val loaded = runCatching {
            context.assets.open(ASSET_PATH).bufferedReader().use { it.readText() }
        }.mapCatching { raw ->
            parseCatalog(raw).presets
        }.getOrDefault(listOf(FALLBACK_UNIVERSAL))
        cachedPresets = loaded
        return loaded
    }

    fun findPreset(mcc: String, mnc: String): CarrierPreset {
        val all = loadAll()
        return matchPreset(all, mcc, mnc)
    }

    companion object {
        const val ASSET_PATH = "presets/carriers.json"

        val FALLBACK_UNIVERSAL = CarrierPreset(
            id = "universal_3gpp",
            name = "Universal 3GPP IMS",
            mcc = "*",
            mnc = "*"
        )

        private val parserJson = Json { ignoreUnknownKeys = true }

        fun parseCatalog(rawJson: String): CarrierPresetCatalog =
            parserJson.decodeFromString(CarrierPresetCatalog.serializer(), rawJson)

        fun matchPreset(presets: List<CarrierPreset>, mcc: String, mnc: String): CarrierPreset {
            val cleanMcc = mcc.trim()
            val cleanMnc = mnc.trim()
            val exact = presets.firstOrNull {
                it.mcc == cleanMcc && (it.mnc == cleanMnc || it.mnc.trimStart('0') == cleanMnc.trimStart('0'))
            }
            if (exact != null) return exact
            return presets.firstOrNull { it.mcc == "*" && it.mnc == "*" } ?: FALLBACK_UNIVERSAL
        }
    }
}
