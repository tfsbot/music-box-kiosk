# Installs Music Box Kiosk on the phone plugged in over USB and makes it the device owner.
# Usage: powershell -ExecutionPolicy Bypass -File setup.ps1 [-NoCellular] [-Adb C:\path\to\adb.exe]
param([switch]$NoCellular, [string]$Adb)
$ErrorActionPreference = 'Stop'
$pkg = 'com.musicbox.kiosk'; $apk = Join-Path $PSScriptRoot 'MusicBoxKiosk.apk'
function Stop-Setup($m) { Write-Host "STOP: $m" -ForegroundColor Red; exit 1 }
if (-not $Adb) {
    $found = Get-Command adb -ErrorAction SilentlyContinue
    if ($found) { $Adb = $found.Source } else { $Adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" }
}
if (-not (Test-Path $Adb)) { Stop-Setup 'adb not found. Install Android platform-tools.' }
if (-not (Test-Path $apk)) { Stop-Setup 'MusicBoxKiosk.apk not found. Run build.sh first.' }
function Invoke-Phone { (& $Adb shell @args | Out-String).Trim() }

$n = @(& $Adb devices | Where-Object { $_ -match "\tdevice\s*$" }).Count
if ($n -ne 1) { Stop-Setup "Need exactly one phone with USB debugging allowed, found $n." }
if ([int](Invoke-Phone getprop ro.build.version.sdk) -lt 29) { Stop-Setup 'Android 10 or newer is needed.' }

$owner = Invoke-Phone dpm list-owners
$mine = $owner -like "*$pkg*"
if ($mine) { Write-Host 'Already set up: updating the app.' }
elseif ($owner -like '*DeviceOwner*') { Stop-Setup 'Another app already manages this phone.' }
elseif ((Invoke-Phone dumpsys account) -like '*Account {*') {
    Stop-Setup 'The phone has accounts on it. Factory reset it and skip adding any account, then try again.'
}
& $Adb install -r $apk
if ($LASTEXITCODE -ne 0) { Stop-Setup 'Install failed. If Play Protect asks, allow it on the phone and run this again.' }
if (-not $mine) { Invoke-Phone dpm set-device-owner "$pkg/.Admin" | Write-Host }
if ((Invoke-Phone dpm list-owners) -notlike "*$pkg*") { Stop-Setup 'Android refused to make Music Box the device owner.' }

# Holding the power button often opens an assistant, which the lockdown blocks. Show the power menu instead.
Invoke-Phone settings put global power_button_long_press 1 | Out-Null
if ($NoCellular) {
    # Airplane mode, then Wi-Fi and Bluetooth back on. The phone cannot reach emergency services like this.
    Invoke-Phone settings put global airplane_mode_radios cell | Out-Null
    Invoke-Phone svc data disable | Out-Null
    Invoke-Phone cmd connectivity airplane-mode enable | Out-Null
    Start-Sleep 5
    Invoke-Phone svc wifi enable | Out-Null
    Invoke-Phone svc bluetooth enable | Out-Null
    if ((Invoke-Phone settings get global airplane_mode_on) -ne '1') { Stop-Setup 'Cellular could not be switched off.' }
    Write-Host 'Cellular is off. Do not rely on this phone for emergency calls.'
}
Invoke-Phone am start -n "$pkg/.Home" | Out-Null
Write-Host 'Done. On the phone: connect Wi-Fi, sign in, pair the speaker, then tap the red bar to lock.'
