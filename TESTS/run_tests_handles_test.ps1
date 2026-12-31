# Regression test for O366: run_tests.ps1 must end for a caller reading its output through a pipe,
# even when the run starts a new Gradle daemon (which outlives the run).
# Usage: powershell -File TESTS/run_tests_handles_test.ps1      Exit code: 0 passed, 1 failed.
# A unique daemon heap size forces a new daemon; only that daemon is stopped afterwards, others are untouched.
param([string]$Script = "$PSScriptRoot\run_tests.ps1")
$root = Split-Path -Parent $PSScriptRoot
$probe = "-Xmx$(Get-Random -Minimum 1001 -Maximum 1999)m"
$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = "powershell.exe"
$psi.Arguments = "-NoProfile -File `"$Script`" help -Dorg.gradle.jvmargs=$probe"
$psi.WorkingDirectory = $root
$psi.UseShellExecute = $false
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError = $true
$p = [System.Diagnostics.Process]::Start($psi)
$out = $p.StandardOutput.ReadToEndAsync()
$err = $p.StandardError.ReadToEndAsync()
# The pipes reach their end only when no process holds them any more.
$ended = $out.Wait(120000) -and $err.Wait(5000)
$exited = $p.WaitForExit(5000)

$daemons = @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match "$probe " })
$daemons | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
if (-not $exited) { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue }

$summary = if ($ended) { ($out.Result -split "`r?`n" | Where-Object { $_ -match '^TESTS ' }) -join ' ' } else { "" }
$checks = [ordered]@{
    "a new daemon was started"        = (Select-String -Quiet -Path (Join-Path $root "build/run_tests.log") -Pattern 'Starting a Gradle Daemon')
    "the new daemon outlived the run" = ($daemons.Count -ge 1)
    "the script exited"               = $exited
    "the caller's pipes reached EOF"  = $ended
    "the summary line reached caller" = ($summary -match '^TESTS PASSED .*gradleExit=0')
}
$bad = @($checks.Keys | Where-Object { -not $checks[$_] })
if ($bad.Count -eq 0) { "RUN_TESTS_HANDLES PASSED ($($checks.Count) checks)"; exit 0 }
"RUN_TESTS_HANDLES FAILED: $($bad -join '; ')"
exit 1
