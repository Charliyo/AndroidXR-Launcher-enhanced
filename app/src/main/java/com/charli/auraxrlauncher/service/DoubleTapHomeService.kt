package com.charli.auraxrlauncher.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.charli.auraxrlauncher.MainActivity
import com.charli.auraxrlauncher.adb.AutoWifiAdbManager
import com.charli.auraxrlauncher.data.AppStateRepository
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class DoubleTapHomeService : AccessibilityService() {

    companion object {
        private const val TAG = "AuraXRLauncher"
        private const val KEYCODE_MACRO_2 = 314
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val detector = DoubleTapDetector()
    private val windowRefreshExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AuraXRWindowRefresh").apply { isDaemon = true }
    }
    private val windowRefreshCoalescer = WindowRefreshCoalescer(windowRefreshExecutor) {
        performWindowRefresh()
    }
    private val pendingSingleTapRunnable = Runnable {
        Log.i(TAG, "Single-tap timeout elapsed -> dispatch GLOBAL_ACTION_HOME")
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        AppStateRepository.loadServicePrefs(this)
        AppStateRepository.doubleTapServiceConnected.value = true
        syncDetectorSettings()

        serviceInfo?.let { info ->
            info.flags = info.flags or
                AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            info.eventTypes = info.eventTypes or
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOWS_CHANGED
            serviceInfo = info
        }

        refreshOpenWindows()
        AutoWifiAdbManager.loadPrefs(this)
        AutoWifiAdbManager.registerWifiMonitor(this)
        AutoWifiAdbManager.evaluateNow(this)
        Log.i(TAG, "DoubleTapHomeService connected (mode=${detector.interceptMode}, window=${detector.doubleTapWindowMs}ms)")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(pendingSingleTapRunnable)
        windowRefreshCoalescer.close()
        windowRefreshExecutor.shutdownNow()
        AutoWifiAdbManager.unregisterWifiMonitor(this)
        AppStateRepository.doubleTapServiceConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(pendingSingleTapRunnable)
        windowRefreshCoalescer.close()
        windowRefreshExecutor.shutdownNow()
        AutoWifiAdbManager.unregisterWifiMonitor(this)
        AppStateRepository.doubleTapServiceConnected.value = false
        super.onDestroy()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        val action = event.action

        if (keyCode == KEYCODE_MACRO_2 || keyCode == KeyEvent.KEYCODE_HOME) {
            Log.i(
                TAG,
                "KeyEvent keyCode=$keyCode action=$action repeat=${event.repeatCount} scan=${event.scanCode} dev=${event.deviceId}",
            )
        }

        if (keyCode != KEYCODE_MACRO_2) {
            return false
        }

        // Never interfere with long-press key repeats (preserves XR display recentering).
        if (event.repeatCount > 0) {
            return false
        }

        syncDetectorSettings()

        val isDown = action == KeyEvent.ACTION_DOWN
        val decision = detector.onTargetKey(isDown = isDown, nowMs = event.eventTime)

        if (decision.triggerDoubleTap) {
            handler.removeCallbacks(pendingSingleTapRunnable)
            val msg = "2× Home detected (${detector.interceptMode.label})"
            AppStateRepository.lastTriggerLog.value = msg
            Log.i(TAG, "$msg -> toggling Aura XR Launcher")
            toggleLauncher()
        } else if (decision.triggerDelayedSingleTap) {
            handler.removeCallbacks(pendingSingleTapRunnable)
            handler.postDelayed(pendingSingleTapRunnable, detector.doubleTapWindowMs + 20L)
        } else if (isDown && decision.consumeEvent) {
            handler.removeCallbacks(pendingSingleTapRunnable)
        }

        return decision.consumeEvent
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            -> {
                refreshOpenWindows()
                val pkg = event.packageName?.toString()
                if (!pkg.isNullOrBlank() && pkg != packageName && pkg != SYSTEM_UI_PACKAGE) {
                    AppStateRepository.recordAppActivity(pkg)
                }
            }
        }
    }

    override fun onInterrupt() {
        handler.removeCallbacks(pendingSingleTapRunnable)
        detector.reset()
    }

    private fun syncDetectorSettings() {
        detector.interceptMode = AppStateRepository.interceptMode.value
        detector.doubleTapWindowMs = AppStateRepository.doubleTapWindowMs.value
    }

    private fun refreshOpenWindows() {
        windowRefreshCoalescer.requestRefresh()
    }

    private fun performWindowRefresh() {
        val open = runCatching {
            val pkgs = mutableSetOf<String>()
            val windowList = windows ?: return@runCatching pkgs
            for (win in windowList) {
                if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val pkg = runCatching { win.root?.packageName?.toString() }
                    .onFailure { Log.w(TAG, "Skipping inaccessible window during refresh", it) }
                    .getOrNull()
                    ?: continue
                if (pkg != packageName && pkg != SYSTEM_UI_PACKAGE) {
                    pkgs.add(pkg)
                }
            }
            pkgs
        }.getOrDefault(emptySet())
        AppStateRepository.updateOpenPackages(open)
    }

    private fun toggleLauncher() {
        if (AppStateRepository.isLauncherVisible.value) {
            sendBroadcast(
                Intent(AppStateRepository.ACTION_DISMISS_LAUNCHER)
                    .setPackage(packageName),
            )
            return
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        }
        runCatching { startActivity(intent) }
            .onFailure { Log.e(TAG, "Failed to launch MainActivity", it) }
    }
}
