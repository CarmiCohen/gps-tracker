# Pulls the Sensor's background log (one line per minute of the seat's live rows: hour, energy, vibration and tilt
# percentiles, the decoder's seat state) and writes a per-hour summary with the strongest vibration minutes
# (ISSUE-DEC9.7-O227): the evidence for the seat's calm reference.
# Usage: .\TESTS\pull_background.ps1 [-Serial R58X40GV2AR]
# Output: RECORDINGS\background.jsonl (the log) and RECORDINGS\background.txt (the summary).
param([string]$Serial = 'R58X40GV2AR')
$ErrorActionPreference = 'Stop'
$pkg = 'com.jd.app.sensor'
$recordings = Join-Path $PSScriptRoot '..\RECORDINGS'

# Preflight: the right phone on adb with a Sensor that keeps the log.
$minSensorCode = 303  # Dec9.7: the background log
$state = & { $ErrorActionPreference = 'Continue'; (adb -s $Serial get-state 2>$null | Out-String).Trim() }
if ($state -ne 'device') { throw "Phone $Serial is not on adb ($(if ($state) { $state } else { 'not found' })); connect it and allow USB debugging." }
$dump = adb -s $Serial shell dumpsys package $pkg 2>&1 | Out-String
if ($dump -notmatch 'versionCode=(\d+)') { throw "The Sensor ($pkg) is not installed on $Serial." }
$code = [int]$Matches[1]
$versionName = if ($dump -match 'versionName=(\S+)') { $Matches[1] } else { '?' }
if ($code -lt $minSensorCode) { throw "The Sensor on $Serial is $versionName (code $code); install Dec9.7 or later (code $minSensorCode) first." }

New-Item -ItemType Directory -Force -Path $recordings | Out-Null
$local = Join-Path $recordings 'background.jsonl'
adb -s $Serial pull "/sdcard/Android/data/$pkg/files/models/background.jsonl" $local | Out-Null
if ($LASTEXITCODE -ne 0) { throw "adb pull failed ($LASTEXITCODE): no log yet? It starts with the Sensor's service, a line per minute." }

Push-Location (Join-Path $PSScriptRoot '..')
try {
    & .\gradlew.bat -q :core-shared:summarizeBackground
    if ($LASTEXITCODE -ne 0) { throw "summarizeBackground failed ($LASTEXITCODE)" }
} finally {
    Pop-Location
}
