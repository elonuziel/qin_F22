#!/usr/bin/env python3
"""
Safely inspect or patch a copy of the Duoqin F22 Pro `misc.bin` (Bootloader Control Block)
to boot directly into `fastbootd`, `recovery`, or `bootloader` via MTKClient BROM mode.

Never modifies the original input backup file. Preserves A/B slot metadata at offset 0x800.
"""

import argparse
import pathlib
import sys


MODE_COMMANDS = {
    "fastbootd": (b"boot-fastboot", None),
    "recovery": (b"boot-recovery", b"recovery\n"),
    "bootloader": (b"bootonce-bootloader", None),
    "clear": (b"", b""),
}


def inspect_image(data: bytes, label: str) -> None:
    cmd = data[0:32].split(b"\x00", 1)[0]
    rec = data[64:128].split(b"\x00", 1)[0]
    ab_magic = data[0x800:0x820].rstrip(b"\x00")
    print(f"[{label}] size={len(data):,} bytes")
    print(f"  offset 0x000 (command)  : {cmd!r}")
    print(f"  offset 0x040 (recovery) : {rec!r}")
    print(f"  offset 0x800 (A/B BCB)  : {ab_magic!r}")
    if b"BCAB" in data[0x800:0x820]:
        print("  -> Confirmed active Android A/B Bootloader Control Block (BCAB header found).")


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Inspect or create a patched misc.bin to force fastbootd/recovery on Duoqin F22 Pro."
    )
    parser.add_argument(
        "--input", "-i",
        required=True,
        help="Path to untouched stock_backup/misc.bin"
    )
    parser.add_argument(
        "--mode", "-m",
        choices=["inspect", "fastbootd", "recovery", "bootloader", "clear"],
        default="fastbootd",
        help="Boot mode flag to write (default: fastbootd)"
    )
    parser.add_argument(
        "--output", "-o",
        help="Output filename for patched image (required unless --mode inspect)"
    )
    args = parser.parse_args()

    src = pathlib.Path(args.input)
    if not src.is_file():
        print(f"ERROR: Input file not found: {src}", file=sys.stderr)
        return 1

    raw = src.read_bytes()
    if len(raw) < 0x1000:
        print(f"ERROR: Input file is unexpectedly small ({len(raw)} bytes).", file=sys.stderr)
        return 1

    inspect_image(raw, src.name)

    if args.mode == "inspect":
        return 0

    if not args.output:
        print("ERROR: --output is required when patching.", file=sys.stderr)
        return 1

    dst = pathlib.Path(args.output)
    if dst.resolve() == src.resolve():
        print("ERROR: Refusing to overwrite the original backup file. Choose a different --output path.", file=sys.stderr)
        return 1

    patched = bytearray(raw)
    cmd_bytes, rec_bytes = MODE_COMMANDS[args.mode]
    patched[0:32] = cmd_bytes.ljust(32, b"\x00")
    if rec_bytes is not None:
        patched[64:128] = rec_bytes.ljust(64, b"\x00")

    dst.write_bytes(patched)
    print(f"\nSaved patched image to: {dst} ({len(patched):,} bytes)")
    inspect_image(bytes(patched), dst.name)
    print("\nNext step (in Administrator PowerShell with phone powered off, holding Vol Up + Vol Down):")
    print(f"  python mtk.py w misc {dst} --preloader preloader_agn_1244ro_mt6769s_mx6432.bin")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
