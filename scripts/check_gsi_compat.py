#!/usr/bin/env python3
"""
Offline compatibility checker for DumberOS GSI images (Linux / CI).

Inspects a DumberOS ext4 GSI image (.img, .img.gz, or .img.xz) using `debugfs`
from `e2fsprogs` without flashing or mounting it. Compares key system files
against a known-good baseline (default: 20261215 vanilla31, Android 14 / SDK 34)
and unpacks `com.android.tethering.capex` to inspect its inner
`service-connectivity.jar` and `libnetworkstats.so`.

Exit codes:
  0 = All baseline checks match (safe to update)
  1 = Warnings only (review / smoke-test after updating)
  2 = Critical mismatch or unreadable image (disable affected modules / investigate)
"""
from __future__ import annotations

import argparse
import dataclasses
import gzip
import hashlib
import json
import lzma
import shutil
import subprocess
import sys
import tempfile
import zipfile
from dataclasses import dataclass, field
from enum import Enum, IntEnum
from pathlib import Path
from typing import Any

# ---------------------------------------------------------------------------
# Constants & Magic Headers
# ---------------------------------------------------------------------------

SCHEMA_VERSION = 2

GZIP_MAGIC = b"\x1f\x8b"
XZ_MAGIC = b"\xfd7zXZ\x00"
ANDROID_SPARSE_MAGIC = b"\x3a\xff\x26\xed"  # 0xED26FF3A little-endian
EXT4_SUPERBLOCK_OFFSET = 0x438
EXT4_MAGIC = b"\x53\xef"  # 0xEF53 little-endian
EROFS_SUPERBLOCK_OFFSET = 0x400
EROFS_MAGIC = b"\xe2\xe1\xf5\xe0"  # 0xE0F5E1E2 little-endian


class ExitCode(IntEnum):
    OK = 0
    WARN = 1
    CRITICAL = 2


class Status(str, Enum):
    OK = "OK"
    INFO = "INFO"
    CHANGED = "CHANGED"
    REMOVED = "REMOVED"
    MISSING = "MISSING"
    WARN = "WARN"
    CRITICAL = "CRITICAL"


STATUS_ICONS: dict[Status, str] = {
    Status.OK: "🟢 OK",
    Status.INFO: "🔵 INFO",
    Status.CHANGED: "🟡 CHANGED",
    Status.REMOVED: "🟡 REMOVED",
    Status.MISSING: "⚠️ MISSING",
    Status.WARN: "⚠️ WARN",
    Status.CRITICAL: "🔴 CRITICAL",
}


# ---------------------------------------------------------------------------
# Data Models
# ---------------------------------------------------------------------------


@dataclass(frozen=True)
class BaselineFile:
    path: str
    sha256: str
    module: str
    critical: bool = False
    missing_ok: bool = False
    note: str = ""


@dataclass(frozen=True)
class ApexInnerFile:
    path: str
    sha256: str
    module: str
    note: str


@dataclass(frozen=True)
class InfoPath:
    paths: tuple[str, ...]
    label: str


@dataclass(frozen=True)
class BaselineConfig:
    tag: str
    variant: str
    sdk: str
    files: tuple[BaselineFile, ...]
    apex_inner: tuple[ApexInnerFile, ...]
    info_paths: tuple[InfoPath, ...]

    def to_dict(self) -> dict[str, Any]:
        return {
            "schema_version": SCHEMA_VERSION,
            "tag": self.tag,
            "variant": self.variant,
            "sdk": self.sdk,
            "files": [dataclasses.asdict(f) for f in self.files],
            "apex_inner": [dataclasses.asdict(a) for a in self.apex_inner],
            "info_paths": [
                {"paths": list(ip.paths), "label": ip.label}
                for ip in self.info_paths
            ],
        }

    @classmethod
    def from_dict(cls, data: dict[str, Any]) -> BaselineConfig:
        return cls(
            tag=str(data["tag"]),
            variant=str(data.get("variant", "vanilla31")),
            sdk=str(data["sdk"]),
            files=tuple(
                BaselineFile(
                    path=f["path"],
                    sha256=f["sha256"].lower(),
                    module=f["module"],
                    critical=bool(f.get("critical", False)),
                    missing_ok=bool(f.get("missing_ok", False)),
                    note=str(f.get("note", "")),
                )
                for f in data["files"]
            ),
            apex_inner=tuple(
                ApexInnerFile(
                    path=a["path"],
                    sha256=a["sha256"].lower(),
                    module=a["module"],
                    note=str(a.get("note", "")),
                )
                for a in data.get("apex_inner", [])
            ),
            info_paths=tuple(
                InfoPath(
                    paths=tuple(ip["paths"]) if isinstance(ip.get("paths"), list) else (ip["path"],),
                    label=str(ip["label"]),
                )
                for ip in data.get("info_paths", [])
            ),
        )


