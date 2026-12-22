<#
.SYNOPSIS
  Verify _local_cloud_backup/ against docs/backup-manifest.md.

.DESCRIPTION
  Checks that every file listed in docs/backup-manifest.md exists in -BackupDir
  with the expected byte size. Pass -CheckHash to also verify SHA-256 checksums
  (slower because super.bin is 8 GB).
#>
param(
    [string]$BackupDir = "",
    [string]$Manifest = "",
    [switch]$CheckHash
)
$ErrorActionPreference = "Stop"

$repo = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
if (-not $BackupDir) { $BackupDir = Join-Path $repo "_local_cloud_backup" }
if (-not $Manifest)  { $Manifest  = Join-Path $repo "docs\backup-manifest.md" }

if (-not (Test-Path -LiteralPath $Manifest))  { throw "Manifest not found: $Manifest" }
if (-not (Test-Path -LiteralPath $BackupDir)) { throw "Backup directory not found: $BackupDir" }

# Parse markdown table rows: | `relative/path` | bytes | `sha256` |
$rows = @()
foreach ($line in Get-Content -LiteralPath $Manifest) {
    if ($line -match '^\|\s*`([^`]+)`\s*\|\s*([0-9,]+)\s*\|\s*`([0-9a-fA-F]{64})`\s*\|') {
        $rows += [PSCustomObject]@{
            RelPath = $Matches[1]
            Bytes   = [int64]($Matches[2] -replace ',', '')
            Sha256  = $Matches[3].ToLower()
        }
    }
}

if ($rows.Count -eq 0) { throw "No manifest entries parsed from $Manifest" }
Write-Host "Checking $($rows.Count) files in $BackupDir (CheckHash=$CheckHash)..."

$missing = 0
$sizeBad = 0
$hashBad = 0

foreach ($row in $rows) {
    $full = Join-Path $BackupDir ($row.RelPath -replace '/', '\')
    if (-not (Test-Path -LiteralPath $full)) {
        Write-Host "  MISSING : $($row.RelPath)" -ForegroundColor Red
        $missing++
        continue
    }
    $item = Get-Item -LiteralPath $full -Force
    if ($item.Length -ne $row.Bytes) {
        Write-Host "  SIZE!=  : $($row.RelPath) (got $($item.Length), expected $($row.Bytes))" -ForegroundColor Yellow
        $sizeBad++
        continue
    }
    if ($CheckHash) {
        $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $full).Hash.ToLower()
        if ($actual -ne $row.Sha256) {
            Write-Host "  HASH!=  : $($row.RelPath)" -ForegroundColor Red
            $hashBad++
        }
    }
}

Write-Host ""
Write-Host "Summary: $($rows.Count) listed | missing=$missing | size_mismatch=$sizeBad | hash_mismatch=$hashBad"
if ($missing -gt 0 -or $sizeBad -gt 0 -or $hashBad -gt 0) {
    exit 1
}
Write-Host "ALL BACKUP FILES OK!" -ForegroundColor Green
