# Flashing Baseline & Local Cloud Backups

This document explains how the local backup folder (`_local_cloud_backup/`) is organized and what is intentionally kept **out of GitHub**.

## Device & ROM Baseline

- **Device:** DUOQIN F22 Pro (`AGN_1244RO_MT6769S_MX6432`, `mt6768` / `mt6769`, `tdgsi_arm64_ab`)
- **Display:** `640×960` @ `320 dpi` (`320×480 dp`), font scale `1.28×`
- **ROM:** DumberOS (`dumberos_vanilla31-userdebug 14 AP2A.240905.003`, LineageOS `21.0-20261215-UNOFFICIAL-vanilla31`)
- **Root:** Magisk `31.1` (`31100`)
- **Tooling used:** [bkerler/mtkclient](https://github.com/bkerler/mtkclient) + UsbDk (`1.0.22 x64`)

## What lives in `_local_cloud_backup/` (gitignored — upload to private cloud)

Everything private, device-unique, third-party, or too large for GitHub was isolated here so you can back up one folder to your personal cloud drive:

| Folder | Contents | Why not in GitHub |
|---|---|---|
| `_local_cloud_backup/mtk_backup/stock_backup/` | Full MTK partition dump (`super.bin` ~8 GB, `boot`, `vendor_boot`, `md1img`, `nvram`, `nvdata`, `nvcfg`, `protect1/2`, `otp`, `proinfo`, `frp`, `seccfg`, `expdb`, `gpt`, etc.) | >100 MB limit + **device-unique IMEI / calibration / lock state** |
| `_local_cloud_backup/mtk_backup/` | `dumber_os-20261215-vanilla31-signed.img` (~2.1 GB), `preloader_*.bin`, `misc/para` fastboot bins, `.state`, `hwparam.json` | >100 MB limit + device-specific state |
| `_local_cloud_backup/installing_dumb/` | `dumber_os-20261215-vanilla31-signed.img.gz`, `dumber_os-20261215-gapps31-signed.img.gz`, `UsbDk_1.0.22_x64.msi` | ~2 GB third-party ROMs & driver installer |
| `_local_cloud_backup/backups/dialer_messaging/` | Stock DumberOS `Dialer.apk` & `messaging.apk`, `.orig` audio configs, `roles_before.txt`, and **`dialer_msg_data_bak.tar.gz`** | Stock binaries + **personal call/SMS app data** |
| `_local_cloud_backup/prebuilt/` | Downloaded LineageOS 21 APKs (`Dialer.apk`, `messaging.apk`), patched `libaudiopolicymanagerdefault.so`, built `QinGestures.apk` | Binaries rebuilt/packaged via scripts or CI |
| `_local_cloud_backup/releases/` | Previously built flashable zips (`gestures v1.0–v1.4`, `dialer v1.0–v1.1`) | Should be attached to **GitHub Releases**, not git history |
| `_local_cloud_backup/keys/` | `debug.keystore` used to sign local `QinGestures.apk` builds | Signing key (add to GitHub Secrets if you want CI to sign with the same key) |

> [!CAUTION]
> Never upload `stock_backup/`, `nvram.bin`, `nvdata.bin`, `proinfo.bin`, `otp.bin`, `dialer_msg_data_bak.tar.gz`, or `debug.keystore` to a public repo or public file host.

## Quick notes on `mtkclient`

- The upstream `mtkclient/` clone stays at the repo root (gitignored) so it stays usable without polluting git.
- To restore or re-dump partitions later, point `mtkclient` at `_local_cloud_backup/mtk_backup/stock_backup/`.
- Note: on this device/kernel (MT6769 kernel 4.19), **never** run `cat /proc/asound/card0/pcm*/sub0/status` during an active call — it hits a vendor NULL-pointer dereference in `mtk_afe_pcm_pointer`.
