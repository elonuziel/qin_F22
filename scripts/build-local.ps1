<#
.SYNOPSIS
  Build and package Qin F22 Magisk modules locally with POSIX zip paths.

.DESCRIPTION
  Outputs flashable zips into _local_cloud_backup/releases/ (gitignored).
  - For qin_gestures: uses apps/qin_gestures/build.ps1 (if -JavaHome & -SdkRoot are passed),
    or reuses -QinGesturesApk / _local_cloud_backup/prebuilt/qin_gestures/QinGestures.apk.
  - For enable_doze: packages magisk_modules/enable_doze/ directly (no binaries needed).
  - For hide_broken_sensors: packages magisk_modules/hide_broken_sensors/ directly (patches
    the device's own sensors.mt6768.so in-place during install; no binaries redistributed).
  - For los_dialer_messaging: takes official LineageOS 21 Dialer.apk & messaging.apk plus
    stock (or pre-patched) libaudiopolicymanagerdefault.so, verifies SHA-256s, patches the .so
    using scripts/patch_audiopolicy.py, and zips the Magisk module.
#>
param(
    [ValidateSet("all", "gestures", "doze", "sensors", "dialer")]
    [string]$Target = "all",
    [string]$OutDir = "",
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$SdkRoot = $env:ANDROID_HOME,
    [string]$QinGesturesApk = "",
    [string]$DialerApk = "",
    [string]$MessagingApk = "",
    [string]$AudioPolicySo = ""
)
$ErrorActionPreference = "Stop"

$repo = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
if (-not $OutDir) {
    $OutDir = Join-Path $repo "_local_cloud_backup\releases"
}
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Get-ModuleVersion([string]$propPath) {
    $line = Select-String -LiteralPath $propPath -Pattern '^version=(.+)$' | Select-Object -First 1
    if (-not $line) { throw "Missing version= in $propPath" }
    return $line.Matches[0].Groups[1].Value.Trim()
}

function Zip-DirectoryPosix([string]$srcDir, [string]$zipPath) {
    $py = @'
import os, sys, zipfile
src_dir, zip_path = sys.argv[1], sys.argv[2]
if os.path.exists(zip_path):
    os.remove(zip_path)
with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
    for root, dirs, files in os.walk(src_dir):
        dirs.sort()
        files.sort()
        for name in files:
            full = os.path.join(root, name)
            rel = os.path.relpath(full, src_dir).replace(os.sep, "/")
            zi = zipfile.ZipInfo(rel)
            zi.compress_type = zipfile.ZIP_DEFLATED
            zi.create_system = 3  # Unix
            if rel.endswith(".sh") or rel.endswith("update-binary"):
                zi.external_attr = 0o100755 << 16
            else:
                zi.external_attr = 0o100644 << 16
            with open(full, "rb") as f:
                zf.writestr(zi, f.read())
print(f"Created {zip_path} ({os.path.getsize(zip_path):,} bytes)")
'@
    $pyFile = Join-Path ([System.IO.Path]::GetTempPath()) ("qin_f22_zip_" + [guid]::NewGuid().ToString("N") + ".py")
    Set-Content -LiteralPath $pyFile -Value $py -Encoding UTF8
    try {
        python $pyFile $srcDir $zipPath
        if ($LASTEXITCODE -ne 0) { throw "Failed to create zip: $zipPath" }
    } finally {
        Remove-Item -Force -LiteralPath $pyFile -ErrorAction SilentlyContinue
    }
}

function Assert-Sha256([string]$path, [string]$expected, [string]$label) {
    $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $path).Hash.ToLower()
    if ($actual -ne $expected.ToLower()) {
        throw "SHA-256 mismatch for $label ($path): got $actual, expected $expected"
    }
    Write-Host "  SHA-256 OK: $label"
}

