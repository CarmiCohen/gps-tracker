# Keeps the test phones reachable by adb over Wi-Fi: adb never reconnects a dropped Wi-Fi device by itself, so every
# few seconds this reconnects each phone that is missing; when a phone refuses (its adb TCP mode is off, e.g. after a
# restart) and it is on USB, it switches the mode back on with `adb tcpip 5555`. Prints a line only when something changes.
# Usage:   powershell -File TESTS/adb_keepalive.ps1                      (runs until closed; Ctrl+C stops it)
#          Start-Process powershell -WindowStyle Minimized -ArgumentList '-File', 'TESTS/adb_keepalive.ps1'
#          powershell -File TESTS/adb_keepalive.ps1 -Phones 'R58X40GV2AR=192.168.1.172' -IntervalSec 15
# Each phone is 'USB serial=Wi-Fi IP'; the IPs stay fixed while each phone uses its own MAC on one network (Dec30.0).
param(
    [string[]]$Phones = @('R58X40GV2AR=192.168.1.172', 'R5CRC14PG4F=192.168.1.112', '40e0e4b30406=192.168.1.125'),
    [int]$IntervalSec = 20,
    [int]$Port = 5555
)
$state = @{}
function Say([string]$text) { "{0:HH:mm:ss} {1}" -f (Get-Date), $text }
# The attached devices in state 'device' (offline or unauthorized ones count as missing).
function Attached { @(adb devices 2>$null | Select-Object -Skip 1 | ForEach-Object { if ($_ -match '^(\S+)\s+device$') { $Matches[1] } }) }

Say "adb keepalive: $($Phones -join ', ') every $IntervalSec s"
while ($true) {
    $attached = Attached
    foreach ($phone in $Phones) {
        $serial, $ip = $phone -split '=', 2
        $address = "${ip}:$Port"
        if ($attached -contains $address) {
            if ($state[$address] -ne 'up') { Say "$address connected"; $state[$address] = 'up' }
            continue
        }
        # A dropped connection may linger as 'offline'; disconnect it first so the connect starts clean.
        adb disconnect $address 2>&1 | Out-Null
        $answer = (adb connect $address 2>&1 | Out-String).Trim()
        if ($answer -match '^connected to|already connected') { Say "$address reconnected"; $state[$address] = 'up'; continue }
        if ($answer -match 'refused' -and $attached -contains $serial) {
            Say "$address refused; switching adb TCP mode on over USB ($serial)"
            adb -s $serial tcpip $Port 2>&1 | Out-Null
            Start-Sleep 3
            $answer = (adb connect $address 2>&1 | Out-String).Trim()
            if ($answer -match '^connected to|already connected') { Say "$address reconnected"; $state[$address] = 'up'; continue }
        }
        $why = if ($answer -match 'refused') { 'refused (adb TCP mode off: connect USB once)' } else { 'unreachable (Wi-Fi off or out of range)' }
        if ($state[$address] -ne $why) { Say "$address $why"; $state[$address] = $why }
    }
    Start-Sleep $IntervalSec
}
