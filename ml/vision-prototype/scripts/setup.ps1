$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location $projectRoot
try {
    if (-not (Test-Path -LiteralPath '.venv\Scripts\python.exe')) {
        py -3.12 -m venv .venv
        if ($LASTEXITCODE -ne 0) { throw 'Python 3.12 sanal ortami olusturulamadi.' }
    }
    $projectPython = Join-Path $projectRoot '.venv\Scripts\python.exe'
    & $projectPython -m pip install --upgrade pip
    if ($LASTEXITCODE -ne 0) { throw 'pip kurulumu basarisiz.' }
    & $projectPython -m pip install torch==2.11.0 torchvision==0.26.0 --index-url https://download.pytorch.org/whl/cu128
    if ($LASTEXITCODE -ne 0) { throw 'CUDA PyTorch kurulumu basarisiz.' }
    if (Test-Path -LiteralPath 'requirements-lock.txt') {
        & $projectPython -m pip install -r requirements-lock.txt -c constraints.txt
    } else {
        & $projectPython -m pip install -r requirements.txt -c constraints.txt
    }
    if ($LASTEXITCODE -ne 0) { throw 'Proje paketleri kurulumu basarisiz.' }
    & $projectPython -m pip check
    if ($LASTEXITCODE -ne 0) { throw 'Paket uyumsuzlugu var.' }
    & $projectPython scripts/check_environment.py
    if ($LASTEXITCODE -ne 0) { throw 'GPU dogrulamasi basarisiz; reports/environment.json dosyasina bakin.' }
} finally {
    Pop-Location
}
