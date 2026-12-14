"""Tests for the Vita engine's staging, asset packing and boundary policy."""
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
verify_boundary = load("verify_boundary")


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


class BoundaryTest(unittest.TestCase):
    def test_policy_lists_every_adapter_export(self):
        policy = verify_boundary.load_policy()
        adapter = (ENGINE.parents[1] / "host/common/jni_adapter.h").read_text()
        for name in policy["exports"]:
            self.assertIn(f"OMNI_HOST_JNI_CONCAT(PREFIX, {name})", adapter)

    def test_frontend_sources_are_rejected(self):
        policy = verify_boundary.load_policy()
        with tempfile.TemporaryDirectory() as temporary:
            commands = Path(temporary) / "compile_commands.json"
            entries = [{"file": "/s/vita3k/omnidroid-engine/api.cpp", "command": "c++ CMakeFiles/omnidroid-vita-engine.dir/api.cpp.o"}]
            commands.write_text(json.dumps(entries))
            verify_boundary.verify_sources(commands, policy)
            entries.append({"file": "/s/vita3k/android/jni/main_android.cpp", "command": "c++"})
            commands.write_text(json.dumps(entries))
            with self.assertRaises(ValueError):
                verify_boundary.verify_sources(commands, policy)


if __name__ == "__main__":
    unittest.main()
