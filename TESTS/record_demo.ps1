# Records one demonstration on the Sensor phone and pulls it to RECORDINGS/ (ISSUE-DEC1.6-O188).
# Usage: .\TESTS\record_demo.ps1 -Name A01 [-Expect "EMPTY,SIT,STILL_SEATED,STAND_UP,EMPTY"] [-Serial R58X40GV2AR]
# Start, demonstrate (at most 1 min is kept), press Enter, then confirm or type the ordered labels.
# -Expect: the take's planned labels; Enter accepts them, so only a take that went differently needs typing.
param(
    [Parameter(Mandatory = $true)][ValidatePattern('^[A-Za-z0-9_-]{1,64}$')][string]$Name,
    [string]$Expect = '',
    [string]$Serial = 'R58X40GV2AR'
)
$ErrorActionPreference = 'Stop'
$action = 'com.jd.app.sensor.DEMO_RECORD'
$pkg = 'com.jd.app.sensor'
$labels = @('SIT', 'STAND_UP', 'SHIFT', 'STILL_SEATED', 'EMPTY', 'KNOCK', 'PHONE_HANDLED', 'OBJECT_ON', 'OBJECT_OFF', 'SEATED_MOVE', 'CHAIR_MOVED')

function Normalize([string]$text) { return ($text -replace '\s', '').ToUpper() }
function Get-Unknown([string]$sequence) {
    if ($sequence -eq '') { return @('(empty)') }
    return @($sequence -split ',' | Where-Object { $_ -notin $labels })
}

# A wrong planned label fails before the demonstration, not after it.
$expected = Normalize $Expect
if ($expected -ne '') {
    $bad = Get-Unknown $expected
    if ($bad.Count -gt 0) { throw "-Expect: not a label: '$($bad -join "', '")' (labels: $($labels -join ', '))" }
}

# Preflight: the right phone on adb with a Sensor that records, before anyone demonstrates.
$minSensorCode = 338  # Dec16.3: each row carries the magnetic field (a swivel's heading); since Dec8.14 gravity's direction
# adb's own error text must not stop the script before the message below (Windows PowerShell with 'Stop').
$state = & { $ErrorActionPreference = 'Continue'; (adb -s $Serial get-state 2>$null | Out-String).Trim() }
if ($state -ne 'device') { throw "Phone $Serial is not on adb ($(if ($state) { $state } else { 'not found' })); connect it and allow USB debugging." }
$dump = adb -s $Serial shell dumpsys package $pkg 2>&1 | Out-String
if ($dump -notmatch 'versionCode=(\d+)') { throw "The Sensor ($pkg) is not installed on $Serial." }
$code = [int]$Matches[1]
$versionName = if ($dump -match 'versionName=(\S+)') { $Matches[1] } else { '?' }
if ($code -lt $minSensorCode) { throw "The Sensor on $Serial is $versionName (code $code); install Dec8.14 or later (code $minSensorCode) first." }

function Send-Demo([string[]]$extra) {
    $out = adb -s $Serial shell am broadcast -a $action -p $pkg @extra 2>&1 | Out-String
    if ($out -notmatch 'data="([^"]*)"') { throw "No answer from the Sensor (is its service running?):`n$out" }
    return $Matches[1]
}

$started = Send-Demo @('--es', 'cmd', 'start')
if ($started -ne 'started') { throw $started }
if ($expected -ne '') { Write-Host "Planned: $expected" }
Write-Host "Recording '$Name' on $Serial. Demonstrate now, then press Enter (the last minute is kept)."
[void](Read-Host)

$saved = Send-Demo @('--es', 'cmd', 'save', '--es', 'name', $Name)
if ($saved -notmatch '^saved (.+)$') { throw $saved }
$remote = $Matches[1]

$dir = Join-Path $PSScriptRoot '..\RECORDINGS'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$file = Join-Path $dir "$Name.csv"
# An older take of the same name goes first, so a failed pull can never leave it to be annotated again.
Remove-Item -LiteralPath $file -ErrorAction SilentlyContinue
adb -s $Serial pull $remote $file | Out-Null
if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $file)) { throw "adb pull of $remote failed ($LASTEXITCODE)" }

# The phone keeps the last minute only: a longer take lost its start, which the planned labels may still list.
$dropped = [regex]::Match([IO.File]::ReadAllText($file), '(?m)^# dropped_rows=(\d+)')
if ($dropped.Success -and [int]$dropped.Groups[1].Value -gt 0) {
    Write-Host ("WARNING: the take ran over a minute; its first {0:N1} s are lost. Type only what is left." -f ([int]$dropped.Groups[1].Value / 10))
    $expected = ''
}

# The annotation: only what happened, in order; the label models find when (evaluate_recordings.ps1).
do {
    if ($expected -ne '') {
        $answer = Normalize (Read-Host "As planned ($expected)? Enter = yes, or type what happened, in order, comma-separated")
        $sequence = if ($answer -eq '') { $expected } else { $answer }
    } else {
        $sequence = Normalize (Read-Host "What happened, in order, comma-separated ($($labels -join ', '))")
    }
    $bad = Get-Unknown $sequence
    if ($bad.Count -gt 0) { Write-Host "Not a label: '$($bad -join "', '")' (labels: $($labels -join ', '))" }
} while ($bad.Count -gt 0)
$text = [IO.File]::ReadAllText($file)
[IO.File]::WriteAllText($file, "# annotation=$sequence`n$text")
Write-Host "Saved RECORDINGS\$Name.csv ($sequence); evaluate with .\TESTS\evaluate_recordings.ps1"
