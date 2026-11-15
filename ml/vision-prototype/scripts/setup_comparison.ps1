$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot
$env:PYTHONUTF8 = '1'
$env:PIP_DISABLE_PIP_VERSION_CHECK = '1'
$basePython = Join-Path $projectRoot '.venv\Scripts\python.exe'
$comparePython = Join-Path $projectRoot '.venv-comparison\Scripts\python.exe'
if (-not (Test-Path -LiteralPath $basePython)) { throw 'Ana .venv ortamı bulunamadı.' }
if (-not (Test-Path -LiteralPath $comparePython)) {
    & $basePython -m venv '.venv-comparison'
    if ($LASTEXITCODE -ne 0) { throw 'Karşılaştırma ortamı oluşturulamadı.' }
}
# Reuse CUDA/Pillow/OpenCV read-only; overlay packages take precedence in this venv.
$basePackages = Join-Path $projectRoot '.venv\Lib\site-packages'
$pth = Join-Path $projectRoot '.venv-comparison\Lib\site-packages\base-project.pth'
[System.IO.File]::WriteAllText($pth, $basePackages + [Environment]::NewLine, [System.Text.UTF8Encoding]::new($false))
& $comparePython -m pip install -r requirements-comparison-lock.txt -c constraints.txt
if ($LASTEXITCODE -ne 0) { throw 'Karşılaştırma bağımlılıkları kurulamadı.' }
& $comparePython -m pip check
if ($LASTEXITCODE -ne 0) { throw 'Karşılaştırma bağımlılıkları tutarsız.' }
& $basePython scripts/prepare_comparison.py
if ($LASTEXITCODE -ne 0) { throw 'Model preparation failed.' }
Write-Host 'Comparison environment and models are ready.'
