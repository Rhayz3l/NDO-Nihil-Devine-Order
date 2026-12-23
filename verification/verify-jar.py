#!/usr/bin/env python3
"""Check the remapped NDO release without external dependencies."""
import hashlib
import json
from pathlib import Path
import zipfile

root = Path(__file__).resolve().parents[1]
jar = root / "release/nihil-divine-order-0.1.0.jar"
with zipfile.ZipFile(jar) as archive:
    assert archive.testzip() is None, "Invalid ZIP"
    names = set(archive.namelist())
    def require(path):
        assert path in names, f"Missing {path}"
    def read_json(path):
        require(path)
        return json.loads(archive.read(path))
    mod = read_json("fabric.mod.json")
    assert mod["id"] == "nihil" and mod["version"] == "0.1.0"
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
    font = read_json("assets/nihil/font/pantheon.json")
    assert font["providers"][0]["file"] == "nihil:font/pantheon.png"
    require("assets/nihil/textures/font/pantheon.png")
    assert not any("ReligionGameTest" in n or n.startswith("org/junit/") for n in names)
print(f"ZIP, metadata, classes, mixin and resources OK; version 0.1.0")
print(f"{jar.name}: {jar.stat().st_size} bytes")
print(f"SHA-256 {hashlib.sha256(jar.read_bytes()).hexdigest()}")
