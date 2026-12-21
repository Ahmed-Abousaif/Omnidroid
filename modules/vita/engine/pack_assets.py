#!/usr/bin/env python3
"""Pack Vita3K's static assets into the engine library.

Zip mode collects data/, vita3k/shaders-builtin/ and vita3k/icons/ (as the
upstream Android app bundles them in APK assets) into a reproducible zip and an
identifier derived from its contents. Assembly mode writes a .S file that embeds
that zip with .incbin.
"""
from __future__ import annotations

import argparse
import hashlib
from pathlib import Path
import zipfile

SOURCES = {
    "data": "data",
    "shaders-builtin": "vita3k/shaders-builtin",
    "icons": "vita3k/icons",
}
FIXED_TIME = (2020, 1, 1, 0, 0, 0)


def pack(root: Path, output: Path, id_output: Path) -> str:
    digest = hashlib.sha256()
    entries: list[tuple[str, Path]] = []
    for name, relative in SOURCES.items():
        base = root / relative
        if not base.is_dir():
            raise SystemExit(f"Missing Vita3K asset directory: {base}")
        for path in sorted(p for p in base.rglob("*") if p.is_file()):
            entries.append((f"{name}/{path.relative_to(base).as_posix()}", path))
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for name, path in entries:
            data = path.read_bytes()
            digest.update(name.encode() + b"\0" + data)
            info = zipfile.ZipInfo(name, FIXED_TIME)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            archive.writestr(info, data)
    identifier = digest.hexdigest()[:32]
    id_output.write_text(identifier + "\n", encoding="utf-8")
    return identifier


def assembly(input_zip: Path, id_input: Path, output: Path) -> None:
    identifier = id_input.read_text(encoding="utf-8").strip()
    if not identifier.isalnum():
        raise SystemExit("Invalid asset identifier")
    path = input_zip.resolve().as_posix().replace('"', '\\"')
    output.write_text(
        "\t.section .rodata.omnidroid_vita_assets,\"a\",%progbits\n"
        "\t.balign 16\n"
        "\t.global omnidroid_vita_assets\n\t.hidden omnidroid_vita_assets\n"
        "omnidroid_vita_assets:\n"
        f"\t.incbin \"{path}\"\n"
        "\t.global omnidroid_vita_assets_end\n\t.hidden omnidroid_vita_assets_end\n"
        "omnidroid_vita_assets_end:\n"
        "\t.global omnidroid_vita_assets_id\n\t.hidden omnidroid_vita_assets_id\n"
        "omnidroid_vita_assets_id:\n"
        f"\t.asciz \"{identifier}\"\n"
        "\t.section .note.GNU-stack,\"\",%progbits\n",
        encoding="utf-8",
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--assembly", action="store_true")
    parser.add_argument("--root", type=Path)
    parser.add_argument("--input", type=Path)
    parser.add_argument("--id-input", type=Path)
    parser.add_argument("--id-output", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.assembly:
        assembly(args.input, args.id_input, args.output)
    else:
        pack(args.root, args.output, args.id_output)
