package com.pixelpatcher.core.diagnostics.parser

data class LiveImsRegistrationSnapshot(
    val registrationState: Int?,
    val voiceCapable: Boolean?,
    val videoCapable: Boolean?,
    val utCapable: Boolean?,
    val smsCapable: Boolean?,
    val lastTransportType: String?
) {
    val isRegistered: Boolean get() = registrationState == 2

    fun isRegisteredFor(iwlan: Boolean): Boolean {
        if (!isRegistered) return false
        val transport = lastTransportType ?: return true
        return if (iwlan) {
            transport.equals("WLAN", ignoreCase = true) || transport.equals("IWLAN", ignoreCase = true)
        } else {
            transport.equals("WWAN", ignoreCase = true) ||
                transport.equals("LTE", ignoreCase = true) ||
                transport.equals("NR", ignoreCase = true)
        }
    }
}

/**
 * Pure JVM parser for `dumpsys activity service com.android.phone/.TelephonyDebugService`.
 * Provides instantaneous per-slot IMS registration state (`mImsMmTelRegistrationState`),
 * live `mMmTelCapabilities`, and the last connected transport (`WLAN` vs `WWAN`) even when
 * the phone was already registered before the `logcat -b radio -T` capture window started.
 */
object TelephonyDebugDumpParser {

    private val phoneIdRegex = Regex("""^\s*mPhoneId=(\d+)\s*$""")
    private val regStateRegex = Regex("""mImsMmTelRegistrationState\s*=\s*(\d+)""")
    private val mmTelCapsRegex = Regex(
        """mMmTelCapabilities=MmTel Capabilities\s*-\s*\[Voice:\s*(true|false)\s+Video:\s*(true|false)\s+UT:\s*(true|false)\s+SMS:\s*(true|false)"""
    )
    private val connectedTransportRegex = Regex(
        """onImsMmTelConnected\s+imsTransportType=(WLAN|IWLAN|WWAN|LTE|NR)"""
    )

    internal fun allPatterns(): List<String> = listOf(
        phoneIdRegex.pattern,
        regStateRegex.pattern,
        mmTelCapsRegex.pattern,
        connectedTransportRegex.pattern
    )

    fun parse(debugServiceDump: String, slotIndex: Int): LiveImsRegistrationSnapshot? {
        if (debugServiceDump.isBlank()) return null

        var currentPhoneId = -1
        var regState: Int? = null
        var voice: Boolean? = null
        var video: Boolean? = null
        var ut: Boolean? = null
        var sms: Boolean? = null
        var lastTransport: String? = null

        for (rawLine in debugServiceDump.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            phoneIdRegex.matchEntire(line)?.let { m ->
                currentPhoneId = m.groupValues[1].toIntOrNull() ?: -1
                return@let
            }

            if (currentPhoneId != slotIndex) continue

            regStateRegex.find(line)?.let { m ->
                regState = m.groupValues[1].toIntOrNull()
            }

            mmTelCapsRegex.find(line)?.let { m ->
                voice = m.groupValues[1].equals("true", ignoreCase = true)
                video = m.groupValues[2].equals("true", ignoreCase = true)
                ut = m.groupValues[3].equals("true", ignoreCase = true)
                sms = m.groupValues[4].equals("true", ignoreCase = true)
            }

            connectedTransportRegex.find(line)?.let { m ->
                lastTransport = m.groupValues[1].uppercase()
            }
        }

        if (regState == null && voice == null && lastTransport == null) return null

        return LiveImsRegistrationSnapshot(
            registrationState = regState,
            voiceCapable = voice,
            videoCapable = video,
            utCapable = ut,
            smsCapable = sms,
            lastTransportType = lastTransport
        )
    }
}
