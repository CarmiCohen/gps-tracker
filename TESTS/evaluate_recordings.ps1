# Evaluates the annotated demonstrations in RECORDINGS/ offline (ISSUE-DEC1.6-O188).
# Usage: .\TESTS\evaluate_recordings.ps1
# Prints the alignments that fit poorly (check them; correct the annotation= line if needed) and one summary line;
# the full report, every timeline and the leave-one-out results, goes to RECORDINGS\evaluation.txt;
# RECORDINGS\timelines.html shows each take's traces with its typed and found labels (open it in a browser).
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    & .\gradlew.bat -q :core-shared:evaluateRecordings
    if ($LASTEXITCODE -ne 0) { throw "evaluateRecordings failed ($LASTEXITCODE)" }
} finally {
    Pop-Location
}
