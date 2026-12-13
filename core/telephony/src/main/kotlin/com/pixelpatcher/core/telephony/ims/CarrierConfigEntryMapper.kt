package com.pixelpatcher.core.telephony.ims

import com.pixelpatcher.core.telephony.CarrierConfigEntry
import com.pixelpatcher.core.telephony.CarrierConfigValueType
import com.pixelpatcher.core.telephony.parser.ParsedCarrierConfigDump

/**
 * Pure JVM helper for inspecting, typing, validating, and converting AOSP
 * `dumpsys carrier_config` entries for the Expert CarrierConfig Editor.
 */
object CarrierConfigEntryMapper {

    fun inferValueType(key: String, rawValue: String?): CarrierConfigValueType {
        val lowerKey = key.lowercase()
        return when {
            lowerKey.endsWith("_bool") -> CarrierConfigValueType.BOOLEAN
            lowerKey.endsWith("_int_array") -> CarrierConfigValueType.INT_ARRAY
            lowerKey.endsWith("_int") || lowerKey.endsWith("_long") -> CarrierConfigValueType.INT
            lowerKey.endsWith("_string") || lowerKey.endsWith("_string_array") -> CarrierConfigValueType.STRING
            else -> inferFromValue(rawValue)
        }
    }

    private fun inferFromValue(rawValue: String?): CarrierConfigValueType {
        val trimmed = rawValue?.trim().orEmpty()
        if (trimmed.equals("true", ignoreCase = true) || trimmed.equals("false", ignoreCase = true)) {
            return CarrierConfigValueType.BOOLEAN
        }
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            val inner = trimmed.removePrefix("[").removeSuffix("]").trim()
            if (inner.isEmpty() || inner.split(',').all { it.trim().toIntOrNull() != null }) {
                return CarrierConfigValueType.INT_ARRAY
            }
        }
        if (trimmed.toIntOrNull() != null) {
            return CarrierConfigValueType.INT
        }
        return CarrierConfigValueType.STRING
    }

    fun isOpaqueBundleValue(rawValue: String?): Boolean {
        val trimmed = rawValue?.trim().orEmpty()
        return trimmed.startsWith("PersistableBundle[") || trimmed.startsWith("Bundle[")
    }

    fun parseBooleanValue(raw: String): Result<Boolean> {
        return when (raw.trim().lowercase()) {
            "true", "1" -> Result.success(true)
            "false", "0" -> Result.success(false)
            else -> Result.failure(IllegalArgumentException("Invalid boolean value: '$raw'"))
        }
    }

    fun parseIntValue(raw: String): Result<Int> {
        val parsed = raw.trim().toIntOrNull()
        return if (parsed != null) {
            Result.success(parsed)
        } else {
            Result.failure(IllegalArgumentException("Invalid integer value: '$raw'"))
        }
    }

    fun parseIntArrayValue(raw: String): Result<IntArray> {
        val cleaned = raw.trim().removePrefix("[").removeSuffix("]").trim()
        if (cleaned.isEmpty()) return Result.success(IntArray(0))
        val tokens = cleaned.split(',')
        val result = IntArray(tokens.size)
        for (i in tokens.indices) {
            val value = tokens[i].trim().toIntOrNull()
                ?: return Result.failure(
                    IllegalArgumentException("Invalid integer '${tokens[i].trim()}' in array '$raw'")
                )
            result[i] = value
        }
        return Result.success(result)
    }

    fun formatIntArray(values: IntArray): String =
        values.joinToString(prefix = "[", postfix = "]", separator = ", ")

    fun buildEntriesForSlot(
        dump: ParsedCarrierConfigDump,
        phoneId: Int
    ): List<CarrierConfigEntry> {
        val slot = dump.slots[phoneId]
        val allKeys = LinkedHashSet<String>().apply {
            addAll(dump.globalDefaults.keys)
            if (slot != null) {
                addAll(slot.defaultAppValues.keys)
                addAll(slot.carrierAppValues.keys)
                addAll(slot.persistentOverrideValues.keys)
                addAll(slot.overrideValues.keys)
            }
        }

        return allKeys.map { key ->
            val stock = dump.stockValue(phoneId, key)
            val overrideVal = slot?.overrideValues?.get(key)
                ?: slot?.persistentOverrideValues?.get(key)
            val effective = overrideVal ?: stock ?: ""
            CarrierConfigEntry(
                key = key,
                value = effective,
                stockValue = stock,
                isOverridden = overrideVal != null,
                valueType = inferValueType(key, effective)
            )
        }.sortedWith(
            compareByDescending<CarrierConfigEntry> { it.isOverridden }
                .thenBy { it.key }
        )
    }
}
