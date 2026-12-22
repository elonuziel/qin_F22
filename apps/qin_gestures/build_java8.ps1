param(
    [Parameter(Mandatory=$false)][string]$ToolsDir = $env:QIN_TOOLS_DIR,
    [Parameter(Mandatory=$false)][string]$JavaExe = $(if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin\java.exe" } else { "java" }),
    [Parameter(Mandatory=$false)][string]$KeytoolExe = $(if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin\keytool.exe" } else { "keytool" }),
    [Parameter(Mandatory=$false)][string]$Keystore = ""
)
$ErrorActionPreference = "Stop"

if (-not $ToolsDir -or -not (Test-Path $ToolsDir)) {
    throw "Set -ToolsDir or QIN_TOOLS_DIR to the folder containing android.jar, r8.jar, apksig.jar, aapt2.jar, and SignApk.java (or use build.ps1 with a full Android SDK)."
}

$proj = Split-Path -Parent $MyInvocation.MyCommand.Path
$out = Join-Path $proj "build"
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force -Path "$out\gen", "$out\classes", "$out\stubs", "$out\dex", "$out\aapt2_bin" | Out-Null

$androidJar = Join-Path $ToolsDir "android.jar"
$r8Jar = Join-Path $ToolsDir "r8.jar"
$apksigJar = Join-Path $ToolsDir "apksig.jar"
$aapt2Exe = Join-Path $out "aapt2_bin\aapt2.exe"

Add-Type -AssemblyName System.IO.Compression.FileSystem
if (-not (Test-Path $aapt2Exe)) {
    [System.IO.Compression.ZipFile]::ExtractToDirectory((Join-Path $ToolsDir "aapt2.jar"), "$out\aapt2_bin")
}

Write-Host "[1/6] Compiling resources with aapt2..."
& $aapt2Exe compile --dir (Join-Path $proj "res") -o "$out\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/6] Linking resources & generating R.java..."
& $aapt2Exe link -I $androidJar --manifest (Join-Path $proj "AndroidManifest.xml") --java "$out\gen" -o "$out\unsigned.apk" "$out\res.zip" --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/6] Compiling @hide compileOnly stubs (javac 8)..."
$stubFiles = Get-ChildItem -Recurse -Filter "*.java" (Join-Path $proj "stubs") | Select-Object -ExpandProperty FullName
& $JavaExe com.sun.tools.javac.Main -encoding UTF-8 -source 1.8 -target 1.8 -bootclasspath $androidJar -d "$out\stubs" $stubFiles
if ($LASTEXITCODE -ne 0) { throw "stub javac failed" }

Write-Host "[4/6] Compiling Java sources (javac 8)..."
$srcFiles = @()
$srcFiles += Get-ChildItem -Recurse -Filter "*.java" (Join-Path $proj "src") | Select-Object -ExpandProperty FullName
$srcFiles += Get-ChildItem -Recurse -Filter "*.java" "$out\gen" | Select-Object -ExpandProperty FullName
& $JavaExe com.sun.tools.javac.Main -encoding UTF-8 -source 1.8 -target 1.8 -cp "$androidJar;$out\stubs" -d "$out\classes" $srcFiles
if ($LASTEXITCODE -ne 0) { throw "src javac failed" }

Write-Host "[5/6] Dexing with R8/D8..."
$classFiles = Get-ChildItem -Recurse -Filter "*.class" "$out\classes" | Select-Object -ExpandProperty FullName
& $JavaExe -cp $r8Jar com.android.tools.r8.D8 --min-api 31 --lib $androidJar --classpath "$out\stubs" --output "$out\dex" $classFiles
if ($LASTEXITCODE -ne 0) { throw "D8 failed" }

Write-Host "[6/6] Adding classes.dex, 4-byte aligning, and v1/v2/v3 signing..."
$pyScript = @'
import sys, zipfile, struct, os
in_apk, dex_path, out_apk = sys.argv[1], sys.argv[2], sys.argv[3]
# Rebuild APK with uncompressed resources.arsc aligned to 4-byte boundary
with zipfile.ZipFile(in_apk, 'r') as zin:
    items = [(info, zin.read(info.filename)) for info in zin.infolist()]
with open(dex_path, 'rb') as f:
    items.append((None, f.read()))

with zipfile.ZipFile(out_apk, 'w') as zout:
    for info, data in items:
        if info is None:
            zi = zipfile.ZipInfo("classes.dex")
            zi.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi, data)
            continue
        zi = zipfile.ZipInfo(info.filename)
        if info.filename == "resources.arsc":
            zi.compress_type = zipfile.ZIP_STORED
            # Compute data offset after local file header (30 + len(name) + len(extra))
            cur = zout.fp.tell()
            name_len = len(zi.filename.encode('utf-8'))
            data_off = cur + 30 + name_len
            pad = (4 - (data_off % 4)) % 4
            zi.extra = b'\x00' * pad
        else:
            zi.compress_type = info.compress_type
        zout.writestr(zi, data)
print("Aligned OK:", out_apk)
'@
$pyFile = Join-Path $out "align.py"
Set-Content -Path $pyFile -Value $pyScript -Encoding UTF8
python $pyFile "$out\unsigned.apk" "$out\dex\classes.dex" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "align.py failed" }

if (-not $Keystore) {
    $Keystore = Join-Path $proj "debug.keystore"
}
$keystore = $Keystore
if (-not (Test-Path $keystore)) {
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $keystore) | Out-Null
    & $KeytoolExe -genkeypair -keystore $keystore -storepass android -alias qingestures -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=QinGestures,O=Local,C=US"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

$signJava = Join-Path $ToolsDir "SignApk.java"
& $JavaExe -cp $apksigJar com.sun.tools.javac.Main -source 1.8 -target 1.8 -d "$out\stubs" $signJava
if ($LASTEXITCODE -ne 0) { throw "SignApk javac failed" }

$finalApk = Join-Path $out "qin_gestures.apk"
& $JavaExe -cp "$apksigJar;$out\stubs" SignApk $keystore android qingestures "$out\aligned.apk" $finalApk
if ($LASTEXITCODE -ne 0) { throw "SignApk failed" }

Get-Item $finalApk | Select-Object FullName,@{N='KB';E={[math]::Round($_.Length/1KB,1)}}