@dataclass
class CheckResult:
    path: str
    status: Status
    module: str
    expected: str
    actual: str
    note: str
    expected_full: str = ""
    actual_full: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "path": self.path,
            "status": self.status.value,
            "module": self.module,
            "expected": self.expected,
            "actual": self.actual,
            "expected_full": self.expected_full,
            "actual_full": self.actual_full,
            "note": self.note,
        }


@dataclass
class InfoResult:
    path: str
    label: str
    present: bool
    sha256: str
    sha256_full: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "path": self.path,
            "label": self.label,
            "present": "Yes" if self.present else "No",
            "sha256": self.sha256,
            "sha256_full": self.sha256_full,
        }


# ---------------------------------------------------------------------------
# Default Embedded Baseline (20261215 vanilla31, Android 14 / SDK 34)
# ---------------------------------------------------------------------------

DEFAULT_BASELINE = BaselineConfig(
    tag="20261215",
    variant="vanilla31",
    sdk="34",
    files=(
        BaselineFile(
            path="system/lib64/libaudiopolicymanagerdefault.so",
            sha256="102b690192160dd8a6995979a1a4b38c7dd867be6d013ac5ad5c7a1be4e107ab",
            module="los_dialer_messaging",
            critical=True,
            note=(
                "Patched .so is bind-mounted at boot; mismatch can crash audioserver "
                "or bootloop. Disable module and re-verify offset with patch_audiopolicy.py."
            ),
        ),
        BaselineFile(
            path="system/framework/services.jar",
            sha256="900706d4c743cf3f8f5116280d0077eb22eb92c96b61f21f7a88dbe5d02a2bbc",
            module="power_lock_in_call",
            critical=True,
            note=(
                "Replaces /system/framework/services.jar with OAT whiteouts "
                "(in-call power lock + sw481dp zoom-out); mismatch can bootloop. "
                "Disable module and re-verify with patch_services_power.py & patch_services_zoom.py."
            ),
        ),
        BaselineFile(
            path="system/product/priv-app/Dialer/Dialer.apk",
            sha256="908e5a3d6056908da53a2ff012b2df74131bc412db497d361f6e86a696d1b95b",
            module="los_dialer_messaging",
            critical=False,
            note=(
                "Safe to leave on before updating. Stock Dialer changed "
                "(your module replaces it); verify Dialer opens and places calls afterward."
            ),
        ),
        BaselineFile(
            path="system/product/app/messaging/messaging.apk",
            sha256="e7edb3190e6d849b9451ad4493582934fb6fff3276402ed45118ee7ab95cfd37",
            module="los_dialer_messaging",
            critical=False,
            note=(
                "Safe to leave on before updating. Stock Messaging changed "
                "(your module replaces it); verify SMS/MMS afterward."
            ),
        ),
        BaselineFile(
            path="system/product/overlay/TrebleDisableAutoPowerModes.apk",
            sha256="6888c0153a0a2bc285d6ed94951722cd4ab568805142de23001b066829bcf3a5",
            module="enable_doze",
            critical=False,
            missing_ok=True,
            note=(
                "Overlay changed; review Doze overlay handling. "
                "(If REMOVED, upstream may have fixed Doze — test without module.)"
            ),
        ),
        BaselineFile(
            path="system/apex/com.android.tethering.capex",
            sha256="48c425b39a15c70c528f7bb8ea0df38cc69e7de78cac3b07be3265a7949846f6",
            module="bpf_netmaps_fix",
            critical=False,
            note=(
                "Auto-skips safely on SHA mismatch (enable_doze falls back to bpf_doze_allow). "
                "See inner apex:* rows below."
            ),
        ),
        BaselineFile(
            path="system/system_ext/priv-app/SystemUI/SystemUI.apk",
            sha256="c01848b5af603a7ff5f54c31266386ed2fba480373aa2001bd686befda911e0c",
            module="qin_gestures",
            critical=False,
            note=(
                "Safe to leave on before updating. Re-check tilt-rotate, edge-back, "
                "and lockscreen behavior afterward."
            ),
        ),
    ),
    apex_inner=(
        ApexInnerFile(
            path="javalib/service-connectivity.jar",
            sha256="adb3e23e94bf5f34abab798b62c0369b0f4fb1de573bd7409d8db0111336221c",
            module="bpf_netmaps_fix (Step A+B)",
            note=(
                "Inner JAR changed — bpf_netmaps_fix will auto-skip; re-verify DEX offsets "
                "with patch_service_connectivity.py before rebuilding."
            ),
        ),
        ApexInnerFile(
            path="lib64/libnetworkstats.so",
            sha256="a978bddca1649122406c8723148901db82000d3e8e86de1899929b21f9a70ba8",
            module="bpf_netmaps_fix (Step B)",
            note=(
                "Inner .so changed — bpf_netmaps_fix will auto-skip; re-verify offsets "
                "with patch_libnetworkstats.py before rebuilding."
            ),
        ),
    ),
    info_paths=(
        InfoPath(
            paths=("system/priv-app/DumbdroidUpdater/DumbdroidUpdater.apk",),
            label="OTA updater APK",
        ),
        InfoPath(
            paths=("system/apex/com.android.cellbroadcast.capex",),
            label="Emergency alert TTS APEX (docs/09)",
        ),
        InfoPath(
            paths=(
                "system/system_ext/priv-app/TrebuchetQuickStep/TrebuchetQuickStep.apk",
                "system/system_ext/priv-app/Launcher3QuickStep/Launcher3QuickStep.apk",
                "system/product/priv-app/TrebuchetQuickStep/TrebuchetQuickStep.apk",
            ),
            label="Stock Launcher APK (qin_gestures trust_apps_db sync)",
        ),
        InfoPath(
            paths=("system/apex/com.android.wifi.capex",),
            label="Wi-Fi APEX (wifi_mac_rand RRO target)",
        ),
    ),
)


