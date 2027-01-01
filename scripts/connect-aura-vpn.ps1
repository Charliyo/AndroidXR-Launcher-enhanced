param(
    [string]$VpnIp = "10.66.66.6",
    [string[]]$LanIps = @("192.168.1.87", "192.168.1.79"),
    [string]$AuraMac = "00-03-7f-12-c7-21",
    [int]$FixedPort = 5555,
    [int]$BeaconPort = 5588,
    [string]$AdbPath = "C:\Users\Charli\platform-tools\adb.exe"
)

if (-not (Test-Path $AdbPath)) {
    throw "ADB not found at $AdbPath"
}

& $AdbPath start-server | Out-Null
Start-Sleep -Seconds 1

# Build deduplicated candidate list: ARP match for Aura MAC first, then known LAN IPs, then WireGuard VPN IP.
$candidates = New-Object System.Collections.Generic.List[string]
if ($AuraMac) {
    $macNorm = $AuraMac.ToLower().Replace(':', '-')
    $arpLines = arp -a 2>$null
    foreach ($line in $arpLines) {
        if ($line.ToLower().Contains($macNorm) -and $line -match '(\d{1,3}(?:\.\d{1,3}){3})') {
            $ip = $Matches[1]
            if (-not $candidates.Contains($ip)) { $candidates.Add($ip) }
        }
    }
}
foreach ($ip in $LanIps) {
    if ($ip -and -not $candidates.Contains($ip)) { $candidates.Add($ip) }
}
if ($VpnIp -and -not $candidates.Contains($VpnIp)) { $candidates.Add($VpnIp) }

Write-Host "Aura ADB candidates: $($candidates -join ', ')"

foreach ($ip in $candidates) {
    Write-Host "Checking $ip ..."
    if (-not (Test-Connection -ComputerName $ip -Count 1 -Quiet -ErrorAction SilentlyContinue)) {
        Write-Host "  (unreachable)"
        continue
    }

    # 1. Try fixed TCP port 5555 first.
    $fixedOut = & $AdbPath connect "${ip}:$FixedPort" 2>&1
    Write-Host "  connect ${ip}:$FixedPort -> $fixedOut"
    if ($fixedOut -match "connected to|already connected") {
        $model = & $AdbPath -s "${ip}:$FixedPort" shell getprop ro.product.model 2>&1
        if ($LASTEXITCODE -eq 0) {
            Write-Host "Connected to $model at ${ip}:$FixedPort"
            exit 0
        }
    }

    # 2. Query trusted home-Wi-Fi / VPN ADB port beacon on :5588.
    $beaconUrl = "http://${ip}:$BeaconPort/adb-port"
    Write-Host "  Querying ADB port beacon at $beaconUrl ..."
    try {
        $resp = Invoke-RestMethod -Uri $beaconUrl -TimeoutSec 3
    } catch {
        Write-Host "  Beacon unreachable at $beaconUrl : $($_.Exception.Message)"
        continue
    }

    Write-Host "  $resp"
    if ($resp -match "adb_tls_port=(\d+)") {
        $tlsPort = [int]$Matches[1]
        if ($tlsPort -le 0) {
            Write-Host "  Beacon responded but Wireless Debugging TLS port not discovered yet ($tlsPort)."
            continue
        }
        Write-Host "  Connecting to TLS port ${ip}:$tlsPort ..."
        $tlsOut = & $AdbPath connect "${ip}:$tlsPort" 2>&1
        Write-Host "  $tlsOut"
        if ($tlsOut -notmatch "connected to|already connected") {
            continue
        }
        Write-Host "  Switching adbd to fixed TCP port $FixedPort ..."
        & $AdbPath -s "${ip}:$tlsPort" tcpip $FixedPort
        Start-Sleep -Seconds 3
        $finalOut = & $AdbPath connect "${ip}:$FixedPort" 2>&1
        Write-Host "  $finalOut"
        $model = & $AdbPath -s "${ip}:$FixedPort" shell getprop ro.product.model 2>&1
        if ($LASTEXITCODE -eq 0) {
            Write-Host "Connected to $model at ${ip}:$FixedPort"
            exit 0
        }
    }
}

throw "Could not connect to Aura via fixed port $FixedPort or beacon port $BeaconPort on any candidate ($($candidates -join ', '))."
