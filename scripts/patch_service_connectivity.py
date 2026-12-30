#!/usr/bin/env python3
"""Patch DumberOS's service-connectivity.jar to work around the Linux 4.19.191
BPF_MAP_TYPE_ARRAY EINVAL (22) kernel bug on index >= 1 (Step A + Step B).

Target: Qin F22 Pro (DumberOS 21 / Android 14 arm64, 21.0-20261215-UNOFFICIAL-vanilla31)
APEX:   /apex/com.android.tethering/javalib/service-connectivity.jar

Patches (classes.dex, ZIP_STORED):
  Step A:
    1. BpfNetMaps.initBpfMaps() (code_off=0x6e8e4, insn 0x018, dex+0x6e924):
         62 00 57 04  (sget-object v0, sConfigurationMap)
      -> 28 0c 00 00  (goto -> 0x024; nop)
       Skips updateEntry(CURRENT_STATS_MAP_CONFIGURATION_KEY=1, 0); all 5 remaining
       BPF maps initialize natively.
    2. BpfNetMaps.swapActiveStatsMap() (code_off=0x6f458, insn 0x000, dex+0x6f468):
         1a 00 63 38  (const-string v0, "swapActiveStatsMap is not available...")
      -> 0e 00 00 00  (return-void; nop)
       Returns cleanly without touching key 1, stopping EINVAL spam.

  Step B (paired with libnetworkstats.so patch):
    3. NetworkStatsFactory.readNetworkStatsDetail() (code_off=0xc04e8, insn 0x01d, dex+0xc0532):
         54 74 ad 0a 6e 20 e5 02 34 00  (mPersistSnapshot.combineAllValues(stats))
      -> 5b 73 ad 0a 00 00 00 00 00 00  (iput-object v3, v7, mPersistSnapshot; nop; nop; nop)
       Replaces mPersistSnapshot with the cumulative stats_map_A snapshot instead of
       adding onto it (since libnetworkstats.so no longer clears stats_map_A).
"""

from __future__ import annotations

import argparse
import hashlib
import pathlib
import struct
import sys
import zipfile
import zlib

STOCK_JAR_SHA256 = "adb3e23e94bf5f34abab798b62c0369b0f4fb1de573bd7409d8db0111336221c"
STEP_A_JAR_SHA256 = "c3cd52e0a7192b471600416337849c375911bbae4a26154cb873154a45272c62"

