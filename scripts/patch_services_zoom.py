#!/usr/bin/env python3
"""Fix TaskFragment.computeConfigResourceOverrides() for per-task Zoom Out DPI in services.jar.

Target: Qin F22 Pro (DumberOS 21 / Android 14 arm64, 21.0-20261215-UNOFFICIAL-vanilla31)
Input:  services.jar already patched with scripts/patch_services_power.py (SHA-256 a1e5a3a8...)
Cause:  When Recents -> "Zoom out screen" (DisplayDensityUtils.toggleTaskDensity) applies
        WindowContainerTransaction.setDensityDpi(task.token, 213), AOSP's
        TaskFragment.computeConfigResourceOverrides() (classes3.dex, code_off=0x146d50):
          1. Clamps recomputed screenWidthDp (481) back down to Math.min(481, 320) = 320.
          2. Clamps recomputed screenHeightDp (679) back down to Math.min(679, 452) = 452.
          3. Only recomputes smallestScreenWidthDp for embedded multi-window tasks, leaving
             fullscreen zoomed-out tasks at sw320dp.
Patch:
  - classes3.dex+0x146fc6 (0133): 38080b00 -> 280b0000 (skip parent screenWidthDp clamp)
  - classes3.dex+0x146ffe (014f): 38080b00 -> 280b0000 (skip parent screenHeightDp clamp)
  - classes3.dex+0x147090 (0198): check inOutConfig.densityDpi != 0 instead of embedded check
                                  so smallestScreenWidthDp = min(screenWidthDp, screenHeightDp)
Result: Zoomed-out tasks report sw481dp w481dp h679dp 213dpi (instead of sw320dp w320dp h452dp).
Note:   Does NOT fix split-brain Display.getRealMetrics()/StatusBar height for React Native apps
        like Better Rail — use Qin Gestures v1.7 Per-App Auto Zoom-Out for those.
"""

from __future__ import annotations

import argparse
import hashlib
import pathlib
import struct
import zipfile
import zlib

INPUT_JAR_SHA256 = "a1e5a3a8c7ff71e8c7daea1334bcfa03425bcabee34504409fffb4e8f0f68c85"
EXPECTED_OUT_SHA256 = "e4bf0830f340e4810d572e04eb7f680816d2dfe363ce40bc1da9d2719a303410"

PATCHES = [
    (0x146FC6, "38080b00", "280b0000"),
    (0x146FFE, "38080b00", "280b0000"),
    (
        0x147090,
        "33941a0055044c1538041600380814006e20a50367000a0439040e00",
        "5214ca0038041800" + "0000" * 10,
    ),
]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def find_central_dir_crc_offset(jar: bytes, target_name: bytes) -> int:
    eocd = jar.rfind(b"PK\x05\x06")
    if eocd < 0:
        raise SystemExit("ERROR: Missing ZIP EOCD")
    cd_count = struct.unpack_from("<H", jar, eocd + 10)[0]
    cd_off = struct.unpack_from("<I", jar, eocd + 16)[0]
    p = cd_off
    for _ in range(cd_count):
        if jar[p : p + 4] != b"PK\x01\x02":
            raise SystemExit(f"ERROR: Bad central dir header at 0x{p:x}")
        name_len, extra_len, comment_len = struct.unpack_from("<HHH", jar, p + 28)
        name = jar[p + 46 : p + 46 + name_len]
        if name == target_name:
            return p + 16
        p += 46 + name_len + extra_len + comment_len
    raise SystemExit(f"ERROR: {target_name!r} not found in central directory")


def patch_services_jar(src: pathlib.Path, dst: pathlib.Path) -> str:
    raw = bytearray(src.read_bytes())
    digest = sha256_bytes(raw)
    if digest != INPUT_JAR_SHA256:
        raise SystemExit(
            f"ERROR: Unexpected services.jar SHA-256\n"
            f"  got:      {digest}\n"
            f"  expected: {INPUT_JAR_SHA256}"
        )

    with zipfile.ZipFile(src, "r") as z:
        info = z.getinfo("classes3.dex")
        if info.compress_type != zipfile.ZIP_STORED:
            raise SystemExit("ERROR: classes3.dex is not ZIP_STORED")
        lfh_off = info.header_offset
        old_crc = info.CRC
        c3_ref = z.read("classes3.dex")

    if raw[lfh_off : lfh_off + 4] != b"PK\x03\x04":
        raise SystemExit(f"ERROR: Bad local file header at 0x{lfh_off:x}")
    fn_len, ex_len = struct.unpack_from("<HH", raw, lfh_off + 26)
    dex_off = lfh_off + 30 + fn_len + ex_len
    assert raw[dex_off : dex_off + len(c3_ref)] == c3_ref, "classes3.dex bytes mismatch"

    lfh_crc_off = lfh_off + 14
    cd_crc_off = find_central_dir_crc_offset(raw, b"classes3.dex")
    assert struct.unpack_from("<I", raw, lfh_crc_off)[0] == old_crc
    assert struct.unpack_from("<I", raw, cd_crc_off)[0] == old_crc

    dex = bytearray(c3_ref)
    for rel_off, old_hex, new_hex in PATCHES:
        old_b = bytes.fromhex(old_hex)
        new_b = bytes.fromhex(new_hex)
        cur_b = bytes(dex[rel_off : rel_off + len(old_b)])
        if cur_b != old_b:
            raise SystemExit(f"ERROR: Unexpected bytes at classes3.dex+0x{rel_off:x}: {cur_b.hex()}")
        dex[rel_off : rel_off + len(new_b)] = new_b

    dex[12:32] = hashlib.sha1(dex[32:]).digest()
    struct.pack_into("<I", dex, 8, zlib.adler32(dex[12:]) & 0xFFFFFFFF)
    new_crc = zlib.crc32(dex) & 0xFFFFFFFF

    raw[dex_off : dex_off + len(dex)] = dex
    struct.pack_into("<I", raw, lfh_crc_off, new_crc)
    struct.pack_into("<I", raw, cd_crc_off, new_crc)

    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(raw)
    with zipfile.ZipFile(dst, "r") as z:
        bad = z.testzip()
        if bad is not None:
            raise SystemExit(f"ERROR: Patched ZIP integrity failed on {bad}")

    out_sha = sha256_bytes(raw)
    if out_sha != EXPECTED_OUT_SHA256:
        raise SystemExit(f"ERROR: Unexpected output SHA-256: {out_sha}")
    return out_sha


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("src", type=pathlib.Path, help="services.jar (patched by patch_services_power.py)")
    ap.add_argument("dst", type=pathlib.Path, help="output patched services.jar")
    args = ap.parse_args()
    out_sha = patch_services_jar(args.src, args.dst)
    print(f"OK: {args.dst} SHA-256 = {out_sha}")


if __name__ == "__main__":
    main()
