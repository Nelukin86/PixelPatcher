package com.pixelpatcher.core.diagnostics.parser

/**
 * Pure JVM parser detecting whether Wi-Fi currently has an active L3 connection from
 * `dumpsys connectivity` and/or `dumpsys wifi` (Android 14–17) without requiring any
 * extra Android runtime permissions.
 */
object WifiConnectionParser {

    // Android 16/17 dumpsys connectivity format: ni{WIFI CONNECTED extra: }
    private val connectivityNiWifiConnectedRegex = Regex("""(?i)\bni\{WIFI\s+CONNECTED\b""")
    // Android 14/15/16 dumpsys connectivity format: type: WIFI[], state: CONNECTED/CONNECTED
    private val connectivityLegacyWifiConnectedRegex = Regex(
        """(?i)type:\s*WIFI\b[^\n]*?state:\s*CONNECTED/CONNECTED"""
    )
    // Connectivity NetworkAgentInfo line listing Transports: WIFI and CONNECTED (not DISCONNECTED)
    private val connectivityTransportWifiRegex = Regex("""(?i)Transports:\s*[^\n]*\bWIFI\b""")
    private val connectivityStateConnectedRegex = Regex("""(?i)\bCONNECTED\b""")
    private val connectivityStateDisconnectedRegex = Regex("""(?i)\bDISCONNECTED\b""")

    // dumpsys wifi fallback markers (checked positively so secondary inactive iface does not fool us)
    private val wifiDisabledRegex = Regex("""(?i)Wi-Fi is disabled""")
    private val wifiL3ConnectedRegex = Regex("""(?i)curState=(?:L3ConnectedState|ConnectedState)\b""")
    private val wifiNetworkInfoConnectedRegex = Regex("""(?i)mNetworkInfo:[^\n]*WIFI[^\n]*CONNECTED/CONNECTED""")
    private val wifiSupplicantCompletedRegex = Regex("""(?i)Supplicant state:\s*COMPLETED\b""")

    internal fun allPatterns(): List<String> = listOf(
        connectivityNiWifiConnectedRegex.pattern,
        connectivityLegacyWifiConnectedRegex.pattern,
        connectivityTransportWifiRegex.pattern,
        connectivityStateConnectedRegex.pattern,
        connectivityStateDisconnectedRegex.pattern,
        wifiDisabledRegex.pattern,
        wifiL3ConnectedRegex.pattern,
        wifiNetworkInfoConnectedRegex.pattern,
        wifiSupplicantCompletedRegex.pattern
    )

    fun isWifiConnected(connectivityDump: String, wifiDump: String = ""): Boolean {
        if (connectivityDump.isNotBlank()) {
            if (connectivityNiWifiConnectedRegex.containsMatchIn(connectivityDump)) return true
            if (connectivityLegacyWifiConnectedRegex.containsMatchIn(connectivityDump)) return true
            val hasActiveWifiAgent = connectivityDump.lineSequence().any { line ->
                connectivityTransportWifiRegex.containsMatchIn(line) &&
                    connectivityStateConnectedRegex.containsMatchIn(line) &&
                    !connectivityStateDisconnectedRegex.containsMatchIn(line)
            }
            if (hasActiveWifiAgent) return true
        }

        if (wifiDump.isNotBlank()) {
            if (wifiDisabledRegex.containsMatchIn(wifiDump)) return false
            if (wifiL3ConnectedRegex.containsMatchIn(wifiDump)) return true
            if (wifiNetworkInfoConnectedRegex.containsMatchIn(wifiDump)) return true
            if (wifiSupplicantCompletedRegex.containsMatchIn(wifiDump)) return true
        }

        return false
    }
}
