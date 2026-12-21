"""Tests for the Vita engine's staging and asset packing (the boundary audit is tested in modules/host/tests)."""
from __future__ import annotations

import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

ENGINE = Path(__file__).resolve().parents[1]


def load(name: str):
    spec = importlib.util.spec_from_file_location(name, ENGINE / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


stage_project = load("stage_project")
pack_assets = load("pack_assets")


class PatchSeriesTest(unittest.TestCase):
    def test_every_patch_is_guarded_and_lf(self):
        patches = sorted((ENGINE.parent / "patches").glob("*.patch"))
        self.assertTrue(patches)
        for patch in patches:
            data = patch.read_bytes()
            self.assertNotIn(b"\r\n", data, patch.name)
            added = [line for line in data.decode().splitlines() if line.startswith("+") and not line.startswith("+++")]
            # Engine-only changes must not alter upstream builds.
            if patch.name != "0001-Add-Omnidroid-engine-only-build-hooks.patch":
                self.assertTrue(any("OMNIDROID_ENGINE" in line for line in added), patch.name)

    def test_patched_paths_are_relative_upstream_files(self):
        paths = stage_project.patched_paths(sorted((ENGINE.parent / "patches").glob("*.patch")))
        self.assertIn("vita3k/kernel/src/kernel.cpp", paths)
        self.assertTrue(all(not p.startswith("/") and ".." not in p for p in paths))


class StageTest(unittest.TestCase):
    def test_materialize_copies_only_patched_files(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source = root / "source"
            (source / "a/b").mkdir(parents=True)
            (source / "a/b/patched.cpp").write_text("original\n")
            (source / "a/b/sibling.cpp").write_text("sibling\n")
            (source / "c").mkdir()
            destination = root / "staged"
            destination.mkdir()
            for entry in source.iterdir():
                stage_project.link(entry, destination / entry.name)
            stage_project.materialize(source, destination, "a/b/patched.cpp")
            self.assertFalse((destination / "a").is_symlink())
            self.assertFalse((destination / "a/b/patched.cpp").is_symlink())
            self.assertTrue((destination / "a/b/sibling.cpp").is_symlink())
            self.assertTrue((destination / "c").is_symlink())
            (destination / "a/b/patched.cpp").write_text("changed\n")
            self.assertEqual((source / "a/b/patched.cpp").read_text(), "original\n")


    def test_patches_apply_inside_another_git_checkout(self):
        # CI stages under the Omnidroid checkout; git apply must still patch the staged tree.
        with tempfile.TemporaryDirectory() as temporary:
            outer = Path(temporary)
            subprocess.run(["git", "init", "-q", str(outer)], check=True)
            staged = outer / "build/staged"
            (staged / "vita3k").mkdir(parents=True)
            (staged / "vita3k/file.txt").write_text("old\n")
            patch = outer / "change.patch"
            patch.write_text("diff --git a/vita3k/file.txt b/vita3k/file.txt\n--- a/vita3k/file.txt\n"
                             "+++ b/vita3k/file.txt\n@@ -1 +1 @@\n-old\n+new\n")
            stage_project.apply_patches(staged, [patch])
            self.assertEqual((staged / "vita3k/file.txt").read_text(), "new\n")


class AssetsTest(unittest.TestCase):
    def test_pack_is_reproducible_and_assembly_embeds_it(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            for relative in pack_assets.SOURCES.values():
                (root / relative).mkdir(parents=True)
                (root / relative / "file.txt").write_text(relative)
            first = pack_assets.pack(root, root / "one.zip", root / "one.id")
            second = pack_assets.pack(root, root / "two.zip", root / "two.id")
            self.assertEqual(first, second)
            self.assertEqual((root / "one.zip").read_bytes(), (root / "two.zip").read_bytes())
            with zipfile.ZipFile(root / "one.zip") as archive:
                self.assertEqual(sorted(archive.namelist()), ["data/file.txt", "icons/file.txt", "shaders-builtin/file.txt"])
            pack_assets.assembly(root / "one.zip", root / "one.id", root / "assets.S")
            text = (root / "assets.S").read_text()
            self.assertIn(".incbin", text)
            self.assertIn(first, text)
            self.assertIn(".hidden omnidroid_vita_assets", text)


if __name__ == "__main__":
    unittest.main()
