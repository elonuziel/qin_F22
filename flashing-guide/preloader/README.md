# Duoqin F22 Pro Verified Preloader

This folder contains the verified MediaTek preloader binary for the **Duoqin F22 Pro (MT6768 / MT6769, 64 GB eMMC)**:

- **Filename:** `preloader_agn_1244ro_mt6769s_mx6432.bin`
- **Size:** `310,816` bytes
- **SHA-256:** `2afa4215c336b725337dffb18f22e271f7675445cf2a921db32d5f00cd501aba`

## Why This File Is Needed

When connecting the F22 Pro in **BROM mode (`Vol Up + Vol Down`)**, the device's DRAM has not been initialized yet. MTKClient's built-in preloaders do not include the exact EMI/DRAM timing table for the F22 Pro's memory chip, causing:

```text
DAXFlash - Emi data NOT accepted ...
DAXFlash - DRAM setup failed: unpack requires a buffer of 12 bytes. Use mtk.py with --preloader preloader.bin !
```

Passing this file via `--preloader` loads the RAM timing table into temporary memory during BROM handshakes so MTKClient can read and write partitions reliably.

> **Safety Note:** Using `--preloader` with `printgpt`, `r`, `rl`, or `w` does **not** overwrite the preloader on your phone. It is only loaded into RAM for the active BROM session.

## Source & Attribution

- **Community Source:** [Mitmachim Top (מתמחים טופ) — Topic 60327 ("מדריך | תיקון F22 PRO מהארד בריק 64 גיגה")](https://mitmachim.top/topic/60327)
- This file is an unmodified OEM MediaTek preloader binary for the **64 GB Duoqin F22 Pro (`MT6768 / MT6769`)**.
- Users with **32 GB units** or different eMMC/DRAM hardware revisions who encounter `Emi data NOT accepted` should check the linked Mitmachim Top forum threads for a preloader matching their specific hardware variant.

## Verify Integrity (PowerShell)

```powershell
Get-FileHash preloader\preloader_agn_1244ro_mt6769s_mx6432.bin -Algorithm SHA256
```

Confirm the output hash matches `2afa4215c336b725337dffb18f22e271f7675445cf2a921db32d5f00cd501aba`.
