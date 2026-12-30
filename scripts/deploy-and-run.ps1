param(
    [string]$Device = "10.66.66.6:5555",
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$projRoot = Split-Path -Parent $PSScriptRoot
$adb = "$HOME\platform-tools\adb.exe"
$env:JAVA_HOME = "C:\Program Files\Android\openjdk\jdk-21.0.13.1"

if (-not $SkipBuild) {
    Push-Location $projRoot
    try {
        Write-Host "Building debug APK..."
        & .\gradlew.bat assembleDebug
        if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
    } finally {
        Pop-Location
    }
}

$apk = Join-Path $projRoot "app\build\outputs\apk\debug\app-debug.apk"
if (-not (Test-Path $apk)) { throw "APK not found: $apk" }

Write-Host "Connecting ADB to $Device..."
& $adb connect $Device

Write-Host "Installing APK..."
& $adb -s $Device install -r $apk
if ($LASTEXITCODE -ne 0) { throw "adb install failed" }

Write-Host "Granting restricted settings, usage stats, and auto-ADB permissions..."
& $adb -s $Device shell "appops set com.charli.auraxrlauncher ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null || true"
& $adb -s $Device shell "appops set com.charli.auraxrlauncher GET_USAGE_STATS allow 2>/dev/null || true"
& $adb -s $Device shell "pm grant com.charli.auraxrlauncher android.permission.WRITE_SECURE_SETTINGS"
& $adb -s $Device shell "pm grant com.charli.auraxrlauncher android.permission.ACCESS_FINE_LOCATION"
& $adb -s $Device shell "pm grant com.charli.auraxrlauncher android.permission.ACCESS_COARSE_LOCATION"
& $adb -s $Device shell "pm grant com.charli.auraxrlauncher android.permission.ACCESS_BACKGROUND_LOCATION"

$svc = "com.charli.auraxrlauncher/com.charli.auraxrlauncher.service.DoubleTapHomeService"
$existing = (& $adb -s $Device shell "settings get secure enabled_accessibility_services").Trim()
if ([string]::IsNullOrWhiteSpace($existing) -or $existing -eq "null") {
    $newValue = $svc
} else {
    $parts = $existing -split ":" | Where-Object { $_ -and $_ -ne $svc }
    $newValue = (($parts + $svc) -join ":")
}

Write-Host "Enabling DoubleTapHomeService (android.app.role.HOME untouched)..."
& $adb -s $Device shell "settings put secure enabled_accessibility_services '$newValue'"
& $adb -s $Device shell "settings put secure accessibility_enabled 1"

Write-Host "Launching MainActivity..."
& $adb -s $Device shell "am start -n com.charli.auraxrlauncher/.MainActivity"
Write-Host "Done!"
