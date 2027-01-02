# Troubleshooting Guide (Windows + Duoqin F22 Pro)

Every error below was encountered and resolved on Windows 10/11 while backing up and flashing a Duoqin F22 Pro (`MT6768/MT6769`).

---

## 1. `Trying fallback backend` / `Couldn't get device configuration` / `Handshake failed`

**Symptoms:**
```text
DeviceClass - Trying fallback backend
DeviceClass - [LIB]: Couldn't get device configuration.
Port - Handshake failed after retries
Preloader - [LIB]: Status: Handshake failed, retrying...
```

**Root Causes & Fixes:**
1. **Phone stuck in silent BROM state:** Press `Ctrl+C`, unplug USB, hold red **Power for 10–15 seconds** until it vibrates/boots normally, then power it completely off again.
2. **Microsoft Store Python sandbox:** Run `where.exe python`. If it points to `Microsoft\WindowsApps\python.exe`, uninstall Store Python, turn off Python **App execution aliases** in Windows Settings, install standard 64-bit Python from `python.org` (checked "Add to PATH"), open **Administrator PowerShell**, and run `python -m pip install -r requirements.txt`.
3. **UsbDk not running:** Verify with `& "C:\Program Files\UsbDk Runtime Library\UsbDkController.exe" -n`. If missing, install the 64-bit UsbDk `.msi` and **reboot Windows**.
4. **USB 3.0 / bad port:** Switch to a direct **USB 2.0 port** and try a shorter data-rated USB-A to USB-C cable.

---

## 2. `USBError(5, 'Input/Output Error')` / `USB read failed mid-packet` after ~70–90 MB

**Symptoms:**
```text
DeviceClass - Access denied with default backend, connected via fallback backend.
...
DeviceClass - USBError(5, 'Input/Output Error')
DAXFlash - [LIB]: USB read failed mid-packet
DaHandler - [LIB]: Failed to dump partition md_udc / nvdata ...
```

**Root Cause:**
Running MTKClient under the sandboxed Microsoft Store Python or without Administrator privileges forces the unstable fallback USB backend, which drops sustained bulk transfers after ~70–90 MB.

**Fixes:**
1. Remove Store Python (`WindowsApps\python.exe`) and confirm standard Python is first in `where.exe python`.
2. Always run PowerShell **as Administrator**.
3. Delete any `0`-byte or partial `.bin` files before retrying:
   ```powershell
   Get-ChildItem stock_backup | Where-Object { $_.Length -eq 0 } | Remove-Item -Verbose
   ```
4. Verify stability with a 192 MB read test (`nvdata` + `md1img_a`) before dumping `super`:
   ```powershell
   python mtk.py r nvdata,md1img_a stock_backup\nvdata.bin,stock_backup\md1img_a.bin --preloader preloader_agn_1244ro_mt6769s_mx6432.bin
   ```
5. **Do not flash** until bulk USB transfers complete cleanly with zero mid-packet errors.

---

## 3. `Emi data NOT accepted` / `DRAM setup failed: unpack requires a buffer of 12 bytes`

**Symptoms:**
```text
DAXFlash - DRAM config needed for: 90014a4843473861
DAXFlash - No preloader given. Searching for preloader
DAXFlash - Emi data NOT accepted ...
DAXFlash - DRAM setup failed: unpack requires a buffer of 12 bytes. Use mtk.py with --preloader preloader.bin !
```

**Fix:**
Pass the verified F22 Pro preloader included in this repository on **every** BROM command:
```powershell
python mtk.py printgpt --preloader preloader\preloader_agn_1244ro_mt6769s_mx6432.bin
```

---

## 4. `dumppreloader` Finishes with `USBError(5)` and Creates a 0-Byte `preloader.bin`

**Fix:**
Check the file size (`Get-Item preloader.bin | Select Name, Length`). A valid preloader is ~200–500 KB (`310,816` bytes for this model). If it is `0` bytes, delete it and use `preloader\preloader_agn_1244ro_mt6769s_mx6432.bin` from this repo.

---

## 5. Cannot Enter Fastboot (`Vol Up`, `Power + Vol Up`, and `--metamode FASTBOOT` All Fail)

**Why:**
Pre-modded/seller-rooted F22 Pro units frequently disable Developer Options, ignore hardware boot menu combos, or drop the brief Preloader window before `--metamode FASTBOOT` completes.

