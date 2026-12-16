# Pushes the seat's models (RECORDINGS\seat_model.json, written by evaluate_recordings.ps1) to the Sensor phone and
# starts its live decoder (ISSUE-DEC1.6-O188). The annotated takes (RECORDINGS\*.csv) go along to models/takes, so the
# Sensor checks a model retrained from the taught examples against them before using it.
# Usage: .\TESTS\push_seat_model.ps1 [-Seat empty|occupied|unknown] [-ClearExamples] [-Serial R58X40GV2AR]
# -Seat: the seat's state now; unknown waits for the first label that tells it.
# -ClearExamples: the seat was re-recorded, so the examples taught or judged before no longer fit: delete them all.
# Watch it: adb -s R58X40GV2AR logcat -s REV_SeatLive REV_SeatRetrain
# Later, on the same broadcast (adb shell am broadcast -a com.jd.app.sensor.DEMO_RECORD -p com.jd.app.sensor ...):
#   --es cmd seat --es seat empty     set the seat's state (without --es seat: read it)
#   --es cmd retrain                  retrain from the taught examples (also on the Monitor's teach page)
#   --es cmd undo                     back to the model before the last retrain (a second undo redoes)
#   --es cmd clear                    delete every taught and judged example (also on the Monitor's teach page)
#   --es cmd unload                   stop the decoder and delete the model and the one before it
param(
    [ValidateSet('empty', 'occupied', 'unknown')][string]$Seat = 'unknown',
    [switch]$ClearExamples,
    [string]$Serial = 'R58X40GV2AR'
)
$ErrorActionPreference = 'Stop'
$action = 'com.jd.app.sensor.DEMO_RECORD'
$pkg = 'com.jd.app.sensor'
$recordings = Join-Path $PSScriptRoot '..\RECORDINGS'
$model = Join-Path $recordings 'seat_model.json'
if (-not (Test-Path -LiteralPath $model)) { throw "No $model; run .\TESTS\evaluate_recordings.ps1 first." }
$takes = @(Get-ChildItem -LiteralPath $recordings -Filter '*.csv' -File |
    Where-Object { Select-String -LiteralPath $_.FullName -Pattern '^#\s*annotation=\s*\S' -Quiet })

# Preflight: the right phone on adb with a Sensor that has the live decoder.
$minSensorCode = 338  # Dec16.3: seat model version 7 (the movement's shape); before it Dec15.0's version 6 (the signed per-movement columns and the lean axis, O188)
$state = & { $ErrorActionPreference = 'Continue'; (adb -s $Serial get-state 2>$null | Out-String).Trim() }
if ($state -ne 'device') { throw "Phone $Serial is not on adb ($(if ($state) { $state } else { 'not found' })); connect it and allow USB debugging." }
$dump = adb -s $Serial shell dumpsys package $pkg 2>&1 | Out-String
if ($dump -notmatch 'versionCode=(\d+)') { throw "The Sensor ($pkg) is not installed on $Serial." }
$code = [int]$Matches[1]
$versionName = if ($dump -match 'versionName=(\S+)') { $Matches[1] } else { '?' }
if ($code -lt $minSensorCode) { throw "The Sensor on $Serial is $versionName (code $code); install Dec13.7 or later (code $minSensorCode) first." }
if ($ClearExamples -and $code -lt 308) { throw "-ClearExamples needs Sensor Dec10.3 or later (code 308); $Serial has $versionName (code $code)." }

$remoteDir = "/sdcard/Android/data/$pkg/files/models"
adb -s $Serial shell mkdir -p $remoteDir | Out-Null
adb -s $Serial push $model "$remoteDir/seat_model.json" | Out-Null
if ($LASTEXITCODE -ne 0) { throw "adb push of the model failed ($LASTEXITCODE)" }
# A model from the PC starts afresh: an undo must not bring back an older retrained one.
adb -s $Serial shell rm -f "$remoteDir/seat_model.previous.json" | Out-Null

# The takes the model was trained on replace the ones before.
adb -s $Serial shell rm -rf "$remoteDir/takes" | Out-Null
adb -s $Serial shell mkdir -p "$remoteDir/takes" | Out-Null
foreach ($take in $takes) {
    adb -s $Serial push $take.FullName "$remoteDir/takes/$($take.Name)" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "adb push of $($take.Name) failed ($LASTEXITCODE)" }
}

$out = adb -s $Serial shell am broadcast -a $action -p $pkg --es cmd model --es seat $Seat 2>&1 | Out-String
if ($out -notmatch 'data="([^"]*)"') { throw "No answer from the Sensor (is its service running?):`n$out" }
$answer = $Matches[1]
if ($answer -notmatch '^model loaded') { throw $answer }
if ($ClearExamples) {
    $out = adb -s $Serial shell am broadcast -a $action -p $pkg --es cmd clear 2>&1 | Out-String
    if ($out -notmatch 'data="([^"]*)"') { throw "No answer to clear from the Sensor:`n$out" }
    Write-Host $Matches[1]
}
Write-Host "$answer; $($takes.Count) takes pushed for retraining checks; watch with: adb -s $Serial logcat -s REV_SeatLive REV_SeatRetrain"
