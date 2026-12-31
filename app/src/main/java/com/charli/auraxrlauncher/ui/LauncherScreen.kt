package com.charli.auraxrlauncher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charli.auraxrlauncher.adb.AutoWifiAdbManager
import com.charli.auraxrlauncher.data.AppStateRepository
import com.charli.auraxrlauncher.data.LauncherLogic
import com.charli.auraxrlauncher.model.DockAppStatus
import com.charli.auraxrlauncher.model.DoubleTapInterceptMode
import com.charli.auraxrlauncher.model.GridDensity
import com.charli.auraxrlauncher.model.InstalledApp
import com.charli.auraxrlauncher.model.SortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LauncherScreen(
    sortOrder: SortOrder,
    onSortOrderChange: (SortOrder) -> Unit,
    gridDensity: GridDensity,
    onGridDensityChange: (GridDensity) -> Unit,
    laserEnabled: Boolean = false,
    onLaserToggle: () -> Unit = {},
    onLaunchApp: (String) -> Unit,
    onRefreshApps: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenUsageSettings: () -> Unit,
) {
    val context = LocalContext.current
    val selfPackage = context.packageName
    val scope = rememberCoroutineScope()

    val installedApps by AppStateRepository.installedApps.collectAsState()
    val openPackages by AppStateRepository.openPackages.collectAsState()
    val sessionRecentMs by AppStateRepository.sessionRecentMs.collectAsState()
    val usageRecentMs by AppStateRepository.usageRecentMs.collectAsState()
    val dismissedPackages by AppStateRepository.dismissedDockPackages.collectAsState()
    val hasUsageStats by AppStateRepository.hasUsageStatsPermission.collectAsState()
    val serviceConnected by AppStateRepository.doubleTapServiceConnected.collectAsState()
    val lastTriggerLog by AppStateRepository.lastTriggerLog.collectAsState()
    val interceptMode by AppStateRepository.interceptMode.collectAsState()
    val doubleTapWindowMs by AppStateRepository.doubleTapWindowMs.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }

    val appMap = remember(installedApps) { installedApps.associateBy { it.packageName } }
    val dockItems = remember(appMap, openPackages, sessionRecentMs, usageRecentMs, dismissedPackages, selfPackage) {
        LauncherLogic.buildDockItems(
            installedApps = appMap,
            openPackages = openPackages,
            sessionRecentMs = sessionRecentMs,
            usageRecentMs = usageRecentMs,
            dismissedPackages = dismissedPackages,
            selfPackage = selfPackage,
        )
    }

    val filteredApps = remember(installedApps, searchQuery, sortOrder) {
        LauncherLogic.filterAndSortApps(installedApps, searchQuery, sortOrder)
    }
    val pages = remember(filteredApps, gridDensity) {
        LauncherLogic.paginateApps(filteredApps, gridDensity.rows, gridDensity.columns)
    }

    val pagerState = rememberPagerState(pageCount = { pages.size })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(LauncherTheme.SurfaceGlass)
            .border(1.dp, LauncherTheme.CardBorder, RoundedCornerShape(20.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Pinned Top Dock for Open & Minimised apps
        TopAppsDock(
            dockItems = dockItems,
            hasUsageStatsPermission = hasUsageStats,
            onOpenApp = onLaunchApp,
            onDismissMinimised = { AppStateRepository.dismissFromDock(it) },
            onClearMinimised = {
                val minimised = dockItems
                    .filter { it.status == DockAppStatus.MINIMISED }
                    .map { it.packageName }
                AppStateRepository.clearMinimisedDock(minimised)
            },
            onOpenUsageSettings = onOpenUsageSettings,
        )

        // 2. Search + Controls Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Inline search bar
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LauncherTheme.DockBg)
                    .border(1.dp, LauncherTheme.CardBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search apps...",
                            color = LauncherTheme.TextSecondary,
                            fontSize = 12.5.sp,
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = LauncherTheme.TextPrimary,
                            fontSize = 12.5.sp,
                        ),
                        cursorBrush = SolidColor(LauncherTheme.AccentBlue),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Text(
                        text = "✕",
                        color = LauncherTheme.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { searchQuery = "" }
                            .padding(start = 6.dp),
                    )
                }
            }

            ControlPill(
                label = "Sort: ${sortOrder.label}",
                active = false,
                onClick = {
                    onSortOrderChange(
                        if (sortOrder == SortOrder.ALPHABETICAL) SortOrder.RECENT else SortOrder.ALPHABETICAL,
                    )
                },
            )

            ControlPill(
                label = "Grid: ${gridDensity.label}",
                active = gridDensity == GridDensity.DENSE_6X6,
                onClick = { onGridDensityChange(gridDensity.toggle()) },
            )

            ControlPill(
                label = if (laserEnabled) "Laser ON" else "Laser",
                active = laserEnabled,
                onClick = onLaserToggle,
            )

            val statusColor = if (serviceConnected) LauncherTheme.OpenGreen else LauncherTheme.WarningAmber
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(statusColor.copy(alpha = 0.14f))
                    .border(1.dp, statusColor.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .clickable { showSettings = !showSettings }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Text(
                    text = if (serviceConnected) "2×Home ✓" else "2×Home Setup",
                    color = statusColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Optional inline Settings drawer
        if (showSettings) {
            SettingsDrawer(
                serviceConnected = serviceConnected,
                interceptMode = interceptMode,
                doubleTapWindowMs = doubleTapWindowMs,
                lastTriggerLog = lastTriggerLog,
                onSelectMode = { AppStateRepository.updateInterceptMode(context, it) },
                onSelectWindow = { AppStateRepository.updateDoubleTapWindowMs(context, it) },
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenUsageSettings = onOpenUsageSettings,
                onRefreshApps = onRefreshApps,
            )
        }

        // 3. Doubled 6-Row App Grid
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (searchQuery.isNotBlank()) {
                AppGridPage(
                    apps = filteredApps.take(gridDensity.itemsPerPage),
                    rows = gridDensity.rows,
                    columns = gridDensity.columns,
                    onLaunchApp = onLaunchApp,
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { pageIndex ->
                    AppGridPage(
                        apps = pages.getOrElse(pageIndex) { emptyList() },
                        rows = gridDensity.rows,
                        columns = gridDensity.columns,
                        onLaunchApp = onLaunchApp,
                    )
                }
            }
        }

        // 4. Bottom Pagination Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ControlPill(
                label = "‹ Prev",
                active = false,
                enabled = searchQuery.isBlank() && pagerState.currentPage > 0,
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                    }
                },
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (searchQuery.isBlank() && pages.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        repeat(pages.size) { index ->
                            val selected = pagerState.currentPage == index
                            Box(
                                modifier = Modifier
                                    .size(if (selected) 9.dp else 7.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) LauncherTheme.AccentBlue else LauncherTheme.CardBorder)
                                    .clickable {
                                        scope.launch { pagerState.animateScrollToPage(index) }
                                    },
                            )
                        }
                    }
                }
                Text(
                    text = if (searchQuery.isNotBlank()) {
                        "${filteredApps.size} matching apps"
                    } else {
                        "Page ${pagerState.currentPage + 1} / ${pages.size} • ${filteredApps.size} apps"
                    },
                    color = LauncherTheme.TextSecondary,
                    fontSize = 11.5.sp,
                )
            }

            ControlPill(
                label = "Next ›",
                active = false,
                enabled = searchQuery.isBlank() && pagerState.currentPage < pages.lastIndex,
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(pages.lastIndex))
                    }
                },
            )
        }
    }
}