PATCHES = [
    (
        "Step A: BpfNetMaps.initBpfMaps() skip updateEntry(key=1, 0)",
        0x6E924,
        "62005704",  # sget-object v0, sConfigurationMap
        "280c0000",  # goto -> 0x024; nop
    ),
    (
        "Step A: BpfNetMaps.swapActiveStatsMap() return-void",
        0x6F468,
        "1a006338",  # const-string v0, "swapActiveStatsMap is not available..."
        "0e000000",  # return-void; nop
    ),
    (
        "Step B: NetworkStatsFactory.readNetworkStatsDetail() replace mPersistSnapshot",
        0xC0532,
        "5474ad0a6e20e5023400",  # iget-object v4, v7, mPersistSnapshot; v4.combineAllValues(v3)
        "5b73ad0a000000000000",  # iput-object v3, v7, mPersistSnapshot; nop; nop; nop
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


def fmt_esc(data: bytes) -> str:
    return "".join(f"\\x{b:02x}" for b in data)


def patch_jar(src: pathlib.Path, dst: pathlib.Path, print_plan: bool = False) -> str:
    raw = bytearray(src.read_bytes())
    digest = sha256_bytes(raw)
    if digest != STOCK_JAR_SHA256:
        raise SystemExit(
            f"ERROR: Unexpected service-connectivity.jar SHA-256\n"
            f"  got:      {digest}\n"
            f"  expected: {STOCK_JAR_SHA256}"
        )

    with zipfile.ZipFile(src, "r") as z:
        info = z.getinfo("classes.dex")
        if info.compress_type != zipfile.ZIP_STORED:
            raise SystemExit("ERROR: classes.dex is not ZIP_STORED")
        lfh_off = info.header_offset
        old_crc = info.CRC
        dex_ref = z.read("classes.dex")

    if raw[lfh_off : lfh_off + 4] != b"PK\x03\x04":
        raise SystemExit(f"ERROR: Bad local file header at 0x{lfh_off:x}")
    fn_len, ex_len = struct.unpack_from("<HH", raw, lfh_off + 26)
    dex_off = lfh_off + 30 + fn_len + ex_len
    assert raw[dex_off : dex_off + len(dex_ref)] == dex_ref, "classes.dex bytes mismatch"

    lfh_crc_off = lfh_off + 14
    cd_crc_off = find_central_dir_crc_offset(raw, b"classes.dex")
    assert struct.unpack_from("<I", raw, lfh_crc_off)[0] == old_crc
    assert struct.unpack_from("<I", raw, cd_crc_off)[0] == old_crc

    dex = bytearray(dex_ref)
    for label, dex_patch_off, old_hex, new_hex in PATCHES:
        old_insn = bytes.fromhex(old_hex)
        new_insn = bytes.fromhex(new_hex)
        got = bytes(dex[dex_patch_off : dex_patch_off + len(old_insn)])
        if got != old_insn:
            raise SystemExit(
                f"ERROR: Unexpected bytes for {label} at classes.dex+0x{dex_patch_off:x}: "
                f"got {got.hex()} expected {old_hex}"
            )
        dex[dex_patch_off : dex_patch_off + len(new_insn)] = new_insn

    # Recompute DEX SHA-1 signature (bytes 32..end) and Adler-32 checksum (bytes 12..end)
    new_sig = hashlib.sha1(dex[32:]).digest()
    dex[12:32] = new_sig
    new_adler = zlib.adler32(dex[12:]) & 0xFFFFFFFF
    struct.pack_into("<I", dex, 8, new_adler)

    # Compute ZIP CRC-32 of updated classes.dex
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

    new_jar_sha = sha256_bytes(raw)
    if print_plan:
        print(f"STOCK_JAR_SHA256   = {STOCK_JAR_SHA256}")
        print(f"STEP_A_JAR_SHA256  = {STEP_A_JAR_SHA256}")
        print(f"PATCHED_JAR_SHA256 = {new_jar_sha}")
        print(f"classes.dex off    = 0x{dex_off:x} ({dex_off})")
        for label, dex_patch_off, old_hex, new_hex in PATCHES:
            new_b = bytes.fromhex(new_hex)
            jar_off = dex_off + dex_patch_off
            print(f"PATCH {label}:")
            print(f"  dex+0x{dex_patch_off:x}, jar_off={jar_off} (0x{jar_off:x}), len={len(new_b)}, old={old_hex}, new='{fmt_esc(new_b)}'")
        print(f"ADLER32: jar_off={dex_off + 8} (0x{dex_off + 8:x}), bytes='{fmt_esc(struct.pack('<I', new_adler))}' (0x{new_adler:08x})")
        print(f"SHA1:    jar_off={dex_off + 12} (0x{dex_off + 12:x}), bytes='{fmt_esc(new_sig)}'")
        print(f"LFH_CRC: jar_off={lfh_crc_off} (0x{lfh_crc_off:x}), bytes='{fmt_esc(struct.pack('<I', new_crc))}' (0x{new_crc:08x})")
        print(f"CD_CRC:  jar_off={cd_crc_off} (0x{cd_crc_off:x}), bytes='{fmt_esc(struct.pack('<I', new_crc))}' (0x{new_crc:08x})")
    return new_jar_sha


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("src", type=pathlib.Path, help="Path to stock service-connectivity.jar")
    ap.add_argument("dst", type=pathlib.Path, help="Output path for patched service-connectivity.jar")
    ap.add_argument("--print-plan", action="store_true", help="Print byte-patch plan for customize.sh")
    args = ap.parse_args(argv)
    sha = patch_jar(args.src, args.dst, print_plan=args.print_plan)
    print(f"Wrote {args.dst} (SHA-256: {sha})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
