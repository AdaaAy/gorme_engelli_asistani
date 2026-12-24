param([string]$PythonExe=$env:SANPO_PYTHON, [switch]$Durdur, [switch]$Durum)
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$dir=Join-Path $project 'reports\gece'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$flag=Join-Path $dir 'DUR'
if ($Durdur) {
    New-Item -ItemType File -Path $flag -Force | Out-Null
    Write-Output 'Durdurma istendi. Son tamamlanan tur korunacak.'
    return
}
if ($Durum) {
    Get-Content -LiteralPath "$dir\sanpo_v1\durum.txt" -Encoding utf8
    return
}
if (-not $PythonExe) {
    $PythonExe=Get-Content -LiteralPath "$dir\python.txt" -Encoding utf8 -First 1
}
if (-not (Test-Path -LiteralPath $PythonExe -PathType Leaf)) { throw 'CUDA destekli python.exe yolunu -PythonExe ile ver.' }
$proc=Join-Path $dir 'sanpo_v1\process.json'
if (Test-Path -LiteralPath $proc) {
    $old=(Get-Content -LiteralPath $proc -Raw | ConvertFrom-Json).pid
    if (Get-Process -Id $old -ErrorAction SilentlyContinue) {throw 'Kuyruk zaten açık. Önce durum dosyasını kontrol et.'}
}
if (Test-Path -LiteralPath $flag) {Remove-Item -LiteralPath $flag}
$env:PYTHONUTF8='1'
$stamp=Get-Date -Format 'yyyyMMdd_HHmmss'
$job=Start-Process -FilePath $PythonExe -WorkingDirectory $PSScriptRoot -ArgumentList '-u gece.py' -RedirectStandardOutput "$dir\$stamp.log" -RedirectStandardError "$dir\$stamp.err" -WindowStyle Hidden -PassThru
Write-Output "Kuyruk başlatıldı. İşlem $($job.Id) · günlük $dir\$stamp.log"
for ($i=0; $i -lt 30; $i++) {
    Start-Sleep -Seconds 1
    if ($job.HasExited) { throw "Kuyruk durdu. $dir\$stamp.err dosyasını incele." }
    if ((Test-Path -LiteralPath $proc) -and ((Get-Item -LiteralPath $proc).LastWriteTime -ge $job.StartTime)) {
        Start-Process -FilePath $PythonExe -WorkingDirectory $PSScriptRoot -ArgumentList '-u gece_izle.py' -RedirectStandardOutput "$dir\$stamp-izle.log" -RedirectStandardError "$dir\$stamp-izle.err" -WindowStyle Hidden
        break
    }
}
