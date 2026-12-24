[CmdletBinding()]
param(
    [ValidateSet('Check','InstallTest','PedestrianTest','Report','Pictures','Live')]
    [string]$Mode='Check',
    [string]$Serial,
    [string]$Session
)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $root
$devices=@(adb devices | Where-Object { $_ -match '^\S+\s+device$' } | ForEach-Object { ($_ -split '\s+')[0] })
if (!$Serial -and $devices.Count -eq 1) { $Serial=$devices[0] }
if (!$Serial -or $Serial -notin $devices) {
    Write-Output 'Tek bir yetkili cihaz bulunamadı. USB bağlantısını kontrol edin. Birden fazla cihaz için -Serial kullanın.'
    adb devices -l
    if ($Mode -ne 'Check') { throw 'Cihaz seçilemedi.' }
    return
}
function Invoke-AdimAdb {
    param([string[]]$Arguments)
    $result = & adb -s $Serial @Arguments
    if ($LASTEXITCODE -ne 0) { throw "ADB işlemi başarısız. $result" }
    $result
}
Invoke-AdimAdb -Arguments 'shell','getprop','ro.product.model'
Invoke-AdimAdb -Arguments 'shell','getprop','ro.build.version.sdk'
Invoke-AdimAdb -Arguments 'shell','pm','list','packages','com.google.ar.core'
if ($Mode -eq 'Check') { return }
if ($Mode -eq 'Live') {
    $appProcess=(Invoke-AdimAdb -Arguments 'shell','pidof','dev.adim.lab' | Select-Object -First 1)
    if ($appProcess -notmatch '^[0-9]+$') { throw 'Adım Lab açık olmalı.' }
    & adb -s $Serial logcat "--pid=$appProcess" -v brief -T 1 'AdimLive:I' '*:S'
    return
}
if ($Mode -in 'InstallTest','PedestrianTest') {
    $apk='app/build/outputs/apk/debug/app-debug.apk'
    $test='app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
    foreach ($file in $apk,$test) {
        if (!(Test-Path -LiteralPath $file)) { throw "Eksik APK $file" }
        Invoke-AdimAdb -Arguments 'install','-r','-t',$file
    }
    $testClass=if($Mode -eq 'PedestrianTest') { 'dev.adim.lab.PedestrianDeviceTest' } else { 'dev.adim.lab.PackagedModelsTest' }
    $out=Invoke-AdimAdb -Arguments 'shell','am','instrument','-w','-e','class',$testClass,'dev.adim.lab.test/androidx.test.runner.AndroidJUnitRunner'
    $out
    if (!($out -match 'OK \(2 tests\)')) { throw 'İki cihaz kontrolü geçmedi. Test çıktısına bakın.' }
    Invoke-AdimAdb -Arguments 'shell','am','start','-n','dev.adim.lab/.MainActivity'
    return
}
$flags=@('--serial',$Serial,'--pull')
if ($Mode -eq 'Pictures') {
    if ($Session -notmatch '^\d{13}-[0-9a-f]{6}$') { throw 'Kaynak oturum kimliğini -Session ile belirtin.' }
    $flags+=@('--rgb','--only',$Session)
}
& .\.tools\py\Scripts\python.exe tools/review.py @flags
if ($LASTEXITCODE -ne 0) { throw 'Rapor tamamlanamadı.' }