$tmpRoot = Join-Path ([System.IO.Path]::GetTempPath()) ("qin_f22_pkg_" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $tmpRoot | Out-Null

try {
    if ($Target -in @("all", "gestures")) {
        Write-Host "`n=== Packaging qin_gestures ==="
        $modSrc = Join-Path $repo "magisk_modules\qin_gestures"
        $ver = Get-ModuleVersion (Join-Path $modSrc "module.prop")
        $stage = Join-Path $tmpRoot "qin_gestures"
        Copy-Item -Recurse -Path $modSrc -Destination $stage

        if (-not $QinGesturesApk) {
            if ($JavaHome -and $SdkRoot) {
                $keystore = Join-Path $repo "_local_cloud_backup\keys\debug.keystore"
                & (Join-Path $repo "apps\qin_gestures\build.ps1") -JavaHome $JavaHome -SdkRoot $SdkRoot -Keystore $keystore
                $QinGesturesApk = Join-Path $repo "apps\qin_gestures\build\qin_gestures.apk"
            } else {
                $fallback = Join-Path $repo "_local_cloud_backup\prebuilt\qin_gestures\QinGestures.apk"
                if (Test-Path -LiteralPath $fallback) {
                    Write-Host "  Using prebuilt APK from _local_cloud_backup (pass -JavaHome/-SdkRoot to rebuild)."
                    $QinGesturesApk = $fallback
                } else {
                    throw "No QinGestures.apk found. Pass -JavaHome and -SdkRoot (or -QinGesturesApk)."
                }
            }
        }

        $apkDst = Join-Path $stage "system\app\QinGestures\QinGestures.apk"
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $apkDst) | Out-Null
        Copy-Item -LiteralPath $QinGesturesApk -Destination $apkDst
        Zip-DirectoryPosix $stage (Join-Path $OutDir "qin_f22_gestures_rotate_edgeback_$ver.zip")
    }

    if ($Target -in @("all", "doze")) {
        Write-Host "`n=== Packaging enable_doze ==="
        $modSrc = Join-Path $repo "magisk_modules\enable_doze"
        $ver = Get-ModuleVersion (Join-Path $modSrc "module.prop")
        $stage = Join-Path $tmpRoot "enable_doze"
        Copy-Item -Recurse -Path $modSrc -Destination $stage
        Zip-DirectoryPosix $stage (Join-Path $OutDir "qin_f22_enable_doze_$ver.zip")
    }

    if ($Target -in @("all", "sensors")) {
        Write-Host "`n=== Packaging hide_broken_sensors ==="
        $modSrc = Join-Path $repo "magisk_modules\hide_broken_sensors"
        $ver = Get-ModuleVersion (Join-Path $modSrc "module.prop")
        $stage = Join-Path $tmpRoot "hide_broken_sensors"
        Copy-Item -Recurse -Path $modSrc -Destination $stage
        Zip-DirectoryPosix $stage (Join-Path $OutDir "qin_f22_hide_broken_sensors_$ver.zip")
    }

    if ($Target -in @("all", "dialer")) {
        Write-Host "`n=== Packaging los_dialer_messaging ==="
        $modSrc = Join-Path $repo "magisk_modules\los_dialer_messaging"
        $ver = Get-ModuleVersion (Join-Path $modSrc "module.prop")
        $stage = Join-Path $tmpRoot "los_dialer_messaging"
        Copy-Item -Recurse -Path $modSrc -Destination $stage

        if (-not $DialerApk) {
            $DialerApk = Join-Path $repo "_local_cloud_backup\prebuilt\los_dialer_messaging\Dialer.apk"
        }
        if (-not $MessagingApk) {
            $MessagingApk = Join-Path $repo "_local_cloud_backup\prebuilt\los_dialer_messaging\messaging.apk"
        }
        if (-not $AudioPolicySo) {
            $stockSo = Join-Path $repo "_local_cloud_backup\backups\dialer_messaging\libaudiopolicymanagerdefault.so.orig"
            $prebuiltSo = Join-Path $repo "_local_cloud_backup\prebuilt\los_dialer_messaging\libaudiopolicymanagerdefault.so"
            $AudioPolicySo = if (Test-Path -LiteralPath $stockSo) { $stockSo } else { $prebuiltSo }
        }

        Assert-Sha256 $DialerApk "44feb0546d210fef3a2545a44d0e73eca8618d10af4985ecece874aecf0c81e9" "LineageOS Dialer.apk"
        Assert-Sha256 $MessagingApk "6bb3af12af0a9412a518cfe261411dd346e6869e9dd0e2edcb9bf74ab9c4c7da" "LineageOS messaging.apk"

        New-Item -ItemType Directory -Force -Path (Join-Path $stage "system\product\priv-app\Dialer") | Out-Null
        New-Item -ItemType Directory -Force -Path (Join-Path $stage "system\product\app\messaging") | Out-Null
        Copy-Item -LiteralPath $DialerApk -Destination (Join-Path $stage "system\product\priv-app\Dialer\Dialer.apk")
        Copy-Item -LiteralPath $MessagingApk -Destination (Join-Path $stage "system\product\app\messaging\messaging.apk")

        $soDst = Join-Path $stage "system\lib64\libaudiopolicymanagerdefault.so"
        python (Join-Path $repo "scripts\patch_audiopolicy.py") $AudioPolicySo $soDst
        if ($LASTEXITCODE -ne 0) { throw "patch_audiopolicy.py failed" }

        Zip-DirectoryPosix $stage (Join-Path $OutDir "qin_f22_los_dialer_callrec_speaker_fix_$ver.zip")
    }
}
finally {
    if (Test-Path -LiteralPath $tmpRoot) {
        Remove-Item -Recurse -Force -LiteralPath $tmpRoot
    }
}
