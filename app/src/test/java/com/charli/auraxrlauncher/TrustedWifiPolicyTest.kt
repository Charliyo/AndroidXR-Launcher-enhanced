package com.charli.auraxrlauncher

import com.charli.auraxrlauncher.adb.AdbWifiAction
import com.charli.auraxrlauncher.adb.TrustedWifiPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustedWifiPolicyTest {

    @Test
    fun normalizeSsidStripsQuotesAndRejectsUnknownOrBlank() {
        assertEquals("vodafone040F5B", TrustedWifiPolicy.normalizeSsid("\"vodafone040F5B\""))
        assertEquals("The OP", TrustedWifiPolicy.normalizeSsid("  \"The OP\"  "))
        assertEquals("5G-vodafone040F5B_EXT", TrustedWifiPolicy.normalizeSsid("5G-vodafone040F5B_EXT"))
        assertNull(TrustedWifiPolicy.normalizeSsid(null))
        assertNull(TrustedWifiPolicy.normalizeSsid(""))
        assertNull(TrustedWifiPolicy.normalizeSsid("   "))
        assertNull(TrustedWifiPolicy.normalizeSsid("<unknown ssid>"))
        assertNull(TrustedWifiPolicy.normalizeSsid("\"<UNKNOWN SSID>\""))
    }

    @Test
    fun defaultAllowlistMatchesAllHomeSsidsCaseInsensitively() {
        val list = TrustedWifiPolicy.DEFAULT_TRUSTED_SSIDS
        assertTrue(TrustedWifiPolicy.isTrustedSsid("\"vodafone040F5B\"", list))
        assertTrue(TrustedWifiPolicy.isTrustedSsid("Vodafone040f5b", list))
        assertTrue(TrustedWifiPolicy.isTrustedSsid("2.4G-vodafone040F5B_EXT", list))
        assertTrue(TrustedWifiPolicy.isTrustedSsid("5g-vodafone040f5b_ext", list))
        assertTrue(TrustedWifiPolicy.isTrustedSsid("\"The OP\"", list))
        assertTrue(TrustedWifiPolicy.isTrustedSsid("the op", list))

        assertFalse(TrustedWifiPolicy.isTrustedSsid("vodafone47A6F2", list))
        assertFalse(TrustedWifiPolicy.isTrustedSsid("PublicWiFi", list))
        assertFalse(TrustedWifiPolicy.isTrustedSsid("<unknown ssid>", list))
    }

    @Test
    fun decideActionCoversAllStates() {
        val list = TrustedWifiPolicy.DEFAULT_TRUSTED_SSIDS

        // Feature disabled -> always NO_OP
        assertEquals(
            AdbWifiAction.NO_OP,
            TrustedWifiPolicy.decideAdbWifiAction(false, true, "\"vodafone040F5B\"", list),
        )

        // Unknown / disconnected -> NO_OP (do not thrash during roam/boot)
        assertEquals(
            AdbWifiAction.NO_OP,
            TrustedWifiPolicy.decideAdbWifiAction(true, true, "<unknown ssid>", list),
        )
        assertEquals(
            AdbWifiAction.NO_OP,
            TrustedWifiPolicy.decideAdbWifiAction(true, true, null, list),
        )

        // Trusted -> ENABLE
        assertEquals(
            AdbWifiAction.ENABLE,
            TrustedWifiPolicy.decideAdbWifiAction(true, true, "\"The OP\"", list),
        )
        assertEquals(
            AdbWifiAction.ENABLE,
            TrustedWifiPolicy.decideAdbWifiAction(true, false, "\"2.4G-vodafone040F5B_EXT\"", list),
        )

        // Untrusted -> DISABLE when enabled, else NO_OP
        assertEquals(
            AdbWifiAction.DISABLE,
            TrustedWifiPolicy.decideAdbWifiAction(true, true, "\"vodafone47A6F2\"", list),
        )
        assertEquals(
            AdbWifiAction.NO_OP,
            TrustedWifiPolicy.decideAdbWifiAction(true, false, "\"vodafone47A6F2\"", list),
        )
    }

    @Test
    fun trustedVpnOverridesUntrustedOrNullWifi() {
        val list = TrustedWifiPolicy.DEFAULT_TRUSTED_SSIDS
        assertTrue(TrustedWifiPolicy.isTrustedVpnAddress("10.66.66.6"))
        assertTrue(TrustedWifiPolicy.isTrustedVpnAddress("10.66.66.42"))
        assertFalse(TrustedWifiPolicy.isTrustedVpnAddress("10.99.99.6"))
        assertFalse(TrustedWifiPolicy.isTrustedVpnAddress("192.168.1.87"))
        assertFalse(TrustedWifiPolicy.isTrustedVpnAddress(null))

        // Trusted VPN on untrusted remote Wi-Fi -> ENABLE
        assertEquals(
            AdbWifiAction.ENABLE,
            TrustedWifiPolicy.decideAdbWifiAction(true, true, "\"HotelWiFi\"", list, isTrustedVpn = true),
        )
        // Trusted VPN with null/unknown SSID -> ENABLE
        assertEquals(
            AdbWifiAction.ENABLE,
            TrustedWifiPolicy.decideAdbWifiAction(true, true, null, list, isTrustedVpn = true),
        )
        // Untrusted Wi-Fi without VPN -> DISABLE
        assertEquals(
            AdbWifiAction.DISABLE,
            TrustedWifiPolicy.decideAdbWifiAction(true, true, "\"HotelWiFi\"", list, isTrustedVpn = false),
        )
        // Feature disabled -> NO_OP even on trusted VPN
        assertEquals(
            AdbWifiAction.NO_OP,
            TrustedWifiPolicy.decideAdbWifiAction(false, true, "\"HotelWiFi\"", list, isTrustedVpn = true),
        )
    }

    @Test
    fun computeTrustedBeaconIpsAllowsOnlyTrustedInterfaces() {
        // Trusted home Wi-Fi only
        assertEquals(
            setOf("192.168.1.87"),
            TrustedWifiPolicy.computeTrustedBeaconIps(
                adbWifiEnabled = true,
                isTrustedSsid = true,
                wifiIpv4 = "192.168.1.87",
                trustedVpnIp = null,
            ),
        )
        // Untrusted Wi-Fi + trusted VPN -> VPN IP ONLY
        assertEquals(
            setOf("10.66.66.6"),
            TrustedWifiPolicy.computeTrustedBeaconIps(
                adbWifiEnabled = true,
                isTrustedSsid = false,
                wifiIpv4 = "172.20.10.5",
                trustedVpnIp = "10.66.66.6",
            ),
        )
        // Trusted home Wi-Fi + trusted VPN -> BOTH
        assertEquals(
            setOf("10.66.66.6", "192.168.1.87"),
            TrustedWifiPolicy.computeTrustedBeaconIps(
                adbWifiEnabled = true,
                isTrustedSsid = true,
                wifiIpv4 = "192.168.1.87",
                trustedVpnIp = "10.66.66.6",
            ),
        )
        // Untrusted Wi-Fi, no VPN -> EMPTY
        assertEquals(
            emptySet<String>(),
            TrustedWifiPolicy.computeTrustedBeaconIps(
                adbWifiEnabled = true,
                isTrustedSsid = false,
                wifiIpv4 = "172.20.10.5",
                trustedVpnIp = null,
            ),
        )
        // ADB over Wi-Fi disabled -> EMPTY
        assertEquals(
            emptySet<String>(),
            TrustedWifiPolicy.computeTrustedBeaconIps(
                adbWifiEnabled = false,
                isTrustedSsid = true,
                wifiIpv4 = "192.168.1.87",
                trustedVpnIp = "10.66.66.6",
            ),
        )
        // Reject wildcard / loopback
        assertEquals(
            emptySet<String>(),
            TrustedWifiPolicy.computeTrustedBeaconIps(
                adbWifiEnabled = true,
                isTrustedSsid = true,
                wifiIpv4 = "0.0.0.0",
                trustedVpnIp = null,
            ),
        )
    }
}