**Fix:**
Use BROM mode (`Vol Up + Vol Down`) to write **`boot-fastboot`** into the first 32 bytes of **`misc`** (the F22 Pro's active Android Bootloader Control Block—`para` is unused on this firmware):
```powershell
python scripts\make_misc_flag.py --input stock_backup\misc.bin --mode fastbootd --output misc_fastbootd.bin
python mtk.py w misc misc_fastbootd.bin --preloader preloader\preloader_agn_1244ro_mt6769s_mx6432.bin
```
Unplug USB, hold red Power just until it vibrates/lights up, and release immediately.

- **Fallback if `boot-fastboot` is ignored:** Use `--mode recovery` to write `boot-recovery`, then open Android Recovery (hold Power + tap Vol Up if "No command" appears) and select **Enter fastboot**.
- **Undo / Clean up:** Flash your original backup back to `misc`:
  ```powershell
  python mtk.py w misc stock_backup\misc.bin --preloader preloader\preloader_agn_1244ro_mt6769s_mx6432.bin
  ```

---

## 6. `fastboot devices` Is Blank / Cannot Find `android_winusb.inf`

**Fixes:**
1. You must **extract** the Google USB Driver `.zip` first (`C:\usb_driver\usb_driver\android_winusb.inf`). Device Manager's **Have Disk** dialog cannot see inside `.zip` archives.
2. Assign **Android Bootloader Interface** to **Other devices -> Android** in Device Manager while the phone is sitting on the `fastbootd` screen.
3. **Alternative:** Windows **Settings -> Windows Update -> Advanced options -> Optional updates -> Driver updates** -> install **Google, Inc. - Android Bootloader Interface**.
4. Note: If you later return to `mtkclient` on Windows and UsbDk conflicts with the Android USB driver, temporarily uninstall the Android driver in Device Manager.

---

## 7. `Writing 'vbmeta' FAILED (remote: 'No such file or directory')`

**Cause:**
The F22 Pro uses A/B partitions (`vbmeta_a` / `vbmeta_b`, `system_a` / `system_b`). In `fastbootd`, bare `vbmeta` or `system` may fail if `fastboot` doesn't auto-append the active slot suffix.

**Fix:**
1. Check your active slot: `fastboot getvar current-slot` (usually `a`).
2. Always specify the slot explicitly:
   ```powershell
   fastboot --disable-verity --disable-verification flash vbmeta_a stock_backup\vbmeta_a.bin
   fastboot flash system_a dumber_os-YYYYMMDD-vanilla31-signed.img
   ```
3. You can also check if `vbmeta_a` was already disabled by the seller (`flags: 0x2` or `0x3`) using `python scripts\check_vbmeta.py stock_backup\vbmeta_a.bin`.

---

## 8. `Invalid sparse file format at header magic` During `fastboot flash system_a`

**Not an error!** Raw `.img` files (extracted from `.img.gz`) are non-sparse. Modern `fastboot` logs that informational line and automatically chunks and streams the image (`Sending sparse 'system_a' 1/9 ...`). As long as every chunk reports `OKAY` and ends with `Finished`, the flash succeeded.

---

## 9. `More Apps` Cannot Install Anything After Booting DumberOS

**Checklist (in order):**
1. **Date & Time:** Open **Settings -> System -> Date & time** and verify the year/date/time are correct (wrong clocks break HTTPS repo downloads).
2. **App Blocker:** Open **App Blocker** and ensure **Disable app installation** is OFF.
3. **Permissions & Cache:** Go to **Settings -> Apps -> See all apps -> More Apps** -> enable **Install unknown apps** -> **Storage & cache -> Clear storage & Clear cache** -> **Force stop** -> reopen More Apps and pull down to refresh.
4. **Signature Mismatch:** If only one specific app fails, uninstall any pre-existing copy of it first, then reinstall from More Apps.
5. **Bypass via F-Droid + Aurora Store:** Install [F-Droid](https://f-droid.org/) and [Aurora Store](https://aurorastore.org/) (via browser or `adb install`), then add the official DumberOS repo inside F-Droid:
   - **URL:** `https://apps.dumbermini.com/repo`
   - **SHA-256 Fingerprint:** `E2 A0 26 CA B6 83 3A BB F8 32 9D FC FC 9E A0 0E CF ED 01 15 16 1A 28 77 F5 D9 A7 50 12 FF 93 D4`

---

## 10. Emergency Restore to Stock ROM (Unbrick via BROM)

Because you created a complete `stock_backup/`, you can always recover via BROM (`Vol Up + Vol Down`):

1. **Restoring system/boot/vbmeta only (safest, leaves IMEI untouched):**
   ```powershell
   python mtk.py w misc,vbmeta_a,boot_a,vendor_boot_a,super stock_backup\misc.bin,stock_backup\vbmeta_a.bin,stock_backup\boot_a.bin,stock_backup\vendor_boot_a.bin,stock_backup\super.bin --preloader preloader\preloader_agn_1244ro_mt6769s_mx6432.bin
   ```
2. **Erase `userdata` and `metadata`** (either in `fastbootd` or via `python mtk.py e userdata,metadata --preloader ...`).
3. **Do NOT overwrite `nvram`, `nvdata`, `proinfo`, `protect1`, or `protect2`** unless they are actually corrupted.
