"""Tests for the shared engine boundary audit (modules/host/tools/verify_boundary.py)."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
import zipfile

HOST = Path(__file__).resolve().parents[1]
MODULES = HOST.parent
spec = importlib.util.spec_from_file_location("verify_boundary", HOST / "tools/verify_boundary.py")
boundary = importlib.util.module_from_spec(spec)
spec.loader.exec_module(boundary)


def policy(engine: str) -> dict:
    return boundary.load_policy(MODULES / engine / "engine/boundary.json")


def package_with(directory: str, name: str, content: bytes) -> Path:
    package = Path(directory) / "app.apk"
    with zipfile.ZipFile(package, "w") as archive:
        archive.writestr(name, content)
    return package


def compile_commands(directory: str, entries: list[dict]) -> Path:
    commands = Path(directory) / "compile_commands.json"
    commands.write_text(json.dumps(entries))
    return commands


class PolicyTest(unittest.TestCase):
    def test_shared_adapter_engines_list_every_adapter_export(self):
        adapter = (HOST / "common/jni_adapter.h").read_text()
        for engine in ("switch", "vita"):
            for name in policy(engine)["exports"]:
                self.assertIn(f"OMNI_HOST_JNI_CONCAT(PREFIX, {name})", adapter, engine)

    def test_every_policy_names_its_engine_target(self):
        for engine in boundary.ENGINES:
            self.assertTrue(policy(engine)["engine_targets"], engine)


class SourcesTest(unittest.TestCase):
    CASES = {
        "ps3": ("CMakeFiles/omnidroid-ps3-engine.dir/host.o", "/src/android/src/armsx3-core.cpp"),
        "switch": ("CMakeFiles/omnidroid-eden-engine.dir/api.cpp.o", "/s/src/android/app/src/main/jni/native.cpp"),
        "vita": ("CMakeFiles/omnidroid-vita-engine.dir/api.cpp.o", "/s/vita3k/android/jni/main_android.cpp"),
    }

    def test_engine_sources_pass_and_frontend_sources_fail(self):
        for engine, (engine_object, frontend) in self.CASES.items():
            with self.subTest(engine=engine), tempfile.TemporaryDirectory() as directory:
                entries = [{"file": "/s/omnidroid-engine/api.cpp", "command": f"c++ -o {engine_object}"}]
                boundary.verify_sources(compile_commands(directory, entries), policy(engine))
                entries.append({"file": frontend, "command": "c++ -o frontend.o"})
                with self.assertRaisesRegex(ValueError, "Frontend source"):
                    boundary.verify_sources(compile_commands(directory, entries), policy(engine))

    def test_build_without_the_engine_target_fails(self):
        with tempfile.TemporaryDirectory() as directory:
            entries = [{"file": "/src/android/src/armsx3-core.cpp", "command": "c++ -o CMakeFiles/armsx3-core.dir/app.o"}]
            with self.assertRaisesRegex(ValueError, "No engine compilation"):
                boundary.verify_sources(compile_commands(directory, entries), policy("ps3"))


class PackageTest(unittest.TestCase):
    def test_upstream_frontends_are_rejected_in_any_package(self):
        for name, content in [
            ("assets/ps3/Icons/ui/pad.png", b"image"),
            ("classes.dex", b"Lcom/armsx3/core/FirmwareRepository;"),
            ("classes.dex", b"Lorg/yuzu/yuzu_emu/NativeLibrary;"),
            ("classes2.dex", b"Lorg/libsdl/app/SDLActivity;"),
            ("classes.dex", b"Lorg/vita3k/emulator/Emulator;"),
            ("lib/arm64-v8a/libarmsx3-core.so", b"ELF"),
            ("lib/arm64-v8a/libomnidroid-ps3-engine.so", b"ELF"),
            ("lib/arm64-v8a/libomnidroid-armsx3.so", b"_armsx3_initialize"),
            ("lib/arm64-v8a/libyuzu-android.so", b"ELF"),
            ("lib/arm64-v8a/libSDL3.so", b"ELF"),
            ("lib/arm64-v8a/libvita3k.so", b"ELF"),
        ]:
            with self.subTest(name=name, content=content), tempfile.TemporaryDirectory() as directory:
                with self.assertRaises(ValueError):
                    boundary.verify_package(package_with(directory, name, content), boundary.engine_policies())

    def test_omnidroid_engines_pass(self):
        with tempfile.TemporaryDirectory() as directory:
            package = Path(directory) / "app.apk"
            with zipfile.ZipFile(package, "w") as archive:
                archive.writestr("classes.dex", b"Lcom/omnidroid/app/shared/switch_emu/EdenNative;")
                for library in ("libomnidroid-armsx3.so", "libomnidroid-eden.so", "libomnidroid-vita3k.so"):
                    archive.writestr(f"lib/arm64-v8a/{library}", b"ELF Java_com_omnidroid_app_shared")
            boundary.verify_package(package, boundary.engine_policies())


if __name__ == "__main__":
    unittest.main()