# ---------------------------------------------------------------------------
# Image Preparation & Filesystem Validation
# ---------------------------------------------------------------------------


def sha256_file(path: Path) -> str:
    """Compute hex SHA-256 of a file in 1 MiB streaming chunks."""
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def short_hash(value: str, length: int = 12) -> str:
    return value[:length] if value else "-"


def detect_image_format(path: Path) -> str:
    """Inspect magic bytes to classify an image file."""
    with path.open("rb") as fh:
        header = fh.read(0x450)

    if header.startswith(GZIP_MAGIC):
        return "gzip"
    if header.startswith(XZ_MAGIC):
        return "xz"
    if header.startswith(ANDROID_SPARSE_MAGIC):
        return "android_sparse"
    if (
        len(header) >= EXT4_SUPERBLOCK_OFFSET + 2
        and header[EXT4_SUPERBLOCK_OFFSET : EXT4_SUPERBLOCK_OFFSET + 2] == EXT4_MAGIC
    ):
        return "ext4"
    if (
        len(header) >= EROFS_SUPERBLOCK_OFFSET + 4
        and header[EROFS_SUPERBLOCK_OFFSET : EROFS_SUPERBLOCK_OFFSET + 4] == EROFS_MAGIC
    ):
        return "erofs"
    return "unknown"


