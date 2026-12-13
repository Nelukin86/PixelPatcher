package com.pixelpatcher.core.telephony.parser

data class ParsedSlotCarrierConfig(
    val phoneId: Int,
    val defaultAppValues: Map<String, String> = emptyMap(),
    val carrierAppValues: Map<String, String> = emptyMap(),
    val persistentOverrideValues: Map<String, String> = emptyMap(),
    val overrideValues: Map<String, String> = emptyMap()
) {
    val allOverrides: Map<String, String>
        get() = LinkedHashMap<String, String>().apply {
            putAll(persistentOverrideValues)
            putAll(overrideValues)
        }

    val hasActiveOverrides: Boolean
        get() = persistentOverrideValues.isNotEmpty() || overrideValues.isNotEmpty()
}

data class ParsedCarrierConfigDump(
    val globalDefaults: Map<String, String> = emptyMap(),
    val slots: Map<Int, ParsedSlotCarrierConfig> = emptyMap()
) {
    fun effectiveValue(phoneId: Int, key: String): String? {
        val slot = slots[phoneId]
        return slot?.overrideValues?.get(key)
            ?: slot?.persistentOverrideValues?.get(key)
            ?: slot?.carrierAppValues?.get(key)
            ?: slot?.defaultAppValues?.get(key)
            ?: globalDefaults[key]
    }

    fun stockValue(phoneId: Int, key: String): String? {
        val slot = slots[phoneId]
        return slot?.carrierAppValues?.get(key)
            ?: slot?.defaultAppValues?.get(key)
            ?: globalDefaults[key]
    }

    fun effectiveBoolean(phoneId: Int, key: String): Boolean =
        effectiveValue(phoneId, key).equals("true", ignoreCase = true)

    fun stockBoolean(phoneId: Int, key: String): Boolean =
        stockValue(phoneId, key).equals("true", ignoreCase = true)
}

/**
 * Pure parser for AOSP `dumpsys carrier_config` output (Android 14–17 CarrierConfigLoader).
 * Separates global defaults, per-phoneId stock configs (`mConfigFromDefaultApp`, `mConfigFromCarrierApp`),
 * and active overrides (`mPersistentOverrideConfigs`, `mOverrideConfigs`).
 */
object CarrierConfigDumpParser {

    private enum class Section {
        NONE,
        GLOBAL_DEFAULT,
        DEFAULT_APP,
        CARRIER_APP,
        PERSISTENT_OVERRIDE,
        OVERRIDE
    }

    private val kvRegex = Regex("""^\s{4,}([a-zA-Z0-9_.\-]+)\s*=\s*(.*)$""")

    fun parse(dumpsysOutput: String): ParsedCarrierConfigDump {
        if (dumpsysOutput.isBlank()) return ParsedCarrierConfigDump()

        val globalDefaults = LinkedHashMap<String, String>()
        val slotMaps = LinkedHashMap<Int, MutableSlot>()
        var currentPhoneId = -1
        var currentSection = Section.NONE

        for (line in dumpsysOutput.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // Stop once we enter the local log or cached files footer
            if (trimmed.startsWith("CarrierConfigLoader local log=") ||
                trimmed.startsWith("Cached config files:")
            ) {
                break
            }

            when {
                trimmed.startsWith("Default Values from CarrierConfigManager") -> {
                    currentSection = Section.GLOBAL_DEFAULT
                    continue
                }
                trimmed.startsWith("mConfigFromDefaultApp") -> {
                    currentPhoneId += 1
                    slotMaps.getOrPut(currentPhoneId) { MutableSlot(currentPhoneId) }
                    currentSection = if (trimmed.endsWith("null")) Section.NONE else Section.DEFAULT_APP
                    continue
                }
                trimmed.startsWith("mConfigFromCarrierApp") -> {
                    currentSection = if (trimmed.endsWith("null")) Section.NONE else Section.CARRIER_APP
                    continue
                }
                trimmed.startsWith("mPersistentOverrideConfigs") -> {
                    currentSection = if (trimmed.endsWith("null")) Section.NONE else Section.PERSISTENT_OVERRIDE
                    continue
                }
                trimmed.startsWith("mOverrideConfigs") -> {
                    currentSection = if (trimmed.endsWith("null")) Section.NONE else Section.OVERRIDE
                    continue
                }
                trimmed.startsWith("mNoSimConfig") -> {
                    currentSection = Section.NONE
                    continue
                }
            }

            if (currentSection == Section.NONE) continue
            val match = kvRegex.matchEntire(line) ?: continue
            val key = match.groupValues[1]
            val value = match.groupValues[2].trim()

            when (currentSection) {
                Section.GLOBAL_DEFAULT -> globalDefaults[key] = value
                Section.DEFAULT_APP -> slotMaps[currentPhoneId]?.defaultApp?.put(key, value)
                Section.CARRIER_APP -> slotMaps[currentPhoneId]?.carrierApp?.put(key, value)
                Section.PERSISTENT_OVERRIDE -> slotMaps[currentPhoneId]?.persistentOverride?.put(key, value)
                Section.OVERRIDE -> slotMaps[currentPhoneId]?.override?.put(key, value)
                Section.NONE -> Unit
            }
        }

        return ParsedCarrierConfigDump(
            globalDefaults = globalDefaults,
            slots = slotMaps.mapValues { (_, s) ->
                ParsedSlotCarrierConfig(
                    phoneId = s.phoneId,
                    defaultAppValues = s.defaultApp,
                    carrierAppValues = s.carrierApp,
                    persistentOverrideValues = s.persistentOverride,
                    overrideValues = s.override
                )
            }
        )
    }

    private class MutableSlot(val phoneId: Int) {
        val defaultApp = LinkedHashMap<String, String>()
        val carrierApp = LinkedHashMap<String, String>()
        val persistentOverride = LinkedHashMap<String, String>()
        val override = LinkedHashMap<String, String>()
    }
}
