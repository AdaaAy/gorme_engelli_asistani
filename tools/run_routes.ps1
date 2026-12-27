param([switch]$Probe)
$ErrorActionPreference = "Stop"
$before = $env:GOOGLE_API_KEY
try {
    foreach ($scope in @("User","Machine")) {
        if (-not $env:GOOGLE_API_KEY) { $env:GOOGLE_API_KEY = [Environment]::GetEnvironmentVariable("GOOGLE_API_KEY",$scope) }
    }
    $file = Join-Path $env:LOCALAPPDATA "AdimRoutes\demo.dpapi"
    if (-not $env:GOOGLE_API_KEY -and (Test-Path -LiteralPath $file)) {
        $s = Get-Content -LiteralPath $file | ConvertTo-SecureString
        $env:GOOGLE_API_KEY = [System.Net.NetworkCredential]::new("",$s).Password
        $s.Dispose()
    }
    if (-not $env:GOOGLE_API_KEY) { Write-Host "Anahtar yok. Google-Anahtar.cmd ile kaydedebilirsiniz."; exit 2 }
    $script = Join-Path $PSScriptRoot "routes_bridge.py"
    if ($Probe) { & py -3 $script --probe; exit $LASTEXITCODE }
    $sdk = (Get-Content (Join-Path $PSScriptRoot "../local.properties") | Where-Object { $_ -like 'sdk.dir=*' }) -replace '^sdk.dir=', ''
    $adb = Join-Path $sdk "platform-tools/adb.exe"
    $key = $env:GOOGLE_API_KEY
    $env:GOOGLE_API_KEY = $null
    & $adb reverse --no-rebind tcp:18749 tcp:18749
    if ($LASTEXITCODE -ne 0) { throw "Tek bir USB cihazini baglayin ve hata ayiklama iznini kontrol edin." }
    try {
        $env:GOOGLE_API_KEY = $key
        & py -3 $script
    } finally {
        $env:GOOGLE_API_KEY = $null
        & $adb reverse --remove tcp:18749
    }
} finally {
    $env:GOOGLE_API_KEY = $before
}
