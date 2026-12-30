# Aura XR Launcher

A custom spatial app launcher for **XREAL Aura (Android XR)** inspired by Android XR's built-in Home screen, designed for faster multitasking and far less paging.

## Features (Milestone 1)
- **Doubled App Rows (6 Rows per Page):** Switchable between **`6×5` (30 apps/page)** and **`6×6` (36 apps/page)** — double the rows of stock Android XR Home — with horizontal paging, interactive page dots, `< Prev` / `Next >` controls, instant inline search, and **A–Z / Recent** sorting.
- **Pinned Top Dock (Open & Minimised Apps):** Always visible at the top of the launcher, showing currently **open** apps (green dot) first and **minimised / recently used** apps (amber dot) next with one-tap switching, individual dismiss (`×`), and `Clear minimised`. Powered live by `AccessibilityService` window tracking plus optional `UsageStatsManager` history.
- **Double-Tap Glasses Home Button (`KEYCODE_MACRO_2` / `314`):**
  - Does **not** overwrite `android.app.role.HOME` or modify SystemUI.
  - Default mode (**Consume 2nd Tap**) leaves single-tap stock Home and long-press XR recenter untouched while consuming the second rapid tap to toggle Aura XR Launcher.
  - Also supports **Observe Only** and **Full Intercept** modes and configurable `300ms / 400ms / 500ms` double-tap windows inside the `2×Home` drawer.
  - The puck's short Power button always remains a hardware fallback to stock Android XR Home.

## Build & Test
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\openjdk\jdk-21.0.13.1"
.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon
```

## Deploy & Revert on XREAL Aura
```powershell
.\scripts\deploy-and-run.ps1 -Device 10.66.66.6:5555
.\scripts\revert-accessibility.ps1 -Device 10.66.66.6:5555
```

## Roadmap
- **Milestone 2:** Live XREAL Aura tuning (double-tap feel against stock Home toggle, icon sizing/blur tuning, window default bounds, and real `Open` vs `Minimised` dock accuracy inside Home Space).
- **Milestone 3:** Favorites/pinned apps, folders, workspace launch presets (e.g. "Work" = Remote Desktop + Aura XR Keyboard + Browser), and quick system widgets.
