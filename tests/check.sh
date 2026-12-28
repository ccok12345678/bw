#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
python3 - <<'PY'
import re
from pathlib import Path
from xml.etree import ElementTree as ET
root = Path("app/src/main")
for xml in root.rglob("*.xml"):
    ET.parse(xml)
def strings(folder):
    rows = ET.parse(root / "res" / folder / "strings.xml").getroot()
    values = {row.attrib["name"]: row.text for row in rows}
    assert len(rows) == len(values)
    return values
en = strings("values")
zh = strings("values-b+zh+Hant")
assert set(en) == set(zh), set(en) ^ set(zh)
for key in en:
    assert en[key] and zh[key]
    assert re.findall(r"%\d+\$[sd]", en[key]) == re.findall(r"%\d+\$[sd]", zh[key]), key
source = "\n".join(p.read_text() for p in root.rglob("*.kt"))
used = set(re.findall(r"R\.string\.(\w+)", source))
assert used <= en.keys(), used - en.keys()
print(f"PASS: XML, {len(en)} matching English and Traditional Chinese strings, {len(used)} referenced")
PY
glslangValidator -l app/src/main/res/raw/quad.vert app/src/main/res/raw/mono.frag
exe=$(mktemp)
trap 'rm -f "$exe"' EXIT
c++ -std=c++17 -Wall -Wextra tests/render.cpp -lEGL -lGLESv2 -o "$exe"
EGL_PLATFORM=surfaceless LIBGL_ALWAYS_SOFTWARE=1 MESA_SHADER_CACHE_DISABLE=true "$exe"
