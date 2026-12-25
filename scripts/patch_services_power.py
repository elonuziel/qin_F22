#!/usr/bin/env python3
"""Disable DumberOS's hardcoded Power-button TelecomManager.endCall() in services.jar.

Target: Qin F22 Pro (DumberOS 21 / Android 14 arm64, 21.0-20261215-UNOFFICIAL-vanilla31)
Cause:  PhoneWindowManager.interceptPowerKeyDown(KeyEvent, boolean) (classes2.dex,
        code_off=0x45f414) ignores `incall_power_button_behavior` / mIncallPowerBehavior
        and unconditionally calls:
            if (telecom != null && interactive && (telecom.isRinging() || telecom.isInCall())) {
                hungUp = telecom.endCall();
            }
Patch:  Replace `if-eqz v0, -> 0x002d` (38 00 15 00) at code offset 0x0018 (dex 0x45f454)
        with `goto -> 0x002d; nop` (28 15 00 00). This skips endCall() for BOTH active
        calls and incoming ringing calls so pressing the red POWER button locks/sleeps
        the screen instead of hanging up or rejecting the call.
"""

from __future__ import annotations

import argparse
import hashlib
import pathlib
import struct
import sys
import zipfile
import zlib

STOCK_JAR_SHA256 = "900706d4c743cf3f8f5116280d0077eb22eb92c96b61f21f7a88dbe5d02a2bbc"
DEX_PATCH_OFFSET = 0x45F454
OLD_INSN_HEX = "38001500"  # if-eqz v0, -> 0x002d
NEW_INSN_HEX = "28150000"  # goto -> 0x002d; nop


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def find_central_dir_crc_offset(jar: bytes, target_name: bytes) -> int:
    # End of Central Directory signature PK\x05\x06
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
            return p + 16  # CRC-32 field in CD header
        p += 46 + name_len + extra_len + comment_len
    raise SystemExit(f"ERROR: {target_name!r} not found in central directory")


def patch_services_jar(src: pathlib.Path, dst: pathlib.Path, print_plan: bool = False) -> str:
    raw = bytearray(src.read_bytes())
    digest = sha256_bytes(raw)
    if digest != STOCK_JAR_SHA256:
        raise SystemExit(
            f"ERROR: Unexpected services.jar SHA-256\n"
            f"  got:      {digest}\n"
            f"  expected: {STOCK_JAR_SHA256}"
        )

    with zipfile.ZipFile(src, "r") as z:
        info = z.getinfo("classes2.dex")
        if info.compress_type != zipfile.ZIP_STORED:
            raise SystemExit("ERROR: classes2.dex is not ZIP_STORED")
        lfh_off = info.header_offset
        old_crc = info.CRC
        c2_ref = z.read("classes2.dex")

    if raw[lfh_off : lfh_off + 4] != b"PK\x03\x04":
        raise SystemExit(f"ERROR: Bad local file header at 0x{lfh_off:x}")
    fn_len, ex_len = struct.unpack_from("<HH", raw, lfh_off + 26)
    dex_off = lfh_off + 30 + fn_len + ex_len
    assert raw[dex_off : dex_off + len(c2_ref)] == c2_ref, "classes2.dex bytes mismatch"

    lfh_crc_off = lfh_off + 14
    cd_crc_off = find_central_dir_crc_offset(raw, b"classes2.dex")
    assert struct.unpack_from("<I", raw, lfh_crc_off)[0] == old_crc
    assert struct.unpack_from("<I", raw, cd_crc_off)[0] == old_crc

    dex = bytearray(c2_ref)
    old_insn = bytes.fromhex(OLD_INSN_HEX)
    new_insn = bytes.fromhex(NEW_INSN_HEX)
    if bytes(dex[DEX_PATCH_OFFSET : DEX_PATCH_OFFSET + 4]) != old_insn:
        raise SystemExit(
            f"ERROR: Unexpected bytes at classes2.dex+0x{DEX_PATCH_OFFSET:x}: "
            f"{dex[DEX_PATCH_OFFSET:DEX_PATCH_OFFSET+4].hex()}"
        )

    # 1. Patch Dalvik instruction
    dex[DEX_PATCH_OFFSET : DEX_PATCH_OFFSET + 4] = new_insn
    # 2. Recompute DEX SHA-1 signature (bytes 32..end)
    new_sig = hashlib.sha1(dex[32:]).digest()
    dex[12:32] = new_sig
    # 3. Recompute DEX Adler-32 checksum (bytes 12..end)
    new_adler = zlib.adler32(dex[12:]) & 0xFFFFFFFF
    struct.pack_into("<I", dex, 8, new_adler)
    # 4. Compute ZIP CRC-32 of updated classes2.dex
    new_crc = zlib.crc32(dex) & 0xFFFFFFFF

    # Apply to services.jar bytearray
    raw[dex_off : dex_off + len(dex)] = dex
    struct.pack_into("<I", raw, lfh_crc_off, new_crc)
    struct.pack_into("<I", raw, cd_crc_off, new_crc)

    # Verify ZIP integrity via zipfile.testzip()
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(raw)
    with zipfile.ZipFile(dst, "r") as z:
        bad = z.testzip()
        if bad is not None:
            raise SystemExit(f"ERROR: Patched ZIP integrity failed on {bad}")

    new_jar_sha = sha256_bytes(raw)
    if print_plan:
        print(f"STOCK_JAR_SHA256   = {STOCK_JAR_SHA256}")
        print(f"PATCHED_JAR_SHA256 = {new_jar_sha}")
        print(f"dex_off            = 0x{dex_off:x} ({dex_off})")
        print(f"insn_off (jar)     = 0x{dex_off + DEX_PATCH_OFFSET:x} ({dex_off + DEX_PATCH_OFFSET})  {OLD_INSN_HEX} -> {NEW_INSN_HEX}")
        print(f"dex_adler_off (jar)= 0x{dex_off + 8:x} ({dex_off + 8})  {struct.pack('<I', new_adler).hex()}")
        print(f"dex_sig_off (jar)  = 0x{dex_off + 12:x} ({dex_off + 12})  {new_sig.hex()}")
        print(f"lfh_crc_off (jar)  = 0x{lfh_crc_off:x} ({lfh_crc_off})  {struct.pack('<I', new_crc).hex()}")
        print(f"cd_crc_off (jar)   = 0x{cd_crc_off:x} ({cd_crc_off})  {struct.pack('<I', new_crc).hex()}")
    print(f"Patched OK: {dst} (SHA-256: {new_jar_sha})")
    return new_jar_sha


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("input", type=pathlib.Path)
    ap.add_argument("output", type=pathlib.Path)
    ap.add_argument("--plan", action="store_true")
    args = ap.parse_args()
    patch_services_jar(args.input, args.output, print_plan=args.plan)
    return 0


if __name__ == "__main__":
    sys.exit(main())
