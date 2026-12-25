#!/usr/bin/env python3
"""Generate a minimal static ARM64 Linux ELF binary (bpf_doze_allow).

Why this exists:
  On DumberOS 21 / Android 14 (Linux 4.19.191), PHH's BpfNetMaps catch block
  leaves sUidOwnerMap == null after initBpfMaps() fails, while sConfigurationMap
  and iptables bw_data_saver still enforce firewall rules against an empty
  /sys/fs/bpf/netd_shared/map_netd_uid_owner_map:
    - DOZABLE_MATCH (0x4): blocks every UID >= 10000 inside Deep Doze.
    - HAPPY_BOX_MATCH (0x1): blocks every UID >= 10000 whenever Battery Saver
      (enable_datasaver=true) enables bw_data_saver (even outside Doze!).

Usage on device (as root):
  bpf_doze_allow [--happy] <uid> [uid...]

Without --happy: ORs DOZABLE_MATCH (0x4) into each UID's rule.
With --happy:    ORs HAPPY_BOX_MATCH (0x1) into each UID's rule.
  (Only recognized as argv[1]; preserves existing iif/rule bits via lookup.)

Exits 0 on success, 1 if BPF_OBJ_GET fails, 2 if any argument/update fails.
"""

import struct
import sys
from pathlib import Path

BASE = 0x400000
CODE_OFF = 0x100
DATA_OFF = 0x800
MAP_PATH = b"/sys/fs/bpf/netd_shared/map_netd_uid_owner_map\0"

# Linux arm64 syscall numbers & bpf() commands
SYS_EXIT = 93
SYS_BPF = 280
BPF_MAP_LOOKUP_ELEM = 1
BPF_MAP_UPDATE_ELEM = 2
BPF_OBJ_GET = 7


