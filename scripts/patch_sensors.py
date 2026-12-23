#!/usr/bin/env python3
"""Hide broken gyro/mag-dependent ApFusion sensors in sensors.mt6768.so.

Target: Qin F22 Pro (DumberOS 21 / Android 14 arm64, 21.0-20261215-UNOFFICIAL-vanilla31)
Hardware: sc7a20 accelerometer + stk3338_l/p light/proximity (no physical gyro or magnetometer)
Cause: /dev/sensorlist reports mag="NULL" and gyro="virtual_gyro"; SensorList::C2() removes
       only those 7 hardware slots and leaves the 6 dependent fusion entries advertised, which
       fail in ApFusion (handle: 1 not found) and return constant zeros.

Patch: Inside SensorList::initSensorList(), replace each of the 6 `cmp x8, x9` instructions
       right before std::vector<sensor_t>::push_back() with an unconditional branch `b` to
       the next sensor block. Shared register/stack setup before each `cmp` stays intact.

Sensors hidden (6):
  - ORIENTATION                  (type 3,  0x19630 -> 0x19688)
  - GRAVITY                      (type 9,  0x19850 -> 0x198ac)
  - LINEARACCEL                  (type 10, 0x19904 -> 0x19958)
  - ROTATION_VECTOR              (type 11, 0x199bc -> 0x19a14)
  - GAME_ROTATION_VECTOR         (type 15, 0x19a6c -> 0x19ac0)
  - GEOMAGNETIC_ROTATION_VECTOR  (type 20, 0x19dd4 -> 0x19e28)

Sensors kept (11):
  ACCELEROMETER, LIGHT, PROXIMITY, SIGNIFICANT_MOTION, STEP_DETECTOR,
  STEP_DETECTOR_WAKEUP, STEP_COUNTER, TILT_DETECTOR, WAKE_GESTURE,
  DEVICE_ORIENTATION, UNCALI_ACC.
"""

from __future__ import annotations

import argparse
import hashlib
import pathlib
import sys

STOCK_SHA256 = "7e0058fba31fad529ffe628c3cf0bfee907d767f7b327212cf4b8dfa040523b2"
PATCHED_SHA256 = "64baaaa8461df0a8e50c29f39dd01cbfc9f36cfaedb8dacb1bb29711b4d06ac1"

# (sensor_name, file_offset, stock_bytes_hex, patched_bytes_hex)
PATCHES = [
    ("ORIENTATION",                 0x19630, "1f0109eb", "16000014"),
    ("GRAVITY",                     0x19850, "1f0109eb", "17000014"),
    ("LINEARACCEL",                 0x19904, "1f0109eb", "15000014"),
    ("ROTATION_VECTOR",             0x199bc, "1f0109eb", "16000014"),
    ("GAME_ROTATION_VECTOR",        0x19a6c, "1f0109eb", "15000014"),
    ("GEOMAGNETIC_ROTATION_VECTOR", 0x19dd4, "1f0109eb", "15000014"),
]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def patch_file(src: pathlib.Path, dst: pathlib.Path) -> None:
    data = bytearray(src.read_bytes())
    digest = sha256_bytes(data)

    if digest == PATCHED_SHA256:
        print(f"Already patched (v1.0 SHA-256 matches): {src}")
        dst.parent.mkdir(parents=True, exist_ok=True)
        dst.write_bytes(data)
        return

    if digest != STOCK_SHA256:
        raise SystemExit(
            f"ERROR: Unexpected input SHA-256 for {src}\n"
            f"  got:      {digest}\n"
            f"  expected: {STOCK_SHA256} (stock) or {PATCHED_SHA256} (v1.0)"
        )

    for name, offset, stock_hex, patched_hex in PATCHES:
        stock_bytes = bytes.fromhex(stock_hex)
        patched_bytes = bytes.fromhex(patched_hex)
        actual = bytes(data[offset : offset + len(stock_bytes)])
        if actual != stock_bytes:
            raise SystemExit(
                f"ERROR: Unexpected bytes for {name} at 0x{offset:x}: "
                f"{actual.hex()} (expected {stock_hex})"
            )
        data[offset : offset + len(patched_bytes)] = patched_bytes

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
    parser.add_argument("input", type=pathlib.Path, help="Stock sensors.mt6768.so")
    parser.add_argument("output", type=pathlib.Path, help="Output patched .so path")
    args = parser.parse_args()
    patch_file(args.input, args.output)
    return 0


if __name__ == "__main__":
    sys.exit(main())
