#!/usr/bin/env python3
"""
Offline compatibility checker for DumberOS GSI images (Linux / CI).

Inspects an ext4 GSI image (.img) using `debugfs` (from e2fsprogs) without
flashing or mounting it, compares key files against the 20261215 vanilla31
baseline, and also unpacks com.android.tethering.capex to inspect inner
service-connectivity.jar and libnetworkstats.so.

Exit codes:
  0 = All baseline checks match
  1 = Warnings only (review / re-check after updating)
  2 = Critical mismatch (disable affected module(s) before updating)
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

BASELINE_TAG = "20261215"
BASELINE_SDK = "34"

# Paths are relative to the ext4 root inside the GSI image.
BASELINE_FILES = [
    {
        "path": "system/lib64/libaudiopolicymanagerdefault.so",
        "sha256": "102b690192160dd8a6995979a1a4b38c7dd867be6d013ac5ad5c7a1be4e107ab",
        "module": "los_dialer_messaging",
        "critical": True,
        "note": "Patched .so is bind-mounted at boot; mismatch can crash audioserver or bootloop.",
    },
    {
        "path": "system/framework/services.jar",
        "sha256": "900706d4c743cf3f8f5116280d0077eb22eb92c96b61f21f7a88dbe5d02a2bbc",
        "module": "power_lock_in_call",
        "critical": True,
        "note": "Replaces /system/framework/services.jar with OAT whiteouts; mismatch can bootloop.",
    },
    {
        "path": "system/product/priv-app/Dialer/Dialer.apk",
        "sha256": "908e5a3d6056908da53a2ff012b2df74131bc412db497d361f6e86a696d1b95b",
        "module": "los_dialer_messaging",
        "critical": False,
        "note": "Safe to leave on before updating. Stock Dialer changed (your module replaces it); verify Dialer opens normally afterward.",
    },
    {
        "path": "system/product/app/messaging/messaging.apk",
        "sha256": "e7edb3190e6d849b9451ad4493582934fb6fff3276402ed45118ee7ab95cfd37",
        "module": "los_dialer_messaging",
        "critical": False,
        "note": "Safe to leave on before updating. Stock Messaging changed (your module replaces it); verify Messaging opens normally afterward.",
    },
    {
        "path": "system/product/overlay/TrebleDisableAutoPowerModes.apk",
        "sha256": "6888c0153a0a2bc285d6ed94951722cd4ab568805142de23001b066829bcf3a5",
        "module": "enable_doze",
        "critical": False,
        "missing_ok": True,
        "note": "If REMOVED, Doze may be fixed upstream! If changed, review Doze overlay handling.",
    },
    {
        "path": "system/apex/com.android.tethering.capex",
        "sha256": "48c425b39a15c70c528f7bb8ea0df38cc69e7de78cac3b07be3265a7949846f6",
        "module": "bpf_netmaps_fix",
        "critical": False,
        "note": "Auto-skips safely on SHA mismatch (enable_doze falls back to bpf_doze_allow).",
    },
    {
        "path": "system/system_ext/priv-app/SystemUI/SystemUI.apk",
        "sha256": "c01848b5af603a7ff5f54c31266386ed2fba480373aa2001bd686befda911e0c",
        "module": "qin_gestures",
        "critical": False,
        "note": "Safe to leave on before updating. Re-check rotate button, edge-back, and lockscreen afterward.",
    },
]

APEX_INNER_BASELINE = [
    {
        "path": "javalib/service-connectivity.jar",
        "sha256": "adb3e23e94bf5f34abab798b62c0369b0f4fb1de573bd7409d8db0111336221c",
        "module": "bpf_netmaps_fix (Step A+B)",
        "note": "If unchanged, service-connectivity.jar patch still applies cleanly.",
    },
    {
        "path": "lib64/libnetworkstats.so",
        "sha256": "a978bddca1649122406c8723148901db82000d3e8e86de1899929b21f9a70ba8",
        "module": "bpf_netmaps_fix (Step B)",
        "note": "If unchanged, libnetworkstats.so patch still applies cleanly.",
    },
]

INFO_PATHS = [
    ("system/priv-app/DumbdroidUpdater/DumbdroidUpdater.apk", "OTA updater APK"),
    ("system/apex/com.android.cellbroadcast.capex", "Emergency alert TTS APEX (docs/09)"),
]


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def debugfs_dump(image: Path, internal_path: str, out_file: Path) -> bool:
    """Dump a file from an ext4 image using debugfs. Returns True if extracted."""
    candidates = [internal_path.lstrip("/"), "/" + internal_path.lstrip("/")]
    for cand in candidates:
        if out_file.exists():
            out_file.unlink()
        proc = subprocess.run(
            ["debugfs", "-R", f"dump {cand} {out_file}", str(image)],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        if proc.returncode == 0 and out_file.exists() and out_file.stat().st_size > 0:
            return True
    return False


def debugfs_cat(image: Path, internal_path: str) -> str | None:
    proc = subprocess.run(
        ["debugfs", "-R", f"cat /{internal_path.lstrip('/')}", str(image)],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )
    if proc.returncode == 0 and proc.stdout:
        return proc.stdout
    return None


def parse_build_prop(text: str) -> dict[str, str]:
    props: dict[str, str] = {}
    for line in text.splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        props[k.strip()] = v.strip()
    return props


def inspect_tethering_capex(capex_path: Path, tmp: Path) -> list[dict]:
    results = []
    try:
        with zipfile.ZipFile(capex_path, "r") as zf:
            names = zf.namelist()
            if "original_apex" in names:
                orig_apex = tmp / "original_apex"
                orig_apex.write_bytes(zf.read("original_apex"))
            elif "apex_payload.img" in names:
                orig_apex = capex_path
            else:
                return [
                    {
                        "path": "com.android.tethering.capex (inner)",
                        "status": "WARN",
                        "module": "bpf_netmaps_fix",
                        "actual": "",
                        "expected": "",
                        "note": f"Unexpected CAPEX structure: {names}",
                    }
                ]

        payload_img = tmp / "apex_payload.img"
        with zipfile.ZipFile(orig_apex, "r") as af:
            if "apex_payload.img" not in af.namelist():
                return [
                    {
                        "path": "com.android.tethering.capex -> apex_payload.img",
                        "status": "WARN",
                        "module": "bpf_netmaps_fix",
                        "actual": "",
                        "expected": "",
                        "note": "apex_payload.img not found inside original_apex.",
                    }
                ]
            payload_img.write_bytes(af.read("apex_payload.img"))

        for entry in APEX_INNER_BASELINE:
            out = tmp / Path(entry["path"]).name
            ok = debugfs_dump(payload_img, entry["path"], out)
            if not ok:
                results.append(
                    {
                        "path": f"apex:{entry['path']}",
                        "status": "WARN",
                        "module": entry["module"],
                        "actual": "MISSING",
                        "expected": entry["sha256"][:12],
                        "note": "Could not extract from apex_payload.img.",
                    }
                )
                continue
            actual = sha256_file(out)
            matched = actual == entry["sha256"]
            results.append(
                {
                    "path": f"apex:{entry['path']}",
                    "status": "OK" if matched else "CHANGED",
                    "module": entry["module"],
                    "actual": actual[:12],
                    "expected": entry["sha256"][:12],
                    "note": "Matches baseline." if matched else entry["note"],
                }
            )
    except Exception as exc:
        results.append(
            {
                "path": "apex:com.android.tethering.capex",
                "status": "WARN",
                "module": "bpf_netmaps_fix",
                "actual": "ERROR",
                "expected": "",
                "note": f"Failed to inspect CAPEX: {exc}",
            }
        )
    return results


def render_markdown(tag: str, props: dict[str, str], results: list[dict], info: list[dict], exit_code: int) -> str:
    verdict = {
        0: "🟢 **ALL OK** — every baseline hash matches `20261215`.",
        1: "🟡 **WARNINGS** — review changed files below before updating.",
        2: "🔴 **CRITICAL MISMATCH** — disable flagged module(s) before installing this ROM.",
    }[exit_code]

    icon = {"OK": "🟢 OK", "CHANGED": "🟡 CHANGED", "CRITICAL": "🔴 CRITICAL", "REMOVED": "🟡 REMOVED", "MISSING": "⚠️ MISSING", "WARN": "⚠️ WARN"}
    lines = [
        f"## DumberOS ROM Compatibility Report — `{tag}`",
        "",
        f"**Verdict:** {verdict}",
        "",
        "### Image Metadata",
        f"- **ROM version:** `{props.get('ro.dumberos.version', 'unknown')}`",
        f"- **Android SDK:** `{props.get('ro.build.version.sdk', 'unknown')}` (baseline: `{BASELINE_SDK}`)",
        f"- **Build date:** `{props.get('ro.build.date', 'unknown')}`",
        f"- **Display ID:** `{props.get('ro.build.display.id', 'unknown')}`",
        f"- **Baseline compared:** `{BASELINE_TAG}` (`vanilla31`)",
        "",
        "### Module & File Checks",
        "| Status | Module | File | Expected | Actual | Notes |",
        "| --- | --- | --- | --- | --- | --- |",
    ]
    for r in results:
        st = icon.get(r["status"], r["status"])
        lines.append(
            f"| {st} | `{r['module']}` | `{r['path']}` | `{r['expected']}` | `{r['actual']}` | {r['note']} |"
        )

    critical_mods = sorted({r["module"] for r in results if r["status"] == "CRITICAL"})
    changed_rows = [r for r in results if r["status"] in ("CHANGED", "REMOVED")]

    lines.extend(
        [
            "",
            "### What To Do",
        ]
    )
    if critical_mods:
        mods_str = ", ".join(f"`{m}`" for m in critical_mods)
        lines.append(f"- **Before updating:** turn **OFF** {mods_str} in **F22 Toolkit → System** (or Magisk) so the update can't bootloop or crash system services.")
    else:
        lines.append("- **Before updating:** no critical mismatches found — safe to keep all modules enabled.")
    if changed_rows:
        lines.append("- **Yellow alerts (`CHANGED` / `REMOVED`):** no need to turn anything off before updating. Read the row's **Notes** column and smoke-test that feature after rebooting (if `REMOVED`, DumberOS may have fixed it upstream).")
    lines.append("- **Green (`OK`):** exact match with the `20261215` baseline — no action needed.")

    lines.extend(
        [
            "",
            "### Additional Info",
            "| Item | Present | SHA-256 (prefix) |",
            "| --- | --- | --- |",
        ]
    )
    for item in info:
        lines.append(f"| `{item['label']}` (`{item['path']}`) | {item['present']} | `{item['sha256']}` |")

    lines.extend(
        [
            "",
            "### Unaffected by GSI Updates",
            "- `hide_broken_sensors` (`/vendor` partition — only re-check on vendor/firmware updates)",
            "- `wifi_mac_rand` (static product RRO — verify connected MAC randomization toggle remains visible)",
            "- `qin_gestures` (app works regardless; re-check SystemUI edge-back/rotate if `SystemUI.apk` changed)",
            "- `key_power_button_action=0` & Emergency alert TTS mute (re-toggle in F22 Toolkit System tab if reset)",
            "",
            "> **Reminder:** Never blindly auto-patch `services.jar`, `libaudiopolicymanagerdefault.so`, or `com.android.tethering.capex` without verifying offsets, running `dex2oat64 --compiler-filter=verify`, and testing on-device.",
        ]
    )
    return "\n".join(lines) + "\n"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--image", required=True, help="Path to uncompressed ext4 .img file")
    ap.add_argument("--tag", default="unknown", help="DumberOS release tag")
    ap.add_argument("--markdown-out", default="", help="Write Markdown report here")
    ap.add_argument("--json-out", default="", help="Write JSON report here")
    args = ap.parse_args()

    image = Path(args.image)
    if not image.is_file():
        print(f"ERROR: Image not found: {image}", file=sys.stderr)
        return 2

    results: list[dict] = []
    info: list[dict] = []
    exit_code = 0

    with tempfile.TemporaryDirectory() as td:
        tmp = Path(td)

        # 1. Read system/build.prop
        bp_text = debugfs_cat(image, "system/build.prop") or ""
        props = parse_build_prop(bp_text)
        sdk = props.get("ro.build.version.sdk", "")
        if sdk and sdk != BASELINE_SDK:
            exit_code = 2
            results.append(
                {
                    "path": "system/build.prop (ro.build.version.sdk)",
                    "status": "CRITICAL",
                    "module": "ALL",
                    "expected": BASELINE_SDK,
                    "actual": sdk,
                    "note": "Android API level changed — do NOT flash modules built for API 34!",
                }
            )
        else:
            results.append(
                {
                    "path": "system/build.prop (ro.build.version.sdk)",
                    "status": "OK" if sdk == BASELINE_SDK else "WARN",
                    "module": "ALL",
                    "expected": BASELINE_SDK,
                    "actual": sdk or "UNKNOWN",
                    "note": "Matches Android 14 / API 34." if sdk == BASELINE_SDK else "Could not read SDK version.",
                }
            )
            if sdk != BASELINE_SDK:
                exit_code = max(exit_code, 1)

        # 2. Check baseline files
        capex_path: Path | None = None
        for entry in BASELINE_FILES:
            out = tmp / Path(entry["path"]).name
            found = debugfs_dump(image, entry["path"], out)
            if not found:
                if entry.get("missing_ok"):
                    status = "REMOVED"
                    note = "Overlay removed! Upstream may have fixed this — verify on device."
                    exit_code = max(exit_code, 1)
                else:
                    status = "CRITICAL" if entry["critical"] else "MISSING"
                    note = entry["note"]
                    exit_code = max(exit_code, 2 if entry["critical"] else 1)
                results.append(
                    {
                        "path": entry["path"],
                        "status": status,
                        "module": entry["module"],
                        "expected": entry["sha256"][:12],
                        "actual": "MISSING",
                        "note": note,
                    }
                )
                continue

            if entry["path"].endswith("com.android.tethering.capex"):
                capex_path = tmp / "com.android.tethering.capex"
                out.rename(capex_path)
                out = capex_path

            actual = sha256_file(out)
            if actual == entry["sha256"]:
                results.append(
                    {
                        "path": entry["path"],
                        "status": "OK",
                        "module": entry["module"],
                        "expected": entry["sha256"][:12],
                        "actual": actual[:12],
                        "note": "Exact match with baseline.",
                    }
                )
            else:
                st = "CRITICAL" if entry["critical"] else "CHANGED"
                exit_code = max(exit_code, 2 if entry["critical"] else 1)
                results.append(
                    {
                        "path": entry["path"],
                        "status": st,
                        "module": entry["module"],
                        "expected": entry["sha256"][:12],
                        "actual": actual[:12],
                        "note": entry["note"],
                    }
                )

        # 3. Deep-inspect inner APEX files for bpf_netmaps_fix
        if capex_path and capex_path.exists():
            apex_results = inspect_tethering_capex(capex_path, tmp)
            results.extend(apex_results)
            for ar in apex_results:
                if ar["status"] != "OK":
                    exit_code = max(exit_code, 1)

        # 4. Informational checks
        for ipath, label in INFO_PATHS:
            out = tmp / ("info_" + Path(ipath).name)
            found = debugfs_dump(image, ipath, out)
            info.append(
                {
                    "path": ipath,
                    "label": label,
                    "present": "Yes" if found else "No",
                    "sha256": sha256_file(out)[:12] if found else "-",
                }
            )

    md = render_markdown(args.tag, props, results, info, exit_code)
    print(md)

    if args.markdown_out:
        Path(args.markdown_out).write_text(md, encoding="utf-8")
    if args.json_out:
        Path(args.json_out).write_text(
            json.dumps(
                {
                    "tag": args.tag,
                    "exit_code": exit_code,
                    "props": props,
                    "results": results,
                    "info": info,
                },
                indent=2,
            ),
            encoding="utf-8",
        )

    return exit_code


if __name__ == "__main__":
    raise SystemExit(main())
