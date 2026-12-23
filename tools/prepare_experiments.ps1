[CmdletBinding()]
param([switch]$DesktopReference)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $root
try {
    function Invoke-AdimBuildStep {
        param([string]$Program,[string[]]$Parameters)
        & $Program @Parameters
        if ($LASTEXITCODE -ne 0) { throw "Hazırlık başarısız. $Program $Parameters" }
    }
    $python='.tools/surfaces-env/Scripts/python.exe'
    $base='.tools/py/Scripts/python.exe'
    if(!(Test-Path -LiteralPath 'app/src/androidTest/assets/reference/rgb_512.png') -or
       !(Test-Path -LiteralPath 'reports/sanpo/reference/rgb/0001.jpg')) {
        throw 'Önce README içindeki temel model hazırlığı ve smoke.py adımlarını tamamlayın.'
    }
    if(!(Test-Path -LiteralPath $python)) {
        Invoke-AdimBuildStep 'uv' @('venv','.tools/surfaces-env','--python','3.12')
    }
    Invoke-AdimBuildStep 'uv' @('pip','install','--python',$python,'torch==2.8.0','torchvision==0.23.0',
        '--index-url','https://download.pytorch.org/whl/cpu')
    Invoke-AdimBuildStep 'uv' @('pip','install','--python',$python,'transformers==4.57.3','scipy==1.18.1',
        'timm==1.0.32','onnx==1.17.0','onnxruntime==1.22.0','numpy==2.5.5')
    Invoke-AdimBuildStep $python @('tools/swift_walk8.py')
    Invoke-AdimBuildStep $base @('tools/check_walk8.py','--fixture')
    Invoke-AdimBuildStep $base @('tools/check_walk8.py','--size','384','--out','reports/walk8/384')
    Invoke-AdimBuildStep $python @('tools/metric_outdoor.py')
    Invoke-AdimBuildStep $base @('tools/mono_smoke.py')
    if($DesktopReference) {
        Invoke-AdimBuildStep $python @('tools/mapillary_review.py','--prepare','--rgb','reports/sanpo/reference/rgb')
    }
    Write-Output 'SwiftNet ve Depth Anything V2 kontrolleri tamamlandı.'
} finally { Pop-Location }
