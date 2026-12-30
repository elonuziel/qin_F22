#!/usr/bin/env python3
"""Patch DumberOS's libnetworkstats.so to read map_netd_stats_map_A cumulatively
without clearing it (Step B, paired with service-connectivity.jar patch).

Target: Qin F22 Pro (DumberOS 21 / Android 14 arm64, 21.0-20261215-UNOFFICIAL-vanilla31)
APEX:   /apex/com.android.tethering/lib64/libnetworkstats.so

Cause:  map_netd_configuration_map[1] stays 0 (SELECT_MAP_A) because this 4.19.191
        kernel rejects BPF_MAP_UPDATE_ELEM with -EINVAL for ARRAY index >= 1.
        So parseBpfNetworkStatsDetail() always reads empty map_netd_stats_map_B
        and clears it, leaving UID stats / UID tag stats / Settings -> Mobile data
        usage permanently at 0 MB.

Patches (android::bpf::parseBpfNetworkStatsDetail @ 0x027128):
  1. 0x02721c (file offset 160284):
       c4 00 00 34  (cbz w4, #0x27234   ; w4==0 -> sStatsMapB)
    -> 03 00 00 14  (b   #0x27228       ; always select sStatsMapA @ 0x94300)
  2. 0x0272f8 (file offset 160504):
       00 e4 00 6f  (movi v0.2d, #0     ; start BpfMap::clear() on active map)
    -> 25 00 00 14  (b   #0x2738c       ; skip clear(), jump to cleanup & return 0)

MUST be paired with service-connectivity.jar Step B (NetworkStatsFactory replaces
mPersistSnapshot with stats instead of combineAllValues).
"""

from __future__ import annotations

import argparse
import hashlib
import pathlib
import sys

STOCK_SO_SHA256 = "a978bddca1649122406c8723148901db82000d3e8e86de1899929b21f9a70ba8"

PATCHES = [
    (
        "parseBpfNetworkStatsDetail: always read sStatsMapA",
        0x02721C,
        "c4000034",  # cbz w4, #0x27234
        "03000014",  # b   #0x27228
    ),
    (
        "parseBpfNetworkStatsDetail: skip BpfMap::clear()",
        0x0272F8,
        "00e4006f",  # movi v0.2d, #0
        "25000014",  # b   #0x2738c
    ),
]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def fmt_esc(data: bytes) -> str:
    return "".join(f"\\x{b:02x}" for b in data)


def patch_so(src: pathlib.Path, dst: pathlib.Path, print_plan: bool = False) -> str:
    raw = bytearray(src.read_bytes())
    digest = sha256_bytes(raw)
    if digest != STOCK_SO_SHA256:
        raise SystemExit(
            f"ERROR: Unexpected libnetworkstats.so SHA-256\n"
            f"  got:      {digest}\n"
            f"  expected: {STOCK_SO_SHA256}"
        )

    for label, off, old_hex, new_hex in PATCHES:
        old_b = bytes.fromhex(old_hex)
        new_b = bytes.fromhex(new_hex)
        got = bytes(raw[off : off + len(old_b)])
        if got != old_b:
            raise SystemExit(
                f"ERROR: Unexpected bytes for {label} at 0x{off:x}: "
                f"got {got.hex()} expected {old_hex}"
            )
        raw[off : off + len(new_b)] = new_b

    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(raw)
    new_sha = sha256_bytes(raw)

    if print_plan:
        print(f"STOCK_SO_SHA256   = {STOCK_SO_SHA256}")
        print(f"PATCHED_SO_SHA256 = {new_sha}")
        for label, off, old_hex, new_hex in PATCHES:
            new_b = bytes.fromhex(new_hex)
            print(f"PATCH {label}:")
            print(f"  off={off} (0x{off:x}), len={len(new_b)}, old={old_hex}, new='{fmt_esc(new_b)}'")
    return new_sha


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("src", type=pathlib.Path, help="Path to stock libnetworkstats.so")
    ap.add_argument("dst", type=pathlib.Path, help="Output path for patched libnetworkstats.so")
    ap.add_argument("--print-plan", action="store_true", help="Print byte-patch plan for customize.sh")
    args = ap.parse_args(argv)
    sha = patch_so(args.src, args.dst, print_plan=args.print_plan)
    print(f"Wrote {args.dst} (SHA-256: {sha})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
