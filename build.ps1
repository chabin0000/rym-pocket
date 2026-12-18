[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Sdk,
    [Parameter(Mandatory)][string]$Jdk,
    [Parameter(Mandatory)][string]$BuildDir,
    [Parameter(Mandatory)][string]$Apk
)

$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = (Resolve-Path -LiteralPath $Jdk).Path
$tools = Join-Path $Sdk 'build-tools\36.0.0'
$platform = Join-Path $Sdk 'platforms\android-36\android.jar'
New-Item -ItemType Directory -Force -Path $BuildDir | Out-Null
$BuildDir = (Resolve-Path -LiteralPath $BuildDir).Path
$generated = Join-Path $BuildDir 'generated'
$classes = Join-Path $BuildDir 'classes'
New-Item -ItemType Directory -Force -Path $generated,$classes | Out-Null

function Invoke-Tool([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$(Split-Path -Leaf $Program) exited with $LASTEXITCODE" }
}

$compiled = Join-Path $BuildDir 'resources.zip'
$unsigned = Join-Path $BuildDir 'unsigned.apk'
$aligned = Join-Path $BuildDir 'aligned.apk'
$classJar = Join-Path $BuildDir 'classes.jar'
Invoke-Tool (Join-Path $tools 'aapt2.exe') @('compile', '--dir', (Join-Path $PSScriptRoot 'res'), '-o', $compiled)
Invoke-Tool (Join-Path $tools 'aapt2.exe') @('link', '-I', $platform, '--manifest',
    (Join-Path $PSScriptRoot 'AndroidManifest.xml'), '-A', (Join-Path $PSScriptRoot 'assets'),
    '--java', $generated, '-o', $unsigned, $compiled)
$sources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src'),$generated -Recurse -Filter '*.java' -File |
    Select-Object -ExpandProperty FullName)
Invoke-Tool (Join-Path $env:JAVA_HOME 'bin\javac.exe') (@('--release','8','-encoding','UTF-8','-classpath',
    $platform,'-d',$classes) + $sources)
Invoke-Tool (Join-Path $env:JAVA_HOME 'bin\jar.exe') @('cf', $classJar, '-C', $classes, '.')
Invoke-Tool (Join-Path $tools 'd8.bat') @('--release','--min-api','26','--lib',$platform,'--output',$BuildDir,$classJar)
Push-Location -LiteralPath $BuildDir
try { Invoke-Tool (Join-Path $env:JAVA_HOME 'bin\jar.exe') @('uf', $unsigned, 'classes.dex') }
finally { Pop-Location }
Invoke-Tool (Join-Path $tools 'zipalign.exe') @('-f','-P','16','4',$unsigned,$aligned)

$signingKey = Join-Path $BuildDir 'rympocket-release.p12'
$passwordPath = Join-Path $BuildDir 'rympocket-key-password.txt'
if (!(Test-Path -LiteralPath $signingKey)) {
    if (!(Test-Path -LiteralPath $passwordPath)) {
        $secret = New-Object byte[] 32
        $random = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $random.GetBytes($secret) } finally { $random.Dispose() }
        [IO.File]::WriteAllText($passwordPath, [Convert]::ToBase64String($secret))
    }
    $env:RYMPOCKET_APK_SECRET = [IO.File]::ReadAllText($passwordPath)
    try {
        Invoke-Tool (Join-Path $env:JAVA_HOME 'bin\keytool.exe') @('-genkeypair','-storetype','PKCS12',
            '-keystore',$signingKey,'-alias','rympocket','-storepass:env','RYMPOCKET_APK_SECRET',
            '-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=RYM Pocket')
    } finally { Remove-Item Env:RYMPOCKET_APK_SECRET -ErrorAction SilentlyContinue }
}

$env:RYMPOCKET_APK_SECRET = [IO.File]::ReadAllText($passwordPath)
try {
    Invoke-Tool (Join-Path $tools 'apksigner.bat') @('sign','--ks',$signingKey,'--ks-key-alias','rympocket',
        '--ks-pass','env:RYMPOCKET_APK_SECRET','--v4-signing-enabled','false','--out',$Apk,$aligned)
} finally { Remove-Item Env:RYMPOCKET_APK_SECRET -ErrorAction SilentlyContinue }
Invoke-Tool (Join-Path $tools 'zipalign.exe') @('-c','-P','16','4',$Apk)
Invoke-Tool (Join-Path $tools 'apksigner.bat') @('verify','--verbose','--print-certs',$Apk)
