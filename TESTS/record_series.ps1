# Records a series of one-state takes on the Sensor phone, unattended, into RECORDINGS/ (ISSUE-DEC1.6-O188).
# Usage: .\TESTS\record_series.ps1 -Label EMPTY -Prefix E [-Count 10] [-Seconds 50] [-DelaySeconds 60] [-GapSeconds 0] [-First 1] [-Serial R58X40GV2AR]
# -GapSeconds spreads the takes (e.g. over a night); a failed take is reported and retried once after reconnecting.
# -AnnotateOnly labels takes of the series already in RECORDINGS/ without an annotation, and records nothing.
# Each take is annotated with the one label; the state must hold for the whole series (gaps of a few seconds
# between takes for the save and pull). Then: .\gradlew -q :core-shared:probeStillSitter
param(
    [Parameter(Mandatory = $true)][ValidateSet('EMPTY', 'STILL_SEATED')][string]$Label,
    [Parameter(Mandatory = $true)][ValidatePattern('^[A-Za-z]{1,4}$')][string]$Prefix,
    [ValidateRange(1, 99)][int]$Count = 10,
    [ValidateRange(10, 55)][int]$Seconds = 50,
    [ValidateRange(0, 3600)][int]$DelaySeconds = 60,
    [ValidateRange(0, 7200)][int]$GapSeconds = 0,
    [ValidateRange(1, 99)][int]$First = 1,
    [string]$Serial = 'R58X40GV2AR',
    [switch]$AnnotateOnly
)
$ErrorActionPreference = 'Stop'
$action = 'com.jd.app.sensor.DEMO_RECORD'
$pkg = 'com.jd.app.sensor'
$minSensorCode = 338  # Dec16.3: each row carries the magnetic field; since Dec8.14 gravity's direction

$names = @($First..($First + $Count - 1) | ForEach-Object { '{0}{1:D2}' -f $Prefix, $_ })
if ($First + $Count - 1 -gt 99) { throw "-First plus -Count goes past ${Prefix}99." }
$dir = Join-Path $PSScriptRoot '..\RECORDINGS'

function Add-Annotation([string]$file) {
    $text = [IO.File]::ReadAllText($file)
    if ($text.StartsWith('# annotation=')) { return $false }
    [IO.File]::WriteAllText($file, "# annotation=$Label`n$text")
    return $true
}

if ($AnnotateOnly) {
    foreach ($name in $names) {
        $file = Join-Path $dir "$name.csv"
        if (-not (Test-Path -LiteralPath $file)) { Write-Host "$name missing"; continue }
        if (Add-Annotation $file) { Write-Host "$name annotated ($Label)" } else { Write-Host "$name already annotated" }
    }
    return
}

$taken = @($names | Where-Object { Test-Path -LiteralPath (Join-Path $dir "$_.csv") })
if ($taken.Count -gt 0) { throw "Already in RECORDINGS: $($taken -join ', '); choose another -Prefix or -First." }

# Preflight: the right phone on adb with a Sensor that records, before the series starts.
$state = & { $ErrorActionPreference = 'Continue'; (adb -s $Serial get-state 2>$null | Out-String).Trim() }
if ($state -ne 'device') { throw "Phone $Serial is not on adb ($(if ($state) { $state } else { 'not found' }))." }
$dump = adb -s $Serial shell dumpsys package $pkg 2>&1 | Out-String
if ($dump -notmatch 'versionCode=(\d+)') { throw "The Sensor ($pkg) is not installed on $Serial." }
if ([int]$Matches[1] -lt $minSensorCode) { throw "The Sensor on $Serial is too old (code $($Matches[1])); install Dec8.14 or later." }

function Send-Demo([string[]]$extra) {
    $out = adb -s $Serial shell am broadcast -a $action -p $pkg @extra 2>&1 | Out-String
    if ($out -notmatch 'data="([^"]*)"') { throw "No answer from the Sensor (is its service running?):`n$out" }
    return $Matches[1]
}

New-Item -ItemType Directory -Force -Path $dir | Out-Null
$total = $DelaySeconds + $Count * ($Seconds + 5) + ($Count - 1) * $GapSeconds
Write-Host ("$Label series $($names[0]) to $($names[-1]) on $Serial, about {0:N0} min. Starting in $DelaySeconds s: get into place." -f ($total / 60))
if ($DelaySeconds -gt 0) { Start-Sleep -Seconds $DelaySeconds }
[console]::Beep(880, 300)

function Record-Take([string]$name) {
    $started = Send-Demo @('--es', 'cmd', 'start')
    if ($started -ne 'started') { throw "${name}: $started" }
    Start-Sleep -Seconds $Seconds
    $saved = Send-Demo @('--es', 'cmd', 'save', '--es', 'name', $name)
    if ($saved -notmatch '^saved (.+)$') { throw "${name}: $saved" }
    $remote = $Matches[1]
    $file = Join-Path $dir "$name.csv"
    # adb pull reports success on stderr, which 'Stop' would turn into a failure.
    & { $ErrorActionPreference = 'Continue'; adb -s $Serial pull $remote $file 2>&1 | Out-Null }
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $file)) { throw "${name}: adb pull of $remote failed ($LASTEXITCODE)" }
    [void](Add-Annotation $file)
    Write-Host ("{0:HH:mm:ss} saved RECORDINGS\$name.csv ($Label)" -f (Get-Date))
}

$failed = @()
for ($i = 0; $i -lt $names.Count; $i++) {
    $name = $names[$i]
    if ($i -gt 0 -and $GapSeconds -gt 0) { Start-Sleep -Seconds $GapSeconds }
    try { Record-Take $name }
    catch {
        Write-Host ("{0:HH:mm:ss} ${name} failed: $($_.Exception.Message); retrying" -f (Get-Date))
        if ($Serial -match ':') { & { $ErrorActionPreference = 'Continue'; adb connect $Serial 2>&1 | Out-Null } }
        Start-Sleep -Seconds 10
        try { Record-Take $name }
        catch { Write-Host ("{0:HH:mm:ss} ${name} failed again: $($_.Exception.Message)" -f (Get-Date)); $failed += $name }
    }
}
if ($failed.Count -gt 0) { Write-Host "Failed takes: $($failed -join ', ')" }
[console]::Beep(660, 300); [console]::Beep(880, 300)
Write-Host "Series done. Features: .\gradlew -q :core-shared:probeStillSitter"
