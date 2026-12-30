package com.charli.auraxrlauncher

import com.charli.auraxrlauncher.data.LauncherLogic
import com.charli.auraxrlauncher.model.DockAppStatus
import com.charli.auraxrlauncher.model.InstalledApp
import com.charli.auraxrlauncher.model.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherLogicTest {

    private fun fakeApps(count: Int): List<InstalledApp> =
        (1..count).map { i ->
            InstalledApp(
                packageName = "com.example.app$i",
                label = "App ${i.toString().padStart(2, '0')}",
                activityName = ".Main",
                lastUsedMs = i * 1000L,
            )
        }

    @Test
    fun paginationHandlesSixByFiveAndSixBySix() {
        assertEquals(1, LauncherLogic.paginateApps(emptyList(), 6, 5).size)
        assertTrue(LauncherLogic.paginateApps(emptyList(), 6, 5)[0].isEmpty())
        assertEquals(1, LauncherLogic.paginateApps(fakeApps(1), 6, 5).size)
        assertEquals(1, LauncherLogic.paginateApps(fakeApps(30), 6, 5).size)
        assertEquals(2, LauncherLogic.paginateApps(fakeApps(31), 6, 5).size)
        assertEquals(3, LauncherLogic.paginateApps(fakeApps(61), 6, 5).size)
        assertEquals(2, LauncherLogic.paginateApps(fakeApps(61), 6, 6).size)
    }

    @Test
    fun filterAndSortRespectsQueryAndOrder() {
        val apps = listOf(
            InstalledApp("com.z", "Zeta", ".M", lastUsedMs = 5000L),
            InstalledApp("com.a", "Alpha", ".M", lastUsedMs = 1000L),
            InstalledApp("com.m", "Mozilla Firefox", ".M", lastUsedMs = 9000L),
        )
        assertEquals(listOf("Alpha", "Mozilla Firefox", "Zeta"), LauncherLogic.filterAndSortApps(apps, "", SortOrder.ALPHABETICAL).map { it.label })
        assertEquals(listOf("Mozilla Firefox", "Zeta", "Alpha"), LauncherLogic.filterAndSortApps(apps, "", SortOrder.RECENT).map { it.label })
        assertEquals(listOf("Mozilla Firefox"), LauncherLogic.filterAndSortApps(apps, "fire", SortOrder.ALPHABETICAL).map { it.label })
    }

    @Test
    fun buildDockItemsOrdersOpenFirstAndExcludesSystemSelfAndDismissed() {
        val selfPkg = "com.charli.auraxrlauncher"
        val map = mapOf(
            selfPkg to InstalledApp(selfPkg, "Launcher", ".M"),
            "com.android.systemui" to InstalledApp("com.android.systemui", "System UI", ".M"),
            "org.mozilla.firefox" to InstalledApp("org.mozilla.firefox", "Firefox", ".App"),
            "com.limelight" to InstalledApp("com.limelight", "Moonlight", ".PcView"),
            "com.google.notes" to InstalledApp("com.google.notes", "Notes", ".Main"),
            "com.dismissed" to InstalledApp("com.dismissed", "Old", ".Main"),
        )

        val dock = LauncherLogic.buildDockItems(
            installedApps = map,
            openPackages = setOf("org.mozilla.firefox", selfPkg, "com.android.systemui"),
            sessionRecentMs = mapOf("com.limelight" to 5000L, "org.mozilla.firefox" to 4000L),
            usageRecentMs = mapOf("com.google.notes" to 3000L, "com.dismissed" to 8000L),
            dismissedPackages = setOf("com.dismissed"),
            selfPackage = selfPkg,
        )

        assertEquals(listOf("org.mozilla.firefox", "com.limelight", "com.google.notes"), dock.map { it.packageName })
        assertEquals(DockAppStatus.OPEN, dock[0].status)
        assertEquals(DockAppStatus.MINIMISED, dock[1].status)
        assertEquals(DockAppStatus.MINIMISED, dock[2].status)
    }
}
