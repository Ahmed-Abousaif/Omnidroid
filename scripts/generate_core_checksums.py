#!/usr/bin/env python3
"""Write the size and git blob id of every published core into the app.

The app uses the list to keep a core it already has when a release did not change it, and to check
downloads. Run it after moving the omnidroid-cores pin or changing CORES_VERSION / coreRevisions in
GithubCoreDownloader.kt. CoreChecksumsTest fails while the list is out of date.
"""
import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CORES = ROOT / "omnidroid-cores"
DOWNLOADER = ROOT / "retrograde-app-shared/src/main/java/com/omnidroid/lib/core/GithubCoreDownloader.kt"
OUTPUT = ROOT / "retrograde-app-shared/src/main/assets/core-checksums.json"
CORE_PATH = re.compile(r"omnidroid_core_(?P<core>[^/]+)/src/main/jniLibs/(?P<abi>[^/]+)/(?P<file>[^/]+\.so)")


def published_files(revision: str) -> dict[str, dict]:
    listing = subprocess.run(
        ["git", "-C", str(CORES), "ls-tree", "-r", "-l", revision],
        check=True,
        capture_output=True,
        text=True,
    ).stdout
    files = {}
    for line in listing.splitlines():
        details, path = line.split("\t", 1)
        match = CORE_PATH.fullmatch(path)
        if match:
            _, _, blob, size = details.split()
            files[f"{match['abi']}/{match['file']}"] = {
                "core": match["core"],
                "blob": blob,
                "size": int(size),
            }
    return files


def main() -> None:
    source = DOWNLOADER.read_text(encoding="utf-8")
    version = re.search(r'CORES_VERSION = "([^"]+)"', source).group(1)
    pinned = {
        core.lower(): revision for core, revision in re.findall(r'CoreID\.(\w+) to "([0-9a-f]{40})"', source)
    }
    files = published_files(version)
    for core, revision in pinned.items():
        files = {path: entry for path, entry in files.items() if entry["core"] != core}
        files.update({path: e for path, e in published_files(revision).items() if e["core"] == core})

    entries = {path: {"blob": e["blob"], "size": e["size"]} for path, e in sorted(files.items())}
    lines = ",\n".join(f"    {json.dumps(path)}: {json.dumps(entry)}" for path, entry in entries.items())
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_text(
        f'{{\n  "version": {json.dumps(version)},\n  "files": {{\n{lines}\n  }}\n}}\n',
        encoding="utf-8",
        newline="\n",
    )
    print(f"Wrote {len(entries)} files for {version}")


if __name__ == "__main__":
    main()
