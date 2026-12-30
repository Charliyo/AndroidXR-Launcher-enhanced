package com.charli.auraxrlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.charli.auraxrlauncher.adb.AutoWifiAdbManager
import com.charli.auraxrlauncher.data.AppStateRepository
import com.charli.auraxrlauncher.model.GridDensity
import com.charli.auraxrlauncher.model.SortOrder
import com.charli.auraxrlauncher.ui.LauncherScreen

class MainActivity : ComponentActivity() {

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            AppStateRepository.clearIconCache()
            AppStateRepository.refreshInstalledApps(context)
        }
    }

    private val dismissReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            moveTaskToBack(true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(AppStateRepository.PREFS_NAME, MODE_PRIVATE)
        AppStateRepository.loadServicePrefs(this)
        AppStateRepository.refreshInstalledApps(this)
        AppStateRepository.refreshUsageStats(this)
        AutoWifiAdbManager.loadPrefs(this)
        AutoWifiAdbManager.evaluateNow(this)

        var sortOrder by mutableStateOf(
            runCatching {
                SortOrder.valueOf(prefs.getString("sort_order", SortOrder.ALPHABETICAL.name)!!)
            }.getOrDefault(SortOrder.ALPHABETICAL),
        )
        var gridDensity by mutableStateOf(
            runCatching {
                GridDensity.valueOf(prefs.getString("grid_density", GridDensity.STANDARD_6X5.name)!!)
            }.getOrDefault(GridDensity.STANDARD_6X5),
        )

        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, pkgFilter, RECEIVER_EXPORTED)
        registerReceiver(
            dismissReceiver,
            IntentFilter(AppStateRepository.ACTION_DISMISS_LAUNCHER),
            RECEIVER_NOT_EXPORTED,
        )

        setContent {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
            ) {
                LauncherScreen(
                    sortOrder = sortOrder,
                    onSortOrderChange = {
                        sortOrder = it
                        prefs.edit().putString("sort_order", it.name).apply()
                    },
                    gridDensity = gridDensity,
                    onGridDensityChange = {
                        gridDensity = it
                        prefs.edit().putString("grid_density", it.name).apply()
                    },
                    onLaunchApp = { pkg ->
                        AppStateRepository.launchApp(this@MainActivity, pkg)
                    },
                    onRefreshApps = {
                        AppStateRepository.clearIconCache()
                        AppStateRepository.refreshUsageStats(this@MainActivity)
                        AppStateRepository.refreshInstalledApps(this@MainActivity)
                    },
                    onOpenAccessibilitySettings = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onOpenUsageSettings = {
                        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AppStateRepository.isLauncherVisible.value = true
        AppStateRepository.refreshUsageStats(this)
        AppStateRepository.refreshInstalledApps(this)
        AutoWifiAdbManager.loadPrefs(this)
        AutoWifiAdbManager.evaluateNow(this)
    }

    override fun onPause() {
        AppStateRepository.isLauncherVisible.value = false
        super.onPause()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(packageReceiver) }
        runCatching { unregisterReceiver(dismissReceiver) }
        super.onDestroy()
    }
}
