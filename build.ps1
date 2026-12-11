# 手动构建 BlackTimer 的 APK（不依赖 Gradle）
$ErrorActionPreference = 'Stop'

$sdk       = "C:\Users\Administrator\AppData\Local\Android\Sdk"
$bt        = "$sdk\build-tools\36.0.0"
$androidJar= "$sdk\platforms\android-37.0\android.jar"
$jbr       = "D:\Android\Android Studio\jbr\bin"
$proj      = Split-Path -Parent $MyInvocation.MyCommand.Path
$main      = Join-Path $proj "app\src\main"
$build     = Join-Path $proj "build"

# d8.bat / apksigner.bat 需要 JAVA_HOME / PATH 里有 java
$env:JAVA_HOME = "D:\Android\Android Studio\jbr"
$env:PATH = "$jbr;$env:PATH"

$minSdk = "24"
$targetSdk = "37"

# 清理
if (Test-Path $build) { Remove-Item $build -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$build\res_flat", "$build\gen", "$build\classes", "$build\dex" | Out-Null

Write-Host "[1/8] 编译资源 (aapt2 compile) ..."
& "$bt\aapt2.exe" compile --dir "$main\res" -o "$build\res_flat"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed ($LASTEXITCODE)" }

Write-Host "[2/8] 链接资源生成 R.java 与 base.apk (aapt2 link) ..."
$flats = Get-ChildItem "$build\res_flat" -Recurse -Filter *.flat | ForEach-Object { $_.FullName }
$linkArgs = @(
    'link',
    '-o', "$build\base.apk",
    '-I', $androidJar,
    '--manifest', "$main\AndroidManifest.xml",
    '--java', "$build\gen",
    '--min-sdk-version', $minSdk,
    '--target-sdk-version', $targetSdk,
    '--version-code', '11',
    '--version-name', '11.0',
    '--auto-add-overlay'
)
foreach ($f in $flats) { $linkArgs += '-R'; $linkArgs += $f }
& "$bt\aapt2.exe" @linkArgs
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed ($LASTEXITCODE)" }

Write-Host "[3/8] 编译 Java 源码 (javac) ..."
$javaFiles = @()
$javaFiles += Get-ChildItem "$build\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$javaFiles += Get-ChildItem "$main\java" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& "$jbr\javac.exe" --release 17 -classpath $androidJar -d "$build\classes" @javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed ($LASTEXITCODE)" }

Write-Host "[4/8] 转换为 classes.dex (d8) ..."
$classFiles = Get-ChildItem "$build\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& "$bt\d8.bat" --lib $androidJar --min-api $minSdk --output "$build\dex" @classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed ($LASTEXITCODE)" }

Write-Host "[5/8] 将 classes.dex 打包进 APK ..."
Copy-Item "$build\base.apk" "$build\unsigned.apk" -Force
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$build\unsigned.apk", "Update")
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
    $zip, "$build\dex\classes.dex", "classes.dex",
    [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$zip.Dispose()

Write-Host "[6/8] 对齐 (zipalign) ..."
& "$bt\zipalign.exe" -f -p 4 "$build\unsigned.apk" "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed ($LASTEXITCODE)" }

Write-Host "[7/8] 准备签名密钥 ..."
$ks = Join-Path $proj "debug.keystore"
if (-not (Test-Path $ks)) {
    & "$jbr\keytool.exe" -genkeypair -keystore $ks -alias androiddebugkey `
        -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=Android Debug,O=Android,C=US"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed ($LASTEXITCODE)" }
}

Write-Host "[8/8] 签名 (apksigner) ..."
$outApk = Join-Path $proj "BlackTimer.apk"
if (Test-Path $outApk) { Remove-Item $outApk -Force }
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android --out $outApk "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed ($LASTEXITCODE)" }

Write-Host "---- 校验签名 ----"
& "$bt\apksigner.bat" verify --print-certs $outApk
Write-Host ""
Write-Host "构建完成: $outApk ($((Get-Item $outApk).Length) bytes)"
