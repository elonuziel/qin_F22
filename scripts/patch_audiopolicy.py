#!/usr/bin/env python3
"""Apply the verified v1.1 pre-S HW Rx patch to libaudiopolicymanagerdefault.so.

Target: DumberOS 21 / Android 14 arm64 (21.0-20261215-UNOFFICIAL-vanilla31)
Offset: 0x609F4 in updateCallRoutingInternal()
Change: ad 01 00 54 (b.le 0x60a28) -> 0d 00 00 14 (b 0x60a28)
"""

from __future__ import annotations

import argparse
import hashlib
import pathlib
import sys

STOCK_SHA256 = "102b690192160dd8a6995979a1a4b38c7dd867be6d013ac5ad5c7a1be4e107ab"
PATCHED_SHA256 = "557e2762b5658a6c46006622e94fd9170e754cd6923e525d99563120107edd54"
PATCH_OFFSET = 0x609F4
STOCK_BYTES = bytes.fromhex("ad010054")
PATCHED_BYTES = bytes.fromhex("0d000014")


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def patch_file(src: pathlib.Path, dst: pathlib.Path) -> None:
    data = bytearray(src.read_bytes())
    digest = sha256_bytes(data)

    if digest == PATCHED_SHA256:
        print(f"Already patched (v1.1 SHA-256 matches): {src}")
        dst.parent.mkdir(parents=True, exist_ok=True)
        dst.write_bytes(data)
        return

    if digest != STOCK_SHA256:
        raise SystemExit(
            f"ERROR: Unexpected input SHA-256 for {src}\n"
            f"  got:      {digest}\n"
            f"  expected: {STOCK_SHA256} (stock) or {PATCHED_SHA256} (v1.1)"
        )

    actual = bytes(data[PATCH_OFFSET : PATCH_OFFSET + len(STOCK_BYTES)])
    if actual != STOCK_BYTES:
        raise SystemExit(
            f"ERROR: Unexpected bytes at 0x{PATCH_OFFSET:x}: {actual.hex()} "
            f"(expected {STOCK_BYTES.hex()})"
        )

    data[PATCH_OFFSET : PATCH_OFFSET + len(PATCHED_BYTES)] = PATCHED_BYTES
    new_digest = sha256_bytes(data)
    if new_digest != PATCHED_SHA256:
        raise SystemExit(
            f"ERROR: Post-patch SHA-256 mismatch!\n"
            f"  got:      {new_digest}\n"
            f"  expected: {PATCHED_SHA256}"
        )

    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(data)
    print(f"Patched OK: {dst} (SHA-256: {new_digest})")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=pathlib.Path, help="Stock libaudiopolicymanagerdefault.so")
    parser.add_argument("output", type=pathlib.Path, help="Output patched .so path")
    args = parser.parse_args()
    patch_file(args.input, args.output)
    return 0


if __name__ == "__main__":
    sys.exit(main())
