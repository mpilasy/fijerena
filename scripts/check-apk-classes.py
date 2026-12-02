#!/usr/bin/env python3
"""Check that a built APK holds every class its modules compiled, before it goes on a device.

A second Gradle build in the same project (an editor's Kotlin language server importing the
project, a second terminal) can rewrite a module's class folder while this build dexes it. The
dex output is then short of classes, the build cache keeps it, and the APK crashes at start with
NoClassDefFoundError: on 2026-11-11 the localRelease APKs lost core:player's AppScopes that way.

The check lists the classes that the app module and each core library compiled for the variant
(localRelease and release use the libraries' release output, debug their debug output), reads the
class names in the APK's dex files, and fails when one is missing.

A shrunk APK (R8: release and localRelease) leaves out thousands of classes on purpose: R8
removes, merges and inlines them, and with the names kept it does not list them all. For it the
check is different: every dex file must come from the one R8 run whose `mapping.txt` is in the
build (the same `pg-map-id`), so the APK is not a mix from the build cache, and every class that
the manifest and layouts name (AGP's `aapt_rules.txt`) must be in the dex. A class that a second
build took away and that other code refers to stops R8 itself ("Missing class"); only the classes
in the `-dontwarn` rules of proguard-rules.pro are let through.

Usage: scripts/check-apk-classes.py <tv|mobile> <variant> [apk]
       (default apk: code/<module>/build/outputs/apk/<variant>/<module>-<variant>.apk)
"""

import json
import re
import struct
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def class_dirs(module: str, variant: str) -> list[Path]:
    lib_variant = "debug" if variant == "debug" else "release"
    dirs = [ROOT / "code" / module / "build/intermediates/built_in_kotlinc" / variant / f"compile{variant[0].upper()}{variant[1:]}Kotlin/classes"]
    lib_task = f"compile{lib_variant.capitalize()}Kotlin"
    dirs += sorted(ROOT.glob(f"code/core/*/build/intermediates/built_in_kotlinc/{lib_variant}/{lib_task}/classes"))
    return dirs


def compiled_classes(dirs: list[Path]) -> set[str]:
    names = set()
    for d in dirs:
        for f in d.rglob("*.class"):
            rel = f.relative_to(d).as_posix()
            if rel.startswith("META-INF/") or rel.endswith("module-info.class"):
                continue
            names.add(f"L{rel[: -len('.class')]};")
    return names


def uleb128(data: bytes, pos: int) -> tuple[int, int]:
    result, shift = 0, 0
    while True:
        byte = data[pos]
        pos += 1
        result |= (byte & 0x7F) << shift
        if byte < 0x80:
            return result, pos
        shift += 7


def dex_classes(dex: bytes) -> set[str]:
    """The descriptors of the classes a dex file defines (class_defs → type_ids → string_ids)."""
    string_ids_off = struct.unpack_from("<I", dex, 0x3C)[0]
    type_ids_off = struct.unpack_from("<I", dex, 0x44)[0]
    class_defs_size, class_defs_off = struct.unpack_from("<II", dex, 0x60)
    names = set()
    for i in range(class_defs_size):
        type_idx = struct.unpack_from("<I", dex, class_defs_off + i * 32)[0]
        string_idx = struct.unpack_from("<I", dex, type_ids_off + type_idx * 4)[0]
        data_off = struct.unpack_from("<I", dex, string_ids_off + string_idx * 4)[0]
        _, start = uleb128(dex, data_off)
        end = dex.index(b"\0", start)
        names.add(dex[start:end].decode("utf-8", "replace"))
    return names


R8_MARKER = re.compile(rb"~~R8(\{[^}]*\})")


def r8_map_id(dex: bytes) -> str | None:
    """The `pg-map-id` of the R8 marker in a dex file, or None for a dex that R8 did not make."""
    match = R8_MARKER.search(dex)
    if not match:
        return None
    return json.loads(match.group(1)).get("pg-map-id")


def mapping_id(mapping: Path) -> str | None:
    """The `pg_map_id` in the header of [mapping], or None."""
    with mapping.open(encoding="utf-8", errors="replace") as f:
        for line in f:
            if not line.startswith("#"):
                return None
            if line.startswith("# pg_map_id:"):
                return line.split(":", 1)[1].strip()
    return None


def entry_points(module: str, variant: str) -> set[str]:
    """The classes that the manifest and layouts name, from AGP's keep rules, as descriptors;
    not the platform's own (a layout's android.widget.Space is never in the APK)."""
    rules = ROOT / "code" / module / f"build/intermediates/aapt_proguard_file/{variant}/process{variant[0].upper()}{variant[1:]}Resources/aapt_rules.txt"
    names = set()
    if rules.is_file():
        for match in re.finditer(r"^-keep class (\S+) ", rules.read_text(encoding="utf-8"), re.MULTILINE):
            name = match.group(1)
            if not name.startswith(("android.", "java.", "javax.", "dalvik.")):
                names.add(f"L{name.replace('.', '/')};")
    return names


def main() -> int:
    if len(sys.argv) not in (3, 4):
        print(__doc__, file=sys.stderr)
        return 2
    module, variant = sys.argv[1], sys.argv[2]
    apk = Path(sys.argv[3]) if len(sys.argv) == 4 else ROOT / "code" / module / f"build/outputs/apk/{variant}/{module}-{variant}.apk"
    dirs = [d for d in class_dirs(module, variant) if d.is_dir()]
    if not dirs:
        print(f"check-apk-classes: no compiled classes found for {module} {variant}", file=sys.stderr)
        return 1
    expected = compiled_classes(dirs)
    with zipfile.ZipFile(apk) as z:
        found = set()
        map_ids = set()
        for name in z.namelist():
            if name.startswith("classes") and name.endswith(".dex"):
                dex = z.read(name)
                found |= dex_classes(dex)
                map_ids.add(r8_map_id(dex))
    shrunk = map_ids != {None}
    if shrunk:
        if len(map_ids) != 1 or None in map_ids:
            print(f"check-apk-classes: {apk.name} mixes dex files from different builds.", file=sys.stderr)
            return 1
        mapping = ROOT / "code" / module / f"build/outputs/mapping/{variant}/mapping.txt"
        if not mapping.is_file() or mapping_id(mapping) != next(iter(map_ids)):
            print(f"check-apk-classes: {apk.name} does not match this build's {mapping}.", file=sys.stderr)
            return 1
        expected = entry_points(module, variant)
        if not expected:
            print(f"check-apk-classes: no manifest entry points found for {module} {variant}", file=sys.stderr)
            return 1
    missing = sorted(expected - found)
    if missing:
        kind = "manifest entry points" if shrunk else "compiled classes"
        print(f"check-apk-classes: {apk.name} is missing {len(missing)} of {len(expected)} {kind}:", file=sys.stderr)
        for name in missing[:20]:
            print(f"  {name}", file=sys.stderr)
        print(
            "Do not install it. Stop any other Gradle build of this project (an editor importing it),\n"
            "then rebuild in code/ with: ./gradlew clean && ./gradlew --no-build-cache <task>",
            file=sys.stderr,
        )
        return 1
    if shrunk:
        print(f"check-apk-classes: {apk.name} (shrunk by R8) matches its mapping and holds all {len(expected)} manifest entry points.")
    else:
        print(f"check-apk-classes: {apk.name} holds all {len(expected)} compiled classes.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
