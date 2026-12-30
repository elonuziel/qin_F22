<#
.SYNOPSIS
  Offline compatibility check for a DumberOS GSI .img or .img.gz against
  this repo's Magisk modules (baseline: 20261215 vanilla31, Android 14 / API 34).

.DESCRIPTION
  Uses 7-Zip to inspect the Android ext4 image without flashing or unpacking
  the entire image permanently. Compares key files and SHA-256 hashes, then
  prints a simple per-module verdict:
    - los_dialer_messaging (HIGH risk if libaudiopolicymanagerdefault.so changed)
    - power_lock_in_call   (HIGH risk if services.jar changed)
    - bpf_netmaps_fix      (com.android.tethering.capex; auto-skips on SHA mismatch, re-verify after update)
    - enable_doze          (overlay & fallback bpf_doze_allow checks)
    - qin_gestures         (SystemUI.apk check)
    - hide_broken_sensors  (/vendor only; unaffected by GSI updates)

  Exit codes:
    0 = All baseline checks match
    1 = Warnings only (review / re-check after updating)
    2 = Critical mismatch (disable affected module before updating)

.EXAMPLE
  .\scripts\check-gsi-compat.ps1 -ImagePath "C:\path\to\dumber_os-new.img"
  .\scripts\check-gsi-compat.ps1 -ImagePath "C:\path\to\dumber_os-new.img.gz"
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$ImagePath,
    [string]$SevenZip = ""
)
$ErrorActionPreference = "Stop"

# Baseline from dumber_os-20261215-vanilla31-signed.img (Android 14 / API 34)
$BaselineName = "dumber_os-20261215-vanilla31"
$BaselineSdk  = "34"
$Baseline = [ordered]@{
    "system/lib64/libaudiopolicymanagerdefault.so" = @{
        Sha256   = "102b690192160dd8a6995979a1a4b38c7dd867be6d013ac5ad5c7a1be4e107ab"
        Module   = "los_dialer_messaging"
        Critical = $true
        Note     = "Patched .so is mounted blindly at boot; mismatch can crash audioserver or bootloop."
    }
    "system/framework/services.jar" = @{
        Sha256   = "900706d4c743cf3f8f5116280d0077eb22eb92c96b61f21f7a88dbe5d02a2bbc"
        Module   = "power_lock_in_call"
        Critical = $true
        Note     = "Patched services.jar replaces stock framework JAR with OAT whiteouts; mismatch can bootloop. Disable before updating, then re-verify PhoneWindowManager.interceptPowerKeyDown() and key_power_button_action=0."
    }
    "system/product/priv-app/Dialer/Dialer.apk" = @{
        Sha256   = "908e5a3d6056908da53a2ff012b2df74131bc412db497d361f6e86a696d1b95b"
        Module   = "los_dialer_messaging"
        Critical = $false
        Note     = "Stock Dialer changed; verify .replace marker still hides stale oat/ files."
    }
    "system/product/app/messaging/messaging.apk" = @{
        Sha256   = "e7edb3190e6d849b9451ad4493582934fb6fff3276402ed45118ee7ab95cfd37"
        Module   = "los_dialer_messaging"
        Critical = $false
        Note     = "Stock Messaging changed; verify .replace marker still hides stale oat/ files."
    }
    "system/product/overlay/TrebleDisableAutoPowerModes.apk" = @{
        Sha256   = "6888c0153a0a2bc285d6ed94951722cd4ab568805142de23001b066829bcf3a5"
        Module   = "enable_doze"
        Critical = $false
        Note     = "Doze-disabling overlay changed or removed; check if DumberOS changed Doze handling."
    }
    "system/apex/com.android.tethering.capex" = @{
        Sha256   = "48c425b39a15c70c528f7bb8ea0df38cc69e7de78cac3b07be3265a7949846f6"
        Module   = "bpf_netmaps_fix"
        Critical = $false
        Note     = "Tethering/BPF apex changed. bpf_netmaps_fix v2.0 auto-skips on SHA mismatch and enable_doze falls back to bpf_doze_allow. Re-verify service-connectivity.jar (adb3e23e...) and libnetworkstats.so (a978bddc...) and check if the 4.19.191 ARRAY index>=1 EINVAL bug still exists."
    }
    "system/system_ext/priv-app/SystemUI/SystemUI.apk" = @{
        Sha256   = "c01848b5af603a7ff5f54c31266386ed2fba480373aa2001bd686befda911e0c"
        Module   = "qin_gestures"
        Critical = $false
        Note     = "SystemUI changed; check navbar/edge-back gesture behavior after update."
    }
}

