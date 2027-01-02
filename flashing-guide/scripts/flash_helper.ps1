<#
.SYNOPSIS
    Safe, interactive helper for flashing DumberOS 31 to a Duoqin F22 Pro in fastbootd.
.DESCRIPTION
    Verifies fastbootd connection, active A/B slot, bootloader unlock state,
    disables vbmeta verification, wipes userdata/metadata, flashes system_<slot>,
    and optionally reboots. Prompts for confirmation before destructive operations.
.EXAMPLE
    .\flash_helper.ps1 -SystemImage .\dumber_os-20261215-vanilla31-signed.img -VbmetaBackup .\stock_backup\vbmeta_a.bin
#>

param(
    [Parameter(Mandatory = $true)]
    [string]$SystemImage,

    [Parameter(Mandatory = $true)]
    [string]$VbmetaBackup
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $SystemImage)) {
    Write-Error "System image not found: $SystemImage"
}
if ($SystemImage.EndsWith(".gz")) {
    Write-Error "You passed a compressed .img.gz file! Extract it with 7-Zip to a raw .img first."
}
if (-not (Test-Path $VbmetaBackup)) {
    Write-Error "vbmeta backup not found: $VbmetaBackup"
}

$imgSizeGB = (Get-Item $SystemImage).Length / 1GB
if ($imgSizeGB -lt 1.0) {
    Write-Warning ("System image is unexpectedly small ({0:N2} GB). Double-check it was extracted properly." -f $imgSizeGB)
}

Write-Host "`n=== Step 1: Checking fastbootd connection ===" -ForegroundColor Cyan
$devices = fastboot devices
if (-not $devices) {
    Write-Error "No fastboot device detected. Ensure phone is in fastbootd and Google USB Driver (android_winusb.inf) is installed."
}
Write-Host $devices

$userspace = (fastboot getvar is-userspace 2>&1 | Out-String)
$slotOut   = (fastboot getvar current-slot 2>&1 | Out-String)
$unlockOut = (fastboot getvar unlocked 2>&1 | Out-String)

Write-Host $userspace.Trim()
Write-Host $slotOut.Trim()
Write-Host $unlockOut.Trim()

if ($userspace -notmatch "is-userspace:\s*yes") {
    Write-Error "Device is NOT in userspace fastbootd! Run 'fastboot reboot fastboot' or use the misc boot-fastboot method first."
}
if ($unlockOut -notmatch "unlocked:\s*yes") {
    Write-Error "Bootloader is NOT unlocked! Unlock via 'python mtk.py da seccfg unlock' before flashing."
}

$slot = "a"
if ($slotOut -match "current-slot:\s*([ab])") {
    $slot = $Matches[1]
}
Write-Host "`nDetected active slot: $slot -> targeting vbmeta_$slot and system_$slot" -ForegroundColor Green

$confirm = Read-Host "`nWARNING: This will ERASE userdata/metadata and flash '$SystemImage' to system_$slot. Type YES to continue"
if ($confirm -ne "YES") {
    Write-Host "Aborted by user. No changes were made." -ForegroundColor Yellow
    exit 0
}

Write-Host "`n=== Step 2: Disabling Verified Boot (vbmeta_$slot) ===" -ForegroundColor Cyan
fastboot --disable-verity --disable-verification flash "vbmeta_$slot" $VbmetaBackup

Write-Host "`n=== Step 3: Erasing userdata and metadata ===" -ForegroundColor Cyan
fastboot erase userdata
fastboot erase metadata

Write-Host "`n=== Step 4: Flashing DumberOS to system_$slot ===" -ForegroundColor Cyan
fastboot flash "system_$slot" $SystemImage

$rebootNow = Read-Host "`nFlash complete! Reboot into DumberOS now? (Y/N)"
if ($rebootNow -match "^[Yy]") {
    fastboot reboot
    Write-Host "Rebooting! Unplug USB at the DuoQin logo and allow 5-10 minutes for first boot." -ForegroundColor Green
}
