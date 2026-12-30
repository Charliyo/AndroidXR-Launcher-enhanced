param(
    [string]$Device = "10.66.66.6:5555"
)

$ErrorActionPreference = "Stop"
$adb = "$HOME\platform-tools\adb.exe"

Write-Host "Connecting ADB to $Device..."
& $adb connect $Device

$existing = (& $adb -s $Device shell "settings get secure enabled_accessibility_services").Trim()
if (-not [string]::IsNullOrWhiteSpace($existing) -and $existing -ne "null") {
    $remaining = $existing -split ":" | Where-Object { $_ -and $_ -notmatch "com\.charli\.auraxrlauncher" }
    if ($remaining.Count -eq 0) {
        & $adb -s $Device shell "settings delete secure enabled_accessibility_services"
        & $adb -s $Device shell "settings put secure accessibility_enabled 0"
        Write-Host "Removed Aura XR Launcher service and reset accessibility_enabled=0."
    } else {
        $joined = $remaining -join ":"
        & $adb -s $Device shell "settings put secure enabled_accessibility_services '$joined'"
        Write-Host "Removed Aura XR Launcher service; preserved: $joined"
    }
} else {
    Write-Host "No enabled accessibility services found."
}

Write-Host "HOME role check: $(& $adb -s $Device shell 'cmd role get-role-holders android.app.role.HOME')"
