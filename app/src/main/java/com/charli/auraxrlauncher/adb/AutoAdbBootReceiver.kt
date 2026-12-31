package com.charli.auraxrlauncher.adb

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log

class AutoAdbBootReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "AutoWifiAdb"
        private const val BOOT_RECHECK_DELAY_MS = 6000L
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        Log.i(TAG, "AutoAdbBootReceiver received action=$action")

        AutoWifiAdbManager.loadPrefs(appContext)
        AutoWifiAdbManager.registerWifiMonitor(appContext)
        AutoWifiAdbManager.evaluateNow(appContext)

        if (action == Intent.ACTION_BOOT_COMPLETED) {
            val pendingResult = goAsync()
            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    AutoWifiAdbManager.evaluateNow(appContext)
                } finally {
                    pendingResult.finish()
                }
            }, BOOT_RECHECK_DELAY_MS)
        }
    }
}