function Find-SevenZip([string]$Explicit) {
    if ($Explicit) {
        if (-not (Test-Path -LiteralPath $Explicit)) { throw "7-Zip not found at: $Explicit" }
        return $Explicit
    }
    $cmd = Get-Command "7z" -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($candidate in @(
        "C:\Program Files\7-Zip\7z.exe",
        "C:\Program Files (x86)\7-Zip\7z.exe"
    )) {
        if (Test-Path -LiteralPath $candidate) { return $candidate }
    }
    throw "7-Zip (7z.exe) not found. Install 7-Zip or pass -SevenZip <path>."
}

function Get-Prop([string]$FilePath, [string]$Key) {
    $escaped = [regex]::Escape($Key)
    $match = Select-String -LiteralPath $FilePath -Pattern "^$escaped=(.*)$" | Select-Object -First 1
    if ($match) { return $match.Matches[0].Groups[1].Value.Trim() }
    return ""
}

if (-not (Test-Path -LiteralPath $ImagePath)) {
    throw "Image file not found: $ImagePath"
}
$resolvedImg = (Resolve-Path -LiteralPath $ImagePath).Path
$7z = Find-SevenZip $SevenZip

$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("gsi_check_" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

try {
    $workImg = $resolvedImg
    if ($resolvedImg.ToLower().EndsWith(".gz")) {
        Write-Host "Decompressing .gz to temp folder (this may take a moment)..." -ForegroundColor Cyan
        $gzOut = Join-Path $tmpDir "unpacked"
        New-Item -ItemType Directory -Path $gzOut | Out-Null
        $null = & $7z x -y "-o$gzOut" $resolvedImg
        if ($LASTEXITCODE -gt 1) { throw "7-Zip failed to decompress $resolvedImg (exit $LASTEXITCODE)." }
        $inner = Get-ChildItem -LiteralPath $gzOut -File | Select-Object -First 1
        if (-not $inner) { throw "No file found inside gzip archive: $resolvedImg" }
        $workImg = $inner.FullName
    }

    $extDir = Join-Path $tmpDir "files"
    New-Item -ItemType Directory -Path $extDir | Out-Null

    $targets = @(
        "system/build.prop",
        "system/lib64/libaudiopolicymanagerdefault.so",
        "system/framework/services.jar",
        "system/product/priv-app/Dialer/Dialer.apk",
        "system/product/app/messaging/messaging.apk",
        "system/product/overlay/TrebleDisableAutoPowerModes.apk",
        "system/apex/com.android.tethering*",
        "system/system_ext/priv-app/SystemUI/SystemUI.apk"
    )

    Write-Host "Inspecting: $resolvedImg"
    Write-Host "Baseline  : $BaselineName (Android 14 / API $BaselineSdk)"
    Write-Host ""

    $null = & $7z x -y "-o$extDir" $workImg @targets 2>&1
    if ($LASTEXITCODE -gt 1) {
        throw "7-Zip failed to read $workImg as an ext4 image (exit $LASTEXITCODE). If it is an Android sparse image, convert it with simg2img first."
    }

    $hasCritical = $false
    $hasWarning  = $false
    $modStatus = [ordered]@{
        "los_dialer_messaging" = "OK"
        "power_lock_in_call"   = "OK"
        "bpf_netmaps_fix"      = "OK"
        "enable_doze"          = "OK"
        "qin_gestures"         = "OK"
        "hide_broken_sensors"  = "OK (vendor-only; GSI update does not touch /vendor)"
    }

    # 1. Build info
    $buildProp = Join-Path $extDir "system\build.prop"
    Write-Host "=== Build Info ===" -ForegroundColor White
    if (Test-Path -LiteralPath $buildProp) {
        $sdk     = Get-Prop $buildProp "ro.build.version.sdk"
        $release = Get-Prop $buildProp "ro.build.version.release"
        $display = Get-Prop $buildProp "ro.build.display.id"
        $date    = Get-Prop $buildProp "ro.build.date"
        Write-Host "  Display ID : $display"
        Write-Host "  Build Date : $date"
        Write-Host "  Android/SDK: $release (API $sdk)"
        if ($sdk -ne $BaselineSdk) {
            Write-Host "  [CRITICAL] API changed ($BaselineSdk -> $sdk)! Re-verify all modules before flashing." -ForegroundColor Red
            $hasCritical = $true
            $modStatus["los_dialer_messaging"] = "DISABLE BEFORE UPDATE (API mismatch)"
            $modStatus["power_lock_in_call"]   = "DISABLE BEFORE UPDATE (API mismatch)"
            $modStatus["bpf_netmaps_fix"]      = "DISABLE BEFORE UPDATE (API mismatch)"
            $modStatus["enable_doze"]          = "CHECK AFTER UPDATE (API mismatch)"
            $modStatus["qin_gestures"]         = "CHECK AFTER UPDATE (API mismatch)"
        }
    } else {
        Write-Host "  [WARN] system/build.prop not found in image." -ForegroundColor Yellow
        $hasWarning = $true
    }

    # 2. File hash checks
    Write-Host ""
    Write-Host "=== File Checks ===" -ForegroundColor White
    foreach ($relPath in $Baseline.Keys) {
        $spec = $Baseline[$relPath]
        $fullPath = Join-Path $extDir ($relPath -replace '/', '\')
        $actualRel = $relPath

        # Handle .capex <-> .apex rename gracefully
        if (-not (Test-Path -LiteralPath $fullPath) -and $relPath -eq "system/apex/com.android.tethering.capex") {
            $alt = Get-ChildItem -LiteralPath (Join-Path $extDir "system\apex") -Filter "com.android.tethering*" -File -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($alt) {
                $fullPath = $alt.FullName
                $actualRel = "system/apex/" + $alt.Name
            }
        }

        if (-not (Test-Path -LiteralPath $fullPath)) {
            if ($spec.Critical) {
                Write-Host "  [CRITICAL] MISSING: $relPath" -ForegroundColor Red
                $hasCritical = $true
                $modStatus[$spec.Module] = "DISABLE BEFORE UPDATE"
            } else {
                Write-Host "  [WARN]     MISSING: $relPath" -ForegroundColor Yellow
                $hasWarning = $true
                if ($modStatus[$spec.Module] -eq "OK") {
                    $modStatus[$spec.Module] = "CHECK AFTER UPDATE"
                }
            }
            Write-Host "             -> $($spec.Note)"
            continue
        }

        $actualSha = (Get-FileHash -Algorithm SHA256 -LiteralPath $fullPath).Hash.ToLower()
        $shortNew = $actualSha.Substring(0, 12)
        $shortOld = $spec.Sha256.Substring(0, 12)

        if ($actualSha -eq $spec.Sha256) {
            Write-Host "  [OK]       $actualRel ($shortNew)" -ForegroundColor Green
        } elseif ($spec.Critical) {
            Write-Host "  [CRITICAL] CHANGED: $actualRel ($shortOld -> $shortNew)" -ForegroundColor Red
            Write-Host "             -> $($spec.Note)"
            $hasCritical = $true
            $modStatus[$spec.Module] = "DISABLE BEFORE UPDATE"
        } else {
            Write-Host "  [WARN]     CHANGED: $actualRel ($shortOld -> $shortNew)" -ForegroundColor Yellow
            Write-Host "             -> $($spec.Note)"
            $hasWarning = $true
            if ($modStatus[$spec.Module] -eq "OK") {
                $modStatus[$spec.Module] = "CHECK AFTER UPDATE"
            }
        }
    }

    # 3. Module verdict summary
    Write-Host ""
    Write-Host "=== Module Verdicts ===" -ForegroundColor White
    foreach ($mod in $modStatus.Keys) {
        $v = $modStatus[$mod]
        $color = "Green"
        if ($v -like "DISABLE*") { $color = "Red" }
        elseif ($v -like "CHECK*") { $color = "Yellow" }
        Write-Host ("  {0,-22}: {1}" -f $mod, $v) -ForegroundColor $color
    }

    Write-Host ""
    if ($hasCritical) {
        Write-Host "Result: CRITICAL changes detected. Disable flagged module(s) before updating." -ForegroundColor Red
        exit 2
    } elseif ($hasWarning) {
        Write-Host "Result: Safe to flash, with post-update checks flagged above." -ForegroundColor Yellow
        exit 1
    } else {
        Write-Host "Result: ALL BASELINE CHECKS MATCH." -ForegroundColor Green
        exit 0
    }
} finally {
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
}
