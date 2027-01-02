#!/usr/bin/env python3
"""
Inspect the Android Verified Boot (AVB) header and flags of a backed-up vbmeta image
(e.g., stock_backup/vbmeta_a.bin).
"""

import argparse
import pathlib
import sys


def main() -> int:
    parser = argparse.ArgumentParser(description="Inspect AVB flags in vbmeta_a.bin / vbmeta_b.bin.")
    parser.add_argument("vbmeta_path", help="Path to vbmeta_a.bin or vbmeta_b.bin")
    args = parser.parse_args()

    path = pathlib.Path(args.vbmeta_path)
    if not path.is_file():
        print(f"ERROR: File not found: {path}", file=sys.stderr)
        return 1

    data = path.read_bytes()
    if len(data) < 256:
        print(f"ERROR: File too small to contain an AVB header ({len(data)} bytes).", file=sys.stderr)
        return 1

    magic = data[0:4]
    flags = int.from_bytes(data[120:124], "big")
    print(f"File  : {path} ({len(data):,} bytes)")
    print(f"Magic : {magic!r}")
    print(f"Flags : {hex(flags)}")

    if magic != b"AVB0":
        print("WARNING: Standard 'AVB0' magic header not found at offset 0.")
        return 2

    hashtree_disabled = bool(flags & 0x1)
    verification_disabled = bool(flags & 0x2)
    print(f"  - AVB_VBMETA_IMAGE_FLAGS_HASHTREE_DISABLED (0x1)     : {hashtree_disabled}")
    print(f"  - AVB_VBMETA_IMAGE_FLAGS_VERIFICATION_DISABLED (0x2) : {verification_disabled}")

    if verification_disabled:
        print("\nResult: Verified Boot is ALREADY disabled in this vbmeta image.")
    else:
        print("\nResult: Verified Boot is ENABLED (flags=0x0). Disable it in fastbootd before rebooting:")
        print(f"  fastboot --disable-verity --disable-verification flash vbmeta_a {path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