class Arm64:
    def __init__(self):
        self.code = bytearray()
        self.labels = {}
        self.fixups = []

    def emit(self, insn: int):
        self.code += struct.pack("<I", insn & 0xFFFFFFFF)

    def label(self, name: str):
        self.labels[name] = len(self.code)

    def _imm19(self, delta: int) -> int:
        assert delta % 4 == 0
        return ((delta // 4) & 0x7FFFF) << 5

    def _imm14(self, delta: int) -> int:
        assert delta % 4 == 0
        return ((delta // 4) & 0x3FFF) << 5

    def movz(self, rd: int, imm: int, shift: int = 0):
        self.emit(0xD2800000 | ((shift // 16) << 21) | ((imm & 0xFFFF) << 5) | rd)

    def movk(self, rd: int, imm: int, shift: int = 0):
        self.emit(0xF2800000 | ((shift // 16) << 21) | ((imm & 0xFFFF) << 5) | rd)

    def mov_imm64(self, rd: int, val: int):
        self.movz(rd, val & 0xFFFF, 0)
        for sh in (16, 32, 48):
            chunk = (val >> sh) & 0xFFFF
            if chunk:
                self.movk(rd, chunk, sh)

    def add_imm(self, rd: int, rn: int, imm: int):
        self.emit(0x91000000 | ((imm & 0xFFF) << 10) | (rn << 5) | rd)

    def sub_imm(self, rd: int, rn: int, imm: int):
        self.emit(0xD1000000 | ((imm & 0xFFF) << 10) | (rn << 5) | rd)

    def mov_reg(self, rd: int, rn: int):
        if rd == 31 or rn == 31:
            self.add_imm(rd, rn, 0)
        else:
            self.emit(0xAA0003E0 | (rn << 16) | rd)

    def str_x(self, rt: int, rn: int, off: int = 0):
        assert off % 8 == 0
        self.emit(0xF9000000 | ((off // 8) << 10) | (rn << 5) | rt)

    def str_w(self, rt: int, rn: int, off: int = 0):
        assert off % 4 == 0
        self.emit(0xB9000000 | ((off // 4) << 10) | (rn << 5) | rt)

    def ldr_x(self, rt: int, rn: int, off: int = 0):
        assert off % 8 == 0
        self.emit(0xF9400000 | ((off // 8) << 10) | (rn << 5) | rt)

    def ldr_w(self, rt: int, rn: int, off: int = 0):
        assert off % 4 == 0
        self.emit(0xB9400000 | ((off // 4) << 10) | (rn << 5) | rt)

    def ldrb(self, rt: int, rn: int, off: int = 0):
        self.emit(0x39400000 | ((off & 0xFFF) << 10) | (rn << 5) | rt)

    def cmp_w_imm(self, rn: int, imm: int):
        self.emit(0x7100001F | ((imm & 0xFFF) << 10) | (rn << 5))

    def cmp_x(self, rn: int, rm: int):
        self.emit(0xEB00001F | (rm << 16) | (rn << 5))

    def orr_w(self, rd: int, rn: int, rm: int):
        # ORR Wd, Wn, Wm
        self.emit(0x2A000000 | (rm << 16) | (rn << 5) | rd)

    def mul_w(self, rd: int, rn: int, rm: int):
        self.emit(0x1B007C00 | (rm << 16) | (rn << 5) | rd)

    def add_w(self, rd: int, rn: int, rm: int):
        self.emit(0x0B000000 | (rm << 16) | (rn << 5) | rd)

    def sub_w_imm(self, rd: int, rn: int, imm: int):
        self.emit(0x51000000 | ((imm & 0xFFF) << 10) | (rn << 5) | rd)

    def b_cond(self, cond: int, label: str):
        self.fixups.append((len(self.code), label, ("bcond", cond)))
        self.emit(0)

    def b(self, label: str):
        self.fixups.append((len(self.code), label, ("b", 0)))
        self.emit(0)

    def cbz_w(self, rt: int, label: str):
        self.fixups.append((len(self.code), label, ("cbzw", rt)))
        self.emit(0)

    def tbnz_x(self, rt: int, bit: int, label: str):
        self.fixups.append((len(self.code), label, ("tbnzx", rt, bit)))
        self.emit(0)

    def svc(self):
        self.emit(0xD4000001)

    def resolve(self):
        for off, name, kind in self.fixups:
            delta = self.labels[name] - off
            if kind[0] == "bcond":
                insn = 0x54000000 | self._imm19(delta) | kind[1]
            elif kind[0] == "b":
                insn = 0x14000000 | ((delta // 4) & 0x3FFFFFF)
            elif kind[0] == "cbzw":
                insn = 0x34000000 | self._imm19(delta) | kind[1]
            elif kind[0] == "tbnzx":
                rt, bit = kind[1], kind[2]
                b5 = (bit >> 5) & 1
                b40 = bit & 0x1F
                insn = 0x37000000 | (b5 << 31) | (b40 << 19) | self._imm14(delta) | rt
            else:
                raise ValueError(kind)
            struct.pack_into("<I", self.code, off, insn & 0xFFFFFFFF)


EQ, NE, GE, HI = 0x0, 0x1, 0xA, 0x8


def build_elf() -> bytes:
    a = Arm64()

    # On Linux arm64 _start: [sp] = argc, [sp+8] = argv[0], [sp+16] = argv[1]...
    a.ldr_x(19, 31, 0)       # x19 = argc
    a.add_imm(20, 31, 16)    # x20 = &argv[1]
    a.sub_imm(31, 31, 256)   # sp[0..127]=bpf_attr, sp[128]=key(u32), sp[136..143]=val(iif, rule)
    a.mov_imm64(25, 0)       # x25 = exit code (0 = ok)
    a.mov_imm64(22, 1)       # x22 = arg index
    a.mov_imm64(28, 4)       # w28 = bit mask (default DOZABLE_MATCH = 0x4)

    # Check if argc >= 2 and argv[1] starts with "--happy\0" (checks '-', '-', 'h')
    a.cmp_x(22, 19)
    a.b_cond(GE, "done")
    a.ldr_x(9, 20, 0)
    a.ldrb(10, 9, 0)
    a.cmp_w_imm(10, ord("-"))
    a.b_cond(NE, "open_map")
    a.ldrb(10, 9, 1)
    a.cmp_w_imm(10, ord("-"))
    a.b_cond(NE, "open_map")
    a.ldrb(10, 9, 2)
    a.cmp_w_imm(10, ord("h"))
    a.b_cond(NE, "open_map")
    a.mov_imm64(28, 1)       # w28 = HAPPY_BOX_MATCH (0x1)
    a.add_imm(20, 20, 8)     # advance past "--happy"
    a.add_imm(22, 22, 1)     # i = 2

    def zero_attr():
        for off in range(0, 48, 8):
            a.str_x(31, 31, off)

    a.label("open_map")
    zero_attr()
    a.mov_imm64(9, BASE + DATA_OFF)
    a.str_x(9, 31, 0)
    a.mov_imm64(0, BPF_OBJ_GET)
    a.add_imm(1, 31, 0)
    a.mov_imm64(2, 16)
    a.mov_imm64(8, SYS_BPF)
    a.svc()
    a.tbnz_x(0, 63, "fail_open")
    a.mov_reg(21, 0)         # x21 = map_fd

    a.mov_imm64(26, 10)      # w26 = 10
    a.label("arg_loop")
    a.cmp_x(22, 19)
    a.b_cond(GE, "done")

    a.ldr_x(23, 20, 0)       # x23 = argv[i]
    a.add_imm(20, 20, 8)
    a.mov_imm64(24, 0)       # w24 = uid
    a.mov_imm64(27, 0)       # w27 = digit count

    a.label("parse_loop")
    a.ldrb(9, 23, 0)
    a.cbz_w(9, "parse_done")
    a.sub_w_imm(9, 9, ord("0"))
    a.cmp_w_imm(9, 9)
    a.b_cond(HI, "bad_arg")
    a.mul_w(24, 24, 26)
    a.add_w(24, 24, 9)
    a.add_imm(27, 27, 1)
    a.add_imm(23, 23, 1)
    a.b("parse_loop")

    a.label("bad_arg")
    a.mov_imm64(25, 2)
    a.b("next_arg")

    a.label("parse_done")
    a.cbz_w(27, "bad_arg")

    a.str_w(24, 31, 128)
    a.str_x(31, 31, 136)

    # BPF_MAP_LOOKUP_ELEM to preserve existing iif/rule bits
    zero_attr()
    a.str_w(21, 31, 0)
    a.add_imm(9, 31, 128); a.str_x(9, 31, 8)
    a.add_imm(9, 31, 136); a.str_x(9, 31, 16)
    a.mov_imm64(0, BPF_MAP_LOOKUP_ELEM)
    a.add_imm(1, 31, 0)
    a.mov_imm64(2, 24)
    a.mov_imm64(8, SYS_BPF)
    a.svc()
    a.tbnz_x(0, 63, "lookup_miss")
    a.b("apply_bit")

    a.label("lookup_miss")
    a.str_x(31, 31, 136)

    a.label("apply_bit")
    a.ldr_w(9, 31, 140)
    a.orr_w(9, 9, 28)        # rule |= mask (0x4 default, 0x1 with --happy)
    a.str_w(9, 31, 140)

    # BPF_MAP_UPDATE_ELEM (BPF_ANY = 0)
    zero_attr()
    a.str_w(21, 31, 0)
    a.add_imm(9, 31, 128); a.str_x(9, 31, 8)
    a.add_imm(9, 31, 136); a.str_x(9, 31, 16)
    a.mov_imm64(0, BPF_MAP_UPDATE_ELEM)
    a.add_imm(1, 31, 0)
    a.mov_imm64(2, 32)
    a.mov_imm64(8, SYS_BPF)
    a.svc()
    a.cbz_w(0, "next_arg")
    a.mov_imm64(25, 2)

    a.label("next_arg")
    a.add_imm(22, 22, 1)
    a.b("arg_loop")

    a.label("fail_open")
    a.mov_imm64(0, 1)
    a.mov_imm64(8, SYS_EXIT)
    a.svc()

    a.label("done")
    a.mov_reg(0, 25)
    a.mov_imm64(8, SYS_EXIT)
    a.svc()

    a.resolve()
    assert CODE_OFF + len(a.code) <= DATA_OFF, f"code overflow: {CODE_OFF + len(a.code)} > {DATA_OFF}"

    total_size = DATA_OFF + len(MAP_PATH)
    buf = bytearray(total_size)
    buf[0:4] = b"\x7fELF"
    buf[4] = 2
    buf[5] = 1
    buf[6] = 1
    struct.pack_into(
        "<HHIQQQIHHHHHH", buf, 16,
        2, 183, 1, BASE + CODE_OFF, 64, 0, 0, 64, 56, 1, 0, 0, 0,
    )
    struct.pack_into(
        "<IIQQQQQQ", buf, 64,
        1, 7, 0, BASE, BASE, total_size, total_size, 0x1000,
    )
    buf[CODE_OFF:CODE_OFF + len(a.code)] = a.code
    buf[DATA_OFF:DATA_OFF + len(MAP_PATH)] = MAP_PATH
    return bytes(buf)


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("magisk_modules/enable_doze/bpf_doze_allow")
    elf = build_elf()
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(elf)
    print(f"Wrote {out} ({len(elf)} bytes)")


if __name__ == "__main__":
    main()
