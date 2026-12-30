package com.charli.auraxrlauncher.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.charli.auraxrlauncher.model.DoubleTapInterceptMode
import com.charli.auraxrlauncher.model.InstalledApp
import com.charli.auraxrlauncher.service.DoubleTapDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

object AppStateRepository {
    const val PREFS_NAME = "aura_xr_launcher_prefs"
    const val KEY_INTERCEPT_MODE = "intercept_mode"
    const val KEY_DOUBLE_TAP_WINDOW_MS = "double_tap_window_ms"
    const val ACTION_DISMISS_LAUNCHER = "com.charli.auraxrlauncher.ACTION_DISMISS_LAUNCHER"

    private const val USAGE_LOOKBACK_MS = 12L * 60L * 60L * 1000L
    private const val ICON_SIZE_PX = 96

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val iconCache = ConcurrentHashMap<String, ImageBitmap>()

    private val _installedApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val installedApps: StateFlow<List<InstalledApp>> = _installedApps.asStateFlow()

    private val _openPackages = MutableStateFlow<Set<String>>(emptySet())
    val openPackages: StateFlow<Set<String>> = _openPackages.asStateFlow()

    private val _sessionRecentMs = MutableStateFlow<Map<String, Long>>(emptyMap())
    val sessionRecentMs: StateFlow<Map<String, Long>> = _sessionRecentMs.asStateFlow()

    private val _usageRecentMs = MutableStateFlow<Map<String, Long>>(emptyMap())
    val usageRecentMs: StateFlow<Map<String, Long>> = _usageRecentMs.asStateFlow()

    private val _dismissedDockPackages = MutableStateFlow<Set<String>>(emptySet())
    val dismissedDockPackages: StateFlow<Set<String>> = _dismissedDockPackages.asStateFlow()

    private val _hasUsageStatsPermission = MutableStateFlow(false)
    val hasUsageStatsPermission: StateFlow<Boolean> = _hasUsageStatsPermission.asStateFlow()

    val isLauncherVisible = MutableStateFlow(false)
    val doubleTapServiceConnected = MutableStateFlow(false)
    val lastTriggerLog = MutableStateFlow("Waiting for 2× glasses Home tap")

    val interceptMode = MutableStateFlow(DoubleTapInterceptMode.CONSUME_SECOND_TAP)
    val doubleTapWindowMs = MutableStateFlow(DoubleTapDetector.DEFAULT_DOUBLE_TAP_WINDOW_MS)

    fun loadServicePrefs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        interceptMode.value = runCatching {
            DoubleTapInterceptMode.valueOf(
                prefs.getString(KEY_INTERCEPT_MODE, DoubleTapInterceptMode.CONSUME_SECOND_TAP.name)!!,
            )
        }.getOrDefault(DoubleTapInterceptMode.CONSUME_SECOND_TAP)
        doubleTapWindowMs.value = prefs.getLong(
            KEY_DOUBLE_TAP_WINDOW_MS,
            DoubleTapDetector.DEFAULT_DOUBLE_TAP_WINDOW_MS,
        )
    }

    fun updateInterceptMode(context: Context, mode: DoubleTapInterceptMode) {
        interceptMode.value = mode
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_INTERCEPT_MODE, mode.name)
            .apply()
    }

    fun updateDoubleTapWindowMs(context: Context, windowMs: Long) {
        doubleTapWindowMs.value = windowMs
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_DOUBLE_TAP_WINDOW_MS, windowMs)
            .apply()
    }

    fun refreshInstalledApps(context: Context) {
        val appContext = context.applicationContext
        val selfPkg = appContext.packageName
        scope.launch {
            val pm = appContext.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            val usage = _usageRecentMs.value
            val session = _sessionRecentMs.value

            val unique = LinkedHashMap<String, InstalledApp>()
            for (ri in resolved) {
                val ai = ri.activityInfo ?: continue
                val pkg = ai.packageName ?: continue
                if (pkg == selfPkg || pkg in unique) continue
                val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                val lastUsed = maxOf(session[pkg] ?: 0L, usage[pkg] ?: 0L)
                unique[pkg] = InstalledApp(
                    packageName = pkg,
                    label = label.ifBlank { pkg },
                    activityName = ai.name ?: "",
                    lastUsedMs = lastUsed,
                )
            }
            _installedApps.value = unique.values.sortedBy { it.label.lowercase() }
        }
    }

    fun refreshUsageStats(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                appContext.packageName,
            )
            val granted = mode == AppOpsManager.MODE_ALLOWED
            _hasUsageStatsPermission.value = granted
            if (!granted) return@launch

            val usm = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                now - USAGE_LOOKBACK_MS,
                now,
            )
            val map = mutableMapOf<String, Long>()
            stats?.forEach { stat ->
                val pkg = stat.packageName ?: return@forEach
                val ts = stat.lastTimeUsed
                if (ts > 0L) {
                    val prev = map[pkg] ?: 0L
                    if (ts > prev) map[pkg] = ts
                }
            }
            _usageRecentMs.value = map
            mergeLastUsedIntoInstalledApps()
        }
    }

    fun updateOpenPackages(open: Set<String>) {
        val now = System.currentTimeMillis()
        val prevOpen = _openPackages.value
        _openPackages.value = open

        val newlyOpened = open - prevOpen
        val newlyClosed = prevOpen - open
        if (newlyOpened.isNotEmpty() || newlyClosed.isNotEmpty()) {
            val updatedRecent = _sessionRecentMs.value.toMutableMap()
            newlyOpened.forEach { updatedRecent[it] = now }
            newlyClosed.forEach { updatedRecent[it] = now }
            _sessionRecentMs.value = updatedRecent

            if (newlyOpened.isNotEmpty()) {
                _dismissedDockPackages.value = _dismissedDockPackages.value - newlyOpened
            }
            mergeLastUsedIntoInstalledApps()
        }
    }

    fun recordAppActivity(packageName: String) {
        if (packageName.isBlank()) return
        val now = System.currentTimeMillis()
        val updated = _sessionRecentMs.value.toMutableMap()
        updated[packageName] = now
        _sessionRecentMs.value = updated
        if (packageName in _dismissedDockPackages.value) {
            _dismissedDockPackages.value = _dismissedDockPackages.value - packageName
        }
        mergeLastUsedIntoInstalledApps()
    }

    fun dismissFromDock(packageName: String) {
        _dismissedDockPackages.value = _dismissedDockPackages.value + packageName
    }

    fun clearMinimisedDock(minimisedPackages: Collection<String>) {
        _dismissedDockPackages.value = _dismissedDockPackages.value + minimisedPackages
    }

    fun launchApp(context: Context, packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
        )
        return runCatching {
            context.startActivity(launchIntent)
            recordAppActivity(packageName)
            true
        }.getOrDefault(false)
    }

    fun loadAppIcon(context: Context, packageName: String): ImageBitmap? {
        iconCache[packageName]?.let { return it }
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val bitmap = drawable.toBitmap(ICON_SIZE_PX, ICON_SIZE_PX).asImageBitmap()
            iconCache[packageName] = bitmap
            bitmap
        }.getOrNull()
    }

    fun clearIconCache() {
        iconCache.clear()
    }

    private fun mergeLastUsedIntoInstalledApps() {
        val current = _installedApps.value
        if (current.isEmpty()) return
        val session = _sessionRecentMs.value
        val usage = _usageRecentMs.value
        _installedApps.value = current.map { app ->
            val merged = maxOf(session[app.packageName] ?: 0L, usage[app.packageName] ?: 0L)
            if (merged > app.lastUsedMs) app.copy(lastUsedMs = merged) else app
        }
    }
}
