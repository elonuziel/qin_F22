# Duoqin F22 Pro (64 GB, MT6768/MT6769) — GPT Partition Reference

Reference partition layout observed on the 64 GB Duoqin F22 Pro (`HCG8a4` eMMC, total disk size `0xe8f800000` / ~62.54 GB). Use this to sanity-check your `stock_backup/` dumps.

## Critical Partitions to Protect

| Category | Partitions | Purpose / Warning |
| :--- | :--- | :--- |
| **IMEI & Modem Calibration** | `nvram`, `nvdata`, `nvcfg`, `protect1`, `protect2`, `proinfo`, `md1img_a/b` | **NEVER share publicly. NEVER erase.** Losing these wipes IMEI and cellular connectivity. |
| **Bootloader & Verified Boot** | `seccfg`, `vbmeta_a/b`, `vbmeta_system_a/b`, `vbmeta_vendor_a/b`, `lk_a/b` | Controls bootloader lock state (`seccfg`) and AVB (`vbmeta`). |
| **Boot Control Block (BCB)** | `misc` (`para` unused on tested F22 Pro) | Offset `0x0`: boot command (`boot-fastboot`, `boot-recovery`). Offset `0x800`: A/B slot metadata (`_a...BCAB`). |
| **Kernel & Recovery** | `boot_a/b`, `vendor_boot_a/b`, `dtbo_a/b` | Holds kernel, ramdisk, `fastbootd`, and Magisk patches (if rooted). |
| **Dynamic System Container** | `super` (8,589,934,592 bytes / 8 GiB) | Contains logical dynamic partitions (`system_a`, `vendor_a`, `product_a`, etc.). Flash DumberOS to `system_a` in `fastbootd`, **never** directly to `super`. |
| **User Storage** | `userdata`, `metadata` | Skipped during backup (`--skip userdata`); erased in `fastbootd` before first DumberOS boot. |

## Expected Partition Sizes (`stock_backup/*.bin`)

| Partition | Hex Length | Exact Size (Bytes) | Human Size |
| :--- | :--- | ---: | :--- |
| `misc` | `0x80000` | 524,288 | 512 KB |
| `para` | `0x80000` | 524,288 | 512 KB |
| `expdb` | `0x1400000` | 20,971,520 | 20 MB |
| `frp` | `0x100000` | 1,048,576 | 1 MB |
| `vbmeta_a` / `vbmeta_b` | `0x800000` | 8,388,608 | 8 MB each |
| `vbmeta_system_a` / `_b` | `0x800000` | 8,388,608 | 8 MB each |
| `vbmeta_vendor_a` / `_b` | `0x800000` | 8,388,608 | 8 MB each |
| `md_udc` | `0x169a000` | 23,699,456 | ~22.6 MB |
| `metadata` | `0x2000000` | 33,554,432 | 32 MB |
| `nvcfg` | `0x2000000` | 33,554,432 | 32 MB |
| `nvdata` | `0x4000000` | 67,108,864 | 64 MB |
| `protect1` | `0x800000` | 8,388,608 | 8 MB |
| `protect2` | `0xb5e000` | 11,919,360 | ~11.4 MB |
| `seccfg` | `0x800000` | 8,388,608 | 8 MB |
| `md1img_a` / `_b` | `0x8000000` | 134,217,728 | 128 MB each |
| `spmfw_a` / `_b` | `0x100000` | 1,048,576 | 1 MB each |
| `scp_a` / `_b` | `0x600000` | 6,291,456 | 6 MB each |
| `sspm_a` / `_b` | `0x100000` | 1,048,576 | 1 MB each |
| `gz_a` / `_b` | `0x1000000` | 16,777,216 | 16 MB each |
| `lk_a` / `_b` | `0x200000` | 2,097,152 | 2 MB each |
| `boot_a` / `_b` | `0x2000000` | 33,554,432 | 32 MB each |
| `vendor_boot_a` / `_b` | `0x4000000` | 67,108,864 | 64 MB each |
| `dtbo_a` / `_b` | `0x800000` | 8,388,608 | 8 MB each |
| `tee_a` / `_b` | `0x600000` | 6,291,456 | 6 MB each |
| `sec1` | `0x200000` | 2,097,152 | 2 MB |
| `proinfo` | `0x300000` | 3,145,728 | 3 MB |
| `boot_para` | `0x1a00000` | 27,262,976 | 26 MB |
| `nvram` | `0x4000000` | 67,108,864 | 64 MB |
| `logo` | `0x900000` | 9,437,184 | 9 MB |
| `super` | `0x200000000` | 8,589,934,592 | 8 GB |
| `userdata` *(skipped)* | `0xc54cf8000` | 52,962,557,952 | ~49.3 GB |
| `otp` | `0x2b00000` | 45,088,768 | 43 MB |
| `flashinfo` | `0x1000000` | 16,777,216 | 16 MB |
