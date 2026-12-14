"""Reject frontend sources and foreign JNI exports in Switch engine-only build artifacts."""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parent


def load_policy() -> dict:
    return json.loads((ROOT / "boundary.json").read_text(encoding="utf-8"))


def verify_sources(commands: Path, policy: dict) -> None:
    entries = json.loads(commands.read_text(encoding="utf-8"))
    if not any("omnidroid-eden-engine.dir" in e.get("command", "") or "omnidroid-eden-engine.dir" in e.get("output", "")
               for e in entries):
        raise ValueError("No engine compilation commands found")
    for entry in entries:
        path = entry["file"].replace("\\", "/")
        for forbidden in policy["forbidden_sources"]:
            if forbidden in path:
                raise ValueError(f"Frontend source in engine build: {path}")


def exported_symbols(library: Path, nm: Path) -> set[str]:
    result = subprocess.check_output([str(nm), "--dynamic", "--defined-only", str(library)], text=True)
    return {line.split()[-1].split("@")[0] for line in result.splitlines() if line.split()}


def verify_exports(library: Path, nm: Path, policy: dict) -> None:
    expected = {policy["export_prefix"] + name for name in policy["exports"]}
    functions = {name for name in exported_symbols(library, nm) if not name.startswith("OMNIDROID_EDEN_")}
    if functions != expected:
        raise ValueError(f"Unexpected public engine ABI: missing {sorted(expected - functions)}, "
                         f"extra {sorted(functions - expected)[:20]}")
    # Hiding an upstream entry point is not removing it: inspect all symbols.
    symbols = subprocess.check_output([str(nm), "--defined-only", str(library)], text=True)
    for forbidden in policy["forbidden_symbols"]:
        if forbidden in ("Java_org_libsdl_", "JNI_OnLoad"):
            # SDL's static Android glue stays linked (audio_core references SDL) but local and unexported.
            if forbidden in exported_symbols(library, nm):
                raise ValueError(f"Frontend entry point exported: {forbidden}")
            continue
        if forbidden in symbols:
            raise ValueError(f"Frontend implementation linked into engine: {forbidden}")


def verify_package(package: Path, policy: dict) -> None:
    with zipfile.ZipFile(package) as archive:
        for name in archive.namelist():
            if name.endswith(".dex"):
                data = archive.read(name)
                for path in policy["forbidden_package_paths"]:
                    if b"L" + path.encode() in data:
                        raise ValueError(f"Upstream application class namespace {path} in {name}")
            if name.endswith(("/libyuzu-android.so", "/libSDL3.so")):
                raise ValueError(f"Upstream frontend library in package: {name}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--compile-commands", type=Path)
    parser.add_argument("--library", type=Path)
    parser.add_argument("--nm", type=Path)
    parser.add_argument("--package", type=Path, help="APK, split APK or AAB to inspect")
    args = parser.parse_args()
    policy = load_policy()
    if not (args.compile_commands or args.library or args.package):
        parser.error("Supply compilation commands, library or package")
    if args.compile_commands:
        verify_sources(args.compile_commands, policy)
    if args.library:
        if not args.nm:
            parser.error("--library requires --nm")
        verify_exports(args.library, args.nm, policy)
    if args.package:
        verify_package(args.package, policy)
