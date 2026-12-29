# Packs the PC setup into one file, setup\PC Hub setup.cmd, which can be copied to a PC and double-clicked.
# It includes the phone's public key, so build it again if PC Hub is ever reinstalled on the phone.
$ErrorActionPreference = 'Stop'
$local = Join-Path $PSScriptRoot '..\local'
$sources = [ordered]@{ 'phone.pub' = "$local\phone.pub"; 'qr.cs' = "$PSScriptRoot\qr.cs"; 'rights.cs' = "$PSScriptRoot\rights.cs" }
$packed = '$packed = @{}' + "`n"
foreach ($name in $sources.Keys) {
    $text = [IO.File]::ReadAllText($sources[$name]).Replace("`r`n", "`n").TrimEnd()
    if ($text -match "(?m)^'@") { throw "$name can't be packed." }
    $packed += "`$packed['$name'] = @'`n$text`n'@`n"
}
$script = [IO.File]::ReadAllText("$PSScriptRoot\pc-setup.ps1").Replace("`r`n", "`n")
$place = "# <packed files go here>`n"
if (-not $script.Contains($place)) { throw 'The place for the packed files is missing from pc-setup.ps1.' }
# Windows runs the first part. It asks for administrator, then hands everything below the marker to PowerShell.
$start = @'
@echo off
title PC Hub setup
set "PCHUB_FILE=%~f0"
set "PCHUB_REMOVE="
if /i "%~1"=="remove" set "PCHUB_REMOVE=1"
fltmc >nul 2>&1
if errorlevel 1 (
    powershell -NoProfile -Command "$a = @{}; if ($env:PCHUB_REMOVE) { $a.ArgumentList = 'remove' }; Start-Process -FilePath $env:PCHUB_FILE -Verb RunAs @a"
    exit /b
)
powershell -NoProfile -ExecutionPolicy Bypass -STA -Command "$t = [IO.File]::ReadAllText($env:PCHUB_FILE); $m = '#=== PC HUB' + ' ===#'; & ([scriptblock]::Create($t.Substring($t.IndexOf($m)))) -Remove:([bool]$env:PCHUB_REMOVE)"
echo.
pause
exit /b
#=== PC HUB ===#
'@.Replace("`r`n", "`n")
$whole = "$start`n" + $script.Replace($place, $packed)
if ($whole -match '[^\x00-\x7F]') { throw 'Only plain characters can be packed.' }
# Kept in a folder of its own, so there is only one thing to click.
$folder = "$PSScriptRoot\..\setup"
New-Item -ItemType Directory -Force $folder | Out-Null
$out = "$folder\PC Hub setup.cmd"
[IO.File]::WriteAllText($out, $whole.Replace("`n", "`r`n"), [Text.Encoding]::ASCII)
"Built $([IO.Path]::GetFullPath($out))"
