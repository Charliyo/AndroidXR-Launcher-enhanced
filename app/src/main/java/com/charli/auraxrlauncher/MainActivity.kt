package com.charli.auraxrlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.charli.auraxrlauncher.adb.AutoWifiAdbManager
import com.charli.auraxrlauncher.data.AppStateRepository
import com.charli.auraxrlauncher.laser.LaserPoint2d
import com.charli.auraxrlauncher.laser.Puck2dLaserController
import com.charli.auraxrlauncher.model.GridDensity
import com.charli.auraxrlauncher.model.SortOrder
import com.charli.auraxrlauncher.ui.LauncherScreen
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    companion object {
        private const val KEY_LASER_ENABLED = "laser_enabled"
    }

    private var laserController: Puck2dLaserController? = null
    private val laserEnabledState = mutableStateOf(false)
    private val laserPointState = mutableStateOf(LaserPoint2d(0.5f, 0.5f))
    private var isDispatchingSyntheticClick = false
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchDownTimeMs = 0L
    private var longPressHandled = false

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
        laserEnabledState.value = prefs.getBoolean(KEY_LASER_ENABLED, false)
        laserController = Puck2dLaserController(this) { pt ->
            laserPointState.value = pt
        }
        if (laserEnabledState.value) {
            laserController?.start()
        }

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
            val laserEnabled = laserEnabledState.value
            val laserPt = laserPointState.value

            Box(modifier = Modifier.fillMaxSize()) {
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
                        laserEnabled = laserEnabled,
                        onLaserToggle = {
                            val next = !laserEnabledState.value
                            laserEnabledState.value = next
                            prefs.edit().putBoolean(KEY_LASER_ENABLED, next).apply()
                            if (next) {
                                laserController?.start()
                                laserController?.recenter()
                            } else {
                                laserController?.stop()
                            }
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

                if (laserEnabled) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = laserPt.x * size.width
                        val cy = laserPt.y * size.height
                        drawCircle(
                            color = Color(0x443CE6FF),
                            radius = 22f,
                            center = Offset(cx, cy),
                        )
                        drawCircle(
                            color = Color(0xFF5CE1FF),
                            radius = 14f,
                            center = Offset(cx, cy),
                            style = Stroke(width = 3f),
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 4.5f,
                            center = Offset(cx, cy),
                        )
                    }
                }
            }
        }
    }

    private fun dispatchSyntheticLaserClick() {
        val decor = window?.decorView ?: return
        val w = decor.width.takeIf { it > 0 } ?: return
        val h = decor.height.takeIf { it > 0 } ?: return
        val pt = laserPointState.value
        val cx = (pt.x * w).coerceIn(0f, (w - 1).toFloat())
        val cy = (pt.y * h).coerceIn(0f, (h - 1).toFloat())
        val now = SystemClock.uptimeMillis()

        isDispatchingSyntheticClick = true
        try {
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, cx, cy, 0)
            val up = MotionEvent.obtain(now, now + 20L, MotionEvent.ACTION_UP, cx, cy, 0)
            decor.dispatchTouchEvent(down)
            decor.dispatchTouchEvent(up)
            down.recycle()
            up.recycle()
        } finally {
            isDispatchingSyntheticClick = false
        }
    }

    private fun isPuckInputEvent(ev: MotionEvent): Boolean {
        if (ev.isFromSource(InputDevice.SOURCE_TOUCHPAD) ||
            ev.isFromSource(InputDevice.SOURCE_MOUSE)
        ) {
            return true
        }
        val devName = ev.device?.name?.lowercase() ?: return false
        return devName.contains("padxr") ||
            devName.contains("iqs9150") ||
            devName.contains("trackpad") ||
            devName.contains("air mouse")
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!isDispatchingSyntheticClick && laserEnabledState.value && isPuckInputEvent(ev)) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDownX = ev.rawX
                    touchDownY = ev.rawY
                    touchDownTimeMs = SystemClock.uptimeMillis()
                    longPressHandled = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = abs(ev.rawX - touchDownX)
                    val dy = abs(ev.rawY - touchDownY)
                    val held = SystemClock.uptimeMillis() - touchDownTimeMs
                    if (!longPressHandled && held >= 550L && dx < 24f && dy < 24f) {
                        longPressHandled = true
                        laserController?.recenter()
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = abs(ev.rawX - touchDownX)
                    val dy = abs(ev.rawY - touchDownY)
                    val held = SystemClock.uptimeMillis() - touchDownTimeMs
                    if (!longPressHandled && held < 350L && dx < 24f && dy < 24f) {
                        dispatchSyntheticLaserClick()
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> return true
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (!isDispatchingSyntheticClick && laserEnabledState.value &&
            ev.actionMasked == MotionEvent.ACTION_BUTTON_PRESS &&
            (ev.actionButton and MotionEvent.BUTTON_PRIMARY) != 0
        ) {
            dispatchSyntheticLaserClick()
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (laserEnabledState.value && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_BUTTON_A -> {
                    dispatchSyntheticLaserClick()
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    laserController?.recenter()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        AppStateRepository.isLauncherVisible.value = true
        AppStateRepository.refreshUsageStats(this)
        AppStateRepository.refreshInstalledApps(this)
        AutoWifiAdbManager.loadPrefs(this)
        AutoWifiAdbManager.evaluateNow(this)
        if (laserEnabledState.value) {
            laserController?.start()
        }
    }

    override fun onPause() {
        laserController?.stop()
        AppStateRepository.isLauncherVisible.value = false
        super.onPause()
    }

    override fun onDestroy() {
        laserController?.stop()
        laserController = null
        runCatching { unregisterReceiver(packageReceiver) }
        runCatching { unregisterReceiver(dismissReceiver) }
        super.onDestroy()
    }
}
