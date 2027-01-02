# Duoqin F22 Pro — DumberOS Installation Guide & Toolkit (Windows)

[![Device](https://img.shields.io/badge/Device-Duoqin%20F22%20Pro%20(MT6768%2FMT6769)-blue.svg)](#compatibility--warnings)
[![ROM](https://img.shields.io/badge/DumberOS-Build%2031%20(vanilla31%20%7C%20gapps31)-brightgreen.svg)](#phase-0-prerequisites--downloads)
[![Host OS](https://img.shields.io/badge/Host-Windows%2010%20%2F%2011-0078D6.svg)](#phase-1-fix-windows-usb--python-pitfalls)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

A complete, battle-tested guide and toolkit for backing up a **Duoqin F22 Pro** and flashing **DumberOS (`31`)** on **Windows 10/11**.

This workflow specifically solves the roadblocks common on pre-modded / seller-rooted F22 Pro units—including blocked Developer Options, unresponsive hardware Fastboot key combinations, Microsoft Store Python USB dropouts, missing BROM DRAM preloaders, and `fastbootd` A/B slot errors.

---

## Table of Contents

- [Compatibility & Warnings](#compatibility--warnings)
- [Workflow Overview](#workflow-overview)
- [Repository Structure](#repository-structure)
- [Phase 0: Prerequisites & Downloads](#phase-0-prerequisites--downloads)
- [Phase 1: Fix Windows USB & Python Pitfalls](#phase-1-fix-windows-usb--python-pitfalls)
- [Phase 2: Verify BROM Mode & Preloader](#phase-2-verify-brom-mode--preloader)
- [Phase 3: Full Stock ROM Backup](#phase-3-full-stock-rom-backup)
- [Phase 4: Boot into `fastbootd` via BROM](#phase-4-boot-into-fastbootd-via-brom)
- [Phase 5: Install Windows Fastboot Driver](#phase-5-install-windows-fastboot-driver)
- [Phase 6: Flash DumberOS (`31`)](#phase-6-flash-dumberos-31)
- [Phase 7: Post-Install Setup](#phase-7-post-install-setup)
- [Troubleshooting & Recovery](#troubleshooting--recovery)
- [License & Notices](#license--notices)

---

## Compatibility & Warnings

> [!WARNING]
> - **Duoqin F22 Pro ONLY:** Requires the **F22 Pro** (`MT6768 / MT6769` Helio G85, with cameras). The camera-less non-Pro F22 (`MT6761`) is **not compatible** with DumberOS.
> - **Use Build `31` Only:** Download a `vanilla31` or `gapps31` release. **Never** flash `30` builds (those are for the F21 Pro).
> - **Full Data Wipe:** Installing DumberOS requires erasing `userdata` and `metadata`. Back up your personal files first.
> - **Never Flash `super`:** Always flash the extracted DumberOS `.img` to **`system_a`** (or your active `system` slot) inside **`fastbootd`**.
> - **Keep Backups Private:** `nvram.bin`, `nvdata.bin`, and `proinfo.bin` contain your phone's unique IMEI and RF calibration data. Never share or commit `stock_backup/`.

---

## Workflow Overview

```mermaid
flowchart TD
    A[Phase 0: Prerequisites<br/>Standard Python, UsbDk, MTKClient, Platform Tools, Google USB Driver, 7-Zip] --> B[Phase 1: Stabilize Windows USB<br/>Remove Store Python alias, verify UsbDk, Admin PowerShell + USB 2.0]
    B --> C[Phase 2: BROM + Preloader Check<br/>Vol Up + Vol Down + F22 Pro Preloader -> printgpt]
    C --> D[Phase 3: Full Stock Backup ~10 GB<br/>192 MB USB stability test -> Dump 45 partitions skipping userdata]
    D --> E[Phase 4: Force fastbootd<br/>Try buttons OR write boot-fastboot to misc via BROM]
    E --> F[Phase 5: Windows fastbootd Driver<br/>Extract Google USB Driver -> Assign android_winusb.inf]
    F --> G[Phase 6: Flash DumberOS 31<br/>Verify unlocked & vbmeta_a -> Erase userdata/metadata -> Flash system_a -> Reboot]
    G --> H[Phase 7: Post-Install<br/>USB Debugging, Hardware Test, microG / F-Droid / Aurora, Magisk, Android Auto]
```

```text
[1. Clean Windows Setup] -> [2. BROM + Preloader] -> [3. Full ~10 GB Stock Backup]
           |                                                       |
           v                                                       v
  (No Store Python,                                     (45 verified partitions,
   UsbDk + Admin PS)                                     0 empty files, IMEI safe)
                                                                   |
[6. Post-Install] <- [5. Flash DumberOS 31] <- [4. Force fastbootd via misc BCB]
  (ADB, microG,        (vbmeta_a disabled,       (Write "boot-fastboot" to misc,
   Magisk, AA)          erase userdata/meta,      install android_winusb.inf)
                        flash system_a)
```

---

## Repository Structure

```text
duoqin-f22-pro-dumberos-windows-guide/
├── README.md                          # Complete step-by-step installation guide
├── LICENSE                            # MIT License
├── THIRD_PARTY_NOTICES.md             # Third-party tools & OEM binary attributions
├── CONTRIBUTING.md                    # Contribution & privacy guidelines
├── .gitignore                         # Blocks stock_backup/, *.img, and IMEI dumps
├── preloader/
│   ├── preloader_agn_1244ro_mt6769s_mx6432.bin               # Verified F22 Pro MT6768/MT6769 preloader
│   ├── SHA256SUMS.txt                 # SHA-256 checksum for integrity verification
│   └── README.md                      # Preloader usage & safety notes
├── scripts/
│   ├── verify_backup.py               # Validates all 45 backup partitions & exact GPT byte sizes
│   ├── make_misc_flag.py              # Safely patches a copy of misc.bin (boot-fastboot / boot-recovery)
│   ├── check_vbmeta.py                # Inspects AVB0 flags in vbmeta_a.bin / vbmeta_b.bin
│   └── flash_helper.ps1               # Interactive PowerShell helper for slot-aware fastbootd flashing
└── docs/
    ├── TROUBLESHOOTING.md             # Fixes for every Windows/USB/BROM/fastbootd/More Apps error
    ├── POST_INSTALL.md                # microG, More Apps fix, Magisk vs KSU vs APatch, Android Auto
    └── PARTITION_REFERENCE.md         # Duoqin F22 Pro (64 GB) GPT layout & expected sizes
```

---

## Phase 0: Prerequisites & Downloads

Install or download these tools on your Windows 10/11 PC:

1. **Standard Python (64-bit)** from [python.org/downloads/windows](https://www.python.org/downloads/windows/) *(Python 3.12 recommended; 3.14 also tested)*
   - Check **"Add python.exe to PATH"** during setup.
   - **Do not use Microsoft Store Python** (see Phase 1).
2. **Git for Windows** — [git-scm.com](https://git-scm.com/download/win)
3. **UsbDk 64-bit Driver (`.msi`)** — [daynix/UsbDk Releases](https://github.com/daynix/UsbDk/releases) (**reboot Windows after installing**).
4. **MTKClient** — Clone inside this repository folder (`mtkclient/` is already ignored by `.gitignore`):
   ```powershell
   git clone https://github.com/bkerler/mtkclient.git
   ```
5. **Android Platform Tools (`adb` & `fastboot`)** — [developer.android.com/tools/releases/platform-tools](https://developer.android.com/tools/releases/platform-tools)
   - Extract to `C:\platform-tools` and add `C:\platform-tools` to your Windows `Path`.
6. **Google USB Driver (ZIP)** — [developer.android.com/studio/run/win-usb](https://developer.android.com/studio/run/win-usb)
   - **Extract the ZIP** to a plain folder such as `C:\usb_driver` (Device Manager cannot browse inside an unextracted `.zip`).
7. **7-Zip** — [7-zip.org](https://www.7-zip.org/) (needed to extract `.img.gz`).
8. **DumberOS `31` Image** — [miki151/dumberos_build Releases](https://github.com/miki151/dumberos_build/releases)
   - `dumber_os-YYYYMMDD-vanilla31-signed.img.gz` — De-Googled with microG.
   - `dumber_os-YYYYMMDD-gapps31-signed.img.gz` — Includes Google Play Services.
   - Right-click the `.img.gz` -> **7-Zip -> Extract Here** to get a raw `.img` (~2–3 GB) and place it inside `mtkclient\`. **Never simply rename `.img.gz` to `.img`.**

---

## Phase 1: Fix Windows USB & Python Pitfalls

> [!IMPORTANT]
> Most Windows MTKClient errors (`Trying fallback backend`, `Couldn't get device configuration`, `Access denied with default backend`, and `USBError(5) mid-packet` after ~70–90 MB) are caused by the sandboxed Microsoft Store Python intercepting `python`.

1. **Remove Microsoft Store Python aliases:**
   - Open **Settings -> Apps -> Installed apps** and uninstall any **Python** entry from the Microsoft Store.
   - Open **Settings -> Apps -> Advanced app settings -> App execution aliases** and toggle **OFF** `App Installer (python.exe)` and `App Installer (python3.exe)`.
2. **Open PowerShell as Administrator** (`Win + X` -> **Terminal (Admin)**) and verify Python and UsbDk:
   ```powershell
   where.exe python
   & "C:\Program Files\UsbDk Runtime Library\UsbDkController.exe" -n
   ```
   - The first line of `where.exe python` must point to `...\Programs\Python\Python3XX\python.exe` (not `Microsoft\WindowsApps\python.exe`).
   - `UsbDkController.exe -n` must list your PC's USB devices cleanly.
3. **Install MTKClient dependencies into standard Python:**
   ```powershell
   cd mtkclient
   python -m pip install -r requirements.txt
   ```
4. **Use a reliable USB-A to USB-C data cable** plugged directly into a **USB 2.0 port** (avoid hubs and finicky front-panel USB 3.0 ports).

---

## Phase 2: Verify BROM Mode & Preloader

> [!TIP]
> **Resetting out of BROM mode anytime:** If the phone remains on a black screen after an MTKClient run, unplug USB, hold the red **Power button for 10–15 seconds** until it vibrates and boots, then power it completely off again before the next BROM command.

1. Power the phone **completely off** (unplugged; wait 5 seconds until screen and keypad are dark).
2. In **Administrator PowerShell** inside `mtkclient\`, run the read-only partition table check using the preloader in this repo:
   ```powershell
   python mtk.py printgpt --preloader ..\preloader\preloader_agn_1244ro_mt6769s_mx6432.bin
   ```
3. When PowerShell prints `Waiting for PreLoader VCOM`, press and hold **Volume Up + Volume Down**, plug in the USB cable, and release both buttons as soon as text scrolls.
4. **Verify output:**
   - `CPU: MT6768/MT6769(Helio P65/G85 k68v1)` (confirms F22 Pro hardware)
   - `DRAM setup passed.` (no `Emi data NOT accepted`)
   - Full **GPT Table** prints (`misc`, `para`, `vbmeta_a`, `nvram`, `boot_a`, `super`, `userdata`, etc.).

---

## Phase 3: Full Stock ROM Backup

Ensure you have at least **12 GB** of free disk space. The full stock backup (skipping `userdata`) is **~9.5–10 GB**.

### 3.1. 192 MB USB Stability Test (Recommended)
Confirm your cable and driver sustain multi-hundred-MB bulk reads without `USBError(5)`:
```powershell
python mtk.py r nvdata,md1img_a stock_backup\nvdata.bin,stock_backup\md1img_a.bin --preloader ..\preloader\preloader_agn_1244ro_mt6769s_mx6432.bin
```
Both `nvdata.bin` (64 MB) and `md1img_a.bin` (128 MB) must complete at `100.0%` with zero read errors.

### 3.2. Dump All Stock Partitions (Skipping `userdata`)
Unplug, reset/power off the phone cleanly, then run:
```powershell
python mtk.py rl --skip userdata stock_backup --preloader ..\preloader\preloader_agn_1244ro_mt6769s_mx6432.bin
```
Connect with **Vol Up + Vol Down** and leave the phone untouched for **5–15 minutes**.

### 3.3. Verify Every Partition Against Exact GPT Sizes
```powershell
Copy-Item ..\preloader\preloader_agn_1244ro_mt6769s_mx6432.bin stock_backup\
python ..\scripts\verify_backup.py stock_backup
```
Confirm `[PASS] All 45 Duoqin F22 Pro partitions verified cleanly!`, including `super.bin` (`8,589,934,592` bytes) and all IMEI/security partitions (`nvram.bin`, `nvdata.bin`, `nvcfg.bin`, `protect1.bin`, `protect2.bin`, `proinfo.bin`, `seccfg.bin`).

Reboot out of BROM (`python mtk.py reset` or unplug + hold Power 10–15s) and copy `stock_backup\` to a second offline backup location.

---

## Phase 4: Boot into `fastbootd` via BROM

Because the F22 Pro uses dynamic partitions inside `super`, DumberOS must be flashed from **userspace `fastbootd`**.

- **Try standard methods first (optional):** `adb reboot fastboot` (if ADB works), or unplugged **Vol Up + Power** -> Boot Menu -> `[Fastboot Mode]` / `[Recovery Mode]` -> **Enter fastboot**.
- **Guaranteed BROM bypass (when buttons, Developer Options & `--metamode FASTBOOT` all fail):**
  On the F22 Pro, **`misc`** is the active Android Bootloader Control Block (`_a...BCAB` at offset `0x800`) and honors **`boot-fastboot`** directly into `fastbootd`:

1. **Generate `misc_fastbootd.bin` from your untouched backup** (patches only bytes `0..31`, preserving A/B slot metadata):
   ```powershell
   python ..\scripts\make_misc_flag.py --input stock_backup\misc.bin --mode fastbootd --output misc_fastbootd.bin
   ```
2. **Flash `misc_fastbootd.bin` via BROM (`Vol Up + Vol Down`):**
   ```powershell
   python mtk.py w misc misc_fastbootd.bin --preloader ..\preloader\preloader_agn_1244ro_mt6769s_mx6432.bin
   ```
3. **Boot directly into `fastbootd`:**
   - **Unplug the USB cable.**
   - Hold the red **Power button** just until the phone vibrates/lights up, then **release immediately**.
   - The screen displays a black background with **`fastbootd`** at the top.

*(Fallback: If your firmware ignores `boot-fastboot`, run `make_misc_flag.py` with `--mode recovery`, boot into Android Recovery, and choose **Enter fastboot**. Restore stock `misc` anytime with `python mtk.py w misc stock_backup\misc.bin --preloader ..\preloader\preloader_agn_1244ro_mt6769s_mx6432.bin`.)*

---

## Phase 5: Install Windows Fastboot Driver

Leave the phone plugged into your PC while sitting on the **`fastbootd`** screen:

1. Confirm the Google USB Driver ZIP is extracted (`C:\usb_driver\usb_driver\android_winusb.inf`).
2. Open **Device Manager** (`Win + X` -> **Device Manager**).
3. Under **Other devices**, right-click **Android** (yellow warning icon) -> **Update driver**.
4. Choose **Browse my computer for drivers** -> **Let me pick from a list** -> keep **Show All Devices** -> **Next**.
5. Click **Have Disk...** -> **Browse...** -> select **`android_winusb.inf`** -> **OK** -> choose **Android Bootloader Interface** -> **Next**.
   *(Alternative: Windows **Settings -> Windows Update -> Advanced options -> Optional updates -> Driver updates** -> install **Google, Inc. - Android Bootloader Interface**.)*
6. **Verify `fastbootd` connection and unlock status:**
   ```powershell
   fastboot devices
   fastboot getvar is-userspace
   fastboot getvar current-slot
   fastboot getvar unlocked
   ```
   Confirm `is-userspace: yes`, `unlocked: yes`, and note your active slot (`a` or `b`).

> [!NOTE]
> If `unlocked` reports `no`, power off the phone and unlock via BROM before returning to `fastbootd`:
> ```powershell
> python mtk.py da seccfg unlock --preloader ..\preloader\preloader_agn_1244ro_mt6769s_mx6432.bin
> ```

---

## Phase 6: Flash DumberOS (`31`)

> [!IMPORTANT]
> On the F22 Pro in `fastbootd`, targeting bare `vbmeta` or `system` can fail with `FAILED (remote: 'No such file or directory')`. Always specify the active slot explicitly (**`vbmeta_a`** and **`system_a`**, or `_b` if `current-slot` reported `b`).

### Option A: Automated Interactive Helper (Recommended)
```powershell
..\scripts\flash_helper.ps1 -SystemImage .\dumber_os-YYYYMMDD-vanilla31-signed.img -VbmetaBackup .\stock_backup\vbmeta_a.bin
```

### Option B: Manual Commands
1. **Check & disable Verified Boot (`vbmeta_a`):**
   ```powershell
   python ..\scripts\check_vbmeta.py stock_backup\vbmeta_a.bin
   fastboot --disable-verity --disable-verification flash vbmeta_a stock_backup\vbmeta_a.bin
   ```
   *(If `check_vbmeta.py` already shows `flags: 0x2` or `0x3`, Verified Boot is already disabled.)*
2. **Erase stock user data & metadata:**
   ```powershell
   fastboot erase userdata
   fastboot erase metadata
   ```
3. **Flash DumberOS to `system_a`:**
   ```powershell
   fastboot flash system_a dumber_os-YYYYMMDD-vanilla31-signed.img
   ```
   *(Seeing `Invalid sparse file format at header magic` is normal—`fastboot` automatically splits the raw image into sparse chunks `1/9 ... 9/9`. Wait ~2 minutes for `Finished`.)*
4. **Reboot into DumberOS:**
   ```powershell
   fastboot reboot
   ```
   Unplug USB once the DuoQin logo appears. If an **Orange State** warning pauses boot, wait 5 seconds (or tap Power once). **First boot takes 5–10 minutes.**

---

## Phase 7: Post-Install Setup

See **[`docs/POST_INSTALL.md`](docs/POST_INSTALL.md)** for full instructions covering:
- Enabling **Developer Options & USB Debugging** immediately (`adb reboot fastboot` works natively now)
- Testing SIM calls, SMS, 4G/VoLTE/APNs, Wi-Fi, Bluetooth, cameras, TT9, and Nokia-style keypad mappings
- Configuring **microG**, fixing/bypassing **More Apps** via **F-Droid** (`https://apps.dumbermini.com/repo`) & **Aurora Store**
- Managing root later (**Magisk** in `boot_a`, **APatch** compatibility, and why **KernelSU** doesn't easily fit Linux 4.19)
- Setting up **Android Auto** on `vanilla31` (with optional `aa-stubs`) and reliable driving alternatives

---

## Troubleshooting & Recovery

- **[`docs/TROUBLESHOOTING.md`](docs/TROUBLESHOOTING.md)** — Exact fixes for handshake loops, `USBError(5)` dropouts, `Emi data NOT accepted`, `0`-byte `preloader.bin`, missing `android_winusb.inf`, `vbmeta` slot errors, broken `More Apps`, and emergency BROM unbrick/restore.
- **[`docs/PARTITION_REFERENCE.md`](docs/PARTITION_REFERENCE.md)** — Complete 64 GB Duoqin F22 Pro GPT layout and exact byte sizes.

---

## License & Notices

- Documentation and helper scripts are licensed under the **[MIT License](LICENSE)**.
- Third-party software and OEM firmware attributions are listed in **[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)**.
