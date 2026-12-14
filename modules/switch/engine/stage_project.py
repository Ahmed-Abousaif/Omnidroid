#!/usr/bin/env python3
"""Stage an Eden engine-only project without modifying the pinned checkout.

The staged tree links to the Eden checkout. Only the two CMake files that change
become real copies: src/CMakeLists.txt no longer adds Eden's Android application host,
and the root CMakeLists.txt adds Omnidroid's engine (copied to omnidroid-engine, with
the shared host contract from modules/host in omnidroid-engine/host).
"""
from __future__ import annotations

import argparse
from pathlib import Path
import shutil
import subprocess

ENGINE = Path(__file__).resolve().parent
ROOT = ENGINE.parents[2]
HOST = ROOT / "modules/host"

ANDROID_HOST = """if (ANDROID)
    add_subdirectory(android/app/src/main/jni)
    target_include_directories(yuzu-android PRIVATE android/app/src/main)
endif()"""


def link(target: Path, link_path: Path) -> None:
    if not link_path.exists() and not link_path.is_symlink():
        link_path.symlink_to(target, target_is_directory=target.is_dir())


def src_cmake(text: str) -> str:
    if text.count(ANDROID_HOST) != 1:
        raise ValueError("Eden's Android application target definition changed; update stage_project.py")
    return text.replace(ANDROID_HOST, "# Eden's Android application host is replaced by Omnidroid's engine host.")


def root_cmake(text: str) -> str:
    if "add_subdirectory(src)" not in text:
        raise ValueError("Eden's root CMakeLists.txt no longer adds src/")
    return text + '\n# Omnidroid engine host\nadd_subdirectory(omnidroid-engine)\n'


def stage(source: Path, destination: Path) -> None:
    source, destination = source.resolve(), destination.resolve()
    if source == destination or source in destination.parents:
        raise ValueError("The staged project must be outside the Eden checkout")
    if destination.exists():
        shutil.rmtree(destination)
    destination.mkdir(parents=True)
    for entry in source.iterdir():
        if entry.name in (".git", "CMakeLists.txt", "src", "build"):
            continue
        link(entry, destination / entry.name)
    staged_src = destination / "src"
    staged_src.mkdir()
    for entry in (source / "src").iterdir():
        if entry.name != "CMakeLists.txt":
            link(entry, staged_src / entry.name)
    (staged_src / "CMakeLists.txt").write_text(src_cmake((source / "src/CMakeLists.txt").read_text(encoding="utf-8")),
                                               encoding="utf-8")
    (destination / "CMakeLists.txt").write_text(root_cmake((source / "CMakeLists.txt").read_text(encoding="utf-8")),
                                                encoding="utf-8")
    engine = destination / "omnidroid-engine"
    shutil.copytree(ENGINE, engine, ignore=shutil.ignore_patterns("tests", "__pycache__", "Dockerfile", "*.sh"))
    shutil.copytree(HOST, engine / "host", ignore=shutil.ignore_patterns("tests", "__pycache__"))
    # Eden's version generator runs git in the source directory.
    git_dir = subprocess.check_output(["git", "-C", str(source), "rev-parse", "--absolute-git-dir"], text=True).strip()
    (destination / ".git").symlink_to(Path(git_dir), target_is_directory=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    stage(args.source, args.destination)
