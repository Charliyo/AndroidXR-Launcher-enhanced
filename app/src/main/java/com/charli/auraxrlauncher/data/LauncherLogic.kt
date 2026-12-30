package com.charli.auraxrlauncher.data

import com.charli.auraxrlauncher.model.DockAppItem
import com.charli.auraxrlauncher.model.DockAppStatus
import com.charli.auraxrlauncher.model.InstalledApp
import com.charli.auraxrlauncher.model.SortOrder

object LauncherLogic {

    private const val SYSTEM_UI_PACKAGE = "com.android.systemui"

    fun filterAndSortApps(
        apps: List<InstalledApp>,
        query: String,
        sortOrder: SortOrder,
    ): List<InstalledApp> {
        val trimmed = query.trim().lowercase()
        val filtered = if (trimmed.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.label.lowercase().contains(trimmed) ||
                    it.packageName.lowercase().contains(trimmed)
            }
        }

        return when (sortOrder) {
            SortOrder.ALPHABETICAL -> filtered.sortedBy { it.label.lowercase() }
            SortOrder.RECENT -> filtered.sortedWith(
                compareByDescending<InstalledApp> { it.lastUsedMs }
                    .thenBy { it.label.lowercase() },
            )
        }
    }

    fun paginateApps(
        apps: List<InstalledApp>,
        rows: Int,
        columns: Int,
    ): List<List<InstalledApp>> {
        val pageSize = (rows * columns).coerceAtLeast(1)
        if (apps.isEmpty()) return listOf(emptyList())
        return apps.chunked(pageSize)
    }

    fun buildDockItems(
        installedApps: Map<String, InstalledApp>,
        openPackages: Set<String>,
        sessionRecentMs: Map<String, Long>,
        usageRecentMs: Map<String, Long>,
        dismissedPackages: Set<String>,
        selfPackage: String,
        maxMinimised: Int = 12,
    ): List<DockAppItem> {
        val excluded = setOf(selfPackage, SYSTEM_UI_PACKAGE)

        val openItems = openPackages
            .asSequence()
            .filter { it !in excluded && it in installedApps }
            .map { pkg ->
                val app = installedApps.getValue(pkg)
                val ts = maxOf(sessionRecentMs[pkg] ?: 0L, usageRecentMs[pkg] ?: 0L, app.lastUsedMs)
                DockAppItem(
                    packageName = pkg,
                    label = app.label,
                    status = DockAppStatus.OPEN,
                    lastSeenMs = ts,
                )
            }
            .sortedWith(
                compareByDescending<DockAppItem> { it.lastSeenMs }
                    .thenBy { it.label.lowercase() },
            )
            .toList()

        val openSet = openItems.map { it.packageName }.toSet()

        val recentKeys = sessionRecentMs.keys + usageRecentMs.keys
        val minimisedItems = recentKeys
            .asSequence()
            .filter { pkg ->
                pkg !in excluded &&
                    pkg !in openSet &&
                    pkg !in dismissedPackages &&
                    pkg in installedApps
            }
            .map { pkg ->
                val app = installedApps.getValue(pkg)
                val ts = maxOf(sessionRecentMs[pkg] ?: 0L, usageRecentMs[pkg] ?: 0L)
                DockAppItem(
                    packageName = pkg,
                    label = app.label,
                    status = DockAppStatus.MINIMISED,
                    lastSeenMs = ts,
                )
            }
            .filter { it.lastSeenMs > 0L }
            .sortedWith(
                compareByDescending<DockAppItem> { it.lastSeenMs }
                    .thenBy { it.label.lowercase() },
            )
            .take(maxMinimised)
            .toList()

        return openItems + minimisedItems
    }
}
