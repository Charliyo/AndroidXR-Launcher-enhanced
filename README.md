# Aura XR Launcher

A custom spatial app launcher for **XREAL Aura (Android XR)** inspired by Android XR's built-in Home screen, designed for faster multitasking and far less paging.

## Features
- **Doubled App Rows (6 Rows per Page):** Switchable between **`6×5` (30 apps/page)** and **`6×6` (36 apps/page)** — double the rows of stock Android XR Home — with horizontal paging, interactive page dots, `< Prev` / `Next ›` controls, instant inline search, and **A–Z / Recent** sorting.
- **Pinned Top Dock (Open & Minimised Apps):** Always visible at the top of the launcher, showing currently **open** apps (green dot) first and **minimised / recently used** apps (amber dot) next with one-tap switching, individual dismiss (`×`), and `Clear minimised`. Powered live by `AccessibilityService` window tracking plus optional `UsageStatsManager` history.
- **Double-Tap Glasses Home Button (`KEYCODE_MACRO_2` / `314`):**
  - Does **not** overwrite `android.app.role.HOME` or modify SystemUI.
  - Default mode (**Consume 2nd Tap**) leaves single-tap stock Home and long-press XR recenter untouched while consuming the second rapid tap to toggle Aura XR Launcher.
  - Also supports **Observe Only** and **Full Intercept** modes and configurable `300ms / 400ms / 500ms` double-tap windows inside the `2×Home` drawer.
  - The puck's short Power button always remains a hardware fallback to stock Android XR Home.
- **Auto-Enable Wireless Debugging on Trusted Home Wi-Fi:**
  - Automatically toggles `adb_wifi_enabled=1` on boot and Wi-Fi changes when connected to a whitelisted home network, and optionally turns it back off on untrusted networks (leaving state untouched while roaming/disconnected).
  - Pre-populated whitelist: `vodafone040F5B`, `2.4G-vodafone040F5B_EXT`, `5G-vodafone040F5B_EXT`, and `The OP` (editable right inside the `2×Home` drawer).
  - Paired with Android's mDNS advertisement (`_adb-tls-connect._tcp`), development machines reconnect automatically after reboots without opening Settings.
  - Requires one-time persistent ADB grants (`WRITE_SECURE_SETTINGS`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `ACCESS_BACKGROUND_LOCATION`) handled automatically by `scripts/deploy-and-run.ps1`.

## Build & Test
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\openjdk\jdk-21.0.13.1"
.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon
```

## Deploy & Revert on XREAL Aura
```powershell
.\scripts\deploy-and-run.ps1 -Device 192.168.1.87:5555
.\scripts\revert-accessibility.ps1 -Device 192.168.1.87:5555
```

## Roadmap
- **Milestone 2:** Live XREAL Aura tuning (double-tap feel against stock Home toggle, icon sizing/blur tuning, window default bounds, and real `Open` vs `Minimised` dock accuracy inside Home Space).
- **Milestone 3:** Favorites/pinned apps, folders, workspace launch presets (e.g. "Work" = Remote Desktop + Aura XR Keyboard + Browser), and quick system widgets.
