# Post-Install Setup Guide (DumberOS on Duoqin F22 Pro)

Once DumberOS finishes its first boot (5–10 minutes), work through this setup checklist before migrating your daily apps.

---

## 1. Enable Developer Options & USB Debugging Immediately

1. Go to **Settings -> About phone** -> tap **Build number** 7 times.
2. Go to **Settings -> System -> Developer options** -> enable **USB debugging**.
3. Connect to your PC and verify:
   ```powershell
   adb devices
   ```
Now you can enter `fastbootd` anytime with `adb reboot fastboot`—no BROM or `misc` workaround needed.

---

## 2. Core Hardware & Carrier Verification

Test these before putting your life on the device:
- Outgoing & incoming voice calls (earpiece volume + microphone clarity)
- SMS / MMS
- 4G mobile data & VoLTE (if data doesn't connect automatically, configure your carrier APN under **Settings -> Network & internet -> SIMs -> Access Point Names**)
- Wi-Fi & Hotspot
- Bluetooth audio
- Front and rear cameras

---

## 3. Keypad, TT9 & Small-Screen Ergonomics

- **Keypad Controls:** Open **Settings -> System -> Buttons** to customize DumberOS's Nokia-style mappings (Power -> Home/end call, Menu -> D-pad Quick Settings, D-pad volume, keypad backlight missed-call blink).
- **TT9 Keyboard:** Open **TT9** settings to download dictionaries for your languages and tune punctuation/key behavior.
- **Cramped App UIs:** Open **Recent apps** and tap **Zoom out screen** to temporarily boost DPI when buttons are clipped on the 3.5" display.
- **OTA Updates & Switching Builds:** Go to **Settings -> System -> Updates** for OTA updates—you can even switch between `vanilla` and `gapps` builds later without a PC.

---

## 4. microG, F-Droid & Aurora Store (`vanilla31`)

1. **microG Setup:**
   - Open **microG Settings -> Self-Check** and confirm signature spoofing and permissions are checked.
   - Enable **Google device registration** and **Cloud Messaging** if you rely on push notifications.
2. **App Sources:**
   - Use **More Apps** (or if it refuses to install, see `docs/TROUBLESHOOTING.md` Section 9).
   - Install **F-Droid** for open-source apps and TT9 updates. Add the official DumberOS repo inside F-Droid:
     - URL: `https://apps.dumbermini.com/repo`
     - Fingerprint: `E2 A0 26 CA B6 83 3A BB F8 32 9D FC FC 9E A0 0E CF ED 01 15 16 1A 28 77 F5 D9 A7 50 12 FF 93 D4`
   - Install **Aurora Store** for Play Store apps without signing into a full Google stack.

---

## 5. Root Options: Magisk vs. KernelSU vs. APatch

Because flashing DumberOS only overwrites `system_a`, your `boot_a` partition remains untouched.

### Option A: Magisk (Easiest)
- If your unit arrived pre-rooted with Magisk, the Magisk ramdisk patch is likely still sitting in `boot_a`.
- Download the official `Magisk-vXX.X.apk` from [topjohnwu/Magisk Releases](https://github.com/topjohnwu/Magisk/releases) and install it (`adb install Magisk-v*.apk`).
- Open **Magisk**:
  - **Want to keep root?** Tap **Install -> Direct Install (Recommended)** to replace any unknown seller build with the clean official release, reboot, then enable **Zygisk** + **Enforce DenyList** for banking apps.
  - **Want to remove root cleanly?** Tap **Uninstall Magisk -> Restore Images** and reboot (or flash an unmodified stock `boot.img` to `boot_a` via `fastboot`).

### Option B: KernelSU (Not Practical on F22 Pro)
- The F22 Pro runs a **non-GKI Linux 4.19 kernel**.
- KernelSU's easy LKM `boot.img` patching only supports GKI kernels (Linux 5.10+). Using KernelSU on 4.19 requires compiling kernel source code with manual patches, which is not readily available for this MediaTek device.

### Option C: APatch (Kernel-Space Root Alternative)
- **APatch** supports ARM64 kernels from **3.18 to 6.12** by patching a **clean, un-rooted stock `boot.img`** (not a Magisk-patched boot image), provided `CONFIG_KALLSYMS=y` is enabled.
- Check kernel compatibility over ADB:
  ```powershell
  adb shell "zcat /proc/config.gz | grep CONFIG_KALLSYMS"
  ```

---

## 6. Android Auto & Driving Alternatives

### Running Android Auto on `vanilla31`
1. Install **Android Auto** from **More Apps** (or F-Droid's DumberOS repo), along with its required companions (**Google**, **Google Maps**, and **Speech Recognition / TTS**).
2. *(Optional)* To allow F-Droid/sideloaded navigation apps (e.g., **Organic Maps**, **Vela Maps**): open **Android Auto settings** -> tap **Version** 10 times to unlock Developer Settings -> enable **Unknown sources**.
3. *(Optional — Keep Fully De-Googled with `aa-stubs`)*:
   - After initial setup, uninstall the three real Google companion apps and install lightweight dummy stubs from `github.com/rik-shaw/aa-stubs` (`Fake Maps`, `Fake Speech Services`, `Fake Gapp Search`).
   - Mark them to ignore updates in your store app, then reboot.
4. **F22 Pro Quirk:** Unlock the phone screen **before** plugging in the USB cable (or before a wireless AA dongle connects)—Android Auto often fails to handshake if the F22 Pro is locked.

### Reliable Alternatives
- **Spare old phone / Android head unit + F22 Pro Wi-Fi Hotspot:** Best large-screen maps & media experience with zero AA USB glitches.
- **Car Bluetooth + Voice-Guided Navigation:** Pair for audio/calls and run Waze, Vela Maps, or Organic Maps directly on a dash mount.
