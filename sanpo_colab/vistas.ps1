param(
    [ValidateSet('check','pilot','train')][string]$Mod='check',
    [ValidateRange(1,50)][int]$Tur=3,
    [string]$Kaynak,
    [string]$PythonExe=$env:SANPO_PYTHON
)
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
if (-not $PythonExe) {
    $PythonExe=Get-Content -LiteralPath (Join-Path $project 'reports\gece\python.txt') -First 1 -Encoding utf8
}
$env:PYTHONUTF8='1'
$params=@('-u',(Join-Path $PSScriptRoot 'vistas_pp.py'),$Mod,'--until',$Tur)
if ($Kaynak) { $params+=@('--source',$Kaynak) }
& $PythonExe @params
if ($LASTEXITCODE -ne 0) {throw "Vistas işlemi tamamlanamadı. Yukarıdaki açıklamayı kontrol et."}
