#!/usr/bin/env python3
"""Check the remapped NDO release without external dependencies. Takes the path of the JAR, by default the one in release/."""
import hashlib
import json
import re
import sys
from pathlib import Path
import zipfile

root = Path(__file__).resolve().parents[1]
version = re.search(r"^version = '([^']+)'", (root / "build.gradle").read_text(), re.M)[1]
jar = Path(sys.argv[1]) if len(sys.argv) > 1 else root / f"release/nihil-divine-order-{version}.jar"
with zipfile.ZipFile(jar) as archive:
    assert archive.testzip() is None, "Invalid ZIP"
    names = set(archive.namelist())
    def require(path):
        assert path in names, f"Missing {path}"
    def read_json(path):
        require(path)
        return json.loads(archive.read(path))
    mod = read_json("fabric.mod.json")
    assert mod["id"] == "nihil" and mod["version"] == version
    assert mod["depends"]["minecraft"] == "1.21.1"
    for entries in mod["entrypoints"].values():
        for entry in entries:
            require(entry.replace(".", "/") + ".class")
    for path in mod["mixins"]:
        mixin = read_json(path)
        for name in mixin["mixins"]:
            require(mixin["package"].replace(".", "/") + "/" + name.replace(".", "/") + ".class")
    for source in (root / "src/main/java").rglob("*.java"):
        require(source.relative_to(root / "src/main/java").with_suffix(".class").as_posix())
    for resource in (root / "src/main/resources").rglob("*"):
        if resource.is_file():
            require(resource.relative_to(root / "src/main/resources").as_posix())
    lang = read_json("assets/nihil/lang/en_us.json")
    for key in ["key.nihil.religion", "category.nihil", "screen.nihil.religion",
                "screen.nihil.follow", "screen.nihil.leave", "screen.nihil.guide.prayer",
                "screen.nihil.guide.village", "screen.nihil.status", "screen.nihil.detail_plain"]:
        assert key in lang, f"Missing translation {key}"
    assert lang == json.loads((root / "src/main/resources/assets/nihil/lang/en_us.json").read_text()), "Different translations"
    refmap = read_json("nihil-divine-order-refmap.json")["mappings"]
    for name in ("ServerSaveMixin", "FishingLuckMixin"):
        assert refmap.get(f"dev/nihil/divineorder/mixin/{name}"), f"{name} is not remapped"
    font = read_json("assets/nihil/font/pantheon.json")
    assert font["providers"][0]["file"] == "nihil:font/pantheon.png"
    require("assets/nihil/textures/font/pantheon.png")
    # Every class comes from the sources of the mod: no tests, no stand-ins and no code of other mods.
    for name in names:
        if name.endswith(".class"):
            source = root / "src/main/java" / (name[:-6].split("$")[0] + ".java")
            assert source.is_file(), f"Unexpected {name}"
        assert "nihil_test" not in name and "stranger" not in name, f"Unexpected {name}"
print(f"ZIP, metadata, classes, mixins and resources OK; version {version}")
print(f"{jar.name}: {jar.stat().st_size} bytes")
print(f"SHA-256 {hashlib.sha256(jar.read_bytes()).hexdigest()}")
