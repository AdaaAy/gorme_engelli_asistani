$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$projectPython = Join-Path $projectRoot '.venv\Scripts\python.exe'
Push-Location $projectRoot
try {
    $toolsReady = Test-Path -LiteralPath 'reports\android-tools.json'
    if ($toolsReady) {
        $toolPaths = Get-Content -LiteralPath 'reports\android-tools.json' -Raw | ConvertFrom-Json
        $toolsReady = (Test-Path -LiteralPath $toolPaths.gradle) -and (Test-Path -LiteralPath (Join-Path $toolPaths.sdk 'platforms\android-35\android.jar')) -and (Test-Path -LiteralPath 'android\local.properties')
    }
    if (-not $toolsReady) {
        & $projectPython scripts/bootstrap_android.py
        if ($LASTEXITCODE -ne 0) { throw 'Android SDK hazirlanamadi.' }
    }
    $assetsReady = $true
    foreach ($asset in @('models.json', 'yolo26n-320.onnx', 'depth-metric-336x252.onnx', 'sample_yolo.bin', 'sample_depth.bin')) {
        if (-not (Test-Path -LiteralPath (Join-Path 'android\app\src\main\assets' $asset))) { $assetsReady = $false }
    }
    if (-not $assetsReady) {
        & $projectPython -m pip install -r requirements-mobile.txt -c constraints.txt
        if ($LASTEXITCODE -ne 0) { throw 'Export paketleri kurulamadi.' }
        & $projectPython scripts/export_mobile.py
        if ($LASTEXITCODE -ne 0) { throw 'Modeller donusturulemedi.' }
    }
    $toolPaths = Get-Content -LiteralPath 'reports\android-tools.json' -Raw | ConvertFrom-Json
    Push-Location android
    try {
        & $toolPaths.gradle --no-daemon --console=plain :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug
        if ($LASTEXITCODE -ne 0) { throw 'Android derlemesi veya testleri basarisiz.' }
    } finally { Pop-Location }
    New-Item -ItemType Directory -Path dist -Force | Out-Null
    Copy-Item -LiteralPath 'android\app\build\outputs\apk\debug\app-debug.apk' -Destination 'dist\Gorme-Asistani-debug.apk'
    & $projectPython scripts/verify_android_apk.py
    if ($LASTEXITCODE -ne 0) { throw 'APK paket dogrulamasi basarisiz.' }
    Write-Output 'APK hazir: dist\Gorme-Asistani-debug.apk'
} finally { Pop-Location }
