#!/usr/bin/env python3
"""Source/manifest boundary checks, not a merged-manifest or binary audit."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[2]
android = "{http://schemas.android.com/apk/res/android}"
original = ET.parse(root / "app/src/main/AndroidManifest.xml").getroot()
mapless = ET.parse(root / "app-mapless/src/main/AndroidManifest.xml").getroot()

def permissions(doc):
    return {ET.tostring(e, encoding="unicode") for e in doc.findall("uses-permission")}

assert permissions(original) == permissions(mapless), "direct manifest permissions changed"
orig_app = original.find("application")
new_app = mapless.find("application")
assert orig_app is not None and new_app is not None
assert orig_app.attrib == new_app.attrib, "application identity or flags changed"
def shape(node):
    return node.tag, node.attrib, (node.text or "").strip(), [shape(child) for child in node]

assert shape(orig_app.find("activity")) == shape(new_app.find("activity"))
assert not new_app.findall("meta-data") and not new_app.findall("service"), "provider manifest entries remain"

# The Xposed module intentionally uses vendor class names as reflection strings in target apps.
# It must not directly import the SDKs into this application's compilation.
sources = [
    "app/src/main/java", "app-mapless/src/main/java", "app-ui/src/main/java",
    "app-ui/src/mapless/java", "core-data/src/main/java", "core-geo/src/main",
    "service/src/main/java", "xposed/src/main/java", "mapless-entry/src/main/java",
]
prohibited_import = re.compile(r"^\s*import\s+(?:com\.amap\.|com\.baidu\.|com\.google\.android\.(?:gms\.(?:maps|location)\.|libraries\.places\.))", re.M)
prohibited_package = re.compile(r"com\.amap\.|com\.baidu\.|com\.google\.android\.(?:gms\.(?:maps|location)\.|libraries\.places\.)")
for source in sources:
    directory = root / source
    for path in directory.rglob("*"):
        if path.suffix in (".kt", ".java"):
            text = path.read_text()
            assert not prohibited_import.search(text), f"SDK import in mapless source: {path}"
            if not source.startswith("xposed/"):
                assert not prohibited_package.search(text), f"SDK qualified reference in mapless source: {path}"

for language in ("values", "values-zh"):
    path = root / f"app-ui/src/main/res/{language}/manual_coordinates.xml"
    strings = {e.attrib["name"] for e in ET.parse(path).getroot().findall("string")}
    assert {"mapless_map_unavailable", "mapless_search_hint", "mapless_route_select_first", "mapless_current_location_selected", "mapless_location_stop_first", "mapless_road_unavailable", "mapless_latitude_label", "mapless_longitude_label", "mapless_coordinates_invalid", "mapless_collection_too_close", "mapless_collected_selected", "mapless_collected_not_selected"} <= strings

print(f"PASS: {len(permissions(original))} direct permissions preserved; mapless source imports and app manifest boundary checked")
