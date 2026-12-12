param(
    [string]$AndroidSdk = $(if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { $env:ANDROID_HOME }),
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$OutputApk = (Join-Path $PSScriptRoot 'FocusLink.apk'),
    [string]$Keystore,
    [string]$KeyAlias = 'androiddebugkey'
)

$ErrorActionPreference = 'Stop'
$platform = 'android-37.2'
$buildToolsVersion = '37.0.0'
if (-not $AndroidSdk) { throw 'Set ANDROID_SDK_ROOT or pass -AndroidSdk.' }
if (-not $JavaHome) { throw 'Set JAVA_HOME or pass -JavaHome (JDK 17 or newer).' }

function Invoke-Checked {
    param([string]$Program, [string[]]$Arguments)
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program exited with code $LASTEXITCODE." }
}

$androidJar = Join-Path $AndroidSdk "platforms/$platform/android.jar"
$tools = Join-Path $AndroidSdk "build-tools/$buildToolsVersion"
$javaBin = Join-Path $JavaHome 'bin'
$main = Join-Path $PSScriptRoot 'src/main'
$manifest = Join-Path $main 'AndroidManifest.xml'
$aapt = Join-Path $tools 'aapt2.exe'
$d8 = Join-Path $tools 'd8.bat'
$align = Join-Path $tools 'zipalign.exe'
$signer = Join-Path $tools 'apksigner.bat'
$javac = Join-Path $javaBin 'javac.exe'
$jar = Join-Path $javaBin 'jar.exe'
$keytool = Join-Path $javaBin 'keytool.exe'
foreach ($dependency in @($androidJar,$aapt,$d8,$align,$signer,$javac,$jar,$keytool)) {
    if (-not (Test-Path -LiteralPath $dependency -PathType Leaf)) { throw "Missing $dependency" }
}

$buildRoot = Join-Path $PSScriptRoot '.build'
$build = Join-Path $buildRoot ([Guid]::NewGuid().ToString('N'))
$classes = Join-Path $build 'classes'
New-Item -ItemType Directory -Force -Path $classes | Out-Null
$output = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputApk)
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $output) | Out-Null
$priorJavaHome = $env:JAVA_HOME
$env:JAVA_HOME = $JavaHome

try {
    $resources = Join-Path $build 'resources.zip'
    $unsigned = Join-Path $build 'unsigned.apk'
    $aligned = Join-Path $build 'aligned.apk'
    $bytecode = Join-Path $build 'classes.jar'
    $generated = Join-Path $build 'generated'
    New-Item -ItemType Directory -Path $generated | Out-Null
    Invoke-Checked $aapt @('compile', '--dir', (Join-Path $main 'res'), '-o', $resources)
    Invoke-Checked $aapt @('link', '-I', $androidJar, '--manifest', $manifest, '-A', (Join-Path $main 'assets'), '--java', $generated, '-o', $unsigned, $resources)

    $sources = @(Get-ChildItem -LiteralPath @((Join-Path $main 'java'), $generated) -Filter '*.java' -Recurse | ForEach-Object FullName)
    Invoke-Checked $javac (@('--release', '8', '-encoding', 'UTF-8', '-classpath', $androidJar, '-d', $classes) + $sources)
    Invoke-Checked $jar @('cf', $bytecode, '-C', $classes, '.')
    Invoke-Checked $d8 @('--release', '--min-api', '29', '--lib', $androidJar, '--output', $build, $bytecode)
    Invoke-Checked $jar @('uf', $unsigned, '-C', $build, 'classes.dex')
    Invoke-Checked $align @('-f', '4', $unsigned, $aligned)

    $keyPass = @()
    if ($Keystore) {
        $keyFile = (Resolve-Path -LiteralPath $Keystore).Path
        if (-not $env:APK_KEYSTORE_PASSWORD) { throw 'Set APK_KEYSTORE_PASSWORD for the supplied keystore.' }
        $storePass = 'env:APK_KEYSTORE_PASSWORD'
        if ($env:APK_KEY_PASSWORD) { $keyPass = @('--key-pass', 'env:APK_KEY_PASSWORD') }
    } else {
        $keyFile = Join-Path $buildRoot 'debug.p12'
        $storePass = 'pass:android'
        if (-not (Test-Path -LiteralPath $keyFile)) {
            Invoke-Checked $keytool @('-genkeypair','-noprompt','-keystore',$keyFile,'-storetype','PKCS12',
                '-storepass','android','-alias',$KeyAlias,'-keyalg','RSA','-keysize','2048','-validity','10000',
                '-dname','CN=FocusLink Debug,O=Local Development,C=US')
        }
    }
    $signOptions = @('sign','--ks',$keyFile,'--ks-key-alias',$KeyAlias,'--ks-pass',$storePass,'--v4-signing-enabled','false')
    Invoke-Checked $signer ($signOptions + $keyPass + @('--out',$output,$aligned))
    Invoke-Checked $signer @('verify','--verbose',$output)
    Invoke-Checked $align @('-c','4',$output)
    Get-Item -LiteralPath $output | Select-Object FullName,Length
} finally {
    $env:JAVA_HOME = $priorJavaHome
}


