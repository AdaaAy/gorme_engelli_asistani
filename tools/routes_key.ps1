$ErrorActionPreference = "Stop"
$folder = Join-Path $env:LOCALAPPDATA "AdimRoutes"
$null = New-Item -ItemType Directory -Path $folder -Force
$key = Read-Host "Google Maps Demo Key (gizli)" -AsSecureString
if ($key.Length -lt 20) { throw "Anahtar cok kisa." }
$key | ConvertFrom-SecureString | Set-Content -LiteralPath (Join-Path $folder "demo.dpapi") -Encoding ASCII
$key.Dispose()
Write-Host "Kaydedildi. Yalnizca bu Windows kullanicisi icin."
