# Pushes the seat's models (RECORDINGS\seat_model.json, written by evaluate_recordings.ps1) to the Sensor phone and
# starts its live decoder (ISSUE-DEC1.6-O188).
# Usage: .\TESTS\push_seat_model.ps1 [-Seat empty|occupied|unknown] [-Serial R58X40GV2AR]
# -Seat: the seat's state now; unknown waits for the first label that tells it.
# Watch it: adb -s R58X40GV2AR logcat -s REV_SeatLive
# Later, on the same broadcast (adb shell am broadcast -a com.jd.app.sensor.DEMO_RECORD -p com.jd.app.sensor ...):
#   --es cmd seat --es seat empty     set the seat's state (without --es seat: read it)
#   --es cmd unload                   stop the decoder and delete the model
param(
    [ValidateSet('empty', 'occupied', 'unknown')][string]$Seat = 'unknown',
    [string]$Serial = 'R58X40GV2AR'
)
$ErrorActionPreference = 'Stop'
$action = 'com.jd.app.sensor.DEMO_RECORD'
$pkg = 'com.jd.app.sensor'
$model = Join-Path $PSScriptRoot '..\RECORDINGS\seat_model.json'
if (-not (Test-Path -LiteralPath $model)) { throw "No $model; run .\TESTS\evaluate_recordings.ps1 first." }

# Preflight: the right phone on adb with a Sensor that has the live decoder.
$minSensorCode = 295  # Dec8.14: seat model version 2 (the settled-change feature)
$state = & { $ErrorActionPreference = 'Continue'; (adb -s $Serial get-state 2>$null | Out-String).Trim() }
if ($state -ne 'device') { throw "Phone $Serial is not on adb ($(if ($state) { $state } else { 'not found' })); connect it and allow USB debugging." }
$dump = adb -s $Serial shell dumpsys package $pkg 2>&1 | Out-String
if ($dump -notmatch 'versionCode=(\d+)') { throw "The Sensor ($pkg) is not installed on $Serial." }
$code = [int]$Matches[1]
$versionName = if ($dump -match 'versionName=(\S+)') { $Matches[1] } else { '?' }
if ($code -lt $minSensorCode) { throw "The Sensor on $Serial is $versionName (code $code); install Dec8.14 or later (code $minSensorCode) first." }

$remoteDir = "/sdcard/Android/data/$pkg/files/models"
adb -s $Serial shell mkdir -p $remoteDir | Out-Null
adb -s $Serial push $model "$remoteDir/seat_model.json" | Out-Null
if ($LASTEXITCODE -ne 0) { throw "adb push of the model failed ($LASTEXITCODE)" }

$out = adb -s $Serial shell am broadcast -a $action -p $pkg --es cmd model --es seat $Seat 2>&1 | Out-String
if ($out -notmatch 'data="([^"]*)"') { throw "No answer from the Sensor (is its service running?):`n$out" }
$answer = $Matches[1]
if ($answer -notmatch '^model loaded') { throw $answer }
Write-Host "$answer; watch with: adb -s $Serial logcat -s REV_SeatLive"
