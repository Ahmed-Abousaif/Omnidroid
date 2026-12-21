"""Check that an engine-only build carries no upstream frontend.

One audit for every Omnidroid engine. Each engine keeps its rules in its own
boundary.json (modules/<console>/engine/boundary.json):

  engine_targets           compile-command fragments that prove the engine target was built
  forbidden_sources        upstream frontend source paths that must not be compiled
  export_prefix, exports   the library's only exported functions (prefix + name)
  forbidden_symbols        frontend code that must not be linked at all
  unexported_symbols       upstream glue that may stay linked but never exported
  forbidden_package_paths  class namespaces (in dex) and asset paths (in the archive)
  forbidden_libraries      upstream native libraries that must not be packaged
  forbidden_library_strings  {library: [bytes]} legacy ABI markers inside a packaged library
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import subprocess
import zipfile

MODULES = Path(__file__).resolve().parents[2]
ENGINES = ("ps3", "switch", "vita")


def load_policy(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def engine_policies() -> list[dict]:
    return [load_policy(MODULES / engine / "engine/boundary.json") for engine in ENGINES]


def verify_sources(commands: Path, policy: dict) -> None:
    entries = json.loads(commands.read_text(encoding="utf-8"))
    if not any(target in entry.get("command", "") + entry.get("output", "")
               for entry in entries for target in policy["engine_targets"]):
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
    expected = {policy.get("export_prefix", "") + name for name in policy["exports"]}
    exported = exported_symbols(library, nm)
    # The version script's node name is exported as an absolute symbol; it is not code.
    functions = {name for name in exported if not name.startswith("OMNIDROID_")}
    if functions != expected:
        raise ValueError(f"Unexpected public engine ABI: missing {sorted(expected - functions)}, "
                         f"extra {sorted(functions - expected)[:20]}")
    for symbol in policy.get("unexported_symbols", []):
        if any(symbol in name for name in exported):
            raise ValueError(f"Frontend entry point exported: {symbol}")
    # Hiding an upstream entry point is not removing it: inspect every symbol.
    symbols = subprocess.check_output([str(nm), "--defined-only", "--demangle", str(library)], text=True)
    for forbidden in policy.get("forbidden_symbols", []):
        if forbidden in symbols:
            raise ValueError(f"Frontend implementation linked into engine: {forbidden}")


def verify_package(package: Path, policies: list[dict]) -> None:
    with zipfile.ZipFile(package) as archive:
        for name in archive.namelist():
            data = archive.read(name) if name.endswith(".dex") else None
            for policy in policies:
                for path in policy.get("forbidden_package_paths", []):
                    if path in name or (data is not None and b"L" + path.encode() in data):
                        raise ValueError(f"Upstream frontend namespace {path} in {name}")
                if name.rsplit("/", 1)[-1] in policy.get("forbidden_libraries", []):
                    raise ValueError(f"Upstream frontend library in package: {name}")
                markers = policy.get("forbidden_library_strings", {}).get(name.rsplit("/", 1)[-1])
                if markers:
                    library = archive.read(name)
                    for marker in markers:
                        if marker.encode() in library:
                            raise ValueError(f"Legacy frontend ABI {marker!r} in {name}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--policy", type=Path, help="An engine's boundary.json (default for --package: every engine)")
    parser.add_argument("--compile-commands", type=Path)
    parser.add_argument("--library", type=Path)
    parser.add_argument("--nm", type=Path)
    parser.add_argument("--package", type=Path, help="APK, split APK or AAB to inspect")
    args = parser.parse_args()
    if not (args.compile_commands or args.library or args.package):
        parser.error("Supply compilation commands, library or package")
    if (args.compile_commands or args.library) and not args.policy:
        parser.error("--compile-commands and --library need --policy")
    policy = load_policy(args.policy) if args.policy else None
    if args.compile_commands:
        verify_sources(args.compile_commands, policy)
    if args.library:
        if not args.nm:
            parser.error("--library requires --nm")
        verify_exports(args.library, args.nm, policy)
    if args.package:
        verify_package(args.package, [policy] if policy else engine_policies())
