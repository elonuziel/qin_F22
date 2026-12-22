param(
    [Parameter(Mandatory=$true)][string]$JavaHome,
    [Parameter(Mandatory=$true)][string]$SdkRoot,
    [string]$BuildToolsVersion = "34.0.0",
    [string]$Platform = "android-34",
    [string]$Keystore = "",
    [string]$KeystorePass = "android",
    [string]$KeyAlias = "qingestures",
    [string]$KeyPass = "android"
)
$ErrorActionPreference = "Stop"

$proj = Split-Path -Parent $MyInvocation.MyCommand.Path
$out = Join-Path $proj "build"
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force -Path "$out\gen", "$out\classes", "$out\stubs", "$out\dex", "$out\res_compiled" | Out-Null

$bt = Join-Path $SdkRoot "build-tools\$BuildToolsVersion"
$androidJar = Join-Path $SdkRoot "platforms\$Platform\android.jar"
$javac = Join-Path $JavaHome "bin\javac.exe"
$keytool = Join-Path $JavaHome "bin\keytool.exe"
$jar = Join-Path $JavaHome "bin\jar.exe"
$aapt2 = Join-Path $bt "aapt2.exe"
$d8 = Join-Path $bt "d8.bat"
$zipalign = Join-Path $bt "zipalign.exe"
$apksigner = Join-Path $bt "apksigner.bat"

Write-Host "[1/6] Compiling resources with aapt2..."
$resFiles = Get-ChildItem -Recurse -File (Join-Path $proj "res") | Select-Object -ExpandProperty FullName
& $aapt2 compile --dir (Join-Path $proj "res") -o "$out\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/6] Linking resources & generating R.java..."
& $aapt2 link -I $androidJar --manifest (Join-Path $proj "AndroidManifest.xml") --java "$out\gen" -o "$out\unsigned.apk" "$out\res.zip" --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/6] Compiling @hide compileOnly stubs..."
$stubFiles = Get-ChildItem -Recurse -Filter "*.java" (Join-Path $proj "stubs") | Select-Object -ExpandProperty FullName
& $javac -encoding UTF-8 -source 1.8 -target 1.8 -cp $androidJar -d "$out\stubs" $stubFiles
if ($LASTEXITCODE -ne 0) { throw "stub javac failed" }

Write-Host "[4/6] Compiling Java sources..."
$srcFiles = @()
$srcFiles += Get-ChildItem -Recurse -Filter "*.java" (Join-Path $proj "src") | Select-Object -ExpandProperty FullName
$srcFiles += Get-ChildItem -Recurse -Filter "*.java" "$out\gen" | Select-Object -ExpandProperty FullName
& $javac -encoding UTF-8 -source 1.8 -target 1.8 -cp "$androidJar;$out\stubs" -d "$out\classes" $srcFiles
if ($LASTEXITCODE -ne 0) { throw "src javac failed" }

Write-Host "[5/6] Dexing with d8..."
$env:JAVA_HOME = $JavaHome
$env:PATH = "$JavaHome\bin;$env:PATH"
$classFiles = Get-ChildItem -Recurse -Filter "*.class" "$out\classes" | Select-Object -ExpandProperty FullName
& $d8 --min-api 31 --lib $androidJar --classpath "$out\stubs" --output "$out\dex" $classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[6/6] Packaging, zipaligning, and signing APK..."
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$out\unsigned.apk", [System.IO.Compression.ZipArchiveMode]::Update)
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$out\dex\classes.dex", "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$zip.Dispose()

& $zipalign -f -p 4 "$out\unsigned.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

if (-not $Keystore) {
    $Keystore = Join-Path $proj "debug.keystore"
}
if (-not (Test-Path $Keystore)) {
    & $keytool -genkeypair -v -keystore $Keystore -storepass $KeystorePass -alias $KeyAlias -keypass $KeyPass -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=QinGestures,O=Local,C=US" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

$finalApk = Join-Path $out "qin_gestures.apk"
& $apksigner sign --ks $Keystore --ks-pass "pass:$KeystorePass" --key-pass "pass:$KeyPass" --ks-key-alias $KeyAlias --out $finalApk "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

& $apksigner verify "$finalApk"
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

Get-Item $finalApk | Select-Object FullName,@{N='KB';E={[math]::Round($_.Length/1KB,1)}}
