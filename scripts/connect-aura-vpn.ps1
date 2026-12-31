param(
    [string]$VpnIp = "10.66.66.6",
    [int]$FixedPort = 5555,
    [int]$BeaconPort = 5588,
    [string]$AdbPath = "C:\Users\Charli\platform-tools\adb.exe"
)

if (-not (Test-Path $AdbPath)) {
    throw "ADB not found at $AdbPath"
}

& $AdbPath start-server | Out-Null
Start-Sleep -Seconds 2

Write-Host "Trying fixed VPN ADB endpoint $VpnIp`:$FixedPort ..."
$fixedOut = & $AdbPath connect "$VpnIp`:$FixedPort" 2>&1
Write-Host $fixedOut
if ($fixedOut -match "connected to|already connected") {
    $model = & $AdbPath -s "$VpnIp`:$FixedPort" shell getprop ro.product.model 2>&1
    if ($LASTEXITCODE -eq 0) {
        Write-Host "Connected to $model at $VpnIp`:$FixedPort"
        exit 0
    }
}

Write-Host "Querying VPN ADB port beacon at http://$VpnIp`:$BeaconPort/adb-port ..."
try {
    $resp = Invoke-RestMethod -Uri "http://$VpnIp`:$BeaconPort/adb-port" -TimeoutSec 5
} catch {
    throw "Could not reach VPN ADB beacon at http://$VpnIp`:$BeaconPort/adb-port : $($_.Exception.Message)"
}

Write-Host $resp
if ($resp -match "adb_tls_port=(\d+)") {
    $tlsPort = [int]$Matches[1]
    if ($tlsPort -le 0) {
        throw "Beacon responded but Wireless Debugging TLS port is not yet discovered ($tlsPort)."
    }
    Write-Host "Connecting to TLS port $VpnIp`:$tlsPort ..."
    $tlsOut = & $AdbPath connect "$VpnIp`:$tlsPort" 2>&1
    Write-Host $tlsOut
    if ($tlsOut -notmatch "connected to|already connected") {
        throw "Failed to connect to $VpnIp`:$tlsPort"
    }
    Write-Host "Switching adbd to fixed TCP port $FixedPort ..."
    & $AdbPath -s "$VpnIp`:$tlsPort" tcpip $FixedPort
    Start-Sleep -Seconds 3
    $finalOut = & $AdbPath connect "$VpnIp`:$FixedPort" 2>&1
    Write-Host $finalOut
    & $AdbPath -s "$VpnIp`:$FixedPort" shell getprop ro.product.model
} else {
    throw "Unexpected beacon response: $resp"
}