@Composable
private fun AppGridPage(
    apps: List<InstalledApp>,
    rows: Int,
    columns: Int,
    onLaunchApp: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (r in 0 until rows) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (c in 0 until columns) {
                    val idx = r * columns + c
                    val app = apps.getOrNull(idx)
                    if (app != null) {
                        AppGridCell(
                            app = app,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize(),
                            onClick = { onLaunchApp(app.packageName) },
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun AppGridCell(
    app: InstalledApp,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(initialValue = null, key1 = app.packageName) {
        value = withContext(Dispatchers.IO) {
            AppStateRepository.loadAppIcon(context, app.packageName)
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(LauncherTheme.CardBg.copy(alpha = 0.72f))
            .border(0.8.dp, LauncherTheme.CardBorder.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val bmp = icon
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = app.label,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(LauncherTheme.CardHover),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = app.label.take(1).uppercase(),
                    color = LauncherTheme.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = app.label,
            color = LauncherTheme.TextPrimary,
            fontSize = 11.5.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SettingsDrawer(
    serviceConnected: Boolean,
    interceptMode: DoubleTapInterceptMode,
    doubleTapWindowMs: Long,
    lastTriggerLog: String,
    onSelectMode: (DoubleTapInterceptMode) -> Unit,
    onSelectWindow: (Long) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenUsageSettings: () -> Unit,
    onRefreshApps: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(LauncherTheme.DockBg)
            .border(1.dp, LauncherTheme.CardBorder, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Intercept:", color = LauncherTheme.TextSecondary, fontSize = 11.sp)
            DoubleTapInterceptMode.entries.forEach { mode ->
                ControlPill(
                    label = mode.label,
                    active = interceptMode == mode,
                    onClick = { onSelectMode(mode) },
                )
            }
        }
        Text(
            text = interceptMode.description,
            color = LauncherTheme.TextSecondary,
            fontSize = 10.5.sp,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Window:", color = LauncherTheme.TextSecondary, fontSize = 11.sp)
            listOf(300L, 400L, 500L).forEach { ms ->
                ControlPill(
                    label = "${ms}ms",
                    active = doubleTapWindowMs == ms,
                    onClick = { onSelectWindow(ms) },
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            ControlPill("Accessibility Settings", active = !serviceConnected, onClick = onOpenAccessibilitySettings)
            ControlPill("Usage Access", active = false, onClick = onOpenUsageSettings)
            ControlPill("Refresh Apps", active = false, onClick = onRefreshApps)
        }

        Text(
            text = "Service: ${if (serviceConnected) "Connected" else "Not enabled"}  •  $lastTriggerLog",
            color = LauncherTheme.TextSecondary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )

        AutoWifiAdbSection()
    }
}

@Composable
private fun AutoWifiAdbSection() {
    val context = LocalContext.current
    val autoEnabled by AutoWifiAdbManager.enabled.collectAsState()
    val disableUntrusted by AutoWifiAdbManager.disableOnUntrusted.collectAsState()
    val trustedSsids by AutoWifiAdbManager.trustedSsids.collectAsState()
    val currentSsid by AutoWifiAdbManager.currentSsid.collectAsState()
    val isTrusted by AutoWifiAdbManager.isCurrentSsidTrusted.collectAsState()
    val hasWriteSecure by AutoWifiAdbManager.hasWriteSecureSettings.collectAsState()
    val hasLoc by AutoWifiAdbManager.hasFineLocation.collectAsState()
    val adbWifiOn by AutoWifiAdbManager.adbWifiEnabledState.collectAsState()
    val lastStatus by AutoWifiAdbManager.lastStatusLog.collectAsState()

    var newSsidText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(LauncherTheme.SurfaceGlass)
            .border(1.dp, LauncherTheme.CardBorder, RoundedCornerShape(10.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "Auto Wireless ADB (Trusted Home Wi-Fi)",
            color = LauncherTheme.TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ControlPill(
                label = if (autoEnabled) "Auto ADB: ON" else "Auto ADB: OFF",
                active = autoEnabled,
                onClick = { AutoWifiAdbManager.setEnabled(context, !autoEnabled) },
            )
            ControlPill(
                label = if (disableUntrusted) "Off on Untrusted: ON" else "Off on Untrusted: OFF",
                active = disableUntrusted,
                onClick = { AutoWifiAdbManager.setDisableOnUntrusted(context, !disableUntrusted) },
            )
            ControlPill(
                label = "Re-check Now",
                active = false,
                onClick = { AutoWifiAdbManager.evaluateNow(context) },
            )
            if (currentSsid != null && !isTrusted) {
                ControlPill(
                    label = "+ Add '$currentSsid'",
                    active = false,
                    onClick = { AutoWifiAdbManager.addTrustedSsid(context, currentSsid!!) },
                )
            }
            ControlPill(
                label = "Reset Defaults",
                active = false,
                onClick = { AutoWifiAdbManager.resetDefaultSsids(context) },
            )
        }

        Text(
            text = "Wi-Fi: ${currentSsid ?: "None"} (${if (currentSsid == null) "-" else if (isTrusted) "Trusted" else "Untrusted"})" +
                " • ADB Wi-Fi: ${if (adbWifiOn) "ON" else "OFF"}" +
                " • Sec ${if (hasWriteSecure) "✓" else "✗"} / Loc ${if (hasLoc) "✓" else "✗"}",
            color = if (isTrusted) LauncherTheme.OpenGreen else LauncherTheme.TextSecondary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            text = lastStatus,
            color = LauncherTheme.TextSecondary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )

        // Whitelist chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            trustedSsids.forEach { ssid ->
                val activeMatch = currentSsid != null && currentSsid.equals(ssid, ignoreCase = true)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (activeMatch) LauncherTheme.OpenGreen.copy(alpha = 0.16f) else LauncherTheme.CardBg)
                        .border(
                            1.dp,
                            if (activeMatch) LauncherTheme.OpenGreen.copy(alpha = 0.7f) else LauncherTheme.CardBorder,
                            RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = ssid,
                        color = LauncherTheme.TextPrimary,
                        fontSize = 10.5.sp,
                    )
                    Text(
                        text = "×",
                        color = LauncherTheme.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            AutoWifiAdbManager.removeTrustedSsid(context, ssid)
                        },
                    )
                }
            }
        }

        // Inline add SSID input
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(LauncherTheme.DockBg)
                    .border(1.dp, LauncherTheme.CardBorder, RoundedCornerShape(7.dp))
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (newSsidText.isEmpty()) {
                    Text(
                        text = "Add trusted Wi-Fi SSID...",
                        color = LauncherTheme.TextSecondary,
                        fontSize = 11.sp,
                    )
                }
                BasicTextField(
                    value = newSsidText,
                    onValueChange = { newSsidText = it },
                    singleLine = true,
                    textStyle = TextStyle(color = LauncherTheme.TextPrimary, fontSize = 11.sp),
                    cursorBrush = SolidColor(LauncherTheme.AccentBlue),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            ControlPill(
                label = "Add",
                active = false,
                enabled = newSsidText.isNotBlank(),
                onClick = {
                    AutoWifiAdbManager.addTrustedSsid(context, newSsidText)
                    newSsidText = ""
                },
            )
        }
    }
}

@Composable
private fun ControlPill(
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> LauncherTheme.DockBg.copy(alpha = 0.5f)
        active -> LauncherTheme.AccentBlue.copy(alpha = 0.25f)
        else -> LauncherTheme.CardBg
    }
    val border = when {
        !enabled -> LauncherTheme.CardBorder.copy(alpha = 0.4f)
        active -> LauncherTheme.AccentBlue
        else -> LauncherTheme.CardBorder
    }
    val textColor = if (enabled) LauncherTheme.TextPrimary else LauncherTheme.TextSecondary.copy(alpha = 0.5f)

    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
