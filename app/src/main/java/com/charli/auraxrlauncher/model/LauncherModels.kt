package com.charli.auraxrlauncher.model

data class InstalledApp(
    val packageName: String,
    val label: String,
    val activityName: String,
    val lastUsedMs: Long = 0L,
)

enum class DockAppStatus {
    OPEN,
    MINIMISED,
}

data class DockAppItem(
    val packageName: String,
    val label: String,
    val status: DockAppStatus,
    val lastSeenMs: Long,
)

enum class SortOrder(val label: String) {
    ALPHABETICAL("A–Z"),
    RECENT("Recent"),
}

enum class GridDensity(val label: String, val rows: Int, val columns: Int) {
    STANDARD_6X5("6×5", 6, 5),
    DENSE_6X6("6×6", 6, 6);

    val itemsPerPage: Int get() = rows * columns

    fun toggle(): GridDensity = when (this) {
        STANDARD_6X5 -> DENSE_6X6
        DENSE_6X6 -> STANDARD_6X5
    }
}

enum class DoubleTapInterceptMode(val label: String, val description: String) {
    CONSUME_SECOND_TAP(
        label = "Consume 2nd Tap",
        description = "Tap 1 + long-press recenter stay native; tap 2 is consumed to toggle Aura XR Launcher.",
    ),
    PASSTHROUGH_OBSERVE(
        label = "Observe Only",
        description = "Never blocks hardware Home events; detects rapid double-tap and opens launcher.",
    ),
    FULL_INTERCEPT(
        label = "Full Intercept",
        description = "Consumes both taps; single-tap dispatches Android HOME after the window expires.",
    ),
}
