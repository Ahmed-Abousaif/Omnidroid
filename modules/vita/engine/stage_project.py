#!/usr/bin/env python3
"""Stage a patched Vita3K engine project without modifying the pinned checkout.

The staged tree links to the upstream checkout. Only the directories on the
path of a patched file become real directories, and only the patched files are
copied before modules/vita/patches/*.patch are applied with `git apply`.
Omnidroid's engine host is copied to vita3k/omnidroid-engine together with the
shared host contract (modules/host) in vita3k/omnidroid-engine/host.
"""
from __future__ import annotations

import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess

ENGINE = Path(__file__).resolve().parent
ROOT = ENGINE.parents[2]
PATCHES = ENGINE.parent / "patches"
HOST = ROOT / "modules/host"
SKIPPED = {".git", "build", "android"}


def patched_paths(patches: list[Path]) -> set[str]:
    paths: set[str] = set()
    for patch in patches:
        for match in re.finditer(r"^diff --git a/(\S+) b/(\S+)$", patch.read_text(encoding="utf-8"), re.MULTILINE):
            paths.add(match.group(2))
    return paths


def link(target: Path, link_path: Path) -> None:
    if link_path.is_symlink() or link_path.exists():
        return
    link_path.symlink_to(target, target_is_directory=target.is_dir())


def materialize(source: Path, destination: Path, relative: str) -> None:
    """Turn each linked directory on relative's path into a real directory of links."""
    parts = Path(relative).parts
    current_source, current = source, destination
    for part in parts[:-1]:
        current_source, current = current_source / part, current / part
        if current.is_symlink():
            current.unlink()
        if not current.exists():
            current.mkdir()
            if current_source.is_dir():
                for child in current_source.iterdir():
                    link(child, current / child.name)
    target = destination / relative
    if target.is_symlink():
        target.unlink()
        shutil.copy2(source / relative, target)


def apply_patches(destination: Path, patches: list[Path]) -> None:
    """Apply the series to the staged tree as plain patches.

    When the staged tree sits inside another git checkout (CI stages under the
    Omnidroid repository), `git apply` would treat it as a subdirectory of that
    repository and silently skip every path outside it. Stop discovery at the
    staged tree's parent so the patch paths stay relative to the staged tree.
    """
    if not patches:
        return
    env = dict(os.environ, GIT_CEILING_DIRECTORIES=str(destination.parent))
    env.pop("GIT_DIR", None)
    env.pop("GIT_WORK_TREE", None)
    subprocess.run(["git", "apply", "--whitespace=nowarn", "--unsafe-paths", *map(str, patches)],
                   cwd=destination, env=env, check=True)


def stage(source: Path, destination: Path) -> None:
    source, destination = source.resolve(), destination.resolve()
    if source == destination or source in destination.parents:
        raise ValueError("The staged project must be outside the upstream checkout")
    if destination.exists():
        shutil.rmtree(destination)
    destination.mkdir(parents=True)
    for entry in source.iterdir():
        if entry.name in SKIPPED:
            continue
        link(entry, destination / entry.name)

    patches = sorted(PATCHES.glob("*.patch"))
    for relative in sorted(patched_paths(patches)):
        materialize(source, destination, relative)
    # The engine directory is added inside vita3k/, so that directory must be real too.
    materialize(source, destination, "vita3k/omnidroid-engine/CMakeLists.txt")
    apply_patches(destination, patches)

    engine = destination / "vita3k/omnidroid-engine"
    shutil.copytree(ENGINE, engine, dirs_exist_ok=True, ignore=shutil.ignore_patterns("tests", "__pycache__", "Dockerfile", "*.sh"))
    shutil.copytree(HOST, engine / "host", ignore=shutil.ignore_patterns("tests", "__pycache__"))

    # Upstream's version generator runs git in the source directory.
    git_dir = subprocess.check_output(["git", "-C", str(source), "rev-parse", "--absolute-git-dir"], text=True).strip()
    (destination / ".git").symlink_to(Path(git_dir), target_is_directory=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    stage(args.source, args.destination)
