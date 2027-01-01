package com.charli.auraxrlauncher.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.provider.Settings
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.BindException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.charset.StandardCharsets

/**
 * VPN-only Wireless Debugging TLS port discovery beacon.
 *
 * - Discovers `_adb-tls-connect._tcp` locally via `NsdManager` to capture the
 *   active Wireless Debugging TLS port.
 * - Binds a lightweight HTTP responder STRICTLY to the trusted VPN IP
 *   (e.g. `10.66.66.6:5588`), never `0.0.0.0` or `wlan0`, so untrusted Wi-Fi
 *   networks cannot query it.
 */
object VpnAdbPortBeacon {
    private const val TAG = "AutoWifiAdb"
    const val BEACON_PORT = 5588
    private const val SERVICE_TYPE = "_adb-tls-connect._tcp."
    private const val SETTING_ADB_WIFI_ENABLED = "adb_wifi_enabled"

    private val boundSockets = LinkedHashMap<String, ServerSocket>()

    @Volatile
    private var currentTlsPort: Int = -1

    @Volatile
    private var lastResolvedMs: Long = 0L

    @Volatile
    private var nsdManager: NsdManager? = null

    @Volatile
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    @Volatile
    private var lastRestartMs: Long = 0L

    @Synchronized
    fun start(context: Context, bindIp: String) {
        start(context, setOf(bindIp))
    }

    @Synchronized
    fun start(context: Context, bindIps: Set<String>) {
        if (bindIps.isEmpty()) {
            stop()
            return
        }
        val appContext = context.applicationContext

        // Close sockets for interfaces that are no longer trusted or present.
        val stale = boundSockets.keys.filter { it !in bindIps }
        for (ip in stale) {
            boundSockets.remove(ip)?.let { sock ->
                runCatching { sock.close() }
                Log.i(TAG, "VpnAdbPortBeacon closed listener on $ip:$BEACON_PORT")
            }
        }

        startNsdDiscovery(appContext)

        for (ip in bindIps) {
            val existing = boundSockets[ip]
            if (existing != null && !existing.isClosed) continue
            bindSingleInterface(appContext, ip)
        }
    }

    private fun bindSingleInterface(appContext: Context, ip: String) {
        val bindAddr = runCatching { InetAddress.getByName(ip) }.getOrNull()
        if (bindAddr == null) {
            Log.w(TAG, "VpnAdbPortBeacon invalid bind IP: $ip")
            return
        }

        val socket = try {
            ServerSocket(BEACON_PORT, 8, bindAddr)
        } catch (e: BindException) {
            Log.i(TAG, "VpnAdbPortBeacon port $BEACON_PORT on $ip already in use (sibling launcher)")
            return
        } catch (t: Throwable) {
            Log.e(TAG, "VpnAdbPortBeacon failed to bind $ip:$BEACON_PORT", t)
            return
        }

        boundSockets[ip] = socket
        val thread = Thread({
            Log.i(TAG, "VpnAdbPortBeacon listening strictly on $ip:$BEACON_PORT")
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                } catch (t: Throwable) {
                    Log.w(TAG, "VpnAdbPortBeacon accept error on $ip", t)
                    continue
                }
                try {
                    client.soTimeout = 2000
                    // Drain request line gently if present.
                    runCatching {
                        val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII))
                        reader.readLine()
                    }
                    val ageMs = if (lastResolvedMs > 0L) (System.currentTimeMillis() - lastResolvedMs) else Long.MAX_VALUE
                    if (currentTlsPort <= 0 || ageMs > 20_000L) {
                        restartNsdDiscovery(appContext)
                        Thread.sleep(600L)
                    }
                    val adbWifi = runCatching {
                        Settings.Global.getInt(appContext.contentResolver, SETTING_ADB_WIFI_ENABLED, 0)
                    }.getOrDefault(0)
                    val body = buildString {
                        append("adb_tls_port=").append(currentTlsPort).append('\n')
                        append("bind_ip=").append(ip).append('\n')
                        append("vpn_ip=").append(ip).append('\n')
                        append("adb_wifi_enabled=").append(adbWifi).append('\n')
                    }
                    val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
                    val response = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: text/plain; charset=utf-8\r\n")
                        append("Content-Length: ").append(bodyBytes.size).append("\r\n")
                        append("Connection: close\r\n\r\n")
                    }.toByteArray(StandardCharsets.US_ASCII)
                    val out = client.getOutputStream()
                    out.write(response)
                    out.write(bodyBytes)
                    out.flush()
                } catch (t: Throwable) {
                    Log.w(TAG, "VpnAdbPortBeacon client write error on $ip", t)
                } finally {
                    runCatching { client.close() }
                }
            }
            Log.i(TAG, "VpnAdbPortBeacon stopped on $ip:$BEACON_PORT")
        }, "VpnAdbPortBeacon-$ip").apply {
            isDaemon = true
        }
        thread.start()
    }

    @Synchronized
    fun stop() {
        for ((_, sock) in boundSockets) {
            runCatching { sock.close() }
        }
        boundSockets.clear()
        stopNsdDiscovery()
    }

    private fun startNsdDiscovery(context: Context) {
        if (discoveryListener != null) return
        val mgr = context.getSystemService(NsdManager::class.java) ?: return
        nsdManager = mgr
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                Log.w(TAG, "NSD startDiscovery failed ($errorCode) for $serviceType")
            }

            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
                Log.w(TAG, "NSD stopDiscovery failed ($errorCode) for $serviceType")
            }

            override fun onDiscoveryStarted(serviceType: String?) {
                Log.i(TAG, "NSD discovery started for $serviceType")
            }

            override fun onDiscoveryStopped(serviceType: String?) {
                Log.i(TAG, "NSD discovery stopped for $serviceType")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType?.contains("_adb-tls-connect") != true) return
                runCatching {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(
                        serviceInfo,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo?, errorCode: Int) {
                                Log.w(TAG, "NSD resolve failed ($errorCode)")
                            }

                            override fun onServiceResolved(info: NsdServiceInfo) {
                                if (info.port > 0) {
                                    currentTlsPort = info.port
                                    lastResolvedMs = System.currentTimeMillis()
                                    Log.i(TAG, "VpnAdbPortBeacon discovered ADB TLS port=$currentTlsPort")
                                }
                            }
                        },
                    )
                }.onFailure {
                    Log.w(TAG, "NSD resolveService error", it)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                currentTlsPort = -1
                lastResolvedMs = 0L
                Log.i(TAG, "VpnAdbPortBeacon cleared lost ADB TLS service; will re-discover")
            }
        }
        runCatching {
            mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            discoveryListener = listener
        }.onFailure {
            Log.w(TAG, "Failed to start NSD discovery for $SERVICE_TYPE", it)
        }
    }

    @Synchronized
    private fun restartNsdDiscovery(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastRestartMs < 3_000L) return
        lastRestartMs = now
        stopNsdDiscovery()
        startNsdDiscovery(context)
    }

    private fun stopNsdDiscovery() {
        val mgr = nsdManager
        val listener = discoveryListener
        discoveryListener = null
        if (mgr != null && listener != null) {
            runCatching { mgr.stopServiceDiscovery(listener) }
        }
    }
}