def prepare_raw_ext4_image(image_path: Path, tmp_dir: Path) -> Path:
    """
    Ensure `image_path` is a readable raw ext4 image.
    Transparently decompresses `.gz`/`.xz` or unsparses Android sparse images
    (if `simg2img` is installed) into `tmp_dir`. Raises `RuntimeError` on failure.
    """
    current = image_path
    fmt = detect_image_format(current)

    if fmt in ("gzip", "xz"):
        decompressed = tmp_dir / "decompressed_system.img"
        opener = gzip.open if fmt == "gzip" else lzma.open
        print(f"Info: Decompressing {fmt} image {current.name}...", file=sys.stderr)
        with opener(current, "rb") as src, decompressed.open("wb") as dst:
            shutil.copyfileobj(src, dst, length=4 * 1024 * 1024)
        current = decompressed
        fmt = detect_image_format(current)

    if fmt == "android_sparse":
        simg2img = shutil.which("simg2img")
        if not simg2img:
            raise RuntimeError(
                f"{image_path.name} is an Android sparse image, which debugfs cannot read directly. "
                "Install `android-sdk-libsparse-utils` (simg2img) or unsparse it before running."
            )
        unsparsed = tmp_dir / "unsparsed_system.img"
        print(f"Info: Unsparsing Android sparse image via {simg2img}...", file=sys.stderr)
        proc = subprocess.run(
            [simg2img, str(current), str(unsparsed)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        if proc.returncode != 0 or not unsparsed.exists():
            raise RuntimeError(f"simg2img failed: {proc.stderr.strip() or proc.stdout.strip()}")
        current = unsparsed
        fmt = detect_image_format(current)

    if fmt == "erofs":
        raise RuntimeError(
            f"{image_path.name} is an EROFS image. `debugfs` only inspects ext4 images; "
            "switch extraction to `fsck.erofs --extract` / `dump.erofs`."
        )

    if fmt != "ext4":
        raise RuntimeError(
            f"{image_path.name} is not a recognized ext4 image (detected format: {fmt}). "
            "Check that the download and decompression completed cleanly."
        )

    # Confirm debugfs can actually open the filesystem root.
    probe = subprocess.run(
        ["debugfs", "-R", "stat /", str(current)],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )
    if probe.returncode != 0 or "Inode:" not in probe.stdout:
        detail = (probe.stderr or probe.stdout).strip()
        raise RuntimeError(f"debugfs could not open ext4 root of {current.name}: {detail}")

    return current


# ---------------------------------------------------------------------------
# debugfs Wrappers
# ---------------------------------------------------------------------------


def _quote_debugfs_arg(arg: str) -> str:
    return '"' + arg.replace("\\", "\\\\").replace('"', '\\"') + '"'


def debugfs_dump(image: Path, internal_path: str, out_file: Path) -> bool:
    """Dump a file from an ext4 image using debugfs. Returns True if extracted."""
    rel = internal_path.lstrip("/")
    for cand in (f"/{rel}", rel):
        if out_file.exists():
            out_file.unlink()
        cmd = f"dump {_quote_debugfs_arg(cand)} {_quote_debugfs_arg(str(out_file))}"
        proc = subprocess.run(
            ["debugfs", "-R", cmd, str(image)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        if proc.returncode == 0 and out_file.exists() and out_file.stat().st_size > 0:
            return True
    return False


def debugfs_cat(image: Path, internal_path: str) -> str | None:
    """Read a text file from an ext4 image using debugfs."""
    cand = "/" + internal_path.lstrip("/")
    proc = subprocess.run(
        ["debugfs", "-R", f"cat {_quote_debugfs_arg(cand)}", str(image)],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )
    if proc.returncode == 0 and proc.stdout:
        return proc.stdout
    return None


def parse_build_prop(text: str) -> dict[str, str]:
    props: dict[str, str] = {}
    for raw_line in text.splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, val = line.split("=", 1)
        props[key.strip()] = val.strip()
    return props


def resolve_rom_version(props: dict[str, str]) -> str:
    for key in (
        "ro.dumberos.version",
        "ro.lineage.version",
        "ro.modversion",
        "ro.build.display.id",
    ):
        val = props.get(key)
        if val:
            return val
    return "unknown"


# ---------------------------------------------------------------------------
# CAPEX / APEX Inspection
# ---------------------------------------------------------------------------


def extract_apex_payload(capex_path: Path, tmp_dir: Path) -> tuple[Path | None, str | None]:
    """
    Unpack a `.capex` or `.apex` archive and return `(apex_payload_path, error_message)`.
    """
    try:
        with zipfile.ZipFile(capex_path, "r") as zf:
            names = zf.namelist()
            if "original_apex" in names:
                orig_apex = tmp_dir / "original_apex"
                orig_apex.write_bytes(zf.read("original_apex"))
            elif "apex_payload.img" in names:
                orig_apex = capex_path
            else:
                return None, f"Unexpected CAPEX structure (entries: {', '.join(names[:6])})."

        payload_img = tmp_dir / "apex_payload.img"
        with zipfile.ZipFile(orig_apex, "r") as af:
            if "apex_payload.img" not in af.namelist():
                return None, "`apex_payload.img` not found inside `original_apex`."
            payload_img.write_bytes(af.read("apex_payload.img"))

        payload_fmt = detect_image_format(payload_img)
        if payload_fmt == "erofs":
            return None, "`apex_payload.img` uses EROFS (unsupported by `debugfs`)."
        if payload_fmt != "ext4":
            return None, f"`apex_payload.img` has unexpected filesystem format: `{payload_fmt}`."

        return payload_img, None
    except Exception as exc:
        return None, f"Failed to unpack CAPEX: {exc}"


def inspect_tethering_capex(
    capex_path: Path,
    apex_inner: tuple[ApexInnerFile, ...],
    tmp_dir: Path,
) -> list[CheckResult]:
    """Inspect inner binaries inside `com.android.tethering.capex`."""
    payload_img, err = extract_apex_payload(capex_path, tmp_dir)
    if err or payload_img is None:
        return [
            CheckResult(
                path="apex:com.android.tethering.capex",
                status=Status.WARN,
                module="bpf_netmaps_fix",
                expected="-",
                actual="ERROR",
                note=err or "Could not extract apex_payload.img.",
            )
        ]

    results: list[CheckResult] = []
    for entry in apex_inner:
        out = tmp_dir / ("apex_" + Path(entry.path).name)
        if not debugfs_dump(payload_img, entry.path, out):
            results.append(
                CheckResult(
                    path=f"apex:{entry.path}",
                    status=Status.WARN,
                    module=entry.module,
                    expected=short_hash(entry.sha256),
                    actual="MISSING",
                    expected_full=entry.sha256,
                    note="Could not extract from `apex_payload.img`.",
                )
            )
            continue

        actual = sha256_file(out)
        matched = actual == entry.sha256
        results.append(
            CheckResult(
                path=f"apex:{entry.path}",
                status=Status.OK if matched else Status.CHANGED,
                module=entry.module,
                expected=short_hash(entry.sha256),
                actual=short_hash(actual),
                expected_full=entry.sha256,
                actual_full=actual,
                note="Exact match with baseline." if matched else entry.note,
            )
        )
    return results


# ---------------------------------------------------------------------------
# Core Comparison & Baseline Generation
# ---------------------------------------------------------------------------


def run_compat_checks(
    raw_image: Path,
    baseline: BaselineConfig,
    tmp_dir: Path,
) -> tuple[dict[str, str], list[CheckResult], list[InfoResult], ExitCode]:
    """Run all compatibility checks against `raw_image`."""
    results: list[CheckResult] = []
    info: list[InfoResult] = []
    exit_code = ExitCode.OK

    # 1. Read and verify system/build.prop
    bp_text = debugfs_cat(raw_image, "system/build.prop")
    if not bp_text:
        raise RuntimeError(
            "Could not read `system/build.prop` from the ext4 image. "
            "Verify this is a system/GSI image (not boot/vendor/super)."
        )

    props = parse_build_prop(bp_text)
    sdk = props.get("ro.build.version.sdk", "")
    if sdk == baseline.sdk:
        results.append(
            CheckResult(
                path="system/build.prop (ro.build.version.sdk)",
                status=Status.OK,
                module="ALL",
                expected=baseline.sdk,
                actual=sdk,
                note=f"Matches Android SDK {baseline.sdk}.",
            )
        )
    elif sdk:
        exit_code = ExitCode.CRITICAL
        results.append(
            CheckResult(
                path="system/build.prop (ro.build.version.sdk)",
                status=Status.CRITICAL,
                module="ALL",
                expected=baseline.sdk,
                actual=sdk,
                note=(
                    f"Android API level changed ({baseline.sdk} -> {sdk}) — "
                    f"do NOT flash modules built for API {baseline.sdk}!"
                ),
            )
        )
    else:
        exit_code = max(exit_code, ExitCode.WARN)
        results.append(
            CheckResult(
                path="system/build.prop (ro.build.version.sdk)",
                status=Status.WARN,
                module="ALL",
                expected=baseline.sdk,
                actual="UNKNOWN",
                note="Could not find `ro.build.version.sdk` in `system/build.prop`.",
            )
        )

    # 2. Check baseline system files
    capex_path: Path | None = None
    capex_result_idx: int | None = None

    for idx, entry in enumerate(baseline.files):
        out = tmp_dir / f"file_{idx}_{Path(entry.path).name}"
        found = debugfs_dump(raw_image, entry.path, out)
        if not found:
            if entry.missing_ok:
                status = Status.REMOVED
                note = "Overlay removed! Upstream may have fixed this — verify on device."
                exit_code = max(exit_code, ExitCode.WARN)
            elif entry.critical:
                status = Status.CRITICAL
                note = f"Expected critical file missing from image. {entry.note}"
                exit_code = ExitCode.CRITICAL
            else:
                status = Status.MISSING
                note = entry.note
                exit_code = max(exit_code, ExitCode.WARN)

            results.append(
                CheckResult(
                    path=entry.path,
                    status=status,
                    module=entry.module,
                    expected=short_hash(entry.sha256),
                    actual="MISSING",
                    expected_full=entry.sha256,
                    note=note,
                )
            )
            continue

        if entry.path.endswith("com.android.tethering.capex"):
            capex_path = out
            capex_result_idx = len(results)

        actual = sha256_file(out)
        if actual == entry.sha256:
            results.append(
                CheckResult(
                    path=entry.path,
                    status=Status.OK,
                    module=entry.module,
                    expected=short_hash(entry.sha256),
                    actual=short_hash(actual),
                    expected_full=entry.sha256,
                    actual_full=actual,
                    note="Exact match with baseline.",
                )
            )
        else:
            status = Status.CRITICAL if entry.critical else Status.CHANGED
            if entry.critical:
                exit_code = ExitCode.CRITICAL
            results.append(
                CheckResult(
                    path=entry.path,
                    status=status,
                    module=entry.module,
                    expected=short_hash(entry.sha256),
                    actual=short_hash(actual),
                    expected_full=entry.sha256,
                    actual_full=actual,
                    note=entry.note,
                )
            )

    # 3. Deep-inspect inner APEX files for bpf_netmaps_fix
    if capex_path and capex_path.exists() and baseline.apex_inner:
        apex_results = inspect_tethering_capex(capex_path, baseline.apex_inner, tmp_dir)
        results.extend(apex_results)

        all_inner_ok = bool(apex_results) and all(r.status == Status.OK for r in apex_results)
        if capex_result_idx is not None and results[capex_result_idx].status == Status.CHANGED:
            if all_inner_ok:
                # Outer .capex changed only from build timestamp / re-signing; inner binaries match.
                results[capex_result_idx].status = Status.INFO
                results[capex_result_idx].note = (
                    "Outer `.capex` re-packed/re-signed, but inner `service-connectivity.jar` "
                    "and `libnetworkstats.so` are identical to baseline (no binary drift)."
                )
            else:
                exit_code = max(exit_code, ExitCode.WARN)

        if not all_inner_ok:
            exit_code = max(exit_code, ExitCode.WARN)

    # Recompute exit code from final statuses so downgrading outer .capex to INFO is reflected.
    exit_code = ExitCode.OK
    for r in results:
        if r.status == Status.CRITICAL:
            exit_code = ExitCode.CRITICAL
            break
        if r.status in (Status.CHANGED, Status.REMOVED, Status.MISSING, Status.WARN):
            exit_code = max(exit_code, ExitCode.WARN)

    # 4. Informational checks (supports fallback candidate paths)
    for idx, ipath in enumerate(baseline.info_paths):
        matched_path = ipath.paths[0]
        found = False
        digest_full = ""
        for cand_idx, cand in enumerate(ipath.paths):
            out = tmp_dir / f"info_{idx}_{cand_idx}_{Path(cand).name}"
            if debugfs_dump(raw_image, cand, out):
                matched_path = cand
                found = True
                digest_full = sha256_file(out)
                break
        info.append(
            InfoResult(
                path=matched_path,
                label=ipath.label,
                present=found,
                sha256=short_hash(digest_full) if found else "-",
                sha256_full=digest_full,
            )
        )

    return props, results, info, exit_code


def generate_baseline_from_image(
    raw_image: Path,
    template: BaselineConfig,
    tag: str,
    tmp_dir: Path,
) -> BaselineConfig:
    """Build a fresh `BaselineConfig` by hashing the tracked files inside `raw_image`."""
    bp_text = debugfs_cat(raw_image, "system/build.prop")
    if not bp_text:
        raise RuntimeError("Could not read `system/build.prop` while generating baseline.")
    props = parse_build_prop(bp_text)
    sdk = props.get("ro.build.version.sdk", template.sdk)

    new_files: list[BaselineFile] = []
    capex_path: Path | None = None
    for idx, entry in enumerate(template.files):
        out = tmp_dir / f"gen_{idx}_{Path(entry.path).name}"
        if not debugfs_dump(raw_image, entry.path, out):
            print(f"Warning: {entry.path} not found in image; skipping from baseline.", file=sys.stderr)
            continue
        if entry.path.endswith("com.android.tethering.capex"):
            capex_path = out
        new_files.append(dataclasses.replace(entry, sha256=sha256_file(out)))

    new_apex_inner: list[ApexInnerFile] = []
    if capex_path and capex_path.exists():
        payload_img, err = extract_apex_payload(capex_path, tmp_dir)
        if err or payload_img is None:
            print(f"Warning: Could not inspect CAPEX inner files: {err}", file=sys.stderr)
        else:
            for entry in template.apex_inner:
                out = tmp_dir / ("gen_apex_" + Path(entry.path).name)
                if debugfs_dump(payload_img, entry.path, out):
                    new_apex_inner.append(dataclasses.replace(entry, sha256=sha256_file(out)))
                else:
                    print(f"Warning: apex:{entry.path} not found; skipping.", file=sys.stderr)

    return BaselineConfig(
        tag=tag,
        variant=template.variant,
        sdk=sdk,
        files=tuple(new_files),
        apex_inner=tuple(new_apex_inner),
        info_paths=template.info_paths,
    )


# ---------------------------------------------------------------------------
# Report Rendering
# ---------------------------------------------------------------------------


def _md_escape(text: str) -> str:
    return text.replace("|", "\\|").replace("\n", " ")


def render_markdown(
    tag: str,
    baseline: BaselineConfig,
    props: dict[str, str],
    results: list[CheckResult],
    info: list[InfoResult],
    exit_code: ExitCode,
) -> str:
    verdict = {
        ExitCode.OK: f"🟢 **ALL OK** — every tracked binary matches baseline `{baseline.tag}`.",
        ExitCode.WARN: "🟡 **WARNINGS** — review changed/removed files below before updating.",
        ExitCode.CRITICAL: "🔴 **CRITICAL MISMATCH** — disable flagged module(s) before installing this ROM.",
    }[exit_code]

    lines = [
        f"## DumberOS ROM Compatibility Report — `{tag}`",
        "",
        f"**Verdict:** {verdict}",
        "",
        "### Image Metadata",
        f"- **ROM version:** `{resolve_rom_version(props)}`",
        f"- **Android SDK:** `{props.get('ro.build.version.sdk', 'unknown')}` (baseline: `{baseline.sdk}`)",
        f"- **Security patch:** `{props.get('ro.build.version.security_patch', 'unknown')}`",
        f"- **Build date:** `{props.get('ro.build.date', 'unknown')}`",
        f"- **Display ID:** `{props.get('ro.build.display.id', 'unknown')}`",
        f"- **Baseline compared:** `{baseline.tag}` (`{baseline.variant}`)",
        "",
        "### Module & File Checks",
        "| Status | Module | File | Expected | Actual | Notes |",
        "| --- | --- | --- | --- | --- | --- |",
    ]
    for r in results:
        icon = STATUS_ICONS.get(r.status, r.status.value)
        lines.append(
            f"| {icon} | `{_md_escape(r.module)}` | `{_md_escape(r.path)}` "
            f"| `{_md_escape(r.expected)}` | `{_md_escape(r.actual)}` | {_md_escape(r.note)} |"
        )

    critical_mods = sorted({r.module for r in results if r.status == Status.CRITICAL})
    warn_rows = [r for r in results if r.status in (Status.CHANGED, Status.REMOVED, Status.MISSING, Status.WARN)]
    info_rows = [r for r in results if r.status == Status.INFO]

    lines.extend(["", "### What To Do"])
    if critical_mods:
        mods_str = ", ".join(f"`{m}`" for m in critical_mods)
        lines.append(
            f"- **Before updating:** turn **OFF** {mods_str} in **F22 Toolkit → System** "
            "(or Magisk) so the update can't bootloop or crash system services."
        )
    else:
        lines.append("- **Before updating:** no critical mismatches found — safe to keep all modules enabled.")
    if warn_rows:
        lines.append(
            "- **Yellow alerts (`CHANGED` / `REMOVED` / `WARN`):** no need to disable modules before updating. "
            "Read each row's **Notes** column and smoke-test that feature after rebooting "
            "(if `REMOVED`, DumberOS may have fixed it upstream)."
        )
    if info_rows:
        lines.append(
            "- **Blue notes (`INFO`):** wrapper/packaging changed, but underlying patched binaries are identical to baseline."
        )
    lines.append(f"- **Green (`OK`):** exact match with the `{baseline.tag}` baseline — no action needed.")

    lines.extend(
        [
            "",
            "### Additional Info",
            "| Item | Present | SHA-256 (prefix) |",
            "| --- | --- | --- |",
        ]
    )
    for item in info:
        present_str = "Yes" if item.present else "No"
        lines.append(
            f"| `{_md_escape(item.label)}` (`{_md_escape(item.path)}`) | {present_str} | `{item.sha256}` |"
        )

    lines.extend(
        [
            "",
            "### Unaffected by GSI Updates",
            "- `hide_broken_sensors` (`/vendor` partition — only re-check on vendor/firmware updates)",
            "- `wifi_mac_rand` (static product RRO — verify connected MAC randomization toggle remains visible)",
            "- `qin_gestures` (app works regardless; re-check SystemUI edge-back/rotate/lockscreen if `SystemUI.apk` changed)",
            "- `key_power_button_action=0` & Emergency alert TTS mute (re-toggle in F22 Toolkit System tab if reset)",
            "",
            (
                "> **Reminder:** Never blindly auto-patch `services.jar`, `libaudiopolicymanagerdefault.so`, "
                "or `com.android.tethering.capex` without verifying offsets, running "
                "`dex2oat64 --compiler-filter=verify`, and testing on-device."
            ),
        ]
    )
    return "\n".join(lines) + "\n"


# ---------------------------------------------------------------------------
# CLI Entry Point
# ---------------------------------------------------------------------------


def build_arg_parser() -> argparse.ArgumentParser:
    ap = argparse.ArgumentParser(
        description="Offline compatibility checker for DumberOS GSI images (ext4 / .img.gz / .img.xz).",
    )
    ap.add_argument(
        "--image",
        help="Path to GSI image (.img, .img.gz, or .img.xz; sparse images auto-converted if simg2img is available).",
    )
    ap.add_argument("--tag", default="unknown", help="DumberOS release tag (e.g. 20261231).")
    ap.add_argument(
        "--baseline",
        help="Optional path to a JSON baseline file (defaults to embedded 20261215 vanilla31 baseline).",
    )
    ap.add_argument("--markdown-out", default="", help="Write Markdown report to this file.")
    ap.add_argument("--json-out", default="", help="Write JSON report to this file.")
    ap.add_argument(
        "--dump-baseline",
        action="store_true",
        help="Print the active baseline configuration as JSON and exit.",
    )
    ap.add_argument(
        "--generate-baseline",
        action="store_true",
        help="Hash tracked files in --image and print a fresh baseline JSON for --tag.",
    )
    ap.add_argument(
        "--quiet",
        action="store_true",
        help="Suppress printing the Markdown report to stdout.",
    )
    return ap


def load_baseline(path_str: str | None) -> BaselineConfig:
    if not path_str:
        return DEFAULT_BASELINE
    data = json.loads(Path(path_str).read_text(encoding="utf-8"))
    return BaselineConfig.from_dict(data)


def main(argv: list[str] | None = None) -> int:
    ap = build_arg_parser()
    args = ap.parse_args(argv)

    try:
        baseline = load_baseline(args.baseline)
    except Exception as exc:
        print(f"ERROR: Failed to load baseline: {exc}", file=sys.stderr)
        return int(ExitCode.CRITICAL)

    if args.dump_baseline:
        print(json.dumps(baseline.to_dict(), indent=2))
        return int(ExitCode.OK)

    if not args.image:
        ap.error("--image is required unless --dump-baseline is set.")

    image = Path(args.image)
    if not image.is_file():
        print(f"ERROR: Image not found: {image}", file=sys.stderr)
        return int(ExitCode.CRITICAL)

    if not shutil.which("debugfs"):
        print(
            "ERROR: `debugfs` not found in PATH. Install `e2fsprogs` (e.g. `sudo apt-get install e2fsprogs`).",
            file=sys.stderr,
        )
        return int(ExitCode.CRITICAL)

    try:
        with tempfile.TemporaryDirectory(prefix="gsi_compat_") as td:
            tmp_dir = Path(td)
            raw_image = prepare_raw_ext4_image(image, tmp_dir)

            if args.generate_baseline:
                new_baseline = generate_baseline_from_image(raw_image, baseline, args.tag, tmp_dir)
                print(json.dumps(new_baseline.to_dict(), indent=2))
                return int(ExitCode.OK)

            props, results, info, exit_code = run_compat_checks(raw_image, baseline, tmp_dir)
    except RuntimeError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return int(ExitCode.CRITICAL)

    md = render_markdown(args.tag, baseline, props, results, info, exit_code)
    if not args.quiet:
        print(md)

    if args.markdown_out:
        out_md = Path(args.markdown_out)
        out_md.parent.mkdir(parents=True, exist_ok=True)
        out_md.write_text(md, encoding="utf-8")

    if args.json_out:
        out_json = Path(args.json_out)
        out_json.parent.mkdir(parents=True, exist_ok=True)
        payload = {
            "schema_version": SCHEMA_VERSION,
            "tag": args.tag,
            "baseline_tag": baseline.tag,
            "baseline_variant": baseline.variant,
            "exit_code": int(exit_code),
            "props": props,
            "results": [r.to_dict() for r in results],
            "info": [i.to_dict() for i in info],
        }
        out_json.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")

    return int(exit_code)


if __name__ == "__main__":
    raise SystemExit(main())