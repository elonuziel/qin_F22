#!/usr/bin/env python3
"""
Verify a Duoqin F22 Pro (64 GB, MT6768/MT6769) MTKClient stock_backup folder
against expected GPT partition sizes.
"""

import argparse
import pathlib
import sys


EXPECTED_SIZES = {
    "misc.bin": 0x80000,
    "para.bin": 0x80000,
    "expdb.bin": 0x1400000,
    "frp.bin": 0x100000,
    "vbmeta_a.bin": 0x800000,
    "vbmeta_system_a.bin": 0x800000,
    "vbmeta_vendor_a.bin": 0x800000,
    "vbmeta_b.bin": 0x800000,
    "vbmeta_system_b.bin": 0x800000,
    "vbmeta_vendor_b.bin": 0x800000,
    "md_udc.bin": 0x169a000,
    "metadata.bin": 0x2000000,
    "nvcfg.bin": 0x2000000,
    "nvdata.bin": 0x4000000,
    "protect1.bin": 0x800000,
    "protect2.bin": 0xb5e000,
    "seccfg.bin": 0x800000,
    "md1img_a.bin": 0x8000000,
    "spmfw_a.bin": 0x100000,
    "scp_a.bin": 0x600000,
    "sspm_a.bin": 0x100000,
    "gz_a.bin": 0x1000000,
    "lk_a.bin": 0x200000,
    "boot_a.bin": 0x2000000,
    "vendor_boot_a.bin": 0x4000000,
    "dtbo_a.bin": 0x800000,
    "tee_a.bin": 0x600000,
    "sec1.bin": 0x200000,
    "proinfo.bin": 0x300000,
    "boot_para.bin": 0x1a00000,
    "nvram.bin": 0x4000000,
    "logo.bin": 0x900000,
    "md1img_b.bin": 0x8000000,
    "spmfw_b.bin": 0x100000,
    "scp_b.bin": 0x600000,
    "sspm_b.bin": 0x100000,
    "gz_b.bin": 0x1000000,
    "lk_b.bin": 0x200000,
    "boot_b.bin": 0x2000000,
    "vendor_boot_b.bin": 0x4000000,
    "dtbo_b.bin": 0x800000,
    "tee_b.bin": 0x600000,
    "super.bin": 0x200000000,
    "otp.bin": 0x2b00000,
    "flashinfo.bin": 0x1000000,
}

CRITICAL_FILES = {
    "nvram.bin", "nvdata.bin", "nvcfg.bin", "protect1.bin", "protect2.bin",
    "proinfo.bin", "seccfg.bin", "boot_a.bin", "vbmeta_a.bin", "misc.bin", "super.bin"
}


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify Duoqin F22 Pro stock_backup directory.")
    parser.add_argument("backup_dir", help="Path to stock_backup directory")
    args = parser.parse_args()

    bdir = pathlib.Path(args.backup_dir)
    if not bdir.is_dir():
        print(f"ERROR: Directory not found: {bdir}", file=sys.stderr)
        return 1

    missing = []
    mismatched = []
    zero_byte = []
    total_bytes = 0

    for item in sorted(bdir.iterdir()):
        if item.is_file():
            sz = item.stat().st_size
            total_bytes += sz
            if sz == 0:
                zero_byte.append(item.name)

    for fname, expected in EXPECTED_SIZES.items():
        fpath = bdir / fname
        if not fpath.is_file():
            missing.append(fname)
        else:
            actual = fpath.stat().st_size
            if actual != expected:
                mismatched.append((fname, actual, expected))

    print(f"Backup directory : {bdir}")
    print(f"Total size       : {total_bytes / (1024 ** 3):.2f} GB ({total_bytes:,} bytes)")
    print(f"Partitions OK    : {len(EXPECTED_SIZES) - len(missing) - len(mismatched)}/{len(EXPECTED_SIZES)}")

    if zero_byte:
        print(f"\n[FAIL] 0-byte files detected: {', '.join(zero_byte)}")
    if missing:
        crit_missing = [f for f in missing if f in CRITICAL_FILES]
        print(f"\n[FAIL] Missing partitions ({len(missing)}): {', '.join(missing)}")
        if crit_missing:
            print(f"       CRITICAL missing: {', '.join(crit_missing)}")
    if mismatched:
        print(f"\n[FAIL] Size mismatches ({len(mismatched)}):")
        for fname, actual, expected in mismatched:
            print(f"       {fname}: got {actual:,} bytes, expected {expected:,} bytes")

    if not zero_byte and not missing and not mismatched:
        print("\n[PASS] All 45 Duoqin F22 Pro partitions verified cleanly! Safe to proceed.")
        return 0

    print("\n[ACTION REQUIRED] Do NOT flash DumberOS until missing/corrupt partitions are re-dumped.")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
