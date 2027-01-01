package com.charli.auraxrlauncher.adb

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.provider.Settings
import android.util.Log
import java.net.Inet4Address
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AutoWifiAdbManager {
    private const val TAG = "AutoWifiAdb"
    const val ACTION_EVALUATE_AUTO_ADB = "com.charli.auraxrlauncher.ACTION_EVALUATE_AUTO_ADB"
    private const val PREFS_NAME = "aura_xr_auto_adb_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DISABLE_ON_UNTRUSTED = "disable_on_untrusted"
    private const val KEY_TRUSTED_SSIDS = "trusted_ssids"
    private const val SETTING_ADB_WIFI_ENABLED = "adb_wifi_enabled"

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _disableOnUntrusted = MutableStateFlow(true)
    val disableOnUntrusted: StateFlow<Boolean> = _disableOnUntrusted.asStateFlow()

    private val _trustedSsids = MutableStateFlow(TrustedWifiPolicy.DEFAULT_TRUSTED_SSIDS)
    val trustedSsids: StateFlow<List<String>> = _trustedSsids.asStateFlow()

    private val _currentSsid = MutableStateFlow<String?>(null)
    val currentSsid: StateFlow<String?> = _currentSsid.asStateFlow()

    private val _isCurrentSsidTrusted = MutableStateFlow(false)
    val isCurrentSsidTrusted: StateFlow<Boolean> = _isCurrentSsidTrusted.asStateFlow()

    private val _currentVpnIp = MutableStateFlow<String?>(null)
    val currentVpnIp: StateFlow<String?> = _currentVpnIp.asStateFlow()

    private val _isTrustedVpnActive = MutableStateFlow(false)
    val isTrustedVpnActive: StateFlow<Boolean> = _isTrustedVpnActive.asStateFlow()

    private val _hasWriteSecureSettings = MutableStateFlow(false)
    val hasWriteSecureSettings: StateFlow<Boolean> = _hasWriteSecureSettings.asStateFlow()

    private val _hasFineLocation = MutableStateFlow(false)
    val hasFineLocation: StateFlow<Boolean> = _hasFineLocation.asStateFlow()

    private val _adbWifiEnabledState = MutableStateFlow(false)
    val adbWifiEnabledState: StateFlow<Boolean> = _adbWifiEnabledState.asStateFlow()

    private val _lastStatusLog = MutableStateFlow("Not evaluated yet")
    val lastStatusLog: StateFlow<String> = _lastStatusLog.asStateFlow()

    @Volatile
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var vpnCallback: ConnectivityManager.NetworkCallback? = null

    fun loadPrefs(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _enabled.value = prefs.getBoolean(KEY_ENABLED, true)
        _disableOnUntrusted.value = prefs.getBoolean(KEY_DISABLE_ON_UNTRUSTED, true)
        val saved = prefs.getStringSet(KEY_TRUSTED_SSIDS, null)
        if (saved == null) {
            _trustedSsids.value = TrustedWifiPolicy.DEFAULT_TRUSTED_SSIDS
        } else {
            _trustedSsids.value = saved.mapNotNull { TrustedWifiPolicy.normalizeSsid(it) }
                .distinctBy { it.lowercase() }
                .sortedBy { it.lowercase() }
        }
    }

    fun setEnabled(context: Context, value: Boolean) {
        _enabled.value = value
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, value)
            .apply()
        evaluateNow(context)
    }

    fun setDisableOnUntrusted(context: Context, value: Boolean) {
        _disableOnUntrusted.value = value
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DISABLE_ON_UNTRUSTED, value)
            .apply()
        evaluateNow(context)
    }

    fun addTrustedSsid(context: Context, rawSsid: String) {
        val normalized = TrustedWifiPolicy.normalizeSsid(rawSsid) ?: return
        val current = _trustedSsids.value
        if (current.any { it.equals(normalized, ignoreCase = true) }) {
            evaluateNow(context)
            return
        }
        val updated = (current + normalized).sortedBy { it.lowercase() }
        saveSsids(context, updated)
        evaluateNow(context)
    }

    fun removeTrustedSsid(context: Context, ssid: String) {
        val updated = _trustedSsids.value.filterNot { it.equals(ssid, ignoreCase = true) }
        saveSsids(context, updated)
        evaluateNow(context)
    }

    fun resetDefaultSsids(context: Context) {
        saveSsids(context, TrustedWifiPolicy.DEFAULT_TRUSTED_SSIDS)
        evaluateNow(context)
    }

    private fun saveSsids(context: Context, ssids: List<String>) {
        _trustedSsids.value = ssids
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_TRUSTED_SSIDS, ssids.toSet())
            .apply()
    }

    fun readCurrentWifiSsid(context: Context, capabilities: NetworkCapabilities? = null): String? {
        val appContext = context.applicationContext

        val capInfo = capabilities?.transportInfo as? WifiInfo
        TrustedWifiPolicy.normalizeSsid(capInfo?.ssid)?.let { return it }

        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        val activeCaps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val activeInfo = activeCaps?.transportInfo as? WifiInfo
        TrustedWifiPolicy.normalizeSsid(activeInfo?.ssid)?.let { return it }

        @Suppress("DEPRECATION")
        val legacySsid = appContext.getSystemService(WifiManager::class.java)?.connectionInfo?.ssid
        return TrustedWifiPolicy.normalizeSsid(legacySsid)
    }

    fun readTrustedVpnIp(context: Context): String? {
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return null
        return runCatching {
            @Suppress("DEPRECATION")
            val networks = cm.allNetworks
            for (net in networks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                val lp = cm.getLinkProperties(net) ?: continue
                for (la in lp.linkAddresses) {
                    val host = la.address?.hostAddress
                    if (TrustedWifiPolicy.isTrustedVpnAddress(host)) {
                        return@runCatching host
                    }
                }
            }
            null
        }.getOrNull()
    }

    fun readWifiIpv4Address(context: Context): String? {
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return null
        return runCatching {
            @Suppress("DEPRECATION")
            val networks = cm.allNetworks
            for (net in networks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
                val lp = cm.getLinkProperties(net) ?: continue
                for (la in lp.linkAddresses) {
                    val addr = la.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress
                        if (!host.isNullOrBlank()) return@runCatching host
                    }
                }
            }
            null
        }.getOrNull()
    }

    fun evaluateNow(context: Context, capabilities: NetworkCapabilities? = null): AdbWifiAction {
        val appContext = context.applicationContext
        val canWriteSecure = appContext.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED
        val hasLocation = appContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        _hasWriteSecureSettings.value = canWriteSecure
        _hasFineLocation.value = hasLocation

        val currentAdbState = runCatching {
            Settings.Global.getInt(appContext.contentResolver, SETTING_ADB_WIFI_ENABLED, 0) == 1
        }.getOrDefault(false)
        _adbWifiEnabledState.value = currentAdbState

        val ssid = readCurrentWifiSsid(appContext, capabilities)
        _currentSsid.value = ssid
        val trusted = TrustedWifiPolicy.isTrustedSsid(ssid, _trustedSsids.value)
        _isCurrentSsidTrusted.value = trusted

        val vpnIp = readTrustedVpnIp(appContext)
        _currentVpnIp.value = vpnIp
        val trustedVpn = vpnIp != null
        _isTrustedVpnActive.value = trustedVpn

        val wifiIp = readWifiIpv4Address(appContext)

        val action = TrustedWifiPolicy.decideAdbWifiAction(
            featureEnabled = _enabled.value,
            disableOnUntrusted = _disableOnUntrusted.value,
            rawSsid = ssid,
            allowlist = _trustedSsids.value,
            isTrustedVpn = trustedVpn,
        )

        val reason = if (trustedVpn) "Trusted VPN '$vpnIp'" else "SSID '$ssid'"

        when (action) {
            AdbWifiAction.ENABLE -> {
                if (!canWriteSecure) {
                    val msg = "$reason trusted, missing WRITE_SECURE_SETTINGS"
                    _lastStatusLog.value = msg
                    Log.w(TAG, msg)
                    val fallbackIps = TrustedWifiPolicy.computeTrustedBeaconIps(
                        adbWifiEnabled = currentAdbState,
                        isTrustedSsid = trusted,
                        wifiIpv4 = wifiIp,
                        trustedVpnIp = vpnIp,
                    )
                    VpnAdbPortBeacon.start(appContext, fallbackIps)
                    return action
                }
                val ok = setAdbWifiSetting(appContext, enabled = true)
                val msg = if (ok) {
                    "$reason is trusted -> adb_wifi_enabled=1"
                } else {
                    "Failed to enable adb_wifi_enabled for $reason"
                }
                _lastStatusLog.value = msg
                Log.i(TAG, msg)
            }
            AdbWifiAction.DISABLE -> {
                if (!canWriteSecure) {
                    val msg = "Untrusted '$ssid', missing WRITE_SECURE_SETTINGS"
                    _lastStatusLog.value = msg
                    Log.w(TAG, msg)
                    VpnAdbPortBeacon.stop()
                    return action
                }
                val ok = setAdbWifiSetting(appContext, enabled = false)
                val msg = if (ok) {
                    "SSID '$ssid' is NOT trusted -> adb_wifi_enabled=0"
                } else {
                    "Failed to disable adb_wifi_enabled for '$ssid'"
                }
                _lastStatusLog.value = msg
                Log.i(TAG, msg)
            }
            AdbWifiAction.NO_OP -> {
                val msg = when {
                    !_enabled.value -> "Auto ADB disabled"
                    ssid == null -> "No visible Wi-Fi SSID or trusted VPN (waiting)"
                    !trusted -> "SSID '$ssid' untrusted (left as-is)"
                    else -> "No change"
                }
                _lastStatusLog.value = msg
                Log.i(TAG, msg)
            }
        }

        val beaconIps = TrustedWifiPolicy.computeTrustedBeaconIps(
            adbWifiEnabled = _adbWifiEnabledState.value,
            isTrustedSsid = trusted,
            wifiIpv4 = wifiIp,
            trustedVpnIp = vpnIp,
        )
        VpnAdbPortBeacon.start(appContext, beaconIps)
        return action
    }

    private fun setAdbWifiSetting(context: Context, enabled: Boolean): Boolean {
        val targetVal = if (enabled) 1 else 0
        return runCatching {
            val wrote = Settings.Global.putInt(context.contentResolver, SETTING_ADB_WIFI_ENABLED, targetVal)
            val actual = Settings.Global.getInt(context.contentResolver, SETTING_ADB_WIFI_ENABLED, -1)
            _adbWifiEnabledState.value = actual == 1
            wrote && actual == targetVal
        }.onFailure { err ->
            Log.e(TAG, "Error setting $SETTING_ADB_WIFI_ENABLED=$targetVal", err)
        }.getOrDefault(false)
    }

    fun registerWifiMonitor(context: Context) {
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return

        if (networkCallback == null) {
            val callback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onAvailable(network: Network) {
                    evaluateNow(appContext, cm.getNetworkCapabilities(network))
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    evaluateNow(appContext, networkCapabilities)
                }

                override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) {
                    evaluateNow(appContext, cm.getNetworkCapabilities(network))
                }

                override fun onLost(network: Network) {
                    _currentSsid.value = null
                    _isCurrentSsidTrusted.value = false
                    _lastStatusLog.value = "Wi-Fi lost (holding state during roam)"
                    evaluateNow(appContext)
                }
            }

            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()

            runCatching {
                cm.registerNetworkCallback(request, callback)
                networkCallback = callback
                Log.i(TAG, "Registered trusted Wi-Fi monitor")
            }.onFailure { err ->
                Log.e(TAG, "Failed to register Wi-Fi monitor", err)
            }
        }

        if (vpnCallback == null) {
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    evaluateNow(appContext)
                }

                override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) {
                    evaluateNow(appContext)
                }

                override fun onLost(network: Network) {
                    evaluateNow(appContext)
                }
            }
            val vpnRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            runCatching {
                cm.registerNetworkCallback(vpnRequest, cb)
                vpnCallback = cb
                Log.i(TAG, "Registered trusted VPN monitor")
            }.onFailure { err ->
                Log.e(TAG, "Failed to register VPN monitor", err)
            }
        }
    }

    fun unregisterWifiMonitor(context: Context) {
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        networkCallback?.let { cb ->
            networkCallback = null
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        vpnCallback?.let { cb ->
            vpnCallback = null
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        VpnAdbPortBeacon.stop()
    }
}
