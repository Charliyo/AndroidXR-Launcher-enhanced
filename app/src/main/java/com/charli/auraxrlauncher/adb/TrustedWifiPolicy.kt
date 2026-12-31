package com.charli.auraxrlauncher.adb

enum class AdbWifiAction {
    ENABLE,
    DISABLE,
    NO_OP,
}

/**
 * Pure JVM policy helper for trusted home Wi-Fi SSID matching, trusted VPN
 * detection, and deciding whether Wireless Debugging (`adb_wifi_enabled`)
 * should be toggled.
 */
object TrustedWifiPolicy {

    val DEFAULT_TRUSTED_SSIDS: List<String> = listOf(
        "vodafone040F5B",
        "2.4G-vodafone040F5B_EXT",
        "5G-vodafone040F5B_EXT",
        "The OP",
    )

    val DEFAULT_TRUSTED_VPN_PREFIXES: List<String> = listOf(
        "10.66.66.",
    )

    private const val UNKNOWN_SSID = "<unknown ssid>"

    fun normalizeSsid(raw: String?): String? {
        if (raw == null) return null
        var s = raw.trim()
        if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length - 1).trim()
        }
        if (s.isEmpty() || s.equals(UNKNOWN_SSID, ignoreCase = true)) {
            return null
        }
        return s
    }

    fun isTrustedSsid(rawSsid: String?, allowlist: Collection<String>): Boolean {
        val ssid = normalizeSsid(rawSsid) ?: return false
        return allowlist.any { entry ->
            val normalizedEntry = normalizeSsid(entry)
            normalizedEntry != null && normalizedEntry.equals(ssid, ignoreCase = true)
        }
    }

    fun isTrustedVpnAddress(
        ip: String?,
        prefixes: Collection<String> = DEFAULT_TRUSTED_VPN_PREFIXES,
    ): Boolean {
        val trimmed = ip?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        return prefixes.any { prefix ->
            val p = prefix.trim()
            p.isNotEmpty() && trimmed.startsWith(p)
        }
    }

    fun decideAdbWifiAction(
        featureEnabled: Boolean,
        disableOnUntrusted: Boolean,
        rawSsid: String?,
        allowlist: Collection<String>,
        isTrustedVpn: Boolean = false,
    ): AdbWifiAction {
        if (!featureEnabled) return AdbWifiAction.NO_OP
        if (isTrustedVpn) return AdbWifiAction.ENABLE
        val ssid = normalizeSsid(rawSsid) ?: return AdbWifiAction.NO_OP
        return if (isTrustedSsid(ssid, allowlist)) {
            AdbWifiAction.ENABLE
        } else if (disableOnUntrusted) {
            AdbWifiAction.DISABLE
        } else {
            AdbWifiAction.NO_OP
        }
    }
}
